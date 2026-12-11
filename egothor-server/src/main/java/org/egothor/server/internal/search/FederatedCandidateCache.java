/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.server.internal.search;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.server.internal.authorization.SearchBrowserBinding;

/**
 * Server-owned bounded cache for detached, unresolved federated candidate evidence.
 *
 * <p>Callers must admit only immutable evidence without materialized document data, open readers,
 * leases or cursors. Every operation is synchronized because admission and eviction are rare
 * control-plane operations. A token is only an unguessable lookup key; a current trusted browser
 * binding and full source/authority revalidation remain mandatory before disclosure.</p>
 *
 * @param <T> detached unresolved candidate evidence type
 */
final class FederatedCandidateCache<T> {

    static final int MAX_ENTRIES = 128;
    static final int MAX_ENTRY_BYTES = 256 * 1_024;
    static final long MAX_TOTAL_BYTES = 32L * 1_024 * 1_024;
    static final long TTL_SECONDS = 120L;

    private final SecureRandom random;
    private final ReentrantLock lock = new ReentrantLock();
    private final LinkedHashMap<String, Entry<T>> byBinding = new LinkedHashMap<>();
    private long retainedBytes;

    FederatedCandidateCache(final SecureRandom random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    Optional<String> admit(
            final SearchBrowserBinding binding,
            final T evidence,
            final int estimatedBytes,
            final Instant now) {
        Objects.requireNonNull(binding, "binding");
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(now, "now");
        lock.lock();
        try {
            if (estimatedBytes < 1 || estimatedBytes > MAX_ENTRY_BYTES
                    || !now.isBefore(binding.expiresAt())) {
                return Optional.empty();
            }
            final Instant absoluteExpiry = now.plusSeconds(TTL_SECONDS);
            final Instant expiry = absoluteExpiry.isBefore(binding.expiresAt())
                    ? absoluteExpiry : binding.expiresAt();
            pruneExpired(now);
            removeBinding(binding.handle());
            while (!byBinding.isEmpty() && (byBinding.size() >= MAX_ENTRIES
                    || retainedBytes + estimatedBytes > MAX_TOTAL_BYTES)) {
                final String oldest = byBinding.keySet().iterator().next();
                removeBinding(oldest);
            }
            final String token = newToken();
            byBinding.put(binding.handle(), new Entry<>(binding, token, expiry, estimatedBytes, evidence));
            retainedBytes += estimatedBytes;
            return Optional.of(token);
        } finally {
            lock.unlock();
        }
    }

    Optional<T> lookup(
            final String token,
            final SearchBrowserBinding binding,
            final Instant now) {
        Objects.requireNonNull(binding, "binding");
        Objects.requireNonNull(now, "now");
        lock.lock();
        try {
            final Entry<T> entry = byBinding.get(binding.handle());
            if (entry == null || !entry.token().equals(token)
                    || !entry.binding().equals(binding) || !now.isBefore(entry.expiresAt())) {
                if (entry != null && !now.isBefore(entry.expiresAt())) {
                    removeBinding(binding.handle());
                }
                return Optional.empty();
            }
            return Optional.of(entry.evidence());
        } finally {
            lock.unlock();
        }
    }

    Optional<String> replace(
            final String priorToken,
            final SearchBrowserBinding binding,
            final T evidence,
            final int estimatedBytes,
            final Instant now) {
        Objects.requireNonNull(binding, "binding");
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(now, "now");
        lock.lock();
        try {
            final Entry<T> prior = byBinding.get(binding.handle());
            if (prior == null || !prior.token().equals(priorToken)
                    || !prior.binding().equals(binding) || !now.isBefore(prior.expiresAt())
                    || estimatedBytes < 1 || estimatedBytes > MAX_ENTRY_BYTES
                    || retainedBytes - prior.estimatedBytes() + estimatedBytes > MAX_TOTAL_BYTES) {
                return Optional.empty();
            }
            final String replacementToken = newToken();
            byBinding.put(binding.handle(), new Entry<>(binding, replacementToken,
                    prior.expiresAt(), estimatedBytes, evidence));
            retainedBytes = retainedBytes - prior.estimatedBytes() + estimatedBytes;
            return Optional.of(replacementToken);
        } finally {
            lock.unlock();
        }
    }

    boolean current(
            final String token,
            final SearchBrowserBinding binding,
            final Instant now) {
        return lookup(token, binding, now).isPresent();
    }

    void invalidateBinding(final SearchBrowserBinding binding) {
        Objects.requireNonNull(binding, "binding");
        lock.lock();
        try {
            removeBinding(binding.handle());
        } finally {
            lock.unlock();
        }
    }

    void invalidateToken(final String token, final SearchBrowserBinding binding) {
        Objects.requireNonNull(binding, "binding");
        lock.lock();
        try {
            final Entry<T> current = byBinding.get(binding.handle());
            if (current != null && current.token().equals(token) && current.binding().equals(binding)) {
                removeBinding(binding.handle());
            }
        } finally {
            lock.unlock();
        }
    }

    int size() {
        lock.lock();
        try {
            return byBinding.size();
        } finally {
            lock.unlock();
        }
    }

    long retainedBytes() {
        lock.lock();
        try {
            return retainedBytes;
        } finally {
            lock.unlock();
        }
    }

    void clear() {
        lock.lock();
        try {
            byBinding.clear();
            retainedBytes = 0L;
        } finally {
            lock.unlock();
        }
    }

    private void pruneExpired(final Instant now) {
        final Iterator<Map.Entry<String, Entry<T>>> entries = byBinding.entrySet().iterator();
        while (entries.hasNext()) {
            final Entry<T> entry = entries.next().getValue();
            if (!now.isBefore(entry.expiresAt())) {
                retainedBytes -= entry.estimatedBytes();
                entries.remove();
            }
        }
    }

    private void removeBinding(final String handle) {
        final Entry<T> removed = byBinding.remove(handle);
        if (removed != null) {
            retainedBytes -= removed.estimatedBytes();
        }
    }

    private String newToken() {
        final byte[] bytes = new byte[16];
        for (int attempts = 0; attempts < 8; attempts++) {
            random.nextBytes(bytes);
            final String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            boolean duplicate = false;
            for (final Entry<T> entry : byBinding.values()) {
                if (entry.token().equals(token)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                return token;
            }
        }
        throw new IllegalStateException("Federated cache token generation failed.");
    }

    private record Entry<T>(
            SearchBrowserBinding binding,
            String token,
            Instant expiresAt,
            int estimatedBytes,
            T evidence) {
    }
}
