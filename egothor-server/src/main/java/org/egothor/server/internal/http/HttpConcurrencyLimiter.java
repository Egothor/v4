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

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Semaphore;

final class HttpConcurrencyLimiter {

    private final Semaphore global;
    private final Map<HttpEndpointFamily, Semaphore> families;

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    HttpConcurrencyLimiter(final HttpTransportLimits limits) {
        Objects.requireNonNull(limits, "limits");
        this.global = new Semaphore(limits.maxConcurrentRequests());
        this.families = new EnumMap<>(HttpEndpointFamily.class);
        for (final HttpEndpointFamily family : HttpEndpointFamily.values()) {
            families.put(family, new Semaphore(limits.maxConcurrentOperationsPerFamily()));
        }
    }

    RequestLease begin(final HttpEndpointFamily family) {
        Objects.requireNonNull(family, "family");
        if (!global.tryAcquire()) {
            return RequestLease.rejected();
        }
        final Semaphore familySemaphore = families.get(family);
        if (!familySemaphore.tryAcquire()) {
            global.release();
            return RequestLease.rejected();
        }
        return RequestLease.accepted(global, familySemaphore);
    }

    enum HttpEndpointFamily {
        AUTHENTICATION,
        LIFECYCLE,
        DOCUMENT_MUTATION,
        SEARCH,
        GOVERNANCE,
        SECURITY_ADMINISTRATION,
        OPERATIONS
    }

    static final class RequestLease implements AutoCloseable {

        private final Semaphore global;
        private final Semaphore family;
        private final boolean accepted;
        private boolean closed;

        private RequestLease(final Semaphore global, final Semaphore family, final boolean accepted) {
            this.global = global;
            this.family = family;
            this.accepted = accepted;
        }

        static RequestLease accepted(final Semaphore global, final Semaphore family) {
            return new RequestLease(global, family, true);
        }

        static RequestLease rejected() {
            return new RequestLease(null, null, false);
        }

        boolean accepted() {
            return accepted;
        }

        @Override
        public void close() {
            if (accepted && !closed) {
                closed = true;
                family.release();
                global.release();
            }
        }
    }
}
