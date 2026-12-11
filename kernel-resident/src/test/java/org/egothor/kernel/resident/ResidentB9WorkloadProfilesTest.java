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

package org.egothor.kernel.resident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.junit.jupiter.api.Test;

final class ResidentB9WorkloadProfilesTest {

    @Test
    void everyRequiredProfileHasStableMetadata() {
        final List<ResidentB9WorkloadProfiles.WorkloadProfile> profiles = ResidentB9WorkloadProfiles.allProfiles();

        assertEquals(ResidentB9WorkloadProfiles.ProfileId.values().length, profiles.size());
        final EnumSet<ResidentB9WorkloadProfiles.ProfileId> ids =
                EnumSet.noneOf(ResidentB9WorkloadProfiles.ProfileId.class);
        for (ResidentB9WorkloadProfiles.WorkloadProfile profile : profiles) {
            assertTrue(ids.add(profile.profileId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, profile.profileVersion());
            assertFalse(profile.profileFamilies().isEmpty());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    profile.evidenceClassification());
            assertEquals(ResidentB9WorkloadProfiles.G11_DEFAULT_LANGUAGE, profile.language());
            assertEquals(ResidentB9WorkloadProfiles.ANALYZER, profile.analyzerDescriptorFingerprint());
            assertEquals(ResidentB9WorkloadProfiles.NO_RADIXOR_ARTIFACT, profile.radixorArtifactFingerprint());
            assertTrue(profile.profileFamilies().contains(ResidentB9WorkloadProfiles.ProfileFamily.ANALYZER));
            assertNotEquals(0, profile.seed());
            assertEquals(profile.documentCount(), profile.activeBarrelCountTarget() * profile.docsPerBarrel());
            assertFalse(profile.fields().isEmpty());
            assertFalse(profile.expectedExactQueryTerms().isEmpty());
            assertFalse(profile.expectedQuerySet().isEmpty());
            assertTrue(profile.phraseProximityDistribution().phraseCandidatePerThousand() >= 0);
            assertTrue(profile.storageArtifactFamilies()
                    .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.BARREL));
            assertTrue(profile.storageArtifactFamilies()
                    .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.LIVE_DOCS));
            assertTrue(profile.storageArtifactFamilies()
                    .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.DOCUMENT_KEY_INDEX));
            assertTrue(profile.storageArtifactFamilies()
                    .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.POSITIONS));
            assertEquals("TRIAL_SETUP_OR_OPERATOR_SETUP_ONLY", profile.setupCostClassification());
            assertEquals("CODE_FIXTURE", profile.implementationStatus());
        }
    }

    @Test
    void g11TaxonomyDefinesExpectedScaleTiersAndEvidenceClasses() {
        assertEquals(4, ResidentB9WorkloadProfiles.ScaleTier.values().length);
        assertEquals(3, ResidentB9WorkloadProfiles.EvidenceClassification.values().length);
        assertTrue(EnumSet.allOf(ResidentB9WorkloadProfiles.ProfileFamily.class)
                .contains(ResidentB9WorkloadProfiles.ProfileFamily.ANALYZER));
        assertTrue(EnumSet.allOf(ResidentB9WorkloadProfiles.QueryFamily.class)
                .contains(ResidentB9WorkloadProfiles.QueryFamily.DIAGNOSTIC_FAILURE_PATH));
    }

    @Test
    void everyG11bAnalyzerFixtureHasStableBindingMetadata() {
        final List<ResidentB9WorkloadProfiles.AnalyzerProfileFixture> fixtures =
                ResidentB9WorkloadProfiles.allAnalyzerFixtures();
        final AnalyzerId zeroAnalyzerId = new AnalyzerId(0L, 0L, 0L, 0L);

        assertEquals(ResidentB9WorkloadProfiles.AnalyzerFixtureId.values().length, fixtures.size());
        final EnumSet<ResidentB9WorkloadProfiles.AnalyzerFixtureId> ids =
                EnumSet.noneOf(ResidentB9WorkloadProfiles.AnalyzerFixtureId.class);
        for (ResidentB9WorkloadProfiles.AnalyzerProfileFixture fixture : fixtures) {
            assertTrue(ids.add(fixture.fixtureId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, fixture.profileVersion());
            if (fixture.analyzerId().isPresent()) {
                assertNotEquals(zeroAnalyzerId, fixture.analyzerId().orElseThrow());
            }
            assertFalse(fixture.language().isBlank());
            assertFalse(fixture.filterChain().isBlank());
            assertFalse(fixture.expectedAnalyzerBehavior().isBlank());
            assertFalse(fixture.benchmarkBindings().isEmpty());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    fixture.evidenceClassification());
        }
    }

    @Test
    void g11bAnalyzerFixturesRepresentStopwordGapsAndSamePositionAlternatives() {
        final ResidentB9WorkloadProfiles.AnalyzerProfileFixture stopwordGaps =
                ResidentB9WorkloadProfiles.analyzerFixture(ResidentB9WorkloadProfiles.AnalyzerFixtureId.STOPWORD_GAPS);
        final ResidentB9WorkloadProfiles.AnalyzerProfileFixture alternatives =
                ResidentB9WorkloadProfiles.analyzerFixture(
                        ResidentB9WorkloadProfiles.AnalyzerFixtureId.SAME_POSITION_ALTERNATIVES);

        assertTrue(stopwordGaps.filterChain().contains("POSITION_GAPS"));
        assertEquals(ResidentB9WorkloadProfiles.STOPLIST_FINGERPRINT, stopwordGaps.stoplistFingerprintSource());
        assertTrue(alternatives.filterChain().contains("SAME_POSITION"));
        assertEquals(ResidentB9WorkloadProfiles.RADIXOR_DANISH_FINGERPRINT_SOURCE,
                alternatives.radixorFingerprintSource());
        assertTrue(alternatives.maxAlternatives() > 1);
        assertTrue(alternatives.analyzerId().isEmpty());
    }

    @Test
    void g11bAnalyzerIdsUseRuntimeCompatibleDescriptorsWhenAvailable() {
        final ResidentB9WorkloadProfiles.AnalyzerProfileFixture lowercase =
                ResidentB9WorkloadProfiles.analyzerFixture(
                        ResidentB9WorkloadProfiles.AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE);
        final ResidentB9WorkloadProfiles.AnalyzerProfileFixture stoplist =
                ResidentB9WorkloadProfiles.analyzerFixture(
                        ResidentB9WorkloadProfiles.AnalyzerFixtureId.PLAIN_TEXT_STOPLIST);
        final ResidentB9WorkloadProfiles.AnalyzerProfileFixture stopwordGaps =
                ResidentB9WorkloadProfiles.analyzerFixture(ResidentB9WorkloadProfiles.AnalyzerFixtureId.STOPWORD_GAPS);
        final ResidentB9WorkloadProfiles.AnalyzerProfileFixture radixor =
                ResidentB9WorkloadProfiles.analyzerFixture(
                        ResidentB9WorkloadProfiles.AnalyzerFixtureId.PLAIN_TEXT_STOPLIST_RADIXOR);

        assertEquals(runtimeAnalyzerId(List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED))),
                lowercase.analyzerId().orElseThrow());
        assertEquals(runtimeAnalyzerId(List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        TokenFilterDescriptor.stoplist(
                                "1",
                                AnalyzerLanguage.ENGLISH,
                                ResidentB9WorkloadProfiles.STOPLIST_FINGERPRINT,
                                ResidentB9WorkloadProfiles.STOPLIST_RESOURCE))),
                stoplist.analyzerId().orElseThrow());
        assertEquals(stoplist.analyzerId().orElseThrow(), stopwordGaps.analyzerId().orElseThrow());
        assertTrue(radixor.analyzerId().isEmpty());
    }

    @Test
    void everyG11bCorpusFixtureHasStableBindingMetadata() {
        final List<ResidentB9WorkloadProfiles.CorpusProfileFixture> fixtures =
                ResidentB9WorkloadProfiles.allCorpusFixtures();

        assertEquals(ResidentB9WorkloadProfiles.CorpusFixtureId.values().length, fixtures.size());
        final EnumSet<ResidentB9WorkloadProfiles.CorpusFixtureId> ids =
                EnumSet.noneOf(ResidentB9WorkloadProfiles.CorpusFixtureId.class);
        for (ResidentB9WorkloadProfiles.CorpusProfileFixture fixture : fixtures) {
            final ResidentB9WorkloadProfiles.WorkloadProfile profile =
                    ResidentB9WorkloadProfiles.profile(fixture.workloadProfileId());
            assertTrue(ids.add(fixture.fixtureId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, fixture.profileVersion());
            assertEquals(profile.documentCount(), fixture.documentCount());
            assertFalse(fixture.fields().isEmpty());
            assertFalse(fixture.expectedQuerySet().isEmpty());
            assertFalse(fixture.benchmarkBindings().isEmpty());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    fixture.evidenceClassification());
        }
    }

    @Test
    void g11bCorpusFixturesBindRequiredIngestAndCapabilityShapes() {
        final ResidentB9WorkloadProfiles.CorpusProfileFixture prefix =
                ResidentB9WorkloadProfiles.corpusFixture(
                        ResidentB9WorkloadProfiles.CorpusFixtureId.PREFIX_HEAVY_CANONICAL_EVIDENCE);
        final ResidentB9WorkloadProfiles.CorpusProfileFixture positional =
                ResidentB9WorkloadProfiles.corpusFixture(
                        ResidentB9WorkloadProfiles.CorpusFixtureId.PHRASE_PROXIMITY_POSITIONAL);
        final ResidentB9WorkloadProfiles.CorpusProfileFixture mixed =
                ResidentB9WorkloadProfiles.corpusFixture(
                        ResidentB9WorkloadProfiles.CorpusFixtureId.MIXED_KEY_METADATA_RESULTS);
        final ResidentB9WorkloadProfiles.CorpusProfileFixture deleteHeavy =
                ResidentB9WorkloadProfiles.corpusFixture(
                        ResidentB9WorkloadProfiles.CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS);

        assertTrue(prefix.canonicalEvidenceRequired());
        assertEquals(ResidentB9WorkloadProfiles.IngestRoute.HASH_AND_CANONICAL_EVIDENCE, prefix.ingestRoute());
        assertTrue(hasPrefixCapableField(prefix));
        assertTrue(positional.positionalCapabilityRequired());
        assertTrue(hasPositionalCapableField(positional));
        assertEquals(ResidentB9WorkloadProfiles.DocumentMix.MIXED_KEYED_UNKEYED_METADATA, mixed.documentMix());
        assertEquals(ResidentB9WorkloadProfiles.DocumentMix.ALL_KEYED, deleteHeavy.documentMix());
    }

    @Test
    void g11ProfilesDoNotClaimProductionEvidence() {
        for (ResidentB9WorkloadProfiles.WorkloadProfile profile : ResidentB9WorkloadProfiles.allProfiles()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    profile.evidenceClassification());
        }
        for (ResidentB9WorkloadProfiles.AnalyzerProfileFixture fixture :
                ResidentB9WorkloadProfiles.allAnalyzerFixtures()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    fixture.evidenceClassification());
        }
        for (ResidentB9WorkloadProfiles.CorpusProfileFixture fixture :
                ResidentB9WorkloadProfiles.allCorpusFixtures()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    fixture.evidenceClassification());
        }
        for (ResidentB9WorkloadProfiles.QueryProfileFixture fixture : ResidentB9WorkloadProfiles.allQueryFixtures()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    fixture.evidenceClassification());
        }
        for (ResidentB9WorkloadProfiles.ScoringProfileFixture fixture :
                ResidentB9WorkloadProfiles.allScoringFixtures()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    fixture.evidenceClassification());
        }
        for (ResidentB9WorkloadProfiles.DynamizationProfileFixture fixture :
                ResidentB9WorkloadProfiles.allDynamizationFixtures()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    fixture.evidenceClassification());
        }
        for (ResidentB9WorkloadProfiles.PersistentResidentProfileFixture fixture :
                ResidentB9WorkloadProfiles.allPersistentResidentFixtures()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    fixture.evidenceClassification());
        }
        for (ResidentB9WorkloadProfiles.StorageAccountingProfileBinding binding :
                ResidentB9WorkloadProfiles.allStorageAccountingProfileBindings()) {
            assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                    binding.evidenceClassification());
            assertFalse(binding.productionEvidenceClaim());
        }
    }

    @Test
    void everyB9h2StorageAccountingBindingHasStableMetadata() {
        final List<ResidentB9WorkloadProfiles.StorageAccountingProfileBinding> bindings =
                ResidentB9WorkloadProfiles.allStorageAccountingProfileBindings();

        assertEquals(11, bindings.size());
        final java.util.HashSet<String> profileIds = new java.util.HashSet<>();
        for (ResidentB9WorkloadProfiles.StorageAccountingProfileBinding binding : bindings) {
            assertTrue(profileIds.add(binding.profileId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, binding.profileVersion());
            assertEquals(ResidentB9WorkloadProfiles.ProfileFamily.STORAGE_PERSISTENCE, binding.profileFamily());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    binding.evidenceClassification());
            assertFalse(binding.productionEvidenceClaim());
            assertEquals("SOURCE_ONLY_PROFILE_BOUND_STORAGE_FIXTURE", binding.fixtureClassification());
            assertFalse(binding.storageRootClassificationContext().isBlank());
            assertFalse(binding.generatedFixtureDescription().isBlank());
            assertTrue(binding.expectedStorageArtifactFamilies()
                    .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.BARREL));
            assertTrue(binding.expectedStorageArtifactFamilies()
                    .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.MANIFEST));
            assertTrue(binding.expectedStorageArtifactFamilies()
                    .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.CURRENT));
        }
    }

    @Test
    void b9h2StorageAccountingBindingsCoverRequiredPostGammaProfiles() {
        final java.util.HashSet<String> profileIds = new java.util.HashSet<>();
        for (ResidentB9WorkloadProfiles.StorageAccountingProfileBinding binding :
                ResidentB9WorkloadProfiles.allStorageAccountingProfileBindings()) {
            profileIds.add(binding.profileId());
        }

        assertTrue(profileIds.contains(ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT.name()));
        assertTrue(profileIds.contains(ResidentB9WorkloadProfiles.ProfileId.CLEANUP_HEAVY_STORAGE.name()));
        assertTrue(profileIds.contains(ResidentB9WorkloadProfiles.ProfileId.REOPEN_HEAVY_PERSISTENT.name()));
        assertTrue(profileIds.contains(ResidentB9WorkloadProfiles.ProfileId.MANY_ACTIVE_BARRELS.name()));
        assertTrue(profileIds.contains(ResidentB9WorkloadProfiles.CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS.name()));
        assertTrue(profileIds.contains(ResidentB9WorkloadProfiles.ProfileId.MIXED_KEYED_UNKEYED.name()));
        assertTrue(profileIds.contains(
                ResidentB9WorkloadProfiles.PersistentResidentFixtureId.POSITIONAL_EVIDENCE_REOPEN_SOURCE.name()));
        assertTrue(profileIds.contains(
                ResidentB9WorkloadProfiles.PersistentResidentFixtureId.LOCAL_LEXICON_REOPEN_SOURCE.name()));
        assertTrue(profileIds.contains(
                ResidentB9WorkloadProfiles.PersistentResidentFixtureId.SCORING_STATISTICS_REOPEN_SOURCE.name()));
        assertTrue(profileIds.contains(
                ResidentB9WorkloadProfiles.PersistentResidentFixtureId.DOCUMENT_KEY_LOOKUP_SOURCE.name()));
        assertTrue(profileIds.contains(
                ResidentB9WorkloadProfiles.PersistentResidentFixtureId.MATERIALIZATION_METADATA_SOURCE.name()));
    }

    @Test
    void b9h2PostEtaStorageBindingsCoverFieldTermAndSkipSidecars() {
        final ResidentB9WorkloadProfiles.StorageAccountingProfileBinding cleanupHeavy =
                storageBinding(ResidentB9WorkloadProfiles.ProfileId.CLEANUP_HEAVY_STORAGE.name());
        final ResidentB9WorkloadProfiles.StorageAccountingProfileBinding mediumPersistent =
                storageBinding(ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT.name());

        assertTrue(cleanupHeavy.expectedStorageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.FIELD_TERM_LOOKUP));
        assertTrue(cleanupHeavy.expectedStorageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.SKIP_DIRECTORY));
        assertTrue(cleanupHeavy.expectedStorageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.WRITE_LOCK));
        assertTrue(mediumPersistent.expectedStorageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.FIELD_TERM_LOOKUP));
        assertTrue(mediumPersistent.expectedStorageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.SKIP_DIRECTORY));
    }

    @Test
    void expectedQueryDescriptorsAreStableAndBoundedMetadata() {
        for (ResidentB9WorkloadProfiles.WorkloadProfile profile : ResidentB9WorkloadProfiles.allProfiles()) {
            final EnumSet<ResidentB9WorkloadProfiles.QueryFamily> families =
                    EnumSet.noneOf(ResidentB9WorkloadProfiles.QueryFamily.class);
            for (ResidentB9WorkloadProfiles.ExpectedQueryDescriptor descriptor : profile.expectedQuerySet()) {
                assertFalse(descriptor.queryId().isBlank());
                assertFalse(descriptor.queryText().isBlank());
                assertNotEquals(ResidentB9WorkloadProfiles.ExpectedHitSemantics.DEFERRED_TO_G11C,
                        descriptor.hitSemantics());
                families.add(descriptor.queryFamily());
            }
            assertTrue(families.contains(ResidentB9WorkloadProfiles.QueryFamily.EXACT_TERM));
        }
    }

    @Test
    void everyG11cQueryFixtureHasStableBindingMetadata() {
        final List<ResidentB9WorkloadProfiles.QueryProfileFixture> fixtures =
                ResidentB9WorkloadProfiles.allQueryFixtures();

        assertEquals(ResidentB9WorkloadProfiles.QueryFixtureId.values().length, fixtures.size());
        final EnumSet<ResidentB9WorkloadProfiles.QueryFixtureId> ids =
                EnumSet.noneOf(ResidentB9WorkloadProfiles.QueryFixtureId.class);
        for (ResidentB9WorkloadProfiles.QueryProfileFixture fixture : fixtures) {
            assertTrue(ids.add(fixture.fixtureId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, fixture.profileVersion());
            assertNotEquals(ResidentB9WorkloadProfiles.ExpectedHitSemantics.DEFERRED_TO_G11C,
                    fixture.hitSemantics());
            assertFalse(fixture.queryDescriptor().isBlank());
            assertFalse(fixture.requiredFieldCapabilities().isEmpty());
            assertFalse(fixture.benchmarkBindings().isEmpty());
            assertEquals(ResidentB9WorkloadProfiles.BenchmarkSetupLevel.TRIAL_SETUP_BOUND_SOURCE_FIXTURE,
                    fixture.setupLevel());
            assertEquals(ResidentB9WorkloadProfiles.StorageAccessMode.IN_MEMORY_NO_MMAP,
                    fixture.storageAccessMode());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    fixture.evidenceClassification());
            ResidentB9WorkloadProfiles.corpusFixture(fixture.corpusFixtureId());
            ResidentB9WorkloadProfiles.analyzerFixture(fixture.analyzerFixtureId());
        }
    }

    @Test
    void everyG11cScoringFixtureHasStableBindingMetadata() {
        final List<ResidentB9WorkloadProfiles.ScoringProfileFixture> fixtures =
                ResidentB9WorkloadProfiles.allScoringFixtures();

        assertEquals(ResidentB9WorkloadProfiles.ScoringFixtureId.values().length, fixtures.size());
        final EnumSet<ResidentB9WorkloadProfiles.ScoringFixtureId> ids =
                EnumSet.noneOf(ResidentB9WorkloadProfiles.ScoringFixtureId.class);
        for (ResidentB9WorkloadProfiles.ScoringProfileFixture fixture : fixtures) {
            assertTrue(ids.add(fixture.fixtureId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, fixture.profileVersion());
            assertEquals("double", fixture.expectedScoreType());
            assertFalse(fixture.scoringParameterSource().isBlank());
            assertFalse(fixture.benchmarkBindings().isEmpty());
            assertEquals(ResidentB9WorkloadProfiles.StorageAccessMode.IN_MEMORY_NO_MMAP,
                    fixture.storageAccessMode());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    fixture.evidenceClassification());
            ResidentB9WorkloadProfiles.queryFixture(fixture.primaryQueryFixtureId());
            ResidentB9WorkloadProfiles.corpusFixture(fixture.corpusFixtureId());
        }
    }

    @Test
    void g11cQueryFixturesCoverRequiredQueryFamiliesAndSemantics() {
        assertEquals(ResidentB9WorkloadProfiles.QueryMatchSemantics.EXACT_HIT_MISS,
                ResidentB9WorkloadProfiles.queryFixture(
                                ResidentB9WorkloadProfiles.QueryFixtureId.EXACT_TERM)
                        .matchSemantics());
        assertEquals(ResidentB9WorkloadProfiles.QueryMatchSemantics.BOOLEAN_FILTER_ZERO_AND_NEGATIVE_EXCLUSION,
                ResidentB9WorkloadProfiles.queryFixture(
                                ResidentB9WorkloadProfiles.QueryFixtureId.BOOLEAN_FILTER_AND_NEGATIVE)
                        .matchSemantics());
        assertEquals(ResidentB9WorkloadProfiles.QueryMatchSemantics.PHRASE_ACTUAL_MATCH_COUNT_TF,
                ResidentB9WorkloadProfiles.queryFixture(
                                ResidentB9WorkloadProfiles.QueryFixtureId.PHRASE)
                        .matchSemantics());
        assertEquals(ResidentB9WorkloadProfiles.QueryMatchSemantics.PROXIMITY_ACTUAL_MATCH_COUNT_TF,
                ResidentB9WorkloadProfiles.queryFixture(
                                ResidentB9WorkloadProfiles.QueryFixtureId.PROXIMITY)
                        .matchSemantics());
        assertEquals(ResidentB9WorkloadProfiles.QueryMatchSemantics.MIXED_MATCH_STATE_AND_SCORE_SUM,
                ResidentB9WorkloadProfiles.queryFixture(
                                ResidentB9WorkloadProfiles.QueryFixtureId.MIXED_EXACT_PREFIX_PHRASE)
                        .matchSemantics());
    }

    @Test
    void g11cPrefixFixturesKeepIndependentAndMergedModesDistinct() {
        final ResidentB9WorkloadProfiles.QueryProfileFixture independent =
                ResidentB9WorkloadProfiles.queryFixture(
                        ResidentB9WorkloadProfiles.QueryFixtureId.PREFIX_INDEPENDENT);
        final ResidentB9WorkloadProfiles.QueryProfileFixture merged =
                ResidentB9WorkloadProfiles.queryFixture(
                        ResidentB9WorkloadProfiles.QueryFixtureId.PREFIX_MERGED_FREQUENCY);

        assertEquals(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY,
                independent.prefixScoringMode().orElseThrow());
        assertEquals(PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES,
                merged.prefixScoringMode().orElseThrow());
        assertEquals(ResidentB9WorkloadProfiles.TermFrequencySemantics.EXPANDED_TERM_FREQUENCY,
                independent.termFrequencySemantics());
        assertEquals(ResidentB9WorkloadProfiles.TermFrequencySemantics.MERGED_PREFIX_FREQUENCY,
                merged.termFrequencySemantics());
        assertEquals(ResidentB9WorkloadProfiles.DocumentFrequencySemantics.PREFIX_ESTIMATED_UNION_DF,
                merged.documentFrequencySemantics());
        assertTrue(merged.expectedDiagnosticCodes()
                .contains(SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_ESTIMATED.name()));
    }

    @Test
    void g11cPhraseProximityAndDiagnosticFixturesRecordG9ScoringSemantics() {
        final ResidentB9WorkloadProfiles.QueryProfileFixture phrase =
                ResidentB9WorkloadProfiles.queryFixture(ResidentB9WorkloadProfiles.QueryFixtureId.PHRASE);
        final ResidentB9WorkloadProfiles.QueryProfileFixture proximity =
                ResidentB9WorkloadProfiles.queryFixture(ResidentB9WorkloadProfiles.QueryFixtureId.PROXIMITY);
        final ResidentB9WorkloadProfiles.QueryProfileFixture diagnostic =
                ResidentB9WorkloadProfiles.queryFixture(
                        ResidentB9WorkloadProfiles.QueryFixtureId.DIAGNOSTIC_FAILURE_PATHS);

        assertEquals(ResidentB9WorkloadProfiles.TermFrequencySemantics.ACTUAL_VERIFIED_MATCH_COUNT,
                phrase.termFrequencySemantics());
        assertEquals(ResidentB9WorkloadProfiles.TermFrequencySemantics.ACTUAL_VERIFIED_MATCH_COUNT,
                proximity.termFrequencySemantics());
        assertEquals(ResidentB9WorkloadProfiles.DocumentFrequencySemantics.PHRASE_PROXIMITY_ESTIMATED_VIRTUAL_DF,
                phrase.documentFrequencySemantics());
        assertEquals(ResidentB9WorkloadProfiles.DocumentFrequencySemantics.PHRASE_PROXIMITY_ESTIMATED_VIRTUAL_DF,
                proximity.documentFrequencySemantics());
        assertTrue(phrase.expectedDiagnosticCodes()
                .contains(SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED.name()));
        assertTrue(diagnostic.expectedDiagnosticCodes()
                .contains(SearchQueryDiagnosticCode.SCORING_STATISTICS_INVALID.name()));
        assertTrue(diagnostic.expectedDiagnosticCodes()
                .contains(SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE.name()));
    }

    @Test
    void g11cScoringFixturesRecordBm25TfidfTopNAndInvalidScoreSemantics() {
        final ResidentB9WorkloadProfiles.ScoringProfileFixture bm25 =
                ResidentB9WorkloadProfiles.scoringFixture(ResidentB9WorkloadProfiles.ScoringFixtureId.BM25_DEFAULT);
        final ResidentB9WorkloadProfiles.ScoringProfileFixture tfIdf =
                ResidentB9WorkloadProfiles.scoringFixture(ResidentB9WorkloadProfiles.ScoringFixtureId.TF_IDF_SIMPLE);
        final ResidentB9WorkloadProfiles.ScoringProfileFixture topN =
                ResidentB9WorkloadProfiles.scoringFixture(ResidentB9WorkloadProfiles.ScoringFixtureId.SCORE_AWARE_TOP_N);
        final ResidentB9WorkloadProfiles.ScoringProfileFixture invalid =
                ResidentB9WorkloadProfiles.scoringFixture(
                        ResidentB9WorkloadProfiles.ScoringFixtureId.INVALID_SCORE_DIAGNOSTICS);

        assertEquals(ScoringModel.BM25, bm25.scoringModel());
        assertTrue(bm25.fieldLengthRequired());
        assertTrue(bm25.scoringParameterSource().contains("negative RSJ IDF"));
        assertEquals(ScoringModel.TF_IDF, tfIdf.scoringModel());
        assertFalse(tfIdf.fieldLengthRequired());
        assertEquals(ResidentB9WorkloadProfiles.QueryFixtureId.MIXED_EXACT_PREFIX_PHRASE,
                topN.primaryQueryFixtureId());
        assertEquals(ResidentB9WorkloadProfiles.DocumentFrequencySemantics.ESTIMATED_OR_UNAVAILABLE_DF,
                invalid.documentFrequencySemantics());
        assertEquals(ResidentB9WorkloadProfiles.InvalidScoreBehavior.NAN_DROPPED_INFINITY_COMPARABLE_DIAGNOSED,
                invalid.invalidScoreBehavior());
    }

    @Test
    void g11cQueryAndScoringBenchmarkBindingsUseKnownSourceFixtureConsumers() {
        final List<String> knownBindings = List.of(
                "BooleanPhraseProximityScaffoldTest",
                "G9ScoringSourceBenchmark.prepareExactTermScorer",
                "G9ScoringSourceBenchmark.scoreAwareTopNInvalidScoreCounters",
                "G9ScoringSourceBenchmark.scoreAwareTopNOfferAndCopy",
                "G9ScoringSourceBenchmark.scorePreparedExactBatch",
                "G9ScoringSourceBenchmark.scoreVirtualTermBatch",
                "PrefixScoringExecutorTest",
                "QueryStringBooleanExecutionBenchmark.parseBindAndExecute",
                "QueryStringExactExecutorTest",
                "QueryStringPhraseProximityExecutionBenchmark.parseBindVerifyAndExecute",
                "QueryStringSearchApiTest",
                "ResidentPhraseProximityQueryBenchmark",
                "ResidentPrefixExpansionBenchmark",
                "ResidentQueryStringSearchTest",
                "ScoreAwareTopNCollectorTest");

        for (ResidentB9WorkloadProfiles.QueryProfileFixture fixture : ResidentB9WorkloadProfiles.allQueryFixtures()) {
            assertKnownBindings(knownBindings, fixture.benchmarkBindings());
        }
        for (ResidentB9WorkloadProfiles.ScoringProfileFixture fixture :
                ResidentB9WorkloadProfiles.allScoringFixtures()) {
            assertKnownBindings(knownBindings, fixture.benchmarkBindings());
        }
    }

    @Test
    void everyG11dDynamizationFixtureHasStableBindingMetadata() {
        final List<ResidentB9WorkloadProfiles.DynamizationProfileFixture> fixtures =
                ResidentB9WorkloadProfiles.allDynamizationFixtures();

        assertEquals(ResidentB9WorkloadProfiles.DynamizationFixtureId.values().length, fixtures.size());
        final EnumSet<ResidentB9WorkloadProfiles.DynamizationFixtureId> ids =
                EnumSet.noneOf(ResidentB9WorkloadProfiles.DynamizationFixtureId.class);
        for (ResidentB9WorkloadProfiles.DynamizationProfileFixture fixture : fixtures) {
            assertTrue(ids.add(fixture.fixtureId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, fixture.profileVersion());
            assertFalse(fixture.policyConfigurationSummary().isBlank());
            assertFalse(fixture.activeBarrelShape().isBlank());
            assertFalse(fixture.deletePressureDescriptor().isBlank());
            assertFalse(fixture.expectedDiagnostics().isEmpty());
            assertFalse(fixture.benchmarkBindings().isEmpty());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    fixture.evidenceClassification());
            ResidentB9WorkloadProfiles.profile(fixture.workloadProfileId());
            ResidentB9WorkloadProfiles.corpusFixture(fixture.corpusFixtureId());
            assertG11dBenchmarkBindings(fixture.benchmarkBindings());
        }
    }

    @Test
    void everyG11dPersistentResidentFixtureHasStableBindingMetadata() {
        final List<ResidentB9WorkloadProfiles.PersistentResidentProfileFixture> fixtures =
                ResidentB9WorkloadProfiles.allPersistentResidentFixtures();

        assertEquals(ResidentB9WorkloadProfiles.PersistentResidentFixtureId.values().length, fixtures.size());
        final EnumSet<ResidentB9WorkloadProfiles.PersistentResidentFixtureId> ids =
                EnumSet.noneOf(ResidentB9WorkloadProfiles.PersistentResidentFixtureId.class);
        for (ResidentB9WorkloadProfiles.PersistentResidentProfileFixture fixture : fixtures) {
            assertTrue(ids.add(fixture.fixtureId()));
            assertEquals(ResidentB9WorkloadProfiles.G11_PROFILE_VERSION, fixture.profileVersion());
            assertFalse(fixture.storageArtifactFamilies().isEmpty());
            assertFalse(fixture.validationSurfaces().isEmpty());
            assertFalse(fixture.sourceClassification().isBlank());
            assertFalse(fixture.benchmarkBindings().isEmpty());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    fixture.evidenceClassification());
            ResidentB9WorkloadProfiles.profile(fixture.workloadProfileId());
            ResidentB9WorkloadProfiles.corpusFixture(fixture.corpusFixtureId());
            assertG11dBenchmarkBindings(fixture.benchmarkBindings());
        }
    }

    @Test
    void g11dDynamizationFixturesRepresentRequiredStrategiesTriggersAndPlanShapes() {
        assertEquals(ResidentDynamizationStrategyFamily.TIERED_K_WAY,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.MANY_SMALL_BARRELS_TIERED_K_WAY)
                        .strategyFamily()
                        .orElseThrow());
        assertEquals(ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.DELETE_HEAVY_BUDGETED_STRATIFIED)
                        .strategyFamily()
                        .orElseThrow());
        assertEquals(ResidentB9WorkloadProfiles.ExpectedPlanShape.NO_ACTION,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.TRIGGER_DISABLED)
                        .expectedPlanShape());
        assertEquals(ResidentDynamizationTrigger.ON_NEW_BARREL,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.TRIGGER_ENABLED_ADD)
                        .trigger()
                        .orElseThrow());
        assertEquals(ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.TRIGGER_ENABLED_DELETE)
                        .trigger()
                        .orElseThrow());
        assertEquals(ResidentDynamizationTrigger.ON_UPDATED_DOCUMENT_SET,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.TRIGGER_ENABLED_UPDATE)
                        .trigger()
                        .orElseThrow());
        assertEquals(ResidentB9WorkloadProfiles.ExpectedPlanShape.MULTI_TARGET_MERGE_GROUPS,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.MULTI_TARGET_REORGANIZATION)
                        .expectedPlanShape());
        assertEquals(ResidentB9WorkloadProfiles.ExpectedPlanShape.REJECT_STALE_BASE,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.STALE_BASE_REJECTION)
                        .expectedPlanShape());
        assertEquals(ResidentB9WorkloadProfiles.ExpectedPlanShape.COMPACT_ZERO_LIVE_RETIREMENT,
                ResidentB9WorkloadProfiles.dynamizationFixture(
                                ResidentB9WorkloadProfiles.DynamizationFixtureId.COMPACT_ZERO_LIVE_RETIREMENT)
                        .expectedPlanShape());
    }

    @Test
    void g11dPersistentFixturesIdentifyStorageFamiliesAndValidationSurfaces() {
        final ResidentB9WorkloadProfiles.PersistentResidentProfileFixture cleanup =
                ResidentB9WorkloadProfiles.persistentResidentFixture(
                        ResidentB9WorkloadProfiles.PersistentResidentFixtureId.CLEANUP_OBSOLETE_FILES_SOURCE);
        final ResidentB9WorkloadProfiles.PersistentResidentProfileFixture positions =
                ResidentB9WorkloadProfiles.persistentResidentFixture(
                        ResidentB9WorkloadProfiles.PersistentResidentFixtureId.POSITIONAL_EVIDENCE_REOPEN_SOURCE);
        final ResidentB9WorkloadProfiles.PersistentResidentProfileFixture scoring =
                ResidentB9WorkloadProfiles.persistentResidentFixture(
                        ResidentB9WorkloadProfiles.PersistentResidentFixtureId.SCORING_STATISTICS_REOPEN_SOURCE);
        final ResidentB9WorkloadProfiles.PersistentResidentProfileFixture lexicon =
                ResidentB9WorkloadProfiles.persistentResidentFixture(
                        ResidentB9WorkloadProfiles.PersistentResidentFixtureId.LOCAL_LEXICON_REOPEN_SOURCE);

        assertTrue(cleanup.storageArtifactFamilies().contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.UNKNOWN));
        assertTrue(cleanup.validationSurfaces()
                .contains(ResidentB9WorkloadProfiles.PersistentValidationSurface.CLEANUP_CLASSIFICATION));
        assertTrue(positions.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.POSITIONS));
        assertTrue(positions.validationSurfaces()
                .contains(ResidentB9WorkloadProfiles.PersistentValidationSurface.POSITIONAL_EVIDENCE_REOPEN));
        assertTrue(scoring.validationSurfaces()
                .contains(ResidentB9WorkloadProfiles.PersistentValidationSurface.SCORING_STATISTICS_REOPEN));
        assertTrue(lexicon.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.LOCAL_LEXICON));
    }

    @Test
    void g11dBindingsRemainSourceFixturesWithoutColdCacheOrMmapClaims() {
        for (ResidentB9WorkloadProfiles.PersistentResidentProfileFixture fixture :
                ResidentB9WorkloadProfiles.allPersistentResidentFixtures()) {
            for (ResidentB9WorkloadProfiles.BenchmarkBinding binding : fixture.benchmarkBindings()) {
                assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                        binding.evidenceClassification());
                assertNotEquals("COLD_CACHE", binding.cacheStateClass().name());
                assertFalse(binding.storageAccessMode().name().contains("MMAP"));
            }
        }
        for (ResidentB9WorkloadProfiles.DynamizationProfileFixture fixture :
                ResidentB9WorkloadProfiles.allDynamizationFixtures()) {
            for (ResidentB9WorkloadProfiles.BenchmarkBinding binding : fixture.benchmarkBindings()) {
                assertNotEquals(ResidentB9WorkloadProfiles.EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER,
                        binding.evidenceClassification());
                assertFalse(binding.parameterShape().isBlank());
                assertFalse(binding.measuredOperation().isBlank());
            }
        }
    }

    private static void assertKnownBindings(final List<String> knownBindings, final List<String> actualBindings) {
        for (String actualBinding : actualBindings) {
            assertTrue(knownBindings.contains(actualBinding), "Unknown benchmark binding: " + actualBinding);
        }
    }

    private static ResidentB9WorkloadProfiles.StorageAccountingProfileBinding storageBinding(final String profileId) {
        for (ResidentB9WorkloadProfiles.StorageAccountingProfileBinding binding :
                ResidentB9WorkloadProfiles.allStorageAccountingProfileBindings()) {
            if (binding.profileId().equals(profileId)) {
                return binding;
            }
        }
        throw new AssertionError("Missing storage accounting binding: " + profileId);
    }

    private static void assertG11dBenchmarkBindings(
            final List<ResidentB9WorkloadProfiles.BenchmarkBinding> benchmarkBindings) {
        final List<String> knownBindings = List.of(
                "ResidentDocumentKeyLifecycleBenchmark.resolveMixedKeyedAndUnkeyedBarrels",
                "ResidentDocumentMetadataBenchmark.resultMaterializationCost",
                "ResidentDynamizationLifecycleTriggerTest.updateTriggerRunsOnceAfterMixedMutationPublication",
                "ResidentG10DynamizationBenchmark.executeDeleteHeavyCompaction",
                "ResidentG10DynamizationBenchmark.executeMultiTargetMergePlan",
                "ResidentG10DynamizationBenchmark.executeStaleBaseRejection",
                "ResidentG10DynamizationBenchmark.planBudgetedStratified",
                "ResidentG10DynamizationBenchmark.planTieredKWay",
                "ResidentG10DynamizationBenchmark.triggerBudgetedAfterDeletePublication",
                "ResidentG10DynamizationBenchmark.triggerDisabledManualPath",
                "ResidentG10DynamizationBenchmark.triggerManualExecution",
                "ResidentG10DynamizationBenchmark.triggerTieredAfterNewBarrelPublication",
                "ResidentPersistentCleanupBenchmark.dryRunCleanupClassification",
                "ResidentPersistentExactSearchBenchmark.publicPersistentSearchCurrentSnapshot",
                "ResidentPersistentReopenBenchmark.openPersistentManyBarrels",
                "ResidentPhraseProximityQueryBenchmark.reopenedPersistentPhraseProximitySearch",
                "ResidentPrefixExpansionBenchmark.mandatoryLocalLexiconCursorPath");
        final List<String> knownGuards = List.of(
                "ResidentDynamizationLifecycleTriggerTest",
                "ResidentDynamizationPlannerTest",
                "ResidentPersistentManifestPublicationTest",
                "ResidentPersistentOpenTest",
                "ResidentPrefixExpansionPlannerTest",
                "ResidentQueryExecutionAdapterTest",
                "ResidentQueryStringSearchTest",
                "ResidentTankerKernelTest");
        for (ResidentB9WorkloadProfiles.BenchmarkBinding binding : benchmarkBindings) {
            assertTrue(knownBindings.contains(binding.qualifiedName()),
                    "Unknown G11d benchmark binding: " + binding.qualifiedName());
            assertEquals(ResidentB9WorkloadProfiles.EvidenceClassification.SOURCE_FIXTURE_ONLY,
                    binding.evidenceClassification());
            assertFalse(binding.correctnessGuards().isEmpty());
            for (String correctnessGuard : binding.correctnessGuards()) {
                assertTrue(knownGuards.contains(correctnessGuard), "Unknown correctness guard: " + correctnessGuard);
            }
        }
    }

    @Test
    void generationIsDeterministicForSameProfileId() {
        final ResidentB9WorkloadProfiles.GeneratedCorpus first =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.SMALL_FUNCTIONAL);
        final ResidentB9WorkloadProfiles.GeneratedCorpus second =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.SMALL_FUNCTIONAL);

        assertEquals(first.stableReport(), second.stableReport());
        assertEquals(first.documents().size(), second.documents().size());
        assertEquals(first.keyedDocumentCount(), second.keyedDocumentCount());
        assertEquals(first.unkeyedDocumentCount(), second.unkeyedDocumentCount());
        assertEquals(first.actualPrefixTermCounts(), second.actualPrefixTermCounts());
        assertEquals(first.documents().get(0).externalId(), second.documents().get(0).externalId());
        assertEquals(fieldText(first.documents().get(0), ResidentB9WorkloadProfiles.BODY_FIELD),
                fieldText(second.documents().get(0), ResidentB9WorkloadProfiles.BODY_FIELD));
    }

    @Test
    void workloadAnalyzerIdentityIsDerivedFromCanonicalDescriptor() {
        assertEquals(analyzerId("resident-b9-workload-body"), ResidentB9WorkloadProfiles.ANALYZER);
        assertNotEquals(new AnalyzerId(0L, 0L, 0L, 3L), ResidentB9WorkloadProfiles.ANALYZER);
        assertNotEquals(new AnalyzerId(0L, 0L, 0L, 0L), ResidentB9WorkloadProfiles.ANALYZER);
    }

    @Test
    void generatedDocumentCountsMatchProfileMetadata() {
        for (ResidentB9WorkloadProfiles.ProfileId profileId : ResidentB9WorkloadProfiles.ProfileId.values()) {
            final ResidentB9WorkloadProfiles.WorkloadProfile profile = ResidentB9WorkloadProfiles.profile(profileId);
            final ResidentB9WorkloadProfiles.GeneratedCorpus corpus = ResidentB9WorkloadProfiles.generate(profile);

            assertEquals(profile.documentCount(), corpus.documents().size());
            assertEquals(profile.documentCount(), corpus.keyedDocumentCount() + corpus.unkeyedDocumentCount());
            assertEquals(profile.documentCount(), profile.activeBarrelCountTarget() * profile.docsPerBarrel());
            assertTrue(corpus.stableReport().contains("profile=" + profile.profileId()));
            assertTrue(corpus.stableReport().contains("profileVersion=" + profile.profileVersion()));
            assertTrue(corpus.stableReport().contains("scaleTier=" + profile.scaleTier()));
            assertTrue(corpus.stableReport().contains("documents=" + profile.documentCount()));
        }
    }

    @Test
    void keyedAndUnkeyedRatiosMatchExpectedBounds() {
        final ResidentB9WorkloadProfiles.GeneratedCorpus small =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.SMALL_FUNCTIONAL);
        final ResidentB9WorkloadProfiles.GeneratedCorpus highDelete =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.HIGH_DELETE_UPDATE);
        final ResidentB9WorkloadProfiles.GeneratedCorpus mixed =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.MIXED_KEYED_UNKEYED);
        final ResidentB9WorkloadProfiles.GeneratedCorpus medium =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.MEDIUM_RESIDENT);

        assertTrue(small.keyedDocumentCount() > 0);
        assertTrue(small.unkeyedDocumentCount() > 0);
        assertEquals(highDelete.profile().documentCount(), highDelete.keyedDocumentCount());
        assertEquals(0, highDelete.unkeyedDocumentCount());
        assertBetween(mixed.keyedDocumentCount(), 900, 1150);
        assertBetween(mixed.unkeyedDocumentCount(), 900, 1150);
        assertBetween(medium.keyedDocumentCount(), 900, 1150);
    }

    @Test
    void prefixHeavyProfileProducesExpectedSelectivityCategories() {
        final ResidentB9WorkloadProfiles.GeneratedCorpus corpus =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.PREFIX_HEAVY);
        final ResidentB9WorkloadProfiles.PrefixDistribution metadata = corpus.profile().prefixDistribution();

        assertEquals(metadata.narrowTermCount(),
                corpus.actualPrefixTermCounts().get(ResidentB9WorkloadProfiles.PrefixSelectivity.NARROW));
        assertEquals(metadata.mediumTermCount(),
                corpus.actualPrefixTermCounts().get(ResidentB9WorkloadProfiles.PrefixSelectivity.MEDIUM));
        assertEquals(metadata.broadTermCount(),
                corpus.actualPrefixTermCounts().get(ResidentB9WorkloadProfiles.PrefixSelectivity.BROAD));
        assertTrue(metadata.narrowTermCount() < metadata.mediumTermCount());
        assertTrue(metadata.mediumTermCount() < metadata.broadTermCount());
        assertTrue(metadata.duplicatesAcrossBarrels());
        assertTrue(metadata.acceptedTermDiagnosticsSuitable());
    }

    @Test
    void highDeleteUpdateProfileDefinesExpectedDensityAndUpdateShape() {
        final ResidentB9WorkloadProfiles.GeneratedCorpus corpus =
                ResidentB9WorkloadProfiles.generate(ResidentB9WorkloadProfiles.ProfileId.HIGH_DELETE_UPDATE);

        assertEquals(512, corpus.sparseDeletedCandidateCount());
        assertEquals(2048, corpus.denseDeletedCandidateCount());
        assertBetween(corpus.updateCandidateCount(), 900, 1150);
        assertEquals("all-live/sparse-12.5/dense-50 matrix", corpus.profile().liveDocsDistribution().modelId());
    }

    @Test
    void manyActiveBarrelProfileDefinesExpectedBarrelShape() {
        final ResidentB9WorkloadProfiles.WorkloadProfile profile =
                ResidentB9WorkloadProfiles.profile(ResidentB9WorkloadProfiles.ProfileId.MANY_ACTIVE_BARRELS);
        final ResidentB9WorkloadProfiles.GeneratedCorpus corpus = ResidentB9WorkloadProfiles.generate(profile);

        assertEquals(128, profile.activeBarrelCountTarget());
        assertEquals(32, profile.docsPerBarrel());
        assertEquals(4096, corpus.documents().size());
    }

    @Test
    void storageProfileMetadataCoversRequiredFileFamilies() {
        final ResidentB9WorkloadProfiles.WorkloadProfile profile =
                ResidentB9WorkloadProfiles.profile(ResidentB9WorkloadProfiles.ProfileId.CLEANUP_HEAVY_STORAGE);

        assertTrue(profile.storageArtifactFamilies().contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.BARREL));
        assertTrue(profile.storageArtifactFamilies().contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.LIVE_DOCS));
        assertTrue(profile.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.DOCUMENT_KEY_INDEX));
        assertTrue(profile.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.DOCUMENT_KEY_FILTER));
        assertTrue(profile.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.LOCAL_LEXICON));
        assertTrue(profile.storageArtifactFamilies().contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.MANIFEST));
        assertTrue(profile.storageArtifactFamilies().contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.CURRENT));
        assertTrue(profile.storageArtifactFamilies().contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.TEMPORARY));
    }

    @Test
    void generatedTokensStayWithinProfileMaximumTermLength() {
        for (ResidentB9WorkloadProfiles.ProfileId profileId : ResidentB9WorkloadProfiles.ProfileId.values()) {
            final ResidentB9WorkloadProfiles.GeneratedCorpus corpus = ResidentB9WorkloadProfiles.generate(profileId);
            int maximumObservedLength = 0;
            for (DocumentInput document : corpus.documents()) {
                for (DocumentField field : document.fields()) {
                    maximumObservedLength = Math.max(maximumObservedLength, maximumTokenLength(fieldText(field)));
                }
            }
            assertTrue(maximumObservedLength <= corpus.profile().maximumTermLength(),
                    "Observed token length exceeds profile metadata for " + profileId + ": " + maximumObservedLength);
        }
    }

    private static void assertBetween(final int actual, final int minimumInclusive, final int maximumInclusive) {
        assertTrue(actual >= minimumInclusive, "Value below expected lower bound: " + actual);
        assertTrue(actual <= maximumInclusive, "Value above expected upper bound: " + actual);
    }

    private static boolean hasPrefixCapableField(final ResidentB9WorkloadProfiles.CorpusProfileFixture fixture) {
        for (ResidentB9WorkloadProfiles.FieldDefinition field : fixture.fields()) {
            if (field.prefixSearch()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPositionalCapableField(final ResidentB9WorkloadProfiles.CorpusProfileFixture fixture) {
        for (ResidentB9WorkloadProfiles.FieldDefinition field : fixture.fields()) {
            if (field.positionalSearch()) {
                return true;
            }
        }
        return false;
    }

    private static String fieldText(final DocumentInput document, final String fieldName) {
        for (DocumentField field : document.fields()) {
            if (field.fieldName().equals(fieldName)) {
                return new String(field.value(), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("Missing field: " + fieldName);
    }

    private static String fieldText(final DocumentField field) {
        return new String(field.value(), StandardCharsets.UTF_8);
    }

    private static int maximumTokenLength(final String text) {
        int maximum = 0;
        int current = 0;
        for (int index = 0; index < text.length(); index++) {
            if (Character.isWhitespace(text.charAt(index))) {
                maximum = Math.max(maximum, current);
                current = 0;
            } else {
                current++;
            }
        }
        return Math.max(maximum, current);
    }

    private static AnalyzerId analyzerId(final String name) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }

    private static AnalyzerId runtimeAnalyzerId(final List<TokenFilterDescriptor> filters) {
        return new AnalyzerProfileDescriptor(
                "g11-runtime-compatible-fixture",
                FormatTokenizerDescriptor.plainText("1", Map.of()),
                filters,
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }
}
