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
 * Adapter that normalizes phrase and proximity query-string atoms for the execution binder.
 *
 * <p>This is a provisional Gamma G8 port. Implementations are supplied by modules that own
 * analyzer runtime components. Query execution remains the owner of parser AST interpretation,
 * field binding, capability checks, term hashing, Boolean policy, positive-anchor validation,
 * positional verification coordination, scoring coordination, and top-N control. Implementations
 * must not inspect postings, read positional evidence, access lexicons, interpret Boolean ASTs, or
 * retain mutable workspace-owned byte buffers after returning.</p>
 *
 * <p>The port is whole-clause oriented. Implementations must normalize a complete phrase text or
 * a complete proximity operand in one call; query execution must not split phrase/proximity text
 * and call exact-term normalization once per token. Implementations fail closed unless each
 * retained query token produces exactly one compatible canonical term with supported positional
 * shape. The single-token phrase exact-literal exception is represented by a successful result
 * with {@link PhraseProximityNormalizationResult#exactLiteral()} set to {@code true}.</p>
 *
 * <p>Implementations should be immutable and thread-safe when shared by a search facade. A single
 * normalization call may allocate bounded parser/analyzer workspace state outside posting and
 * position traversal, but it must not allocate per posting, per candidate, per position, or per
 * hit.</p>
 */
public interface PhraseProximityNormalizer {

    /**
     * Normalizes one phrase/proximity clause for the requested target index analyzer.
     *
     * @param request normalization request
     * @return normalization result; never {@code null}
     * @throws NullPointerException if {@code request} is {@code null}
     */
    PhraseProximityNormalizationResult normalizePhraseProximity(PhraseProximityNormalizationRequest request);
}
