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
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;

/**
 * Immutable schema snapshot referenced by manifests and query planning.
 *
 * <p>The snapshot is thread-safe. Implementations may build faster lookup tables internally, but
 * the API contract preserves ordered immutable descriptors for deterministic diagnostics.</p>
 *
 * <p>Field definitions store full analyzer identities. Analyzer profile descriptors are
 * control-plane metadata that describe those identities; they are not runtime execution plans. A
 * schema requires each field analyzer id to be matched by exactly one analyzer profile descriptor
 * in the snapshot. Duplicate analyzer profile identities are rejected when the snapshot is
 * created. Fields that declare {@link FieldCapability#POSITIONAL_SEARCH} must also declare
 * {@link FieldCapability#FULL_TEXT_SEARCH}; positional evidence is an explicit full-text capability
 * and is not inferred from analyzer identity.</p>
 *
 * <p>The list values are defensively copied. The snapshot owns no I/O resource and performs no
 * analyzer execution.</p>
 *
 * @param schemaVersion non-negative schema version
 * @param fields immutable field definitions
 * @param fieldGroups immutable synthetic field groups
 * @param analyzers immutable analyzer profile descriptors
 */
public record SchemaSnapshot(long schemaVersion, List<FieldDefinition> fields, List<FieldGroup> fieldGroups,
                             List<AnalyzerProfileDescriptor> analyzers) {

    /**
     * Creates a validated schema snapshot.
     *
     * @param schemaVersion non-negative schema version
     * @param fields field definitions; the list is defensively copied
     * @param fieldGroups synthetic field groups; the list is defensively copied
     * @param analyzers analyzer profile descriptors; the list is defensively copied
     * @throws NullPointerException if any list or list element is {@code null}
     * @throws IllegalArgumentException if {@code schemaVersion} is negative, if an analyzer profile
     *         is outside the supported Gamma G1 descriptor subset, if analyzer profile identities
     *         are duplicated, if a field declares positional search without full-text search, or if
     *         any field references an analyzer identity that does not have exactly one profile
     *         descriptor in this snapshot
     */
    public SchemaSnapshot {
        if (schemaVersion < 0L) {
            throw new IllegalArgumentException("schemaVersion must be non-negative: " + schemaVersion);
        }
        fields = copyRequired(fields, "fields");
        fieldGroups = copyRequired(fieldGroups, "fieldGroups");
        analyzers = copyRequired(analyzers, "analyzers");
        validateAnalyzerProfiles(analyzers);
        validateFieldCapabilities(fields);
        validateFieldAnalyzerAssignments(fields, analyzers);
    }

    private static <T> List<T> copyRequired(final List<T> values, final String name) {
        Objects.requireNonNull(values, name);
        for (int index = 0; index < values.size(); index++) {
            Objects.requireNonNull(values.get(index), name + "[" + index + "]");
        }
        return List.copyOf(values);
    }

    private static void validateAnalyzerProfiles(final List<AnalyzerProfileDescriptor> analyzers) {
        for (int left = 0; left < analyzers.size(); left++) {
            final AnalyzerProfileDescriptor leftAnalyzer = analyzers.get(left);
            validateGammaG1Analyzer(leftAnalyzer);
            final AnalyzerId leftId = leftAnalyzer.analyzerId();
            for (int right = left + 1; right < analyzers.size(); right++) {
                if (leftId.equals(analyzers.get(right).analyzerId())) {
                    throw new IllegalArgumentException("Duplicate analyzer profile identity in schema: " + leftId);
                }
            }
        }
    }

    private static void validateGammaG1Analyzer(final AnalyzerProfileDescriptor analyzer) {
        try {
            analyzer.validateForGammaG1();
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "Schema analyzer profile is not valid for Gamma G1: " + analyzer.name(),
                    exception);
        }
    }

    private static void validateFieldAnalyzerAssignments(
            final List<FieldDefinition> fields,
            final List<AnalyzerProfileDescriptor> analyzers) {
        for (final FieldDefinition field : fields) {
            if (countAnalyzerProfiles(analyzers, field.analyzerId()) != 1) {
                throw new IllegalArgumentException(
                        "Field references an analyzer identity that is not declared by exactly one profile: "
                                + field.name());
            }
        }
    }

    private static void validateFieldCapabilities(final List<FieldDefinition> fields) {
        for (final FieldDefinition field : fields) {
            final List<FieldCapability> capabilities = field.capabilities();
            if (capabilities.contains(FieldCapability.POSITIONAL_SEARCH)
                    && !capabilities.contains(FieldCapability.FULL_TEXT_SEARCH)) {
                throw new IllegalArgumentException(
                        "Field capability POSITIONAL_SEARCH requires FULL_TEXT_SEARCH: " + field.name());
            }
        }
    }

    private static int countAnalyzerProfiles(
            final List<AnalyzerProfileDescriptor> analyzers,
            final AnalyzerId analyzerId) {
        int count = 0;
        for (final AnalyzerProfileDescriptor analyzer : analyzers) {
            if (analyzer.analyzerId().equals(analyzerId)) {
                count++;
            }
        }
        return count;
    }
}
