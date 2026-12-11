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

package org.egothor.server.internal.http;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.server.internal.identity.SubjectSession;

final class ActiveRequestRegistry {

    private static final String NONE = "none";
    private static final String PENDING = "PENDING";
    private static final String UNMATCHED = "UNMATCHED";
    private static final String TRANSPORT_BOUNDARY = "TRANSPORT_BOUNDARY";

    private final Clock clock;
    private final SecureRandom random;
    private final ConcurrentMap<String, ActiveRequestEntry> activeRequests;

    ActiveRequestRegistry(final Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.random = new SecureRandom();
        this.activeRequests = new ConcurrentHashMap<>();
    }

    String newRequestId() {
        return "req-" + Long.toUnsignedString(random.nextLong(), 36);
    }

    ActiveRequestHandle register(
            final String requestId,
            final String method) {
        final ActiveRequestEntry entry = new ActiveRequestEntry(
                HttpTransportValidation.safeIdentifier(requestId, "requestId", 64),
                HttpTransportValidation.safeToken(method, "method", 12),
                clock.instant());
        final ActiveRequestEntry previous = activeRequests.putIfAbsent(entry.requestId, entry);
        if (previous != null) {
            throw new IllegalStateException("Duplicate active HTTP request id.");
        }
        return new ActiveRequestHandle(this, entry.requestId);
    }

    void route(
            final String requestId,
            final HttpConcurrencyLimiter.HttpEndpointFamily family,
            final String routeIdentifier) {
        final ActiveRequestEntry entry = activeRequests.get(requestId);
        if (entry != null) {
            entry.route(Objects.requireNonNull(family, "family").name(), safeRouteIdentifier(routeIdentifier));
        }
    }

    void unmatched(final String requestId) {
        final ActiveRequestEntry entry = activeRequests.get(requestId);
        if (entry != null) {
            entry.route("UNKNOWN", UNMATCHED);
        }
    }

    void authenticated(final String requestId, final SubjectSession session) {
        final ActiveRequestEntry entry = activeRequests.get(requestId);
        if (entry != null) {
            final SubjectSession safeSession = Objects.requireNonNull(session, "session");
            entry.authenticated(
                    HttpTransportValidation.safeIdentifier(safeSession.subjectId(), "principalId", 96),
                    HttpTransportValidation.safeToken(
                            safeSession.authenticationMethod().name(),
                            "authMechanism",
                            48));
        }
    }

    void state(final String requestId, final ActiveRequestState state) {
        final ActiveRequestEntry entry = activeRequests.get(requestId);
        if (entry != null) {
            entry.state(Objects.requireNonNull(state, "state"));
        }
    }

    List<ActiveRequestSnapshot> snapshot() {
        final Instant now = clock.instant();
        final ArrayList<ActiveRequestSnapshot> snapshots = new ArrayList<>(activeRequests.size());
        for (final ActiveRequestEntry entry : activeRequests.values()) {
            snapshots.add(entry.snapshot(now));
        }
        snapshots.sort(Comparator
                .comparing(ActiveRequestSnapshot::startedAt)
                .thenComparing(ActiveRequestSnapshot::requestId));
        return List.copyOf(snapshots);
    }

    ActiveRequestCancellationResult requestCancellation(final String requestId) {
        final String targetRequestId = HttpTransportValidation.safeIdentifier(requestId, "requestId", 64);
        final ActiveRequestEntry entry = activeRequests.get(targetRequestId);
        if (entry == null) {
            return new ActiveRequestCancellationResult(
                    targetRequestId,
                    "NOT_FOUND_OR_ALREADY_COMPLETED",
                    "NOT_FOUND_OR_ALREADY_COMPLETED");
        }
        return new ActiveRequestCancellationResult(
                targetRequestId,
                "NOT_CANCELLABLE",
                "CURRENT_TRANSPORT_HAS_NO_SAFE_PRECOMMIT_CANCELLATION");
    }

    private void unregister(final String requestId) {
        activeRequests.remove(requestId);
    }

    private static String safeRouteIdentifier(final String routeIdentifier) {
        if (routeIdentifier == null || routeIdentifier.isBlank()) {
            return PENDING;
        }
        if (routeIdentifier.length() > 160) {
            throw new IllegalArgumentException("routeIdentifier is outside supported bounds.");
        }
        for (int index = 0; index < routeIdentifier.length(); index++) {
            final char ch = routeIdentifier.charAt(index);
            if (!(ch >= 'A' && ch <= 'Z')
                    && !(ch >= 'a' && ch <= 'z')
                    && !(ch >= '0' && ch <= '9')
                    && ch != '/'
                    && ch != '-'
                    && ch != '_'
                    && ch != '.'
                    && ch != ':'
                    && ch != '{'
                    && ch != '}') {
                throw new IllegalArgumentException("routeIdentifier contains an unsupported character.");
            }
        }
        return routeIdentifier;
    }

