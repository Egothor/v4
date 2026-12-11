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

/**
 * Request to normalize one query-string prefix atom for a resolved index field.
 *
 * <p>The request is part of the Gamma G7 prefix normalization port. Query execution owns AST
 * interpretation, field binding, capability checks, expansion policy, and later exact term
 * identity use. A storage or analyzer adapter uses this request only to produce canonical
 * normalized prefix bytes according to the explicitly selected target index analyzer profile. The
 * query execution layer interprets those bytes in the target field's index {@code AnalyzerId}
 * term space; a query analyzer identity must not silently replace that target identity.</p>
 *
 * <p>Instances are immutable, thread-safe, resource-free, and safe to retain. The raw prefix is
 * parser atom text, not document text or stored field content.</p>
 *
 * @param fieldId non-negative resolved schema field id
 * @param fieldName resolved schema field name
 * @param indexAnalyzer target index analyzer profile for the field
 * @param prefix raw prefix atom text from the parser AST, without the trailing wildcard marker
 */
public record PrefixNormalizationRequest(
        int fieldId,
        String fieldName,
        AnalyzerProfileDescriptor indexAnalyzer,
        String prefix) {

    /**
     * Creates a validated prefix normalization request.
     *
     * @throws NullPointerException if {@code fieldName}, {@code indexAnalyzer}, or {@code prefix}
     *         is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative or {@code prefix} is empty
     */
    public PrefixNormalizationRequest {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        fieldName = Objects.requireNonNull(fieldName, "fieldName");
        indexAnalyzer = Objects.requireNonNull(indexAnalyzer, "indexAnalyzer");
        prefix = Objects.requireNonNull(prefix, "prefix");
        if (prefix.isEmpty()) {
            throw new IllegalArgumentException("prefix must not be empty.");
        }
    }
}
