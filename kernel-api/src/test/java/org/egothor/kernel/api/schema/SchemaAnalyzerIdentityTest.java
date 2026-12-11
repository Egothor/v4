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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerCompatibilityPolicy;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.junit.jupiter.api.Test;

final class SchemaAnalyzerIdentityTest {

    @Test
    void fieldAssignmentUsesFullAnalyzerProfileIdentity() {
        final AnalyzerProfileDescriptor analyzer = analyzer("shared-name", "g1");
        final SchemaSnapshot schema = new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(2),
                        "body",
                        analyzer.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH))),
                List.of(),
                List.of(analyzer));

        assertEquals(analyzer.analyzerId(), schema.fields().getFirst().analyzerId());
        assertEquals(analyzer.analyzerId(), schema.analyzers().getFirst().analyzerId());
        assertTrue(AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(
                analyzer,
                schema.analyzers().getFirst()));
    }

    @Test
    void equalAnalyzerNamesDoNotMakeSchemaAnalyzerAssignmentsCompatible() {
        final AnalyzerProfileDescriptor indexed = analyzer("shared-name", "g1");
        final AnalyzerProfileDescriptor query = analyzer("shared-name", "g2");
        final SchemaSnapshot schema = new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(2),
                        "body",
                        indexed.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH))),
                List.of(),
                List.of(indexed));

        assertNotEquals(schema.fields().getFirst().analyzerId(), query.analyzerId());
        assertFalse(AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.accepts(indexed, query));
        assertThrows(IllegalArgumentException.class,
                () -> AnalyzerCompatibilityPolicy.EXACT_DESCRIPTOR_IDENTITY.requireCompatible(indexed, query));
    }

    @Test
    void fieldAssignmentRequiresDeclaredAnalyzerProfileIdentity() {
        final AnalyzerProfileDescriptor declared = analyzer("declared", "g1");
        final AnalyzerProfileDescriptor missing = analyzer("missing", "g2");

        assertThrows(IllegalArgumentException.class, () -> new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(2),
                        "body",
                        missing.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH))),
                List.of(),
                List.of(declared)));
    }

    @Test
    void fullTextFieldMayDeclarePositionalSearchCapability() {
        final AnalyzerProfileDescriptor analyzer = analyzer("positional", "g1");
        final SchemaSnapshot schema = schemaFor(
                analyzer,
                List.of(FieldCapability.FULL_TEXT_SEARCH, FieldCapability.POSITIONAL_SEARCH));

        assertTrue(schema.fields().getFirst().capabilities().contains(FieldCapability.POSITIONAL_SEARCH));
    }

    @Test
    void fullTextSearchWithoutPositionalCapabilityRemainsValid() {
        final AnalyzerProfileDescriptor analyzer = analyzer("full-text-only", "g1");
        final SchemaSnapshot schema = schemaFor(analyzer, List.of(FieldCapability.FULL_TEXT_SEARCH));

        assertFalse(schema.fields().getFirst().capabilities().contains(FieldCapability.POSITIONAL_SEARCH));
    }

    @Test
    void exactOnlyFieldRemainsValidWithoutPositionalCapability() {
        final AnalyzerProfileDescriptor analyzer = analyzer("exact-only", "g1");
        final SchemaSnapshot schema = schemaFor(analyzer, List.of(FieldCapability.EXACT_TERM_SEARCH));

        assertEquals(List.of(FieldCapability.EXACT_TERM_SEARCH), schema.fields().getFirst().capabilities());
    }

    @Test
    void fieldDefinitionDefaultsToMeasuredStatisticsProfile() {
        final AnalyzerProfileDescriptor analyzer = analyzer("measured-default", "g1");
        final SchemaSnapshot schema = schemaFor(analyzer, List.of(FieldCapability.EXACT_TERM_SEARCH));

        assertEquals(FieldStatisticsProfile.measuredInt32FieldLength(), schema.fields().getFirst().statisticsProfile());
    }

    @Test
    void constantStatisticsProfileRequiresPositiveLength() {
        assertThrows(IllegalArgumentException.class, () -> FieldStatisticsProfile.constantLength(0));
        assertThrows(IllegalArgumentException.class, () -> FieldStatisticsProfile.constantLength(-1));
    }

    @Test
    void fieldDefinitionCanDeclareConstantStatisticsProfileExplicitly() {
        final AnalyzerProfileDescriptor analyzer = analyzer("constant-policy", "g1");
        final FieldDefinition field = new FieldDefinition(
                new FieldId(2),
                "body",
                analyzer.analyzerId(),
                List.of(FieldCapability.EXACT_TERM_SEARCH),
                FieldStatisticsProfile.constantLength(7));

        assertEquals(FieldStatisticsProfileId.CONSTANT_LENGTH, field.statisticsProfile().profileId());
        assertEquals(0, field.statisticsProfile().documentFieldRecordSizeBytes());
        assertEquals(7, field.statisticsProfile().configuredInt(FieldStatisticsProfile.PARAMETER_CONSTANT_LENGTH));
        assertTrue(field.statisticsProfile().scopes().contains(FieldStatisticsScope.BARREL));
        assertEquals(FieldStatisticsProducerId.FIELD_POSTING_POPULATION, field.statisticsProfile().producerId());
        assertEquals(FieldStatisticsStorageTargetId.NONE, field.statisticsProfile().storageTargetId());
        assertTrue(field.statisticsProfile().supportedViewIds().contains(FieldStatisticsViewId.FIELD_LENGTH));
        assertTrue(field.statisticsProfile().aggregateIds().contains(FieldStatisticsAggregateId.FIELD_DOCUMENT_COUNT));
        assertEquals(PostingValueNormalizerId.NONE, field.statisticsProfile().postingValueNormalizerId());
    }

    @Test
    void measuredStatisticsProfileDeclaresInt32DocumentFieldCells() {
        final FieldStatisticsProfile profile = FieldStatisticsProfile.measuredInt32FieldLength();

        assertEquals(FieldStatisticsProfileId.MEASURED_INT32_FIELD_LENGTH, profile.profileId());
        assertEquals(Integer.BYTES, profile.documentFieldRecordSizeBytes());
        assertTrue(profile.hasDocumentFieldCells());
        assertTrue(profile.scopes().contains(FieldStatisticsScope.BARREL));
        assertEquals(FieldStatisticsProducerId.MEASURED_FIELD_LENGTH, profile.producerId());
        assertEquals(FieldStatisticsStorageTargetId.FIXED_DOCUMENT_FIELD_RECORDS, profile.storageTargetId());
        assertTrue(profile.supportedViewIds().contains(FieldStatisticsViewId.FIELD_LENGTH));
        assertTrue(profile.aggregateIds().contains(FieldStatisticsAggregateId.FIELD_LENGTH_SUM));
    }

    @Test
    void prefixSearchDoesNotImplyPositionalSearchCapability() {
        final AnalyzerProfileDescriptor analyzer = analyzer("prefix", "g1");
        final SchemaSnapshot schema = schemaFor(
                analyzer,
                List.of(FieldCapability.FULL_TEXT_SEARCH, FieldCapability.PREFIX_SEARCH));

        assertTrue(schema.fields().getFirst().capabilities().contains(FieldCapability.PREFIX_SEARCH));
        assertFalse(schema.fields().getFirst().capabilities().contains(FieldCapability.POSITIONAL_SEARCH));
    }

    @Test
    void positionalSearchRequiresFullTextSearchCapability() {
        final AnalyzerProfileDescriptor analyzer = analyzer("invalid-positional", "g1");

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> schemaFor(analyzer, List.of(FieldCapability.POSITIONAL_SEARCH)));

        assertTrue(exception.getMessage().contains("POSITIONAL_SEARCH"));
        assertTrue(exception.getMessage().contains("FULL_TEXT_SEARCH"));
    }

    @Test
    void schemaRejectsDuplicateAnalyzerProfileIdentity() {
        final AnalyzerProfileDescriptor analyzer = analyzer("identity", "g1");

        assertThrows(IllegalArgumentException.class, () -> new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(2),
                        "body",
                        analyzer.analyzerId(),
                        List.of(FieldCapability.EXACT_TERM_SEARCH))),
                List.of(),
                List.of(analyzer, analyzer)));
    }

    @Test
    void schemaRejectsUnsupportedGammaG1TokenizerAtConfigurationTime() {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "unsupported-tokenizer",
                FormatTokenizerDescriptor.external("html", "g1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> schemaFor(analyzer));

        assertTrue(exception.getMessage().contains("Gamma G1"));
    }

    @Test
    void schemaRejectsUnsupportedGammaG1FilterAtConfigurationTime() {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "unsupported-filter",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(TokenFilterDescriptor.external(
                        "synonym",
                        "g1",
                        AnalyzerLanguage.ENGLISH,
                        "",
                        Map.of())),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> schemaFor(analyzer));

        assertTrue(exception.getMessage().contains("Gamma G1"));
    }

    @Test
    void schemaRejectsUnsupportedGammaG1WeightPolicyAtConfigurationTime() {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "unsupported-weight-policy",
                FormatTokenizerDescriptor.plainText("g1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.ORIGINAL_AND_STEM_EQUAL_SPLIT);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> schemaFor(analyzer));

        assertTrue(exception.getMessage().contains("Gamma G1"));
    }

    private static AnalyzerProfileDescriptor analyzer(final String name, final String tokenizerVersion) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText(tokenizerVersion, Map.of("mode", "schema-test")),
                List.of(TokenFilterDescriptor.lowercase("g1", AnalyzerLanguage.ENGLISH)),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static SchemaSnapshot schemaFor(final AnalyzerProfileDescriptor analyzer) {
        return schemaFor(analyzer, List.of(FieldCapability.EXACT_TERM_SEARCH));
    }

    private static SchemaSnapshot schemaFor(
            final AnalyzerProfileDescriptor analyzer,
            final List<FieldCapability> capabilities) {
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(2),
                        "body",
                        analyzer.analyzerId(),
                        capabilities)),
                List.of(),
                List.of(analyzer));
    }
}
