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
 * Resolves source-field names to ordered target-field projection rules.
 *
 * <p>The plan is a control-plane object. The compiler calls it once per source field and route, not
 * once per token. Implementations should therefore be immutable and inexpensive to query. A plan
 * maps source fields to already resolved {@link AnalyzerId} values; it is not an analyzer
 * descriptor registry or runtime execution plan.</p>
 *
 * <p>Plan implementations are thread-safe only when their own state and returned projection
 * component references are thread-safe. Implementations own no resources by interface contract;
 * implementations that hold external resources must document their lifecycle. Route lookup should
 * avoid token-dependent allocation, storage access, SPI lookup, reflection, or descriptor traversal
 * in ingestion hot paths.</p>
 */
public interface FieldProjectionPlan {

    /**
     * Returns the number of projection routes for the supplied source field name.
     *
     * @param sourceFieldName source field name from the input document
     * @return non-negative number of matching routes
     * @throws NullPointerException if {@code sourceFieldName} is {@code null}
     */
    int routeCount(String sourceFieldName);

    /**
     * Returns one projection route for the supplied source field name.
     *
     * @param sourceFieldName source field name from the input document
     * @param routeOrdinal zero-based ordinal in the route set for the field
     * @return projection rule for the requested route
     * @throws NullPointerException if {@code sourceFieldName} is {@code null}
     * @throws IndexOutOfBoundsException if {@code routeOrdinal} is outside the route range
     */
    FieldProjection route(String sourceFieldName, int routeOrdinal);

    /**
     * Returns the canonical term evidence mode for a target field and analyzer scope.
     *
     * <p>The default implementation returns {@link CanonicalTermEvidenceMode#NONE}. Projection
     * plans that enable lazy prefix lexicon rebuild for a field/analyzer scope override this method
     * so the ingestion compiler can retain canonical normalized term bytes while they are still
     * available. The method is part of the control plane and must not perform token-dependent
     * allocation or query storage.</p>
     *
     * @param targetFieldId non-negative target field identifier
     * @param analyzerId full deterministic analyzer identifier
     * @return canonical term evidence mode for the supplied field/analyzer scope
     * @throws NullPointerException if {@code analyzerId} is {@code null}
     * @throws IllegalArgumentException if {@code targetFieldId} is negative
     */
    default CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
        if (targetFieldId < 0) {
            throw new IllegalArgumentException("targetFieldId must be non-negative: " + targetFieldId);
        }
        Objects.requireNonNull(analyzerId, "analyzerId");
        return CanonicalTermEvidenceMode.NONE;
    }
}
