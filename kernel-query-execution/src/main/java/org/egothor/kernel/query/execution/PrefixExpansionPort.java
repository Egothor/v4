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

package org.egothor.kernel.query.execution;

/**
 * Provisional provider of B8-compatible prefix expansion for G7 query execution.
 *
 * <p>The port is implemented by storage modules that own barrel-local lexicon access. It lets
 * {@code kernel-query-execution} request accepted primitive exact term identities for one logical
 * prefix clause while preserving module direction: query execution owns parser AST interpretation,
 * Boolean planning, positive-anchor validation, scoring, and top-N, while resident or another
 * storage adapter owns lexicon enumeration and B8 prefix policy enforcement.</p>
 *
 * <p>Implementations must preserve B8 expansion strategy, hard-limit, degraded-execution,
 * disclosure, collision-validation, diagnostics, and scoring-mode policy. Implementations must not
 * execute postings, score documents, materialize public hits, expose resident implementation
 * classes, or retain caller-owned mutable prefix buffers. Normal prefix unavailability and hard
 * limit failures are returned as fail-closed {@link PrefixExpansionResult} values rather than
 * exceptions.</p>
 *
 * <p>Instances may be immutable or snapshot-bound depending on the storage adapter. A call may
 * allocate bounded query-level primitive buffers and may perform lexicon I/O required by the
 * storage snapshot. It must not allocate per posting, per candidate document, per score, or per
 * public hit because posting execution is outside this port.</p>
 */
public interface PrefixExpansionPort {

    /**
     * Expands one analyzer-normalized prefix into primitive exact term identities.
     *
     * @param request prefix expansion request
     * @return successful or fail-closed expansion result; never {@code null}
     * @throws NullPointerException if {@code request} is {@code null}
     */
    PrefixExpansionResult expandPrefix(PrefixExpansionRequest request);
}
