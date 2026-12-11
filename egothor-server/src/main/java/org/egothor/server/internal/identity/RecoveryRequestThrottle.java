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

package org.egothor.server.internal.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Bounded in-memory throttle for public recovery request attempts.
 *
 * <p>The throttle stores only a deterministic digest of the validated account identifier. It does
 * not store raw usernames, contact values, subject identifiers, or network addresses.</p>
 */
public final class RecoveryRequestThrottle {

    private static final int DEFAULT_MAX_ENTRIES = 4_096;
    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final Duration DEFAULT_WINDOW = Duration.ofMinutes(15L);

    private final Clock clock;
    private final int maxEntries;
    private final int maxAttempts;
    private final Duration window;
    private final LinkedHashMap<String, AttemptWindow> attempts;
    private final ReentrantLock lock;

    /**
     * Creates a throttle with conservative default bounds.
     *
     * @param clock time source
     * @return throttle instance
     */
    public static RecoveryRequestThrottle defaults(final Clock clock) {
        return new RecoveryRequestThrottle(clock, DEFAULT_MAX_ENTRIES, DEFAULT_MAX_ATTEMPTS, DEFAULT_WINDOW);
    }

    /**
     * Creates a bounded throttle.
     *
     * @param clock time source
     * @param maxEntries maximum number of digest keys retained
     * @param maxAttempts maximum attempts per key in one window
     * @param window attempt window duration
     */
    public RecoveryRequestThrottle(
            final Clock clock,
            final int maxEntries,
            final int maxAttempts,
            final Duration window) {
        this.clock = Objects.requireNonNull(clock, "clock");
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be positive.");
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be positive.");
        }
        if (Objects.requireNonNull(window, "window").isZero() || window.isNegative()) {
            throw new IllegalArgumentException("window must be positive.");
        }
        this.maxEntries = maxEntries;
        this.maxAttempts = maxAttempts;
        this.window = window;
        this.attempts = new LinkedHashMap<>(Math.min(maxEntries, 256));
        this.lock = new ReentrantLock();
    }

    /**
     * Records one public request attempt for a validated account identifier.
     *
     * @param accountIdentifier validated local account identifier
     * @return {@code true} when the caller may proceed with eligibility and delivery checks
     */
    public boolean allow(final String accountIdentifier) {
        final String normalized = IdentityValidation.validateLocalUsername(accountIdentifier);
        final Instant now = Instant.now(clock);
        lock.lock();
        try {
            cleanup(now);
            final String key = digest(normalized);
            final AttemptWindow current = attempts.get(key);
            if (current == null || !now.isBefore(current.windowStartedAt().plus(window))) {
                attempts.put(key, new AttemptWindow(now, 1));
                evictOverflow();
                return true;
            }
            if (current.count() >= maxAttempts) {
                return false;
            }
            attempts.put(key, new AttemptWindow(current.windowStartedAt(), current.count() + 1));
            return true;
        } finally {
            lock.unlock();
        }
    }

    private void cleanup(final Instant now) {
        final Iterator<Map.Entry<String, AttemptWindow>> iterator = attempts.entrySet().iterator();
        while (iterator.hasNext()) {
            final AttemptWindow value = iterator.next().getValue();
            if (!now.isBefore(value.windowStartedAt().plus(window))) {
                iterator.remove();
            }
        }
    }

    private void evictOverflow() {
        final Iterator<String> iterator = attempts.keySet().iterator();
        while (attempts.size() > maxEntries && iterator.hasNext()) {
            iterator.next();
            iterator.remove();
        }
    }

    private static String digest(final String value) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = digest.digest(("recovery-request\0" + value).getBytes(StandardCharsets.UTF_8));
            final StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (final byte current : bytes) {
                builder.append(Character.forDigit((current >>> 4) & 0x0f, 16))
                        .append(Character.forDigit(current & 0x0f, 16));
            }
            return builder.toString();
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private record AttemptWindow(Instant windowStartedAt, int count) {
    }
}
