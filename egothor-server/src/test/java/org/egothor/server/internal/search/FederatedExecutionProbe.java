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

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.index.IndexSearchAccess;

/** Test-only per-service evidence for physical search leases and candidate kernel invocations. */
public final class FederatedExecutionProbe implements ServerSearchService.ExecutionObserver {

    private final ConcurrentHashMap<String, AtomicInteger> opened = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> closed = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> queries = new ConcurrentHashMap<>();
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();

    /** Creates an observed real search service without changing production construction. */
    public ServerSearchService searchService(
            final IndexSearchAccess access,
            final ServerSearchAuditSink auditSink,
            final SearchAuthorizationSource authority,
            final Clock clock) {
        return new ServerSearchService(access, new IndexAuthorizationService(), auditSink,
                ServerSearchLimits.defaults(), clock, null, null, authority, false, this);
    }

    @Override
    public void leaseOpened(final String indexId) {
        opened.computeIfAbsent(indexId, ignored -> new AtomicInteger()).incrementAndGet();
        peak.accumulateAndGet(active.incrementAndGet(), Math::max);
    }

    @Override
    public void candidateQuery(final String indexId) {
        queries.computeIfAbsent(indexId, ignored -> new AtomicInteger()).incrementAndGet();
    }

    @Override
    public void leaseClosed(final String indexId) {
        closed.computeIfAbsent(indexId, ignored -> new AtomicInteger()).incrementAndGet();
        active.decrementAndGet();
    }

    /** Returns successful lease openings for one physical source. */
    public int opened(final String indexId) {
        return count(opened, indexId);
    }

    /** Returns completed lease closures for one physical source. */
    public int closed(final String indexId) {
        return count(closed, indexId);
    }

    /** Returns actual candidate-kernel invocation attempts for one physical source. */
    public int queries(final String indexId) {
        return count(queries, indexId);
    }

    /** Returns the maximum overlapping search leases on this observed service. */
    public int peak() {
        return peak.get();
    }

    /** Returns the leases still open at the observation point. */
    public int active() {
        return active.get();
    }

    private static int count(final ConcurrentHashMap<String, AtomicInteger> counters, final String indexId) {
        final AtomicInteger value = counters.get(indexId);
        return value == null ? 0 : value.get();
    }
}
