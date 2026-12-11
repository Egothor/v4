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

package org.egothor.kernel.ingest;

import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Rule projecting one named source field into one numeric target index field.
 *
 * <p>A projection is a control-plane object resolved before the ingestion hot path. It binds source
 * field selection, target field identity, analyzer identity, stop-word admission, lexical variant
 * generation, and inter-field gap handling. Multiple projections may share the same target field,
 * which is how synthetic fields such as {@code _all} are assembled.</p>
 *
 * <p>The record is shallowly immutable. It stores references to admission and variant producer
 * components owned by the caller; a projection is thread-safe only when those referenced
 * components are thread-safe. The analyzer id is the resolved runtime identity used for term
 * hashing, not a descriptor, registry key, or execution plan. The type owns no I/O resource and
 * performs no tokenization by itself.</p>
 *
 * @param sourceFieldName source field name as provided by input documents
 * @param targetFieldId non-negative numeric target index field identifier
 * @param analyzerId full deterministic analyzer identity included in term hashing
 * @param fieldBoundaryGap non-negative position gap inserted before later content contributes to an
 *        already-seen target field
 * @param admissionPolicy policy deciding whether projected token slices are accepted
 * @param variantProducer producer emitting normalized lexical variants for accepted tokens
 */
public record FieldProjection(
        String sourceFieldName,
        int targetFieldId,
        AnalyzerId analyzerId,
        int fieldBoundaryGap,
        TokenAdmissionPolicy admissionPolicy,
        LexicalVariantProducer variantProducer) {

    /**
     * Creates a validated projection rule.
     *
     * @param sourceFieldName source field name as provided by input documents
     * @param targetFieldId non-negative numeric target index field identifier
     * @param analyzerId full deterministic analyzer identity included in term hashing
     * @param fieldBoundaryGap non-negative position gap inserted before later content contributes
     *        to an already-seen target field
     * @param admissionPolicy caller-owned policy deciding whether projected token slices are
     *        accepted
     * @param variantProducer caller-owned producer emitting normalized lexical variants
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if the source field name is blank or a numeric field is invalid
     */
    public FieldProjection {
        sourceFieldName = Objects.requireNonNull(sourceFieldName, "sourceFieldName");
        if (sourceFieldName.isBlank()) {
            throw new IllegalArgumentException("sourceFieldName must not be blank.");
        }
        if (targetFieldId < 0) {
            throw new IllegalArgumentException("targetFieldId must be non-negative: " + targetFieldId);
        }
        analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        if (fieldBoundaryGap < 0) {
            throw new IllegalArgumentException("fieldBoundaryGap must be non-negative: " + fieldBoundaryGap);
        }
        admissionPolicy = Objects.requireNonNull(admissionPolicy, "admissionPolicy");
        variantProducer = Objects.requireNonNull(variantProducer, "variantProducer");
    }
}
