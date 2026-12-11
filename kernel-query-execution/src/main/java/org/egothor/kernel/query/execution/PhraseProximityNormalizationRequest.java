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

import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.query.PhraseProximityOptions;

/**
 * Request to normalize one phrase/proximity query-string clause for a resolved index field.
 *
 * <p>The request is part of the provisional Gamma G8 binding port. Query execution owns AST field
 * scoping, capability checks, Boolean policy, term hashing, positional verification coordination,
 * scoring coordination, and top-N control. A storage or analyzer adapter uses this request only to
 * transform the complete phrase text or one complete proximity operand through the accepted
 * query-analysis contract for the target index analyzer. The query execution layer hashes each
 * retained canonical term with the target field's index {@code AnalyzerId}; a query analyzer
 * identity must not silently replace that target identity.</p>
 *
 * <p>The supplied text is parser atom text, not stored document text. A phrase request may carry an
 * empty string so the adapter can report a normal no-retained-terms result rather than forcing
 * query execution to tokenize or classify phrase content. Instances are immutable, thread-safe,
 * resource-free, and safe to retain.</p>
 *
 * @param fieldId non-negative resolved schema field id
 * @param fieldName resolved schema field name
 * @param indexAnalyzer target index analyzer profile for the field
 * @param text raw phrase text or raw proximity operand text from the parser AST
 * @param mode whole-clause normalization mode
 * @param options effective phrase/proximity resource policy
 */
public record PhraseProximityNormalizationRequest(
        int fieldId,
        String fieldName,
        AnalyzerProfileDescriptor indexAnalyzer,
        String text,
        PhraseProximityNormalizationMode mode,
        PhraseProximityOptions options) {

    /**
     * Creates a validated phrase/proximity normalization request.
     *
     * @throws NullPointerException if a reference parameter is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative or if a proximity operand
     *         request carries empty text
     */
    public PhraseProximityNormalizationRequest {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        fieldName = Objects.requireNonNull(fieldName, "fieldName");
        indexAnalyzer = Objects.requireNonNull(indexAnalyzer, "indexAnalyzer");
        text = Objects.requireNonNull(text, "text");
        mode = Objects.requireNonNull(mode, "mode");
        options = Objects.requireNonNull(options, "options");
        if (mode == PhraseProximityNormalizationMode.PROXIMITY_OPERAND && text.isEmpty()) {
            throw new IllegalArgumentException("proximity operand text must not be empty.");
        }
    }
}
