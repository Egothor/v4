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

package org.egothor.kernel.api.schema;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Immutable schema declaration for one field.
 *
 * <p>The analyzer value is the full deterministic analyzer identity assigned to the field. It is
 * not an analyzer descriptor, analyzer name, registry key, or runtime execution plan. Concrete
 * analyzer execution must be resolved from schema control-plane metadata before indexing or query
 * hot paths.</p>
 *
 * <p>Instances are shallowly immutable and thread-safe. The capability list is defensively copied;
 * contained enum values are immutable. The statistics profile is immutable. The type owns no I/O
 * resource and performs no analyzer execution.</p>
 *
 * @param fieldId numeric field identity
 * @param name stable field name used by external configuration and query APIs
 * @param analyzerId full deterministic analyzer identity assigned to this field
 * @param capabilities immutable capability set for the field
 * @param statisticsProfile barrel-local statistics profile used by ranking preparation
 */
public record FieldDefinition(FieldId fieldId, String name, AnalyzerId analyzerId,
                              List<FieldCapability> capabilities,
                              FieldStatisticsProfile statisticsProfile) {

    /**
     * Creates a validated field definition using the default measured {@code int32} field-length
     * statistics profile.
     *
     * <p>This constructor preserves the source-level construction pattern used before Gamma G9b.
     * It does not infer zero-byte constant statistics; callers that need constant decoder values
     * must use the canonical constructor with an explicit
     * {@link FieldStatisticsProfile#constantLength(int)} profile.</p>
     *
     * @param fieldId numeric field identity
     * @param name stable non-blank field name
     * @param analyzerId full deterministic analyzer identity assigned to this field
     * @param capabilities field capability list; the list is defensively copied
     * @throws NullPointerException if any required reference or capability element is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank
     */
    public FieldDefinition(
            final FieldId fieldId,
            final String name,
            final AnalyzerId analyzerId,
            final List<FieldCapability> capabilities) {
        this(fieldId, name, analyzerId, capabilities, FieldStatisticsProfile.measuredInt32FieldLength());
    }

    /**
     * Creates a validated field definition.
     *
     * @param fieldId numeric field identity
     * @param name stable non-blank field name
     * @param analyzerId full deterministic analyzer identity assigned to this field
     * @param capabilities field capability list; the list is defensively copied
     * @param statisticsProfile barrel-local statistics profile used by ranking preparation
     * @throws NullPointerException if any required reference or capability element is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank
     */
    public FieldDefinition {
        fieldId = Objects.requireNonNull(fieldId, "fieldId");
        name = Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank.");
        }
        analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        Objects.requireNonNull(capabilities, "capabilities");
        for (int index = 0; index < capabilities.size(); index++) {
            Objects.requireNonNull(capabilities.get(index), "capabilities[" + index + "]");
        }
        capabilities = List.copyOf(capabilities);
        statisticsProfile = Objects.requireNonNull(statisticsProfile, "statisticsProfile");
    }
}
