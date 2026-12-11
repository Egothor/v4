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

package org.egothor.server.internal.audit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Process-local owner for canonical T8 audit log stores.
 *
 * <p>T8 hash-chain appends for a canonical audit path must be serialized through one in-process
 * store instance. This registry is intentionally narrow: it coordinates bridge-created stores for
 * the current server process and does not claim cross-process locking or distributed ownership.
 * Callers that own server-root lifecycle must remove a canonical root when that server root is no
 * longer active in the process.</p>
 */
final class AuditLogStoreRegistry {

    private static final int MAX_SHARED_STORES = 32;
    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final ConcurrentHashMap<Path, AuditLogStore> STORES = new ConcurrentHashMap<>();

    private AuditLogStoreRegistry() {
    }

    static AuditLogStore openShared(final AuditLogConfiguration configuration) {
        final AuditLogConfiguration validated = Objects.requireNonNull(configuration, "configuration");
        final Path auditPath = validated.serverRoot().resolve("audit").toAbsolutePath().normalize();
        LOCK.lock();
        try {
            pruneDeletedServerRootsLocked();
            final AuditLogStore existing = STORES.get(auditPath);
            if (existing != null) {
                return existing;
            }
            if (STORES.size() >= MAX_SHARED_STORES) {
                throw new AuditException("Shared audit store registry reached its process-local bound.");
            }
            return STORES.computeIfAbsent(auditPath, ignored -> AuditLogStore.open(validated));
        } finally {
            LOCK.unlock();
        }
    }

    private static void pruneDeletedServerRootsLocked() {
        for (final Path auditPath : STORES.keySet()) {
            final Path serverRoot = auditPath.getParent();
            if (serverRoot == null || !Files.exists(serverRoot)) {
                STORES.remove(auditPath);
            }
        }
    }

    static void removeShared(final Path serverRoot) {
        final Path auditPath = Objects.requireNonNull(serverRoot, "serverRoot")
                .toAbsolutePath()
                .normalize()
                .resolve("audit")
                .normalize();
        LOCK.lock();
        try {
            STORES.remove(auditPath);
        } finally {
            LOCK.unlock();
        }
    }

    static int sharedStoreCount() {
        LOCK.lock();
        try {
            return STORES.size();
        } finally {
            LOCK.unlock();
        }
    }
}