    static final class ActiveRequestHandle implements AutoCloseable {

        private final ActiveRequestRegistry owner;
        private final String requestId;
        private boolean closed;

        private ActiveRequestHandle(
                final ActiveRequestRegistry owner,
                final String requestId) {
            this.owner = Objects.requireNonNull(owner, "owner");
            this.requestId = HttpTransportValidation.safeIdentifier(requestId, "requestId", 64);
        }

        String requestId() {
            return requestId;
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                owner.unregister(requestId);
            }
        }
    }

    record ActiveRequestSnapshot(
            String requestId,
            String principalId,
            String authMechanism,
            String routeFamily,
            String routeIdentifier,
            String method,
            Instant startedAt,
            long elapsedMs,
            ActiveRequestState state,
            String deadlineClass) {

        ActiveRequestSnapshot {
            requestId = HttpTransportValidation.safeIdentifier(requestId, "requestId", 64);
            principalId = HttpTransportValidation.safeIdentifier(principalId, "principalId", 96);
            authMechanism = HttpTransportValidation.safeToken(authMechanism, "authMechanism", 48);
            routeFamily = HttpTransportValidation.safeToken(routeFamily, "routeFamily", 64);
            routeIdentifier = safeRouteIdentifier(routeIdentifier);
            method = HttpTransportValidation.safeToken(method, "method", 12);
            startedAt = Objects.requireNonNull(startedAt, "startedAt");
            if (elapsedMs < 0L) {
                throw new IllegalArgumentException("elapsedMs must not be negative.");
            }
            state = Objects.requireNonNull(state, "state");
            deadlineClass = HttpTransportValidation.safeToken(deadlineClass, "deadlineClass", 64);
        }
    }

    record ActiveRequestCancellationResult(
            String requestId,
            String status,
            String reason) {

        ActiveRequestCancellationResult {
            requestId = HttpTransportValidation.safeIdentifier(requestId, "requestId", 64);
            status = HttpTransportValidation.safeToken(status, "status", 48);
            reason = HttpTransportValidation.safeToken(reason, "reason", 96);
        }
    }

    private static final class ActiveRequestEntry {

        private final String requestId;
        private final String method;
        private final Instant startedAt;
        private final ReentrantLock lock;
        private String principalId;
        private String authMechanism;
        private String routeFamily;
        private String routeIdentifier;
        private ActiveRequestState state;

        ActiveRequestEntry(
                final String requestId,
                final String method,
                final Instant startedAt) {
            this.requestId = requestId;
            this.method = method;
            this.startedAt = Objects.requireNonNull(startedAt, "startedAt");
            this.lock = new ReentrantLock();
            this.principalId = NONE;
            this.authMechanism = "UNAUTHENTICATED";
            this.routeFamily = "UNKNOWN";
            this.routeIdentifier = PENDING;
            this.state = ActiveRequestState.RUNNING;
        }

        void route(
                final String newRouteFamily,
                final String newRouteIdentifier) {
            lock.lock();
            try {
                routeFamily = newRouteFamily;
                routeIdentifier = newRouteIdentifier;
            } finally {
                lock.unlock();
            }
        }

        void authenticated(
                final String newPrincipalId,
                final String newAuthMechanism) {
            lock.lock();
            try {
                principalId = newPrincipalId;
                authMechanism = newAuthMechanism;
            } finally {
                lock.unlock();
            }
        }

        void state(final ActiveRequestState newState) {
            lock.lock();
            try {
                state = newState;
            } finally {
                lock.unlock();
            }
        }

        ActiveRequestSnapshot snapshot(final Instant now) {
            lock.lock();
            try {
                final long elapsedMs = Math.max(0L, Duration.between(startedAt, now).toMillis());
                return new ActiveRequestSnapshot(
                        requestId,
                        principalId,
                        authMechanism,
                        routeFamily,
                        routeIdentifier,
                        method,
                        startedAt,
                        elapsedMs,
                        state,
                        TRANSPORT_BOUNDARY);
            } finally {
                lock.unlock();
            }
        }
    }
}
