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
 * Snapshot-bound prefix expansion context for Gamma query-string execution.
 *
 * <p>The context combines the active {@link ExecutionSnapshot} with the prefix expansion port
 * valid for exactly that snapshot. Accepted expanded term identities, barrel participation flags,
 * degraded-omission diagnostics, and any snapshot-order metadata returned by
 * {@link #expandPrefix(PrefixExpansionRequest)} are defined only for this context's barrel order
 * and pinned manifest generation. Callers must not mix expansion results from one context with
 * posting execution from another snapshot.</p>
 *
 * <p>Implementations are supplied by resident or another storage adapter. Query execution remains
 * responsible for parser AST interpretation, Boolean planning, positive-anchor validation, scoring,
 * and top-N collection. Implementations must not execute postings, score documents, materialize
 * public hits, expose mutable buffers, or depend on caller-side {@code instanceof} discovery. A
 * context may own storage resources through its concrete implementation; callers must follow that
 * implementation's lifecycle contract.</p>
 *
 * <p>Instances are intended to be immutable or snapshot-confined. Prefix expansion may allocate
 * bounded query-level primitive buffers and perform lexicon I/O required by the pinned snapshot,
 * but must not allocate per posting, per candidate document, per score, or per public hit.</p>
 */
public interface PrefixExpansionContext extends ExecutionSnapshot, PrefixExpansionPort {
}
