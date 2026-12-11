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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.PrefixScoringMode;
import org.egothor.kernel.api.query.SearchQueryDiagnosticCode;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;

/**
 * Package-private B9 corpus and workload profile catalog for resident qualification fixtures.
 *
 * <p>The catalog is intentionally not exported as public API. It defines deterministic profile
 * metadata and synthetic document inputs that later benchmark and stress slices can reuse while
 * keeping corpus construction outside measured benchmark methods. The generated data is not
 * production benchmark evidence by itself.</p>
 */
final class ResidentB9WorkloadProfiles {

    static final String BODY_FIELD = "body";
    static final String TITLE_FIELD = "title";
    static final String TAGS_FIELD = "tags";
    static final int BODY_FIELD_ID = 2;
    static final int G11_PROFILE_VERSION = 1;
    static final String G11_DEFAULT_LANGUAGE = "en-fixture";
    static final String NO_RADIXOR_ARTIFACT = "NONE";
    static final String STOPLIST_RESOURCE = "org/egothor/kernel/analysis/stoplist/small.txt";
    static final String STOPLIST_FINGERPRINT = "sha256:7fea6a464fc1687f02a45c9dcc6b2b643ce38e688d24936b343138fd997203c7";
    static final String RADIXOR_DANISH_RESOURCE = "da_dk/stemmer.gz";
    static final String RADIXOR_DANISH_FINGERPRINT_SOURCE =
            "RadixorModelLoader.fingerprintBundledResource(da_dk/stemmer.gz)";
    static final AnalyzerId ANALYZER = analyzerId("resident-b9-workload-body");
    private static final AnalyzerId KEY_HASH_ANALYZER_ID = analyzerId("resident-b9-document-key-hash");
    static final String KEY_POLICY_ID = "b9-document-key-policy-v1";
    static final String EXACT_COMMON_TERM = "b9_exact_common";
    static final String EXACT_SPARSE_TERM = "b9_exact_sparse";
    static final String EXACT_MISS_TERM = "b9_exact_miss";
    static final String NARROW_PREFIX = "b9n";
    static final String MEDIUM_PREFIX = "b9m";
    static final String BROAD_PREFIX = "b9b";

    private static final Fnv1aTermHashFunction HASH = new Fnv1aTermHashFunction();
    private static final List<FieldDefinition> STANDARD_FIELDS = List.of(
            new FieldDefinition(TITLE_FIELD, 1, ANALYZER, true, true, true),
            new FieldDefinition(BODY_FIELD, BODY_FIELD_ID, ANALYZER, true, true, true),
            new FieldDefinition(TAGS_FIELD, 4, ANALYZER, true, false, false));
    private static final List<String> EXACT_QUERY_TERMS = List.of(
            EXACT_COMMON_TERM,
            EXACT_SPARSE_TERM,
            EXACT_MISS_TERM);
    private static final List<StorageArtifactFamily> STORAGE_ARTIFACT_FAMILIES = List.of(
            StorageArtifactFamily.BARREL,
            StorageArtifactFamily.LIVE_DOCS,
            StorageArtifactFamily.DOCUMENT_KEY_INDEX,
            StorageArtifactFamily.DOCUMENT_KEY_FILTER,
            StorageArtifactFamily.LOCAL_LEXICON,
            StorageArtifactFamily.POSITIONS,
            StorageArtifactFamily.FIELD_TERM_LOOKUP,
            StorageArtifactFamily.SKIP_DIRECTORY,
            StorageArtifactFamily.MANIFEST,
            StorageArtifactFamily.CURRENT,
            StorageArtifactFamily.TEMPORARY,
            StorageArtifactFamily.STAGING_DIRECTORY_OR_ARTIFACT,
            StorageArtifactFamily.WRITE_LOCK,
            StorageArtifactFamily.SUSPICIOUS_UNKNOWN,
            StorageArtifactFamily.UNKNOWN);
    private static final List<AnalyzerProfileFixture> ANALYZER_FIXTURES = createAnalyzerFixtures();
    private static final List<WorkloadProfile> PROFILES = createProfiles();
    private static final List<CorpusProfileFixture> CORPUS_FIXTURES = createCorpusFixtures();
    private static final List<QueryProfileFixture> QUERY_FIXTURES = createQueryFixtures();
    private static final List<ScoringProfileFixture> SCORING_FIXTURES = createScoringFixtures();
    private static final List<DynamizationProfileFixture> DYNAMIZATION_FIXTURES = createDynamizationFixtures();
    private static final List<PersistentResidentProfileFixture> PERSISTENT_RESIDENT_FIXTURES =
            createPersistentResidentFixtures();
    private static final List<StorageAccountingProfileBinding> STORAGE_ACCOUNTING_BINDINGS =
            createStorageAccountingBindings();

    private ResidentB9WorkloadProfiles() {
    }

    private static AnalyzerId analyzerId(final String name) {
        return analyzerId(name, List.of());
    }

    private static AnalyzerId analyzerId(final String name, final List<TokenFilterDescriptor> filters) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                filters,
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

    static List<WorkloadProfile> allProfiles() {
        return PROFILES;
    }

    static List<AnalyzerProfileFixture> allAnalyzerFixtures() {
        return ANALYZER_FIXTURES;
    }

    static List<CorpusProfileFixture> allCorpusFixtures() {
        return CORPUS_FIXTURES;
    }

    static List<QueryProfileFixture> allQueryFixtures() {
        return QUERY_FIXTURES;
    }

    static List<ScoringProfileFixture> allScoringFixtures() {
        return SCORING_FIXTURES;
    }

    static List<DynamizationProfileFixture> allDynamizationFixtures() {
        return DYNAMIZATION_FIXTURES;
    }

    static List<PersistentResidentProfileFixture> allPersistentResidentFixtures() {
        return PERSISTENT_RESIDENT_FIXTURES;
    }

    static List<StorageAccountingProfileBinding> allStorageAccountingProfileBindings() {
        return STORAGE_ACCOUNTING_BINDINGS;
    }

    static AnalyzerProfileFixture analyzerFixture(final AnalyzerFixtureId fixtureId) {
        Objects.requireNonNull(fixtureId, "fixtureId");
        for (AnalyzerProfileFixture fixture : ANALYZER_FIXTURES) {
            if (fixture.fixtureId() == fixtureId) {
                return fixture;
            }
        }
        throw new IllegalArgumentException("Unknown G11 analyzer fixture: " + fixtureId);
    }

    static CorpusProfileFixture corpusFixture(final CorpusFixtureId fixtureId) {
        Objects.requireNonNull(fixtureId, "fixtureId");
        for (CorpusProfileFixture fixture : CORPUS_FIXTURES) {
            if (fixture.fixtureId() == fixtureId) {
                return fixture;
            }
        }
        throw new IllegalArgumentException("Unknown G11 corpus fixture: " + fixtureId);
    }

    static QueryProfileFixture queryFixture(final QueryFixtureId fixtureId) {
        Objects.requireNonNull(fixtureId, "fixtureId");
        for (QueryProfileFixture fixture : QUERY_FIXTURES) {
            if (fixture.fixtureId() == fixtureId) {
                return fixture;
            }
        }
        throw new IllegalArgumentException("Unknown G11 query fixture: " + fixtureId);
    }

    static ScoringProfileFixture scoringFixture(final ScoringFixtureId fixtureId) {
        Objects.requireNonNull(fixtureId, "fixtureId");
        for (ScoringProfileFixture fixture : SCORING_FIXTURES) {
            if (fixture.fixtureId() == fixtureId) {
                return fixture;
            }
        }
        throw new IllegalArgumentException("Unknown G11 scoring fixture: " + fixtureId);
    }

    static DynamizationProfileFixture dynamizationFixture(final DynamizationFixtureId fixtureId) {
        Objects.requireNonNull(fixtureId, "fixtureId");
        for (DynamizationProfileFixture fixture : DYNAMIZATION_FIXTURES) {
            if (fixture.fixtureId() == fixtureId) {
                return fixture;
            }
        }
        throw new IllegalArgumentException("Unknown G11 dynamization fixture: " + fixtureId);
    }

    static PersistentResidentProfileFixture persistentResidentFixture(final PersistentResidentFixtureId fixtureId) {
        Objects.requireNonNull(fixtureId, "fixtureId");
        for (PersistentResidentProfileFixture fixture : PERSISTENT_RESIDENT_FIXTURES) {
            if (fixture.fixtureId() == fixtureId) {
                return fixture;
            }
        }
        throw new IllegalArgumentException("Unknown G11 persistent resident fixture: " + fixtureId);
    }

    static WorkloadProfile profile(final ProfileId profileId) {
        Objects.requireNonNull(profileId, "profileId");
        for (WorkloadProfile profile : PROFILES) {
            if (profile.profileId() == profileId) {
                return profile;
            }
        }
        throw new IllegalArgumentException("Unknown B9 workload profile: " + profileId);
    }

    static GeneratedCorpus generate(final ProfileId profileId) {
        return generate(profile(profileId));
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    static GeneratedCorpus generate(final WorkloadProfile profile) {
        Objects.requireNonNull(profile, "profile");
        final ArrayList<DocumentInput> documents = new ArrayList<>(profile.documentCount());
        final EnumMap<PrefixSelectivity, TreeSet<String>> prefixTerms = new EnumMap<>(PrefixSelectivity.class);
        for (PrefixSelectivity selectivity : PrefixSelectivity.values()) {
            prefixTerms.put(selectivity, new TreeSet<>());
        }
        int keyedCount = 0;
        int updateCandidateCount = 0;
        int sparseDeletedCount = 0;
        int denseDeletedCount = 0;
        for (int documentIndex = 0; documentIndex < profile.documentCount(); documentIndex++) {
            final DocumentInput document = document(profile, documentIndex, prefixTerms);
            if (document.hasDocumentKey()) {
                keyedCount++;
            }
            if (isUpdateCandidate(profile, documentIndex)) {
                updateCandidateCount++;
            }
            if (isSparseDeleted(documentIndex)) {
                sparseDeletedCount++;
            }
            if (isDenseDeleted(documentIndex)) {
                denseDeletedCount++;
            }
            documents.add(document);
        }
        return new GeneratedCorpus(
                profile,
                List.copyOf(documents),
                keyedCount,
                profile.documentCount() - keyedCount,
                updateCandidateCount,
                sparseDeletedCount,
                denseDeletedCount,
                prefixCounts(prefixTerms),
                stableReport(profile, keyedCount, updateCandidateCount, sparseDeletedCount, denseDeletedCount));
    }

    private static DocumentInput document(
            final WorkloadProfile profile,
            final int documentIndex,
            final EnumMap<PrefixSelectivity, TreeSet<String>> prefixTerms) {
        final List<DocumentField> fields = List.of(
                new DocumentField(TITLE_FIELD, title(profile, documentIndex).getBytes(StandardCharsets.UTF_8)),
                new DocumentField(BODY_FIELD, body(profile, documentIndex, prefixTerms).getBytes(StandardCharsets.UTF_8)),
                new DocumentField(TAGS_FIELD, tags(profile, documentIndex).getBytes(StandardCharsets.UTF_8)));
        if (isKeyed(profile, documentIndex)) {
            return DocumentInput.withDocumentKey(externalId(profile, documentIndex), fields, documentKey(profile, documentIndex));
        }
        return DocumentInput.withDocumentMetadata(
                externalId(profile, documentIndex),
                fields,
                DocumentMetadata.utf8(externalId(profile, documentIndex)));
    }

    private static String title(final WorkloadProfile profile, final int documentIndex) {
        return profile.profileId().name().toLowerCase(Locale.ROOT)
                + " title "
                + documentIndex
                + ' '
                + term("title", profile.seed(), documentIndex, profile.termDistribution().termCardinality());
    }

    private static String body(
            final WorkloadProfile profile,
            final int documentIndex,
            final EnumMap<PrefixSelectivity, TreeSet<String>> prefixTerms) {
        final StringBuilder builder = new StringBuilder(192);
        appendToken(builder, EXACT_COMMON_TERM);
        if ((documentIndex & 7) == 0) {
            appendToken(builder, EXACT_SPARSE_TERM);
        }
        appendPrefixTerms(builder, profile, documentIndex, prefixTerms);
        final TermDistribution distribution = profile.termDistribution();
        final int cardinality = distribution.termCardinality();
        final int termsPerDocument = distribution.averageTermsPerDocument();
        for (int termIndex = 0; termIndex < termsPerDocument; termIndex++) {
            final int mixed = mix(profile.seed(), documentIndex, termIndex);
            appendToken(builder, term(distribution.modelId(), profile.seed(), mixed, cardinality));
        }
        if (isUpdateCandidate(profile, documentIndex)) {
            appendToken(builder, "b9_update_candidate");
        }
        return builder.toString();
    }

    private static void appendPrefixTerms(
            final StringBuilder builder,
            final WorkloadProfile profile,
            final int documentIndex,
            final EnumMap<PrefixSelectivity, TreeSet<String>> prefixTerms) {
        final PrefixDistribution distribution = profile.prefixDistribution();
        appendPrefixTerm(builder, prefixTerms, PrefixSelectivity.NARROW, NARROW_PREFIX,
                documentIndex % distribution.narrowTermCount());
        appendPrefixTerm(builder, prefixTerms, PrefixSelectivity.MEDIUM, MEDIUM_PREFIX,
                Math.floorMod(documentIndex * 5 + profile.seed(), distribution.mediumTermCount()));
        appendPrefixTerm(builder, prefixTerms, PrefixSelectivity.BROAD, BROAD_PREFIX,
                Math.floorMod(documentIndex * 17 + profile.seed(), distribution.broadTermCount()));
        if (distribution.duplicatesAcrossBarrels() && profile.docsPerBarrel() > 0) {
            final int barrelIndex = documentIndex / profile.docsPerBarrel();
            appendPrefixTerm(builder, prefixTerms, PrefixSelectivity.BROAD, BROAD_PREFIX, barrelIndex);
        }
    }

    private static void appendPrefixTerm(
            final StringBuilder builder,
            final EnumMap<PrefixSelectivity, TreeSet<String>> prefixTerms,
            final PrefixSelectivity selectivity,
            final String prefix,
            final int suffix) {
        final String term = prefix + padded(suffix);
        appendToken(builder, term);
        prefixTerms.get(selectivity).add(term);
    }

    private static String tags(final WorkloadProfile profile, final int documentIndex) {
        final StringBuilder builder = new StringBuilder(48);
        if (documentIndex % profile.docsPerBarrel() == 0) {
            appendToken(builder, "barrel_first");
        }
        if (isSparseDeleted(documentIndex)) {
            appendToken(builder, "delete_sparse");
        }
        if (isDenseDeleted(documentIndex)) {
            appendToken(builder, "delete_dense");
        }
        if (builder.isEmpty()) {
            appendToken(builder, "steady");
        }
        return builder.toString();
    }

    private static String externalId(final WorkloadProfile profile, final int documentIndex) {
        return profile.profileId().name().toLowerCase(Locale.ROOT) + "-doc-" + documentIndex;
    }

    private static DocumentKey documentKey(final WorkloadProfile profile, final int documentIndex) {
        final byte[] normalized = ("b9-key-" + profile.profileId().name().toLowerCase(Locale.ROOT) + '-' + documentIndex)
                .getBytes(StandardCharsets.UTF_8);
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(KEY_POLICY_ID, normalized);
        final TermHash keyHash = HASH.hash(KEY_HASH_ANALYZER_ID, preimage, 0, preimage.length);
        return DocumentKey.of(KEY_POLICY_ID, normalized, keyHash);
    }

    private static boolean isKeyed(final WorkloadProfile profile, final int documentIndex) {
        final int keyedPerThousand = profile.keyDistribution().keyedPerThousand();
        if (keyedPerThousand <= 0) {
            return false;
        }
        if (keyedPerThousand >= 1000) {
            return true;
        }
        return Math.floorMod(mix(profile.seed(), documentIndex, 11), 1000) < keyedPerThousand;
    }

    private static boolean isUpdateCandidate(final WorkloadProfile profile, final int documentIndex) {
        final int updatePerThousand = profile.mutationDistribution().updateCandidatePerThousand();
        if (updatePerThousand <= 0) {
            return false;
        }
        return Math.floorMod(mix(profile.seed(), documentIndex, 23), 1000) < updatePerThousand;
    }

    private static boolean isSparseDeleted(final int documentIndex) {
        return (documentIndex & 7) == 0;
    }

    private static boolean isDenseDeleted(final int documentIndex) {
        return (documentIndex & 1) == 0;
    }

    private static EnumMap<PrefixSelectivity, Integer> prefixCounts(
            final EnumMap<PrefixSelectivity, TreeSet<String>> prefixTerms) {
        final EnumMap<PrefixSelectivity, Integer> counts = new EnumMap<>(PrefixSelectivity.class);
        for (Map.Entry<PrefixSelectivity, TreeSet<String>> entry : prefixTerms.entrySet()) {
            counts.put(entry.getKey(), entry.getValue().size());
        }
        return counts;
    }

    private static String stableReport(
            final WorkloadProfile profile,
            final int keyedCount,
            final int updateCandidateCount,
            final int sparseDeletedCount,
            final int denseDeletedCount) {
        return "profile=" + profile.profileId() + '\n'
                + "profileVersion=" + profile.profileVersion() + '\n'
                + "scaleTier=" + profile.scaleTier() + '\n'
                + "seed=" + profile.seed() + '\n'
                + "documents=" + profile.documentCount() + '\n'
                + "activeBarrels=" + profile.activeBarrelCountTarget() + '\n'
                + "docsPerBarrel=" + profile.docsPerBarrel() + '\n'
                + "keyed=" + keyedCount + '\n'
                + "unkeyed=" + (profile.documentCount() - keyedCount) + '\n'
                + "updateCandidates=" + updateCandidateCount + '\n'
                + "sparseDeleted=" + sparseDeletedCount + '\n'
                + "denseDeleted=" + denseDeletedCount + '\n'
                + "evidenceClassification=" + profile.evidenceClassification() + '\n'
                + "setupCost=" + profile.setupCostClassification();
    }

    private static String term(
            final String modelId,
            final int seed,
            final int value,
            final int termCardinality) {
        return "b9_" + modelId + '_' + padded(Math.floorMod(value + seed, termCardinality));
    }

    private static String padded(final int value) {
        if (value < 10) {
            return "000" + value;
        }
        if (value < 100) {
            return "00" + value;
        }
        if (value < 1000) {
            return "0" + value;
        }
        return Integer.toString(value);
    }

    private static int mix(final int seed, final int documentIndex, final int salt) {
        int value = seed ^ (documentIndex * 0x45d9f3b) ^ (salt * 0x119de1f3);
        value ^= value >>> 16;
        value *= 0x7feb352d;
        value ^= value >>> 15;
        return value;
    }

    private static void appendToken(final StringBuilder builder, final String token) {
        if (!builder.isEmpty()) {
            builder.append(' ');
        }
        builder.append(token);
    }

    private static List<AnalyzerProfileFixture> createAnalyzerFixtures() {
        final TokenFilterDescriptor lowercase = TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED);
        final TokenFilterDescriptor stoplist =
                TokenFilterDescriptor.stoplist("1", AnalyzerLanguage.ENGLISH, STOPLIST_FINGERPRINT, STOPLIST_RESOURCE);
        return List.of(
                analyzerFixture(
                        AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE,
                        Optional.of(runtimeAnalyzerId(List.of(lowercase))),
                        "plain text tokenizer with lowercase normalization",
                        List.of("AnalyzerRuntimeBenchmark.lowercaseBytes",
                                "AnalyzerIngestBridgeBenchmark.compileHashOnlyExactRoute")),
                analyzerFixture(
                        AnalyzerFixtureId.PLAIN_TEXT_STOPLIST,
                        Optional.of(runtimeAnalyzerId(List.of(lowercase, stoplist))),
                        "plain text tokenizer with lowercase normalization and stoplist filtering",
                        List.of("AnalyzerRuntimeBenchmark.fullPlainTextLowercaseStoplistPipeline",
                                "AnalyzerIngestBridgeBenchmark.compileConfiguredRetentionRoute")),
                analyzerFixture(
                        AnalyzerFixtureId.PLAIN_TEXT_STOPLIST_RADIXOR,
                        Optional.empty(),
                        "plain text tokenizer with lowercase, stoplist, and Radixor same-position stemming",
                        List.of("AnalyzerRuntimeBenchmark.fullPlainTextLowercaseStoplistRadixorPipeline",
                                "AnalyzerIngestBridgeBenchmark.compileRadixorAlternativesRoute")),
                analyzerFixture(
                        AnalyzerFixtureId.SAME_POSITION_ALTERNATIVES,
                        Optional.empty(),
                        "same-position analyzer alternatives from bounded Radixor emissions",
                        List.of("AnalyzerRuntimeBenchmark.radixorAdapterStage",
                                "AnalyzerIngestBridgeBenchmark.deduplicateRepeatedSamePositionIdenticalAlternatives")),
                analyzerFixture(
                        AnalyzerFixtureId.STOPWORD_GAPS,
                        Optional.of(runtimeAnalyzerId(List.of(lowercase, stoplist))),
                        "high stopword-ratio input that preserves positional gap metadata",
                        List.of("AnalyzerRuntimeBenchmark.fullPlainTextLowercaseStoplistPipeline",
                                "AnalyzerIngestBridgeBenchmark.compileConfiguredRetentionRoute")));
    }

    private static AnalyzerProfileFixture analyzerFixture(
            final AnalyzerFixtureId fixtureId,
            final Optional<AnalyzerId> analyzerId,
            final String behaviorSummary,
            final List<String> benchmarkBindings) {
        final boolean stoplist = fixtureId != AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE;
        final boolean radixor = fixtureId == AnalyzerFixtureId.PLAIN_TEXT_STOPLIST_RADIXOR
                || fixtureId == AnalyzerFixtureId.SAME_POSITION_ALTERNATIVES;
        return new AnalyzerProfileFixture(
                fixtureId,
                G11_PROFILE_VERSION,
                ScaleTier.SMALL,
                analyzerId,
                analyzerLanguage(fixtureId),
                "PLAIN_TEXT",
                filterChain(fixtureId),
                stoplist ? STOPLIST_FINGERPRINT : NO_RADIXOR_ARTIFACT,
                stoplist ? STOPLIST_RESOURCE : NO_RADIXOR_ARTIFACT,
                radixor ? RADIXOR_DANISH_FINGERPRINT_SOURCE : NO_RADIXOR_ARTIFACT,
                radixor ? RADIXOR_DANISH_RESOURCE : NO_RADIXOR_ARTIFACT,
                radixor ? 4 : 1,
                behaviorSummary,
                List.copyOf(benchmarkBindings),
                EvidenceClassification.SOURCE_FIXTURE_ONLY);
    }

    private static String analyzerLanguage(final AnalyzerFixtureId fixtureId) {
        return switch (fixtureId) {
            case PLAIN_TEXT_STOPLIST_RADIXOR, SAME_POSITION_ALTERNATIVES -> "da";
            case PLAIN_TEXT_LOWERCASE, PLAIN_TEXT_STOPLIST, STOPWORD_GAPS -> G11_DEFAULT_LANGUAGE;
        };
    }

    private static String filterChain(final AnalyzerFixtureId fixtureId) {
        return switch (fixtureId) {
            case PLAIN_TEXT_LOWERCASE -> "LOWERCASE";
            case PLAIN_TEXT_STOPLIST -> "LOWERCASE,STOPLIST";
            case PLAIN_TEXT_STOPLIST_RADIXOR -> "LOWERCASE,STOPLIST,RADIXOR_STEM";
            case SAME_POSITION_ALTERNATIVES -> "LOWERCASE,STOPLIST,RADIXOR_STEM:SAME_POSITION";
            case STOPWORD_GAPS -> "LOWERCASE,STOPLIST:POSITION_GAPS";
        };
    }

    private static List<WorkloadProfile> createProfiles() {
        return List.of(
                profile(ProfileId.SMALL_FUNCTIONAL, 0xB9C001, 48, 4, 12, 128, 12, 32, 500, 125, 64, 4, 16, 48,
                        true, 0, "Fast smoke, correctness, and evidence-pipeline validation.",
                        Set.of(BenchmarkArea.INGEST, BenchmarkArea.EXACT_SEARCH, BenchmarkArea.DELETE_BY_KEY,
                                BenchmarkArea.UPDATE_BY_KEY)),
                profile(ProfileId.MEDIUM_RESIDENT, 0xB9C101, 4096, 16, 256, 2048, 18, 32, 250, 0, 96, 4, 64,
                        512, true, 0, "Resident exact and prefix query behavior without excessive runtime.",
                        Set.of(BenchmarkArea.INGEST, BenchmarkArea.EXACT_SEARCH, BenchmarkArea.PREFIX_QUERY)),
                profile(ProfileId.MEDIUM_PERSISTENT, 0xB9C201, 4096, 32, 128, 2048, 18, 32, 500, 0, 96, 4, 64,
                        512, true, 0, "Persistent reopen, exact search, publication, cleanup, and storage accounting.",
                        Set.of(BenchmarkArea.EXACT_SEARCH, BenchmarkArea.REOPEN, BenchmarkArea.MANIFEST_PUBLICATION,
                                BenchmarkArea.STORAGE_OVERHEAD)),
                profile(ProfileId.PREFIX_HEAVY, 0xB9C301, 6144, 24, 256, 4096, 22, 32, 250, 0, 128, 4, 96,
                        768, true, 0, "Controlled narrow, medium, broad, duplicate, and high-fan-out prefix workload.",
                        Set.of(BenchmarkArea.PREFIX_QUERY, BenchmarkArea.EXACT_SEARCH)),
                profile(ProfileId.HIGH_DELETE_UPDATE, 0xB9C401, 4096, 16, 256, 2048, 18, 32, 1000, 250, 96, 4,
                        64, 512, true, 250, "Controlled liveDocs density and update-heavy replacement workload.",
                        Set.of(BenchmarkArea.DELETE_BY_KEY, BenchmarkArea.UPDATE_BY_KEY,
                                BenchmarkArea.ADD_OR_UPDATE, BenchmarkArea.LIVE_DOCS_PUBLICATION)),
                profile(ProfileId.MANY_ACTIVE_BARRELS, 0xB9C501, 4096, 128, 32, 2048, 18, 32, 500, 0, 96, 4,
                        64, 512, true, 0, "Fan-out, resolver strategy, prefix expansion, manifest, and reopen scaling.",
                        Set.of(BenchmarkArea.EXACT_SEARCH, BenchmarkArea.PREFIX_QUERY,
                                BenchmarkArea.RESOLVER_COMPARISON, BenchmarkArea.REOPEN)),
                profile(ProfileId.MIXED_KEYED_UNKEYED, 0xB9C601, 2048, 32, 64, 1024, 16, 32, 500, 0, 64, 4, 32,
                        256, true, 125, "Mixed keyed and unkeyed resolver and add-or-update qualification.",
                        Set.of(BenchmarkArea.RESOLVER_COMPARISON, BenchmarkArea.ADD_OR_UPDATE,
                                BenchmarkArea.DELETE_BY_KEY)),
                profile(ProfileId.CLEANUP_HEAVY_STORAGE, 0xB9C701, 1024, 8, 128, 1024, 16, 32, 500, 0, 64, 4,
                        32, 128, true, 0, "Cleanup classification and deletion-cost storage profile.",
                        Set.of(BenchmarkArea.CLEANUP, BenchmarkArea.STORAGE_OVERHEAD)),
                profile(ProfileId.REOPEN_HEAVY_PERSISTENT, 0xB9C801, 4096, 64, 64, 2048, 18, 32, 500, 125, 96,
                        4, 64, 512, true, 0, "Warm-cache and cold-cache persistent reopen protocol fixture.",
                        Set.of(BenchmarkArea.REOPEN, BenchmarkArea.EXACT_SEARCH, BenchmarkArea.STORAGE_OVERHEAD)));
    }

    private static WorkloadProfile profile(
            final ProfileId profileId,
            final int seed,
            final int documentCount,
            final int activeBarrels,
            final int docsPerBarrel,
            final int termCardinality,
            final int averageTerms,
            final int maxTermLength,
            final int keyedPerThousand,
            final int deletedPerThousand,
            final int averageDocumentBytes,
            final int narrowPrefixTerms,
            final int mediumPrefixTerms,
            final int broadPrefixTerms,
            final boolean duplicatesAcrossBarrels,
            final int updateCandidatePerThousand,
            final String intendedUse,
            final Set<BenchmarkArea> benchmarkAreas) {
        return new WorkloadProfile(
                profileId,
                G11_PROFILE_VERSION,
                scaleTier(profileId),
                profileFamilies(profileId),
                EvidenceClassification.SOURCE_FIXTURE_ONLY,
                G11_DEFAULT_LANGUAGE,
                ANALYZER,
                NO_RADIXOR_ARTIFACT,
                seed,
                documentCount,
                activeBarrels,
                docsPerBarrel,
                STANDARD_FIELDS,
                "identity lowercase ASCII token assumptions; analyzer=" + ANALYZER,
                averageDocumentBytes,
                maxTermLength,
                new TermDistribution("synthetic_zipfian_stride", termCardinality, averageTerms),
                new KeyDistribution("deterministic_modulo_hash", keyedPerThousand),
                new MutationDistribution("deterministic_update_candidates", updateCandidatePerThousand),
                new LiveDocsDistribution("all-live/sparse-12.5/dense-50 matrix", deletedPerThousand),
                new PrefixDistribution(
                        NARROW_PREFIX,
                        MEDIUM_PREFIX,
                        BROAD_PREFIX,
                        narrowPrefixTerms,
                        mediumPrefixTerms,
                        broadPrefixTerms,
                        duplicatesAcrossBarrels,
                        true),
                phraseProximityDistribution(profileId),
                EXACT_QUERY_TERMS,
                expectedQuerySet(profileId),
                "TRIAL_SETUP_OR_OPERATOR_SETUP_ONLY",
                intendedUse,
                EnumSet.copyOf(benchmarkAreas),
                STORAGE_ARTIFACT_FAMILIES,
                "CODE_FIXTURE");
    }

    private static ScaleTier scaleTier(final ProfileId profileId) {
        return switch (profileId) {
            case SMALL_FUNCTIONAL -> ScaleTier.TINY;
            case MIXED_KEYED_UNKEYED, CLEANUP_HEAVY_STORAGE -> ScaleTier.SMALL;
            case MEDIUM_RESIDENT, MEDIUM_PERSISTENT, PREFIX_HEAVY, HIGH_DELETE_UPDATE,
                    REOPEN_HEAVY_PERSISTENT -> ScaleTier.MEDIUM_SOURCE;
            case MANY_ACTIVE_BARRELS -> ScaleTier.LARGER_SOURCE;
        };
    }

    private static EnumSet<ProfileFamily> profileFamilies(final ProfileId profileId) {
        final EnumSet<ProfileFamily> families = EnumSet.of(ProfileFamily.ANALYZER, ProfileFamily.CORPUS_INGEST);
        switch (profileId) {
            case SMALL_FUNCTIONAL -> {
                families.add(ProfileFamily.QUERY);
                families.add(ProfileFamily.SCORING);
            }
            case MEDIUM_RESIDENT -> {
                families.add(ProfileFamily.QUERY);
                families.add(ProfileFamily.SCORING);
            }
            case MEDIUM_PERSISTENT, CLEANUP_HEAVY_STORAGE, REOPEN_HEAVY_PERSISTENT ->
                    families.add(ProfileFamily.STORAGE_PERSISTENCE);
            case PREFIX_HEAVY -> families.add(ProfileFamily.QUERY);
            case HIGH_DELETE_UPDATE -> families.add(ProfileFamily.DYNAMIZATION);
            case MANY_ACTIVE_BARRELS -> {
                families.add(ProfileFamily.QUERY);
                families.add(ProfileFamily.DYNAMIZATION);
            }
            case MIXED_KEYED_UNKEYED -> families.add(ProfileFamily.STORAGE_PERSISTENCE);
        }
        return families;
    }

    private static PhraseProximityDistribution phraseProximityDistribution(final ProfileId profileId) {
        return switch (profileId) {
            case SMALL_FUNCTIONAL, MEDIUM_RESIDENT, MEDIUM_PERSISTENT, MANY_ACTIVE_BARRELS,
                    REOPEN_HEAVY_PERSISTENT ->
                    new PhraseProximityDistribution("light_positional_candidates", 250, 250, true, true);
            case PREFIX_HEAVY, HIGH_DELETE_UPDATE, MIXED_KEYED_UNKEYED, CLEANUP_HEAVY_STORAGE ->
                    new PhraseProximityDistribution("not_primary_axis", 0, 0, false, false);
        };
    }

    private static List<ExpectedQueryDescriptor> expectedQuerySet(final ProfileId profileId) {
        final ArrayList<ExpectedQueryDescriptor> descriptors = new ArrayList<>(5);
        descriptors.add(new ExpectedQueryDescriptor("exact-common", QueryFamily.EXACT_TERM, EXACT_COMMON_TERM,
                ExpectedHitSemantics.COUNT_ONLY));
        descriptors.add(new ExpectedQueryDescriptor("exact-sparse", QueryFamily.EXACT_TERM, EXACT_SPARSE_TERM,
                ExpectedHitSemantics.COUNT_ONLY));
        descriptors.add(new ExpectedQueryDescriptor("exact-miss", QueryFamily.EXACT_TERM, EXACT_MISS_TERM,
                ExpectedHitSemantics.COUNT_ONLY));
        if (profileId == ProfileId.PREFIX_HEAVY || profileId == ProfileId.MEDIUM_RESIDENT
                || profileId == ProfileId.MANY_ACTIVE_BARRELS) {
            descriptors.add(new ExpectedQueryDescriptor("prefix-broad", QueryFamily.PREFIX, BROAD_PREFIX,
                    ExpectedHitSemantics.COUNT_ONLY));
        }
        if (profileId == ProfileId.SMALL_FUNCTIONAL || profileId == ProfileId.MEDIUM_RESIDENT) {
            descriptors.add(new ExpectedQueryDescriptor("boolean-common-sparse", QueryFamily.BOOLEAN_EXACT,
                    EXACT_COMMON_TERM + " AND " + EXACT_SPARSE_TERM, ExpectedHitSemantics.COUNT_ONLY));
        }
        return List.copyOf(descriptors);
    }

    private static List<CorpusProfileFixture> createCorpusFixtures() {
        return List.of(
                corpusFixture(
                        CorpusFixtureId.EXACT_ONLY_SMALL,
                        ProfileId.SMALL_FUNCTIONAL,
                        AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE,
                        IngestRoute.HASH_ONLY,
                        DocumentMix.KEYED_AND_METADATA,
                        false,
                        false,
                        "small exact-only source fixture for analyzer-to-ingest boundary checks",
                        List.of("ResidentB9WorkloadProfilesTest", "AnalyzerIngestBridgeBenchmark.HashingState")),
                corpusFixture(
                        CorpusFixtureId.PREFIX_HEAVY_CANONICAL_EVIDENCE,
                        ProfileId.PREFIX_HEAVY,
                        AnalyzerFixtureId.PLAIN_TEXT_STOPLIST,
                        IngestRoute.HASH_AND_CANONICAL_EVIDENCE,
                        DocumentMix.KEYED_AND_METADATA,
                        true,
                        false,
                        "prefix-heavy fixture requiring canonical term evidence and prefix-capable fields",
                        List.of("ResidentPrefixExpansionBenchmark", "AnalyzerIngestBridgeBenchmark.RetentionState")),
                corpusFixture(
                        CorpusFixtureId.PHRASE_PROXIMITY_POSITIONAL,
                        ProfileId.MEDIUM_RESIDENT,
                        AnalyzerFixtureId.STOPWORD_GAPS,
                        IngestRoute.HASH_AND_CANONICAL_EVIDENCE,
                        DocumentMix.KEYED_AND_METADATA,
                        false,
                        true,
                        "positional fixture for phrase, proximity, stopword-gap, and repeated-term setup",
                        List.of("ResidentPhraseProximityQueryBenchmark",
                                "QueryStringPhraseProximityExecutionBenchmark")),
                corpusFixture(
                        CorpusFixtureId.MIXED_KEY_METADATA_RESULTS,
                        ProfileId.MIXED_KEYED_UNKEYED,
                        AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE,
                        IngestRoute.HASH_ONLY,
                        DocumentMix.MIXED_KEYED_UNKEYED_METADATA,
                        false,
                        false,
                        "mixed keyed, unkeyed, and metadata materialization fixture",
                        List.of("ResidentDocumentKeyLifecycleBenchmark",
                                "ResidentDocumentMetadataBenchmark")),
                corpusFixture(
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        AnalyzerFixtureId.PLAIN_TEXT_STOPLIST,
                        IngestRoute.HASH_AND_CANONICAL_EVIDENCE,
                        DocumentMix.KEYED_AND_METADATA,
                        true,
                        true,
                        "many-small-document fixture with prefix and positional capabilities",
                        List.of("ResidentAddPathBenchmark", "ResidentTankerSearchBenchmark")),
                corpusFixture(
                        CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS,
                        ProfileId.HIGH_DELETE_UPDATE,
                        AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE,
                        IngestRoute.HASH_ONLY,
                        DocumentMix.ALL_KEYED,
                        false,
                        false,
                        "delete-heavy keyed fixture for liveDocs and update-pressure setup",
                        List.of("ResidentDeleteFanOutBenchmark", "ResidentUpdateMutationBenchmark")));
    }

    private static CorpusProfileFixture corpusFixture(
            final CorpusFixtureId fixtureId,
            final ProfileId workloadProfileId,
            final AnalyzerFixtureId analyzerFixtureId,
            final IngestRoute ingestRoute,
            final DocumentMix documentMix,
            final boolean canonicalEvidenceRequired,
            final boolean positionalCapabilityRequired,
            final String behaviorSummary,
            final List<String> benchmarkBindings) {
        final WorkloadProfile workloadProfile = profile(workloadProfileId);
        return new CorpusProfileFixture(
                fixtureId,
                G11_PROFILE_VERSION,
                workloadProfile.scaleTier(),
                workloadProfileId,
                analyzerFixtureId,
                workloadProfile.documentCount(),
                workloadProfile.fields(),
                documentMix,
                canonicalEvidenceRequired,
                positionalCapabilityRequired,
                ingestRoute,
                workloadProfile.expectedQuerySet(),
                behaviorSummary,
                List.copyOf(benchmarkBindings),
                EvidenceClassification.SOURCE_FIXTURE_ONLY);
    }

    private static List<QueryProfileFixture> createQueryFixtures() {
        return List.of(
                queryFixture(
                        QueryFixtureId.EXACT_TERM,
                        QueryFamily.EXACT_TERM,
                        CorpusFixtureId.EXACT_ONLY_SMALL,
                        AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE,
                        EXACT_COMMON_TERM,
                        Set.of(QueryFieldCapability.EXACT),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.EXACT_HIT_MISS,
                        TermFrequencySemantics.EXACT_TERM_FREQUENCY,
                        DocumentFrequencySemantics.EXACT_TERM_DF,
                        Optional.empty(),
                        List.of(),
                        List.of("QueryStringExactExecutorTest", "ResidentQueryStringSearchTest")),
                queryFixture(
                        QueryFixtureId.BOOLEAN_EXACT,
                        QueryFamily.BOOLEAN_EXACT,
                        CorpusFixtureId.EXACT_ONLY_SMALL,
                        AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE,
                        EXACT_COMMON_TERM + " AND " + EXACT_SPARSE_TERM,
                        Set.of(QueryFieldCapability.EXACT),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.BOOLEAN_POSITIVE_SCORE_SUM,
                        TermFrequencySemantics.EXACT_TERM_FREQUENCY,
                        DocumentFrequencySemantics.EXACT_TERM_DF,
                        Optional.empty(),
                        List.of(),
                        List.of("QueryStringBooleanExecutionBenchmark.parseBindAndExecute",
                                "QueryStringSearchApiTest")),
                queryFixture(
                        QueryFixtureId.BOOLEAN_FILTER_AND_NEGATIVE,
                        QueryFamily.BOOLEAN_FILTER_AND_NEGATIVE,
                        CorpusFixtureId.EXACT_ONLY_SMALL,
                        AnalyzerFixtureId.PLAIN_TEXT_LOWERCASE,
                        "structured:boolean(should=" + EXACT_COMMON_TERM + ",filter=steady,mustNot="
                                + EXACT_MISS_TERM + ')',
                        Set.of(QueryFieldCapability.EXACT, QueryFieldCapability.FILTER, QueryFieldCapability.NEGATIVE),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.BOOLEAN_FILTER_ZERO_AND_NEGATIVE_EXCLUSION,
                        TermFrequencySemantics.EXACT_TERM_FREQUENCY,
                        DocumentFrequencySemantics.EXACT_TERM_DF,
                        Optional.empty(),
                        List.of(),
                        List.of("BooleanPhraseProximityScaffoldTest",
                                "QueryStringBooleanExecutionBenchmark.parseBindAndExecute")),
                queryFixture(
                        QueryFixtureId.PREFIX_INDEPENDENT,
                        QueryFamily.PREFIX,
                        CorpusFixtureId.PREFIX_HEAVY_CANONICAL_EVIDENCE,
                        AnalyzerFixtureId.PLAIN_TEXT_STOPLIST,
                        BROAD_PREFIX + '*',
                        Set.of(QueryFieldCapability.EXACT, QueryFieldCapability.PREFIX,
                                QueryFieldCapability.CANONICAL_EVIDENCE),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.PREFIX_ACCEPTED_TERMS,
                        TermFrequencySemantics.EXPANDED_TERM_FREQUENCY,
                        DocumentFrequencySemantics.PREFIX_EXPANDED_TERM_DF,
                        Optional.of(PrefixScoringMode.EXPANDED_TERMS_SCORE_INDEPENDENTLY),
                        List.of(),
                        List.of("PrefixScoringExecutorTest", "ResidentPrefixExpansionBenchmark")),
                queryFixture(
                        QueryFixtureId.PREFIX_MERGED_FREQUENCY,
                        QueryFamily.PREFIX,
                        CorpusFixtureId.PREFIX_HEAVY_CANONICAL_EVIDENCE,
                        AnalyzerFixtureId.PLAIN_TEXT_STOPLIST,
                        BROAD_PREFIX + '*',
                        Set.of(QueryFieldCapability.EXACT, QueryFieldCapability.PREFIX,
                                QueryFieldCapability.CANONICAL_EVIDENCE),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.PREFIX_ACCEPTED_TERMS,
                        TermFrequencySemantics.MERGED_PREFIX_FREQUENCY,
                        DocumentFrequencySemantics.PREFIX_ESTIMATED_UNION_DF,
                        Optional.of(PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES),
                        List.of(SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_ESTIMATED.name()),
                        List.of("PrefixScoringExecutorTest", "ResidentPrefixExpansionBenchmark")),
                queryFixture(
                        QueryFixtureId.PHRASE,
                        QueryFamily.PHRASE,
                        CorpusFixtureId.PHRASE_PROXIMITY_POSITIONAL,
                        AnalyzerFixtureId.STOPWORD_GAPS,
                        '"' + EXACT_COMMON_TERM + ' ' + EXACT_SPARSE_TERM + '"',
                        Set.of(QueryFieldCapability.EXACT, QueryFieldCapability.POSITIONAL,
                                QueryFieldCapability.SCORING_STATISTICS),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.PHRASE_ACTUAL_MATCH_COUNT_TF,
                        TermFrequencySemantics.ACTUAL_VERIFIED_MATCH_COUNT,
                        DocumentFrequencySemantics.PHRASE_PROXIMITY_ESTIMATED_VIRTUAL_DF,
                        Optional.empty(),
                        List.of(SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED.name()),
                        List.of("QueryStringPhraseProximityExecutionBenchmark.parseBindVerifyAndExecute",
                                "ResidentPhraseProximityQueryBenchmark")),
                queryFixture(
                        QueryFixtureId.PROXIMITY,
                        QueryFamily.PROXIMITY,
                        CorpusFixtureId.PHRASE_PROXIMITY_POSITIONAL,
                        AnalyzerFixtureId.STOPWORD_GAPS,
                        '"' + EXACT_COMMON_TERM + ' ' + EXACT_SPARSE_TERM + "\"~3",
                        Set.of(QueryFieldCapability.EXACT, QueryFieldCapability.POSITIONAL,
                                QueryFieldCapability.SCORING_STATISTICS),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.PROXIMITY_ACTUAL_MATCH_COUNT_TF,
                        TermFrequencySemantics.ACTUAL_VERIFIED_MATCH_COUNT,
                        DocumentFrequencySemantics.PHRASE_PROXIMITY_ESTIMATED_VIRTUAL_DF,
                        Optional.empty(),
                        List.of(SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED.name()),
                        List.of("QueryStringPhraseProximityExecutionBenchmark.parseBindVerifyAndExecute",
                                "ResidentPhraseProximityQueryBenchmark")),
                queryFixture(
                        QueryFixtureId.MIXED_EXACT_PREFIX_PHRASE,
                        QueryFamily.MIXED_EXACT_PREFIX_PHRASE,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        AnalyzerFixtureId.PLAIN_TEXT_STOPLIST,
                        EXACT_COMMON_TERM + " AND " + BROAD_PREFIX + "* AND \"" + EXACT_COMMON_TERM + ' '
                                + EXACT_SPARSE_TERM + '"',
                        Set.of(QueryFieldCapability.EXACT, QueryFieldCapability.PREFIX, QueryFieldCapability.POSITIONAL,
                                QueryFieldCapability.CANONICAL_EVIDENCE, QueryFieldCapability.SCORING_STATISTICS),
                        ExpectedHitSemantics.STABLE_SCORE_ORDER,
                        QueryMatchSemantics.MIXED_MATCH_STATE_AND_SCORE_SUM,
                        TermFrequencySemantics.MIXED_QUERY_FREQUENCY,
                        DocumentFrequencySemantics.MIXED_EXACT_PREFIX_PHRASE_DF,
                        Optional.of(PrefixScoringMode.MERGE_EXPANDED_TERM_FREQUENCIES),
                        List.of(SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_ESTIMATED.name(),
                                SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_ESTIMATED.name()),
                        List.of("QueryStringPhraseProximityExecutionBenchmark.parseBindVerifyAndExecute",
                                "G9ScoringSourceBenchmark.scoreVirtualTermBatch")),
                queryFixture(
                        QueryFixtureId.DIAGNOSTIC_FAILURE_PATHS,
                        QueryFamily.DIAGNOSTIC_FAILURE_PATH,
                        CorpusFixtureId.PHRASE_PROXIMITY_POSITIONAL,
                        AnalyzerFixtureId.STOPWORD_GAPS,
                        "diagnostic:invalid-score-and-estimated-df",
                        Set.of(QueryFieldCapability.EXACT, QueryFieldCapability.PREFIX, QueryFieldCapability.POSITIONAL,
                                QueryFieldCapability.SCORING_STATISTICS),
                        ExpectedHitSemantics.COUNT_ONLY,
                        QueryMatchSemantics.DIAGNOSTIC_FAIL_CLOSED,
                        TermFrequencySemantics.DIAGNOSTIC_PATH,
                        DocumentFrequencySemantics.ESTIMATED_OR_UNAVAILABLE_DF,
                        Optional.empty(),
                        List.of(SearchQueryDiagnosticCode.SCORING_STATISTICS_INVALID.name(),
                                SearchQueryDiagnosticCode.PREFIX_MERGED_FREQUENCY_DF_UNAVAILABLE.name(),
                                SearchQueryDiagnosticCode.PHRASE_PROXIMITY_VIRTUAL_DF_UNAVAILABLE.name()),
                        List.of("G9ScoringSourceBenchmark.scoreAwareTopNInvalidScoreCounters",
                                "QueryStringPhraseProximityExecutionBenchmark.parseBindVerifyAndExecute")));
    }

    private static QueryProfileFixture queryFixture(
            final QueryFixtureId fixtureId,
            final QueryFamily queryFamily,
            final CorpusFixtureId corpusFixtureId,
            final AnalyzerFixtureId analyzerFixtureId,
            final String queryDescriptor,
            final Set<QueryFieldCapability> requiredFieldCapabilities,
            final ExpectedHitSemantics hitSemantics,
            final QueryMatchSemantics matchSemantics,
            final TermFrequencySemantics termFrequencySemantics,
            final DocumentFrequencySemantics documentFrequencySemantics,
            final Optional<PrefixScoringMode> prefixScoringMode,
            final List<String> expectedDiagnosticCodes,
            final List<String> benchmarkBindings) {
        final CorpusProfileFixture corpusFixture = corpusFixture(corpusFixtureId);
        return new QueryProfileFixture(
                fixtureId,
                G11_PROFILE_VERSION,
                corpusFixture.scaleTier(),
                queryFamily,
                corpusFixtureId,
                analyzerFixtureId,
                queryDescriptor,
                requiredFieldCapabilities,
                hitSemantics,
                matchSemantics,
                termFrequencySemantics,
                documentFrequencySemantics,
                prefixScoringMode,
                expectedDiagnosticCodes,
                BenchmarkSetupLevel.TRIAL_SETUP_BOUND_SOURCE_FIXTURE,
                AllocationProfile.END_TO_END_QUERY_SOURCE_FIXTURE,
                StorageAccessMode.IN_MEMORY_NO_MMAP,
                benchmarkBindings,
                EvidenceClassification.SOURCE_FIXTURE_ONLY);
    }

    private static List<ScoringProfileFixture> createScoringFixtures() {
        return List.of(
                scoringFixture(
                        ScoringFixtureId.BM25_DEFAULT,
                        ScoringModel.BM25,
                        "ScoringOptions.defaults(): k1=1.2,b=0.75; negative RSJ IDF allowed",
                        true,
                        InvalidScoreBehavior.NAN_DROPPED_INFINITY_COMPARABLE_DIAGNOSED,
                        DocumentFrequencySemantics.EXACT_TERM_DF,
                        QueryFixtureId.EXACT_TERM,
                        List.of("G9ScoringSourceBenchmark.prepareExactTermScorer",
                                "G9ScoringSourceBenchmark.scorePreparedExactBatch")),
                scoringFixture(
                        ScoringFixtureId.TF_IDF_SIMPLE,
                        ScoringModel.TF_IDF,
                        "ScoringOptions.tfIdf(): score=(1+log(tf))*log(N/df)",
                        false,
                        InvalidScoreBehavior.NAN_DROPPED_INFINITY_COMPARABLE_DIAGNOSED,
                        DocumentFrequencySemantics.EXACT_TERM_DF,
                        QueryFixtureId.EXACT_TERM,
                        List.of("G9ScoringSourceBenchmark.prepareExactTermScorer",
                                "G9ScoringSourceBenchmark.scorePreparedExactBatch")),
                scoringFixture(
                        ScoringFixtureId.SCORE_AWARE_TOP_N,
                        ScoringModel.BM25,
                        "ScoreAwareTopNCollector score-desc ordering with deterministic technical tie-breaks",
                        true,
                        InvalidScoreBehavior.NAN_DROPPED_INFINITY_COMPARABLE_DIAGNOSED,
                        DocumentFrequencySemantics.MIXED_EXACT_PREFIX_PHRASE_DF,
                        QueryFixtureId.MIXED_EXACT_PREFIX_PHRASE,
                        List.of("G9ScoringSourceBenchmark.scoreAwareTopNOfferAndCopy",
                                "ScoreAwareTopNCollectorTest")),
                scoringFixture(
                        ScoringFixtureId.INVALID_SCORE_DIAGNOSTICS,
                        ScoringModel.BM25,
                        "Diagnostic source fixture for invalid statistics, NaN drop, and bounded Infinity reporting",
                        true,
                        InvalidScoreBehavior.NAN_DROPPED_INFINITY_COMPARABLE_DIAGNOSED,
                        DocumentFrequencySemantics.ESTIMATED_OR_UNAVAILABLE_DF,
                        QueryFixtureId.DIAGNOSTIC_FAILURE_PATHS,
                        List.of("G9ScoringSourceBenchmark.scoreAwareTopNInvalidScoreCounters",
                                "ScoreAwareTopNCollectorTest")));
    }

    private static ScoringProfileFixture scoringFixture(
            final ScoringFixtureId fixtureId,
            final ScoringModel scoringModel,
            final String scoringParameterSource,
            final boolean fieldLengthRequired,
            final InvalidScoreBehavior invalidScoreBehavior,
            final DocumentFrequencySemantics documentFrequencySemantics,
            final QueryFixtureId primaryQueryFixtureId,
            final List<String> benchmarkBindings) {
        final QueryProfileFixture queryFixture = queryFixture(primaryQueryFixtureId);
        return new ScoringProfileFixture(
                fixtureId,
                G11_PROFILE_VERSION,
                queryFixture.scaleTier(),
                scoringModel,
                scoringParameterSource,
                "double",
                fieldLengthRequired,
                invalidScoreBehavior,
                documentFrequencySemantics,
                primaryQueryFixtureId,
                queryFixture.corpusFixtureId(),
                BenchmarkSetupLevel.TRIAL_SETUP_BOUND_SOURCE_FIXTURE,
                AllocationProfile.SCALAR_SCORING_SOURCE_FIXTURE,
                StorageAccessMode.IN_MEMORY_NO_MMAP,
                benchmarkBindings,
                EvidenceClassification.SOURCE_FIXTURE_ONLY);
    }

    private static List<DynamizationProfileFixture> createDynamizationFixtures() {
        return List.of(
                dynamizationFixture(
                        DynamizationFixtureId.MANY_SMALL_BARRELS_TIERED_K_WAY,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.TIERED_K_WAY),
                        Optional.of(ResidentDynamizationTrigger.ON_ACTIVE_BARREL_COUNT_THRESHOLD),
                        "enabled=true,strategy=TIERED_K_WAY,k=4,maxTargetGroups=2,maxSourceBarrels=8",
                        "profile target 128 active barrels; G10 source benchmark parameterizes smaller 8/32 shapes",
                        "all-live many-small-barrel source fixture",
                        ExpectedPlanShape.MERGE_K_COMPATIBLE_BARRELS,
                        ExpectedPublicationBehavior.SOURCE_FIXTURE_SINGLE_GENERATION_MAINTENANCE,
                        List.of(ResidentReorganizationReason.TIERED_STRATUM_OVER_LIMIT.name(),
                                ResidentReorganizationPlanStatus.VALID_READ_ONLY_PLAN.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "planTieredKWay",
                                BenchmarkSetupLevel.TRIAL_SETUP_BOUND_SOURCE_FIXTURE,
                                "activeBarrelCount=8/32,k=4",
                                "read-only tiered plan generation",
                                AllocationProfile.CONTROL_PLANE_PLANNING_SOURCE_FIXTURE,
                                StorageAccessMode.IN_MEMORY_NO_MMAP,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentDynamizationPlannerTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.DELETE_HEAVY_BUDGETED_STRATIFIED,
                        ProfileId.HIGH_DELETE_UPDATE,
                        CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED),
                        Optional.of(ResidentDynamizationTrigger.ON_DELETE_RATIO_THRESHOLD),
                        "enabled=true,strategy=BUDGETED_STRATIFIED,deleteRatioThreshold=0.25,rewriteBudget=bounded",
                        "delete-heavy keyed barrels with sparse and dense liveDocs candidate sets",
                        "delete-heavy source fixture; no production write-amplification claim",
                        ExpectedPlanShape.COMPACT_DELETE_HEAVY_BARREL,
                        ExpectedPublicationBehavior.SOURCE_FIXTURE_SINGLE_GENERATION_MAINTENANCE,
                        List.of(ResidentReorganizationReason.DELETE_RATIO_OVER_THRESHOLD.name(),
                                ResidentReorganizationReason.REWRITE_BUDGET_AVAILABLE.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "planBudgetedStratified",
                                BenchmarkSetupLevel.TRIAL_SETUP_BOUND_SOURCE_FIXTURE,
                                "deleteRatio=0.50,rewriteBudget=bounded",
                                "read-only budgeted plan generation",
                                AllocationProfile.CONTROL_PLANE_PLANNING_SOURCE_FIXTURE,
                                StorageAccessMode.IN_MEMORY_NO_MMAP,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentDynamizationPlannerTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.TRIGGER_DISABLED,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Optional.empty(),
                        Optional.of(ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE),
                        "enabled=false",
                        "manual trigger shape with policy disabled",
                        "not applicable",
                        ExpectedPlanShape.NO_ACTION,
                        ExpectedPublicationBehavior.NO_PUBLICATION_EXPECTED,
                        List.of(ResidentDynamizationTriggerResultStatus.DISABLED.name(),
                                ResidentDynamizationTriggerExecutionStatus.NOT_EXECUTED.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "triggerDisabledManualPath",
                                BenchmarkSetupLevel.TRIAL_SETUP_BOUND_SOURCE_FIXTURE,
                                "trigger=ON_MANUAL_REORGANIZE,enabled=false",
                                "disabled trigger diagnostics",
                                AllocationProfile.CONTROL_PLANE_PLANNING_SOURCE_FIXTURE,
                                StorageAccessMode.IN_MEMORY_NO_MMAP,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentDynamizationLifecycleTriggerTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.TRIGGER_ENABLED_ADD,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.TIERED_K_WAY),
                        Optional.of(ResidentDynamizationTrigger.ON_NEW_BARREL),
                        "enabled=true,afterAdd=true,strategy=TIERED_K_WAY,k=2/4,boundedSourceBarrels",
                        "post-publication new-barrel lifecycle trigger; pre-publication hook remains deferred",
                        "all-live many-small-barrel source fixture",
                        ExpectedPlanShape.MERGE_K_COMPATIBLE_BARRELS,
                        ExpectedPublicationBehavior.PRIMARY_THEN_OPTIONAL_MAINTENANCE_GENERATION,
                        List.of(ResidentDynamizationTriggerResultStatus.EXECUTED.name(),
                                ResidentDynamizationTriggerExecutionStatus.PUBLISHED.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "triggerTieredAfterNewBarrelPublication",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "trigger=ON_NEW_BARREL,k=2/4",
                                "lifecycle trigger plus G10c execution",
                                AllocationProfile.INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_PUBLICATION_SOURCE,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentDynamizationLifecycleTriggerTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.TRIGGER_ENABLED_DELETE,
                        ProfileId.HIGH_DELETE_UPDATE,
                        CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED),
                        Optional.of(ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET),
                        "enabled=true,afterDelete=true,strategy=BUDGETED_STRATIFIED,deleteRatioThreshold=0.25",
                        "delete publication followed by optional maintenance compaction",
                        "delete-heavy source fixture",
                        ExpectedPlanShape.COMPACT_DELETE_HEAVY_BARREL,
                        ExpectedPublicationBehavior.PRIMARY_THEN_OPTIONAL_MAINTENANCE_GENERATION,
                        List.of(ResidentDynamizationTriggerResultStatus.EXECUTED.name(),
                                ResidentDynamizationTriggerExecutionStatus.PUBLISHED.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "triggerBudgetedAfterDeletePublication",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "trigger=ON_DELETED_DOCUMENT_SET,deleteRatio>=threshold",
                                "delete lifecycle trigger plus G10c compaction",
                                AllocationProfile.INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_PUBLICATION_SOURCE,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentDynamizationLifecycleTriggerTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.TRIGGER_ENABLED_UPDATE,
                        ProfileId.HIGH_DELETE_UPDATE,
                        CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED),
                        Optional.of(ResidentDynamizationTrigger.ON_UPDATED_DOCUMENT_SET),
                        "enabled=true,afterUpdate=true,strategy=BUDGETED_STRATIFIED,boundedSourceBarrels",
                        "update delete+add lifecycle trigger; recursive maintenance trigger suppressed",
                        "delete-heavy keyed update candidate source fixture",
                        ExpectedPlanShape.COMPACT_OR_RETAIN_AFTER_UPDATE,
                        ExpectedPublicationBehavior.PRIMARY_THEN_OPTIONAL_MAINTENANCE_GENERATION,
                        List.of(ResidentDynamizationTriggerResultStatus.EXECUTED.name(),
                                ResidentDynamizationTriggerResultStatus.NO_ACTION.name()),
                        List.of(benchmarkBinding(
                                "ResidentDynamizationLifecycleTriggerTest",
                                "updateTriggerRunsOnceAfterMixedMutationPublication",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "trigger=ON_UPDATED_DOCUMENT_SET,delete+add source shape",
                                "update lifecycle trigger correctness source fixture; no JMH measured method",
                                AllocationProfile.INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_PUBLICATION_SOURCE,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentDynamizationLifecycleTriggerTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.MANUAL_REORGANIZATION,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.TIERED_K_WAY),
                        Optional.of(ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE),
                        "manual/internal trigger seam,strategy selectable,bounded policy",
                        "manual control-plane trigger source fixture; public manual API remains deferred",
                        "all-live many-small-barrel source fixture",
                        ExpectedPlanShape.MERGE_K_COMPATIBLE_BARRELS,
                        ExpectedPublicationBehavior.SOURCE_FIXTURE_SINGLE_GENERATION_MAINTENANCE,
                        List.of(ResidentDynamizationTriggerResultStatus.EXECUTED.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "triggerManualExecution",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "trigger=ON_MANUAL_REORGANIZE",
                                "manual trigger plus G10c execution",
                                AllocationProfile.INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_PUBLICATION_SOURCE,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentDynamizationLifecycleTriggerTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.MULTI_TARGET_REORGANIZATION,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.TIERED_K_WAY),
                        Optional.of(ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE),
                        "multiTarget=true,maxTargetGroups=2,k=2",
                        "two compatible merge groups built before one manifest publication",
                        "all-live many-small-barrel source fixture",
                        ExpectedPlanShape.MULTI_TARGET_MERGE_GROUPS,
                        ExpectedPublicationBehavior.SOURCE_FIXTURE_SINGLE_GENERATION_MAINTENANCE,
                        List.of(ResidentReorganizationExecutionStatus.PUBLISHED.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "executeMultiTargetMergePlan",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "targetGroups=2,k=2",
                                "G10c multi-target single-generation publication",
                                AllocationProfile.INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_PUBLICATION_SOURCE,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentTankerKernelTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.STALE_BASE_REJECTION,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.TIERED_K_WAY),
                        Optional.of(ResidentDynamizationTrigger.ON_MANUAL_REORGANIZE),
                        "baseManifestGeneration intentionally stale",
                        "stale-base rejection diagnostics; no logical publication",
                        "not applicable",
                        ExpectedPlanShape.REJECT_STALE_BASE,
                        ExpectedPublicationBehavior.NO_PUBLICATION_EXPECTED,
                        List.of(ResidentDynamizationTriggerResultStatus.REJECTED.name(),
                                ResidentDynamizationTriggerExecutionStatus.NOT_EXECUTED.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "executeStaleBaseRejection",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "baseManifestGeneration=stale",
                                "G10c stale-base rejection path",
                                AllocationProfile.CONTROL_PLANE_PLANNING_SOURCE_FIXTURE,
                                StorageAccessMode.IN_MEMORY_NO_MMAP,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentTankerKernelTest")))),
                dynamizationFixture(
                        DynamizationFixtureId.COMPACT_ZERO_LIVE_RETIREMENT,
                        ProfileId.HIGH_DELETE_UPDATE,
                        CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS,
                        Optional.of(ResidentDynamizationStrategyFamily.BUDGETED_STRATIFIED),
                        Optional.of(ResidentDynamizationTrigger.ON_DELETED_DOCUMENT_SET),
                        "deleteRatio=1.0,compactZeroLive=true,source-retirement fixture",
                        "zero-live source barrel retirement shape; deleted evidence is not emitted",
                        "all documents deleted in selected source",
                        ExpectedPlanShape.COMPACT_ZERO_LIVE_RETIREMENT,
                        ExpectedPublicationBehavior.SOURCE_FIXTURE_SINGLE_GENERATION_MAINTENANCE,
                        List.of(ResidentReorganizationReason.DELETE_RATIO_OVER_THRESHOLD.name(),
                                ResidentReorganizationExecutionStatus.PUBLISHED.name()),
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "executeDeleteHeavyCompaction",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "deleteRatio=1.0,liveDocs=0",
                                "G10c delete-heavy compaction source fixture",
                                AllocationProfile.INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_PUBLICATION_SOURCE,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentTankerKernelTest")))));
    }

    private static DynamizationProfileFixture dynamizationFixture(
            final DynamizationFixtureId fixtureId,
            final ProfileId workloadProfileId,
            final CorpusFixtureId corpusFixtureId,
            final Optional<ResidentDynamizationStrategyFamily> strategyFamily,
            final Optional<ResidentDynamizationTrigger> trigger,
            final String policyConfigurationSummary,
            final String activeBarrelShape,
            final String deletePressureDescriptor,
            final ExpectedPlanShape expectedPlanShape,
            final ExpectedPublicationBehavior expectedPublicationBehavior,
            final List<String> expectedDiagnostics,
            final List<BenchmarkBinding> benchmarkBindings) {
        final WorkloadProfile workloadProfile = profile(workloadProfileId);
        return new DynamizationProfileFixture(
                fixtureId,
                G11_PROFILE_VERSION,
                workloadProfile.scaleTier(),
                workloadProfileId,
                corpusFixtureId,
                strategyFamily,
                trigger,
                policyConfigurationSummary,
                activeBarrelShape,
                deletePressureDescriptor,
                expectedPlanShape,
                expectedPublicationBehavior,
                expectedDiagnostics,
                benchmarkBindings,
                EvidenceClassification.SOURCE_FIXTURE_ONLY);
    }

    private static List<PersistentResidentProfileFixture> createPersistentResidentFixtures() {
        return List.of(
                persistentResidentFixture(
                        PersistentResidentFixtureId.PERSISTENT_REOPEN_WARM_SOURCE,
                        ProfileId.REOPEN_HEAVY_PERSISTENT,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.LOCAL_LEXICON, StorageArtifactFamily.POSITIONS,
                                StorageArtifactFamily.FIELD_TERM_LOOKUP, StorageArtifactFamily.SKIP_DIRECTORY,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        Set.of(PersistentValidationSurface.MANIFEST_REOPEN, PersistentValidationSurface.BARREL_REOPEN,
                                PersistentValidationSurface.LIVE_DOCS_REOPEN),
                        "warm reopened heap-reader source fixture; no cold-cache protocol",
                        List.of(benchmarkBinding(
                                "ResidentPersistentReopenBenchmark",
                                "openPersistentManyBarrels",
                                BenchmarkSetupLevel.TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE,
                                "barrels=single/many,cache=warm-page-cache-source",
                                "persistent reopen source fixture",
                                AllocationProfile.PERSISTENT_REOPEN_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_WARM_REOPEN_HEAP_READERS,
                                CacheStateClass.WARM_PAGE_CACHE_SOURCE_FIXTURE,
                                List.of("ResidentPersistentOpenTest")))),
                persistentResidentFixture(
                        PersistentResidentFixtureId.PERSISTENT_REORGANIZATION_REOPEN,
                        ProfileId.MANY_ACTIVE_BARRELS,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.LOCAL_LEXICON,
                                StorageArtifactFamily.POSITIONS, StorageArtifactFamily.FIELD_TERM_LOOKUP,
                                StorageArtifactFamily.SKIP_DIRECTORY, StorageArtifactFamily.MANIFEST,
                                StorageArtifactFamily.CURRENT),
                        Set.of(PersistentValidationSurface.MANIFEST_REOPEN, PersistentValidationSurface.BARREL_REOPEN,
                                PersistentValidationSurface.REORGANIZATION_REOPEN_EQUIVALENCE),
                        "warm reopen after G10c reorganization source fixture",
                        List.of(benchmarkBinding(
                                "ResidentG10DynamizationBenchmark",
                                "executeMultiTargetMergePlan",
                                BenchmarkSetupLevel.INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
                                "reorganizedIndex=reopenValidationOutsideMeasuredMethod",
                                "reorganization publication source fixture",
                                AllocationProfile.INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_PUBLICATION_SOURCE,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentTankerKernelTest", "ResidentPersistentOpenTest")))),
                persistentResidentFixture(
                        PersistentResidentFixtureId.CLEANUP_OBSOLETE_FILES_SOURCE,
                        ProfileId.CLEANUP_HEAVY_STORAGE,
                        CorpusFixtureId.MIXED_KEY_METADATA_RESULTS,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.LOCAL_LEXICON, StorageArtifactFamily.POSITIONS,
                                StorageArtifactFamily.FIELD_TERM_LOOKUP, StorageArtifactFamily.SKIP_DIRECTORY,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT,
                                StorageArtifactFamily.TEMPORARY, StorageArtifactFamily.STAGING_DIRECTORY_OR_ARTIFACT,
                                StorageArtifactFamily.WRITE_LOCK, StorageArtifactFamily.UNKNOWN,
                                StorageArtifactFamily.SUSPICIOUS_UNKNOWN),
                        Set.of(PersistentValidationSurface.CLEANUP_CLASSIFICATION,
                                PersistentValidationSurface.OBSOLETE_FILE_RETENTION),
                        "cleanup classification source fixture; cleanup is maintenance, not commit",
                        List.of(benchmarkBinding(
                                "ResidentPersistentCleanupBenchmark",
                                "dryRunCleanupClassification",
                                BenchmarkSetupLevel.TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE,
                                "obsoleteFiles=true,mode=dryRun/delete",
                                "cleanup file classification source fixture",
                                AllocationProfile.CLEANUP_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_CLEANUP_FILESYSTEM_SOURCE,
                                CacheStateClass.FILESYSTEM_SOURCE_FIXTURE,
                                List.of("ResidentPersistentManifestPublicationTest")))),
                persistentResidentFixture(
                        PersistentResidentFixtureId.MATERIALIZATION_METADATA_SOURCE,
                        ProfileId.MIXED_KEYED_UNKEYED,
                        CorpusFixtureId.MIXED_KEY_METADATA_RESULTS,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.MANIFEST,
                                StorageArtifactFamily.CURRENT),
                        Set.of(PersistentValidationSurface.METADATA_MATERIALIZATION,
                                PersistentValidationSurface.SEARCH_TRAVERSAL_BOUNDARY),
                        "DocumentMetadata materialization source fixture after top-N boundary",
                        List.of(benchmarkBinding(
                                "ResidentDocumentMetadataBenchmark",
                                "resultMaterializationCost",
                                BenchmarkSetupLevel.TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE,
                                "metadataBytes=bounded,resultTopN=profile",
                                "metadata materialization source fixture",
                                AllocationProfile.MATERIALIZATION_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_WARM_REOPEN_HEAP_READERS,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentTankerKernelTest", "ResidentQueryStringSearchTest")))),
                persistentResidentFixture(
                        PersistentResidentFixtureId.DOCUMENT_KEY_LOOKUP_SOURCE,
                        ProfileId.MIXED_KEYED_UNKEYED,
                        CorpusFixtureId.MIXED_KEY_METADATA_RESULTS,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        Set.of(PersistentValidationSurface.DOCUMENT_KEY_LOOKUP,
                                PersistentValidationSurface.LIVE_DOCS_REOPEN),
                        "document-key lookup/update/delete source fixture over mixed keyed/unkeyed barrels",
                        List.of(benchmarkBinding(
                                "ResidentDocumentKeyLifecycleBenchmark",
                                "resolveMixedKeyedAndUnkeyedBarrels",
                                BenchmarkSetupLevel.TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE,
                                "keyedRatio=mixed,barrels=profile",
                                "document-key resolver source fixture",
                                AllocationProfile.PERSISTENT_REOPEN_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_WARM_REOPEN_HEAP_READERS,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentTankerKernelTest")))),
                persistentResidentFixture(
                        PersistentResidentFixtureId.SCORING_STATISTICS_REOPEN_SOURCE,
                        ProfileId.MEDIUM_PERSISTENT,
                        CorpusFixtureId.MANY_SMALL_DOCUMENTS,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        Set.of(PersistentValidationSurface.SCORING_STATISTICS_REOPEN,
                                PersistentValidationSurface.BARREL_REOPEN),
                        "G9 SCORING_STATISTICS reopen source fixture; statistics live in barrel evidence",
                        List.of(benchmarkBinding(
                                "ResidentPersistentExactSearchBenchmark",
                                "publicPersistentSearchCurrentSnapshot",
                                BenchmarkSetupLevel.TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE,
                                "scoringStatistics=present,cache=warm",
                                "persistent exact/scoring source fixture",
                                AllocationProfile.PERSISTENT_REOPEN_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_WARM_REOPEN_HEAP_READERS,
                                CacheStateClass.WARM_PAGE_CACHE_SOURCE_FIXTURE,
                                List.of("ResidentQueryExecutionAdapterTest", "ResidentPersistentOpenTest")))),
                persistentResidentFixture(
                        PersistentResidentFixtureId.LOCAL_LEXICON_REOPEN_SOURCE,
                        ProfileId.PREFIX_HEAVY,
                        CorpusFixtureId.PREFIX_HEAVY_CANONICAL_EVIDENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LOCAL_LEXICON,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        Set.of(PersistentValidationSurface.LOCAL_LEXICON_REOPEN,
                                PersistentValidationSurface.PREFIX_QUERY_REOPEN),
                        "mandatory and lazy local lexicon reopen source fixture",
                        List.of(benchmarkBinding(
                                "ResidentPrefixExpansionBenchmark",
                                "mandatoryLocalLexiconCursorPath",
                                BenchmarkSetupLevel.TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE,
                                "lexicon=mandatory/lazy,prefixSelectivity=broad",
                                "persistent local lexicon source fixture",
                                AllocationProfile.PERSISTENT_REOPEN_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_WARM_REOPEN_HEAP_READERS,
                                CacheStateClass.WARM_IN_JVM_SOURCE_FIXTURE,
                                List.of("ResidentPrefixExpansionPlannerTest", "ResidentPersistentOpenTest")))),
                persistentResidentFixture(
                        PersistentResidentFixtureId.POSITIONAL_EVIDENCE_REOPEN_SOURCE,
                        ProfileId.MEDIUM_RESIDENT,
                        CorpusFixtureId.PHRASE_PROXIMITY_POSITIONAL,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.POSITIONS,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        Set.of(PersistentValidationSurface.POSITIONAL_EVIDENCE_REOPEN,
                                PersistentValidationSurface.PHRASE_PROXIMITY_REOPEN),
                        "G5 .gdbpos reopen source fixture for phrase/proximity query evidence",
                        List.of(benchmarkBinding(
                                "ResidentPhraseProximityQueryBenchmark",
                                "reopenedPersistentPhraseProximitySearch",
                                BenchmarkSetupLevel.TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE,
                                "positions=.gdbpos,phraseProximity=true",
                                "persistent positional evidence source fixture",
                                AllocationProfile.PERSISTENT_REOPEN_SOURCE_FIXTURE,
                                StorageAccessMode.PERSISTENT_WARM_REOPEN_HEAP_READERS,
                                CacheStateClass.WARM_PAGE_CACHE_SOURCE_FIXTURE,
                                List.of("ResidentQueryStringSearchTest", "ResidentPersistentOpenTest")))));
    }

    private static List<StorageAccountingProfileBinding> createStorageAccountingBindings() {
        return List.of(
                storageAccountingBinding(
                        ProfileId.MEDIUM_PERSISTENT.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.LOCAL_LEXICON, StorageArtifactFamily.POSITIONS,
                                StorageArtifactFamily.FIELD_TERM_LOOKUP, StorageArtifactFamily.SKIP_DIRECTORY,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        "profile-root:medium-persistent",
                        "medium persistent source fixture for storage accounting totals"),
                storageAccountingBinding(
                        ProfileId.CLEANUP_HEAVY_STORAGE.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.LOCAL_LEXICON, StorageArtifactFamily.POSITIONS,
                                StorageArtifactFamily.FIELD_TERM_LOOKUP, StorageArtifactFamily.SKIP_DIRECTORY,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT,
                                StorageArtifactFamily.TEMPORARY, StorageArtifactFamily.STAGING_DIRECTORY_OR_ARTIFACT,
                                StorageArtifactFamily.WRITE_LOCK, StorageArtifactFamily.UNKNOWN,
                                StorageArtifactFamily.SUSPICIOUS_UNKNOWN),
                        "profile-root:cleanup-heavy",
                        "cleanup-heavy source fixture with active, retained, obsolete, temporary, and unknown files"),
                storageAccountingBinding(
                        ProfileId.REOPEN_HEAVY_PERSISTENT.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.LOCAL_LEXICON,
                                StorageArtifactFamily.POSITIONS, StorageArtifactFamily.FIELD_TERM_LOOKUP,
                                StorageArtifactFamily.SKIP_DIRECTORY, StorageArtifactFamily.MANIFEST,
                                StorageArtifactFamily.CURRENT),
                        "profile-root:reopen-heavy",
                        "reopen-heavy persistent source fixture for warm reopen storage accounting"),
                storageAccountingBinding(
                        ProfileId.MANY_ACTIVE_BARRELS.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.LOCAL_LEXICON,
                                StorageArtifactFamily.POSITIONS, StorageArtifactFamily.MANIFEST,
                                StorageArtifactFamily.CURRENT),
                        "profile-root:many-active-barrels",
                        "many-active-barrel source fixture without forced merge behavior"),
                storageAccountingBinding(
                        CorpusFixtureId.DELETE_HEAVY_KEYED_DOCUMENTS.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        "corpus-root:delete-heavy-keyed-documents",
                        "delete-heavy keyed document source fixture for liveDocs and key-family accounting"),
                storageAccountingBinding(
                        ProfileId.MIXED_KEYED_UNKEYED.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        "profile-root:mixed-keyed-unkeyed",
                        "mixed keyed and unkeyed source fixture for resolver storage accounting"),
                storageAccountingBinding(
                        PersistentResidentFixtureId.POSITIONAL_EVIDENCE_REOPEN_SOURCE.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.POSITIONS,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        "persistent-fixture-root:positional-evidence-reopen",
                        "positional evidence reopen source fixture for .gdbpos accounting"),
                storageAccountingBinding(
                        PersistentResidentFixtureId.LOCAL_LEXICON_REOPEN_SOURCE.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LOCAL_LEXICON,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        "persistent-fixture-root:local-lexicon-reopen",
                        "local lexicon reopen source fixture for .gdblx accounting"),
                storageAccountingBinding(
                        PersistentResidentFixtureId.SCORING_STATISTICS_REOPEN_SOURCE.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        "persistent-fixture-root:scoring-statistics-reopen",
                        "scoring statistics reopen source fixture with statistics in barrel evidence"),
                storageAccountingBinding(
                        PersistentResidentFixtureId.DOCUMENT_KEY_LOOKUP_SOURCE.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.LIVE_DOCS,
                                StorageArtifactFamily.DOCUMENT_KEY_INDEX, StorageArtifactFamily.DOCUMENT_KEY_FILTER,
                                StorageArtifactFamily.MANIFEST, StorageArtifactFamily.CURRENT),
                        "persistent-fixture-root:document-key-lookup",
                        "document-key lookup source fixture for .gdbdk and .gdbkf accounting"),
                storageAccountingBinding(
                        PersistentResidentFixtureId.MATERIALIZATION_METADATA_SOURCE.name(),
                        ProfileFamily.STORAGE_PERSISTENCE,
                        Set.of(StorageArtifactFamily.BARREL, StorageArtifactFamily.MANIFEST,
                                StorageArtifactFamily.CURRENT),
                        "persistent-fixture-root:materialization-metadata",
                        "metadata materialization source fixture for barrel and manifest accounting"));
    }

    private static StorageAccountingProfileBinding storageAccountingBinding(
            final String profileId,
            final ProfileFamily profileFamily,
            final Set<StorageArtifactFamily> expectedStorageArtifactFamilies,
            final String storageRootClassificationContext,
            final String generatedFixtureDescription) {
        return new StorageAccountingProfileBinding(
                profileId,
                G11_PROFILE_VERSION,
                profileFamily,
                EvidenceClassification.SOURCE_FIXTURE_ONLY,
                storageRootClassificationContext,
                generatedFixtureDescription,
                expectedStorageArtifactFamilies,
                "SOURCE_ONLY_PROFILE_BOUND_STORAGE_FIXTURE",
                false);
    }

    private static PersistentResidentProfileFixture persistentResidentFixture(
            final PersistentResidentFixtureId fixtureId,
            final ProfileId workloadProfileId,
            final CorpusFixtureId corpusFixtureId,
            final Set<StorageArtifactFamily> storageArtifactFamilies,
            final Set<PersistentValidationSurface> validationSurfaces,
            final String sourceClassification,
            final List<BenchmarkBinding> benchmarkBindings) {
        final WorkloadProfile workloadProfile = profile(workloadProfileId);
        return new PersistentResidentProfileFixture(
                fixtureId,
                G11_PROFILE_VERSION,
                workloadProfile.scaleTier(),
                workloadProfileId,
                corpusFixtureId,
                storageArtifactFamilies,
                validationSurfaces,
                sourceClassification,
                benchmarkBindings,
                EvidenceClassification.SOURCE_FIXTURE_ONLY);
    }

    private static BenchmarkBinding benchmarkBinding(
            final String className,
            final String methodName,
            final BenchmarkSetupLevel setupLevel,
            final String parameterShape,
            final String measuredOperation,
            final AllocationProfile allocationProfile,
            final StorageAccessMode storageAccessMode,
            final CacheStateClass cacheStateClass,
            final List<String> correctnessGuards) {
        return new BenchmarkBinding(
                className,
                methodName,
                setupLevel,
                parameterShape,
                measuredOperation,
                allocationProfile,
                storageAccessMode,
                cacheStateClass,
                correctnessGuards,
                EvidenceClassification.SOURCE_FIXTURE_ONLY);
    }

    enum ProfileId {
        SMALL_FUNCTIONAL,
        MEDIUM_RESIDENT,
        MEDIUM_PERSISTENT,
        PREFIX_HEAVY,
        HIGH_DELETE_UPDATE,
        MANY_ACTIVE_BARRELS,
        MIXED_KEYED_UNKEYED,
        CLEANUP_HEAVY_STORAGE,
        REOPEN_HEAVY_PERSISTENT
    }

    enum AnalyzerFixtureId {
        PLAIN_TEXT_LOWERCASE,
        PLAIN_TEXT_STOPLIST,
        PLAIN_TEXT_STOPLIST_RADIXOR,
        SAME_POSITION_ALTERNATIVES,
        STOPWORD_GAPS
    }

    enum CorpusFixtureId {
        EXACT_ONLY_SMALL,
        PREFIX_HEAVY_CANONICAL_EVIDENCE,
        PHRASE_PROXIMITY_POSITIONAL,
        MIXED_KEY_METADATA_RESULTS,
        MANY_SMALL_DOCUMENTS,
        DELETE_HEAVY_KEYED_DOCUMENTS
    }

    enum QueryFixtureId {
        EXACT_TERM,
        BOOLEAN_EXACT,
        BOOLEAN_FILTER_AND_NEGATIVE,
        PREFIX_INDEPENDENT,
        PREFIX_MERGED_FREQUENCY,
        PHRASE,
        PROXIMITY,
        MIXED_EXACT_PREFIX_PHRASE,
        DIAGNOSTIC_FAILURE_PATHS
    }

    enum ScoringFixtureId {
        BM25_DEFAULT,
        TF_IDF_SIMPLE,
        SCORE_AWARE_TOP_N,
        INVALID_SCORE_DIAGNOSTICS
    }

    enum DynamizationFixtureId {
        MANY_SMALL_BARRELS_TIERED_K_WAY,
        DELETE_HEAVY_BUDGETED_STRATIFIED,
        TRIGGER_DISABLED,
        TRIGGER_ENABLED_ADD,
        TRIGGER_ENABLED_DELETE,
        TRIGGER_ENABLED_UPDATE,
        MANUAL_REORGANIZATION,
        MULTI_TARGET_REORGANIZATION,
        STALE_BASE_REJECTION,
        COMPACT_ZERO_LIVE_RETIREMENT
    }

    enum PersistentResidentFixtureId {
        PERSISTENT_REOPEN_WARM_SOURCE,
        PERSISTENT_REORGANIZATION_REOPEN,
        CLEANUP_OBSOLETE_FILES_SOURCE,
        MATERIALIZATION_METADATA_SOURCE,
        DOCUMENT_KEY_LOOKUP_SOURCE,
        SCORING_STATISTICS_REOPEN_SOURCE,
        LOCAL_LEXICON_REOPEN_SOURCE,
        POSITIONAL_EVIDENCE_REOPEN_SOURCE
    }

    enum ScaleTier {
        TINY,
        SMALL,
        MEDIUM_SOURCE,
        LARGER_SOURCE
    }

    enum ProfileFamily {
        ANALYZER,
        CORPUS_INGEST,
        QUERY,
        SCORING,
        DYNAMIZATION,
        STORAGE_PERSISTENCE
    }

    enum EvidenceClassification {
        SOURCE_FIXTURE_ONLY,
        MILESTONE_EVIDENCE_ONLY,
        B9_PRODUCTION_EVIDENCE_REQUIRED_LATER
    }

    enum QueryFamily {
        EXACT_TERM,
        BOOLEAN_EXACT,
        BOOLEAN_FILTER_AND_NEGATIVE,
        PREFIX,
        PHRASE,
        PROXIMITY,
        MIXED_EXACT_PREFIX_PHRASE,
        DIAGNOSTIC_FAILURE_PATH
    }

    enum ExpectedHitSemantics {
        DEFERRED_TO_G11C,
        COUNT_ONLY,
        STABLE_DOCUMENT_KEYS,
        STABLE_SCORE_ORDER
    }

    enum QueryFieldCapability {
        EXACT,
        PREFIX,
        POSITIONAL,
        FILTER,
        NEGATIVE,
        CANONICAL_EVIDENCE,
        SCORING_STATISTICS
    }

    enum QueryMatchSemantics {
        EXACT_HIT_MISS,
        BOOLEAN_POSITIVE_SCORE_SUM,
        BOOLEAN_FILTER_ZERO_AND_NEGATIVE_EXCLUSION,
        PREFIX_ACCEPTED_TERMS,
        PHRASE_ACTUAL_MATCH_COUNT_TF,
        PROXIMITY_ACTUAL_MATCH_COUNT_TF,
        MIXED_MATCH_STATE_AND_SCORE_SUM,
        DIAGNOSTIC_FAIL_CLOSED
    }

    enum TermFrequencySemantics {
        EXACT_TERM_FREQUENCY,
        EXPANDED_TERM_FREQUENCY,
        MERGED_PREFIX_FREQUENCY,
        ACTUAL_VERIFIED_MATCH_COUNT,
        MIXED_QUERY_FREQUENCY,
        DIAGNOSTIC_PATH
    }

    enum DocumentFrequencySemantics {
        EXACT_TERM_DF,
        PREFIX_EXPANDED_TERM_DF,
        PREFIX_ESTIMATED_UNION_DF,
        PHRASE_PROXIMITY_ESTIMATED_VIRTUAL_DF,
        MIXED_EXACT_PREFIX_PHRASE_DF,
        ESTIMATED_OR_UNAVAILABLE_DF
    }

    enum InvalidScoreBehavior {
        NAN_DROPPED_INFINITY_COMPARABLE_DIAGNOSED
    }

    enum BenchmarkSetupLevel {
        TRIAL_SETUP_BOUND_SOURCE_FIXTURE,
        INVOCATION_SETUP_MUTABLE_SOURCE_FIXTURE,
        TRIAL_SETUP_PERSISTENT_SOURCE_FIXTURE
    }

    enum AllocationProfile {
        END_TO_END_QUERY_SOURCE_FIXTURE,
        SCALAR_SCORING_SOURCE_FIXTURE,
        CONTROL_PLANE_PLANNING_SOURCE_FIXTURE,
        INVOCATION_SCOPED_MUTATION_SOURCE_FIXTURE,
        PERSISTENT_REOPEN_SOURCE_FIXTURE,
        CLEANUP_SOURCE_FIXTURE,
        MATERIALIZATION_SOURCE_FIXTURE
    }

    enum StorageAccessMode {
        IN_MEMORY_NO_MMAP,
        PERSISTENT_WARM_REOPEN_HEAP_READERS,
        PERSISTENT_PUBLICATION_SOURCE,
        PERSISTENT_CLEANUP_FILESYSTEM_SOURCE
    }

    enum CacheStateClass {
        WARM_IN_JVM_SOURCE_FIXTURE,
        WARM_PAGE_CACHE_SOURCE_FIXTURE,
        FILESYSTEM_SOURCE_FIXTURE
    }

    enum ExpectedPlanShape {
        NO_ACTION,
        MERGE_K_COMPATIBLE_BARRELS,
        COMPACT_DELETE_HEAVY_BARREL,
        COMPACT_OR_RETAIN_AFTER_UPDATE,
        MULTI_TARGET_MERGE_GROUPS,
        REJECT_STALE_BASE,
        COMPACT_ZERO_LIVE_RETIREMENT
    }

    enum ExpectedPublicationBehavior {
        NO_PUBLICATION_EXPECTED,
        SOURCE_FIXTURE_SINGLE_GENERATION_MAINTENANCE,
        PRIMARY_THEN_OPTIONAL_MAINTENANCE_GENERATION
    }

    enum PersistentValidationSurface {
        MANIFEST_REOPEN,
        BARREL_REOPEN,
        LIVE_DOCS_REOPEN,
        DOCUMENT_KEY_LOOKUP,
        METADATA_MATERIALIZATION,
        SEARCH_TRAVERSAL_BOUNDARY,
        SCORING_STATISTICS_REOPEN,
        LOCAL_LEXICON_REOPEN,
        PREFIX_QUERY_REOPEN,
        POSITIONAL_EVIDENCE_REOPEN,
        PHRASE_PROXIMITY_REOPEN,
        CLEANUP_CLASSIFICATION,
        OBSOLETE_FILE_RETENTION,
        REORGANIZATION_REOPEN_EQUIVALENCE
    }

    enum IngestRoute {
        HASH_ONLY,
        HASH_AND_CANONICAL_EVIDENCE
    }

    enum DocumentMix {
        ALL_KEYED,
        KEYED_AND_METADATA,
        MIXED_KEYED_UNKEYED_METADATA
    }

    enum PrefixSelectivity {
        NARROW,
        MEDIUM,
        BROAD
    }

    enum BenchmarkArea {
        INGEST,
        EXACT_SEARCH,
        PREFIX_QUERY,
        DELETE_BY_KEY,
        UPDATE_BY_KEY,
        ADD_OR_UPDATE,
        RESOLVER_COMPARISON,
        MANIFEST_PUBLICATION,
        LIVE_DOCS_PUBLICATION,
        REOPEN,
        CLEANUP,
        STORAGE_OVERHEAD
    }

    enum StorageArtifactFamily {
        BARREL(".gdbb"),
        LIVE_DOCS(".gdbld"),
        DOCUMENT_KEY_INDEX(".gdbdk"),
        DOCUMENT_KEY_FILTER(".gdbkf"),
        LOCAL_LEXICON(".gdblx"),
        POSITIONS(".gdbpos"),
        FIELD_TERM_LOOKUP(".gdbftk"),
        SKIP_DIRECTORY(".gdbsk*"),
        MANIFEST(".gdbm"),
        CURRENT("CURRENT"),
        TEMPORARY(".tmp"),
        STAGING_DIRECTORY_OR_ARTIFACT(".stage-*"),
        WRITE_LOCK("WRITE.lock"),
        SUSPICIOUS_UNKNOWN("*.gdb*"),
        UNKNOWN("*");

        private final String filePattern;

        StorageArtifactFamily(final String filePattern) {
            this.filePattern = filePattern;
        }

        String filePattern() {
            return this.filePattern;
        }
    }

    record AnalyzerProfileFixture(
            AnalyzerFixtureId fixtureId,
            int profileVersion,
            ScaleTier scaleTier,
            Optional<AnalyzerId> analyzerId,
            String language,
            String tokenizerKind,
            String filterChain,
            String stoplistFingerprintSource,
            String stoplistResource,
            String radixorFingerprintSource,
            String radixorResource,
            int maxAlternatives,
            String expectedAnalyzerBehavior,
            List<String> benchmarkBindings,
            EvidenceClassification evidenceClassification) {

        AnalyzerProfileFixture {
            Objects.requireNonNull(fixtureId, "fixtureId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(scaleTier, "scaleTier");
            analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
            language = requireNonBlank(language, "language");
            tokenizerKind = requireNonBlank(tokenizerKind, "tokenizerKind");
            filterChain = requireNonBlank(filterChain, "filterChain");
            stoplistFingerprintSource = requireNonBlank(stoplistFingerprintSource, "stoplistFingerprintSource");
            stoplistResource = requireNonBlank(stoplistResource, "stoplistResource");
            radixorFingerprintSource = requireNonBlank(radixorFingerprintSource, "radixorFingerprintSource");
            radixorResource = requireNonBlank(radixorResource, "radixorResource");
            if (maxAlternatives <= 0) {
                throw new IllegalArgumentException("maxAlternatives must be positive: " + maxAlternatives);
            }
            expectedAnalyzerBehavior = requireNonBlank(expectedAnalyzerBehavior, "expectedAnalyzerBehavior");
            benchmarkBindings = List.copyOf(benchmarkBindings);
            if (benchmarkBindings.isEmpty()) {
                throw new IllegalArgumentException("benchmarkBindings must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
        }
    }

    record CorpusProfileFixture(
            CorpusFixtureId fixtureId,
            int profileVersion,
            ScaleTier scaleTier,
            ProfileId workloadProfileId,
            AnalyzerFixtureId analyzerFixtureId,
            int documentCount,
            List<FieldDefinition> fields,
            DocumentMix documentMix,
            boolean canonicalEvidenceRequired,
            boolean positionalCapabilityRequired,
            IngestRoute ingestRoute,
            List<ExpectedQueryDescriptor> expectedQuerySet,
            String expectedCorpusBehavior,
            List<String> benchmarkBindings,
            EvidenceClassification evidenceClassification) {

        CorpusProfileFixture {
            Objects.requireNonNull(fixtureId, "fixtureId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(scaleTier, "scaleTier");
            Objects.requireNonNull(workloadProfileId, "workloadProfileId");
            Objects.requireNonNull(analyzerFixtureId, "analyzerFixtureId");
            if (documentCount <= 0) {
                throw new IllegalArgumentException("documentCount must be positive: " + documentCount);
            }
            fields = List.copyOf(fields);
            if (fields.isEmpty()) {
                throw new IllegalArgumentException("fields must not be empty.");
            }
            Objects.requireNonNull(documentMix, "documentMix");
            Objects.requireNonNull(ingestRoute, "ingestRoute");
            expectedQuerySet = List.copyOf(expectedQuerySet);
            if (expectedQuerySet.isEmpty()) {
                throw new IllegalArgumentException("expectedQuerySet must not be empty.");
            }
            expectedCorpusBehavior = requireNonBlank(expectedCorpusBehavior, "expectedCorpusBehavior");
            benchmarkBindings = List.copyOf(benchmarkBindings);
            if (benchmarkBindings.isEmpty()) {
                throw new IllegalArgumentException("benchmarkBindings must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
        }
    }

    record QueryProfileFixture(
            QueryFixtureId fixtureId,
            int profileVersion,
            ScaleTier scaleTier,
            QueryFamily queryFamily,
            CorpusFixtureId corpusFixtureId,
            AnalyzerFixtureId analyzerFixtureId,
            String queryDescriptor,
            Set<QueryFieldCapability> requiredFieldCapabilities,
            ExpectedHitSemantics hitSemantics,
            QueryMatchSemantics matchSemantics,
            TermFrequencySemantics termFrequencySemantics,
            DocumentFrequencySemantics documentFrequencySemantics,
            Optional<PrefixScoringMode> prefixScoringMode,
            List<String> expectedDiagnosticCodes,
            BenchmarkSetupLevel setupLevel,
            AllocationProfile allocationProfile,
            StorageAccessMode storageAccessMode,
            List<String> benchmarkBindings,
            EvidenceClassification evidenceClassification) {

        QueryProfileFixture {
            Objects.requireNonNull(fixtureId, "fixtureId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(scaleTier, "scaleTier");
            Objects.requireNonNull(queryFamily, "queryFamily");
            Objects.requireNonNull(corpusFixtureId, "corpusFixtureId");
            Objects.requireNonNull(analyzerFixtureId, "analyzerFixtureId");
            queryDescriptor = requireNonBlank(queryDescriptor, "queryDescriptor");
            requiredFieldCapabilities = Set.copyOf(requiredFieldCapabilities);
            if (requiredFieldCapabilities.isEmpty()) {
                throw new IllegalArgumentException("requiredFieldCapabilities must not be empty.");
            }
            Objects.requireNonNull(hitSemantics, "hitSemantics");
            if (hitSemantics == ExpectedHitSemantics.DEFERRED_TO_G11C) {
                throw new IllegalArgumentException("G11c query fixtures must not be deferred.");
            }
            Objects.requireNonNull(matchSemantics, "matchSemantics");
            Objects.requireNonNull(termFrequencySemantics, "termFrequencySemantics");
            Objects.requireNonNull(documentFrequencySemantics, "documentFrequencySemantics");
            prefixScoringMode = Objects.requireNonNull(prefixScoringMode, "prefixScoringMode");
            expectedDiagnosticCodes = copyNonBlankList(expectedDiagnosticCodes, "expectedDiagnosticCodes");
            Objects.requireNonNull(setupLevel, "setupLevel");
            Objects.requireNonNull(allocationProfile, "allocationProfile");
            Objects.requireNonNull(storageAccessMode, "storageAccessMode");
            benchmarkBindings = copyNonBlankList(benchmarkBindings, "benchmarkBindings");
            if (benchmarkBindings.isEmpty()) {
                throw new IllegalArgumentException("benchmarkBindings must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            if (evidenceClassification == EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER) {
                throw new IllegalArgumentException("G11c query fixtures are not production evidence.");
            }
        }
    }

    record ScoringProfileFixture(
            ScoringFixtureId fixtureId,
            int profileVersion,
            ScaleTier scaleTier,
            ScoringModel scoringModel,
            String scoringParameterSource,
            String expectedScoreType,
            boolean fieldLengthRequired,
            InvalidScoreBehavior invalidScoreBehavior,
            DocumentFrequencySemantics documentFrequencySemantics,
            QueryFixtureId primaryQueryFixtureId,
            CorpusFixtureId corpusFixtureId,
            BenchmarkSetupLevel setupLevel,
            AllocationProfile allocationProfile,
            StorageAccessMode storageAccessMode,
            List<String> benchmarkBindings,
            EvidenceClassification evidenceClassification) {

        ScoringProfileFixture {
            Objects.requireNonNull(fixtureId, "fixtureId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(scaleTier, "scaleTier");
            Objects.requireNonNull(scoringModel, "scoringModel");
            scoringParameterSource = requireNonBlank(scoringParameterSource, "scoringParameterSource");
            expectedScoreType = requireNonBlank(expectedScoreType, "expectedScoreType");
            Objects.requireNonNull(invalidScoreBehavior, "invalidScoreBehavior");
            Objects.requireNonNull(documentFrequencySemantics, "documentFrequencySemantics");
            Objects.requireNonNull(primaryQueryFixtureId, "primaryQueryFixtureId");
            Objects.requireNonNull(corpusFixtureId, "corpusFixtureId");
            Objects.requireNonNull(setupLevel, "setupLevel");
            Objects.requireNonNull(allocationProfile, "allocationProfile");
            Objects.requireNonNull(storageAccessMode, "storageAccessMode");
            benchmarkBindings = copyNonBlankList(benchmarkBindings, "benchmarkBindings");
            if (benchmarkBindings.isEmpty()) {
                throw new IllegalArgumentException("benchmarkBindings must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            if (evidenceClassification == EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER) {
                throw new IllegalArgumentException("G11c scoring fixtures are not production evidence.");
            }
        }
    }

    record DynamizationProfileFixture(
            DynamizationFixtureId fixtureId,
            int profileVersion,
            ScaleTier scaleTier,
            ProfileId workloadProfileId,
            CorpusFixtureId corpusFixtureId,
            Optional<ResidentDynamizationStrategyFamily> strategyFamily,
            Optional<ResidentDynamizationTrigger> trigger,
            String policyConfigurationSummary,
            String activeBarrelShape,
            String deletePressureDescriptor,
            ExpectedPlanShape expectedPlanShape,
            ExpectedPublicationBehavior expectedPublicationBehavior,
            List<String> expectedDiagnostics,
            List<BenchmarkBinding> benchmarkBindings,
            EvidenceClassification evidenceClassification) {

        DynamizationProfileFixture {
            Objects.requireNonNull(fixtureId, "fixtureId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(scaleTier, "scaleTier");
            Objects.requireNonNull(workloadProfileId, "workloadProfileId");
            Objects.requireNonNull(corpusFixtureId, "corpusFixtureId");
            strategyFamily = Objects.requireNonNull(strategyFamily, "strategyFamily");
            trigger = Objects.requireNonNull(trigger, "trigger");
            policyConfigurationSummary = requireNonBlank(policyConfigurationSummary, "policyConfigurationSummary");
            activeBarrelShape = requireNonBlank(activeBarrelShape, "activeBarrelShape");
            deletePressureDescriptor = requireNonBlank(deletePressureDescriptor, "deletePressureDescriptor");
            Objects.requireNonNull(expectedPlanShape, "expectedPlanShape");
            Objects.requireNonNull(expectedPublicationBehavior, "expectedPublicationBehavior");
            expectedDiagnostics = copyNonBlankList(expectedDiagnostics, "expectedDiagnostics");
            if (expectedDiagnostics.isEmpty()) {
                throw new IllegalArgumentException("expectedDiagnostics must not be empty.");
            }
            benchmarkBindings = List.copyOf(benchmarkBindings);
            if (benchmarkBindings.isEmpty()) {
                throw new IllegalArgumentException("benchmarkBindings must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            if (evidenceClassification == EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER) {
                throw new IllegalArgumentException("G11d dynamization fixtures are not production evidence.");
            }
        }
    }

    record PersistentResidentProfileFixture(
            PersistentResidentFixtureId fixtureId,
            int profileVersion,
            ScaleTier scaleTier,
            ProfileId workloadProfileId,
            CorpusFixtureId corpusFixtureId,
            Set<StorageArtifactFamily> storageArtifactFamilies,
            Set<PersistentValidationSurface> validationSurfaces,
            String sourceClassification,
            List<BenchmarkBinding> benchmarkBindings,
            EvidenceClassification evidenceClassification) {

        PersistentResidentProfileFixture {
            Objects.requireNonNull(fixtureId, "fixtureId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(scaleTier, "scaleTier");
            Objects.requireNonNull(workloadProfileId, "workloadProfileId");
            Objects.requireNonNull(corpusFixtureId, "corpusFixtureId");
            storageArtifactFamilies = Set.copyOf(storageArtifactFamilies);
            if (storageArtifactFamilies.isEmpty()) {
                throw new IllegalArgumentException("storageArtifactFamilies must not be empty.");
            }
            validationSurfaces = Set.copyOf(validationSurfaces);
            if (validationSurfaces.isEmpty()) {
                throw new IllegalArgumentException("validationSurfaces must not be empty.");
            }
            sourceClassification = requireNonBlank(sourceClassification, "sourceClassification");
            benchmarkBindings = List.copyOf(benchmarkBindings);
            if (benchmarkBindings.isEmpty()) {
                throw new IllegalArgumentException("benchmarkBindings must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            if (evidenceClassification == EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER) {
                throw new IllegalArgumentException("G11d persistent fixtures are not production evidence.");
            }
        }
    }

    record StorageAccountingProfileBinding(
            String profileId,
            int profileVersion,
            ProfileFamily profileFamily,
            EvidenceClassification evidenceClassification,
            String storageRootClassificationContext,
            String generatedFixtureDescription,
            Set<StorageArtifactFamily> expectedStorageArtifactFamilies,
            String fixtureClassification,
            boolean productionEvidenceClaim) {

        StorageAccountingProfileBinding {
            profileId = requireNonBlank(profileId, "profileId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(profileFamily, "profileFamily");
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            if (evidenceClassification == EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER) {
                throw new IllegalArgumentException("Storage accounting profile bindings are not production evidence.");
            }
            storageRootClassificationContext =
                    requireNonBlank(storageRootClassificationContext, "storageRootClassificationContext");
            generatedFixtureDescription = requireNonBlank(generatedFixtureDescription, "generatedFixtureDescription");
            expectedStorageArtifactFamilies = Set.copyOf(expectedStorageArtifactFamilies);
            if (expectedStorageArtifactFamilies.isEmpty()) {
                throw new IllegalArgumentException("expectedStorageArtifactFamilies must not be empty.");
            }
            fixtureClassification = requireNonBlank(fixtureClassification, "fixtureClassification");
            if (productionEvidenceClaim) {
                throw new IllegalArgumentException("B9h2 storage accounting bindings must not claim production evidence.");
            }
        }
    }

    record BenchmarkBinding(
            String className,
            String methodName,
            BenchmarkSetupLevel setupLevel,
            String parameterShape,
            String measuredOperation,
            AllocationProfile allocationProfile,
            StorageAccessMode storageAccessMode,
            CacheStateClass cacheStateClass,
            List<String> correctnessGuards,
            EvidenceClassification evidenceClassification) {

        BenchmarkBinding {
            className = requireNonBlank(className, "className");
            methodName = requireNonBlank(methodName, "methodName");
            Objects.requireNonNull(setupLevel, "setupLevel");
            parameterShape = requireNonBlank(parameterShape, "parameterShape");
            measuredOperation = requireNonBlank(measuredOperation, "measuredOperation");
            Objects.requireNonNull(allocationProfile, "allocationProfile");
            Objects.requireNonNull(storageAccessMode, "storageAccessMode");
            Objects.requireNonNull(cacheStateClass, "cacheStateClass");
            correctnessGuards = copyNonBlankList(correctnessGuards, "correctnessGuards");
            if (correctnessGuards.isEmpty()) {
                throw new IllegalArgumentException("correctnessGuards must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            if (evidenceClassification == EvidenceClassification.B9_PRODUCTION_EVIDENCE_REQUIRED_LATER) {
                throw new IllegalArgumentException("G11d benchmark bindings are not production evidence.");
            }
        }

        String qualifiedName() {
            return this.className + '.' + this.methodName;
        }
    }

    record FieldDefinition(
            String fieldName,
            int fieldId,
            AnalyzerId analyzerId,
            boolean exactSearch,
            boolean prefixSearch,
            boolean positionalSearch) {

        FieldDefinition {
            Objects.requireNonNull(fieldName, "fieldName");
            Objects.requireNonNull(analyzerId, "analyzerId");
        }
    }

    record TermDistribution(String modelId, int termCardinality, int averageTermsPerDocument) {

        TermDistribution {
            Objects.requireNonNull(modelId, "modelId");
            if (termCardinality <= 0) {
                throw new IllegalArgumentException("termCardinality must be positive: " + termCardinality);
            }
            if (averageTermsPerDocument <= 0) {
                throw new IllegalArgumentException(
                        "averageTermsPerDocument must be positive: " + averageTermsPerDocument);
            }
        }
    }

    record KeyDistribution(String modelId, int keyedPerThousand) {

        KeyDistribution {
            Objects.requireNonNull(modelId, "modelId");
            checkPerThousand(keyedPerThousand, "keyedPerThousand");
        }
    }

    record MutationDistribution(String modelId, int updateCandidatePerThousand) {

        MutationDistribution {
            Objects.requireNonNull(modelId, "modelId");
            checkPerThousand(updateCandidatePerThousand, "updateCandidatePerThousand");
        }
    }

    record LiveDocsDistribution(String modelId, int deletedPerThousand) {

        LiveDocsDistribution {
            Objects.requireNonNull(modelId, "modelId");
            checkPerThousand(deletedPerThousand, "deletedPerThousand");
        }
    }

    record PrefixDistribution(
            String narrowPrefix,
            String mediumPrefix,
            String broadPrefix,
            int narrowTermCount,
            int mediumTermCount,
            int broadTermCount,
            boolean duplicatesAcrossBarrels,
            boolean acceptedTermDiagnosticsSuitable) {

        PrefixDistribution {
            Objects.requireNonNull(narrowPrefix, "narrowPrefix");
            Objects.requireNonNull(mediumPrefix, "mediumPrefix");
            Objects.requireNonNull(broadPrefix, "broadPrefix");
            if (narrowTermCount <= 0 || mediumTermCount <= 0 || broadTermCount <= 0) {
                throw new IllegalArgumentException("Prefix term counts must be positive.");
            }
            if (narrowTermCount >= mediumTermCount || mediumTermCount >= broadTermCount) {
                throw new IllegalArgumentException("Prefix selectivity must increase from narrow to broad.");
            }
        }
    }

    record PhraseProximityDistribution(
            String modelId,
            int phraseCandidatePerThousand,
            int proximityCandidatePerThousand,
            boolean stopwordGapSuitable,
            boolean samePositionAlternativeSuitable) {

        PhraseProximityDistribution {
            Objects.requireNonNull(modelId, "modelId");
            checkPerThousand(phraseCandidatePerThousand, "phraseCandidatePerThousand");
            checkPerThousand(proximityCandidatePerThousand, "proximityCandidatePerThousand");
        }
    }

    record ExpectedQueryDescriptor(
            String queryId,
            QueryFamily queryFamily,
            String queryText,
            ExpectedHitSemantics hitSemantics) {

        ExpectedQueryDescriptor {
            Objects.requireNonNull(queryId, "queryId");
            Objects.requireNonNull(queryFamily, "queryFamily");
            Objects.requireNonNull(queryText, "queryText");
            Objects.requireNonNull(hitSemantics, "hitSemantics");
            if (queryId.isBlank()) {
                throw new IllegalArgumentException("queryId must not be blank.");
            }
            if (queryText.isBlank()) {
                throw new IllegalArgumentException("queryText must not be blank.");
            }
        }
    }

    record WorkloadProfile(
            ProfileId profileId,
            int profileVersion,
            ScaleTier scaleTier,
            Set<ProfileFamily> profileFamilies,
            EvidenceClassification evidenceClassification,
            String language,
            AnalyzerId analyzerDescriptorFingerprint,
            String radixorArtifactFingerprint,
            int seed,
            int documentCount,
            int activeBarrelCountTarget,
            int docsPerBarrel,
            List<FieldDefinition> fields,
            String analyzerAssumptions,
            int averageDocumentBytes,
            int maximumTermLength,
            TermDistribution termDistribution,
            KeyDistribution keyDistribution,
            MutationDistribution mutationDistribution,
            LiveDocsDistribution liveDocsDistribution,
            PrefixDistribution prefixDistribution,
            PhraseProximityDistribution phraseProximityDistribution,
            List<String> expectedExactQueryTerms,
            List<ExpectedQueryDescriptor> expectedQuerySet,
            String setupCostClassification,
            String intendedUse,
            Set<BenchmarkArea> intendedBenchmarkAreas,
            List<StorageArtifactFamily> storageArtifactFamilies,
            String implementationStatus) {

        WorkloadProfile {
            Objects.requireNonNull(profileId, "profileId");
            if (profileVersion <= 0) {
                throw new IllegalArgumentException("profileVersion must be positive: " + profileVersion);
            }
            Objects.requireNonNull(scaleTier, "scaleTier");
            profileFamilies = Set.copyOf(profileFamilies);
            if (profileFamilies.isEmpty()) {
                throw new IllegalArgumentException("profileFamilies must not be empty.");
            }
            Objects.requireNonNull(evidenceClassification, "evidenceClassification");
            language = Objects.requireNonNull(language, "language");
            if (language.isBlank()) {
                throw new IllegalArgumentException("language must not be blank.");
            }
            Objects.requireNonNull(analyzerDescriptorFingerprint, "analyzerDescriptorFingerprint");
            radixorArtifactFingerprint =
                    Objects.requireNonNull(radixorArtifactFingerprint, "radixorArtifactFingerprint");
            if (documentCount <= 0) {
                throw new IllegalArgumentException("documentCount must be positive: " + documentCount);
            }
            if (activeBarrelCountTarget <= 0) {
                throw new IllegalArgumentException(
                        "activeBarrelCountTarget must be positive: " + activeBarrelCountTarget);
            }
            if (docsPerBarrel <= 0) {
                throw new IllegalArgumentException("docsPerBarrel must be positive: " + docsPerBarrel);
            }
            if (documentCount != activeBarrelCountTarget * docsPerBarrel) {
                throw new IllegalArgumentException("documentCount must equal activeBarrelCountTarget * docsPerBarrel.");
            }
            fields = List.copyOf(fields);
            analyzerAssumptions = Objects.requireNonNull(analyzerAssumptions, "analyzerAssumptions");
            if (averageDocumentBytes <= 0) {
                throw new IllegalArgumentException("averageDocumentBytes must be positive: " + averageDocumentBytes);
            }
            if (maximumTermLength <= 0) {
                throw new IllegalArgumentException("maximumTermLength must be positive: " + maximumTermLength);
            }
            Objects.requireNonNull(termDistribution, "termDistribution");
            Objects.requireNonNull(keyDistribution, "keyDistribution");
            Objects.requireNonNull(mutationDistribution, "mutationDistribution");
            Objects.requireNonNull(liveDocsDistribution, "liveDocsDistribution");
            Objects.requireNonNull(prefixDistribution, "prefixDistribution");
            Objects.requireNonNull(phraseProximityDistribution, "phraseProximityDistribution");
            expectedExactQueryTerms = List.copyOf(expectedExactQueryTerms);
            expectedQuerySet = List.copyOf(expectedQuerySet);
            if (expectedQuerySet.isEmpty()) {
                throw new IllegalArgumentException("expectedQuerySet must not be empty.");
            }
            setupCostClassification = Objects.requireNonNull(setupCostClassification, "setupCostClassification");
            intendedUse = Objects.requireNonNull(intendedUse, "intendedUse");
            intendedBenchmarkAreas = Set.copyOf(intendedBenchmarkAreas);
            if (intendedBenchmarkAreas.isEmpty()) {
                throw new IllegalArgumentException("intendedBenchmarkAreas must not be empty.");
            }
            storageArtifactFamilies = List.copyOf(storageArtifactFamilies);
            implementationStatus = Objects.requireNonNull(implementationStatus, "implementationStatus");
        }
    }

    record GeneratedCorpus(
            WorkloadProfile profile,
            List<DocumentInput> documents,
            int keyedDocumentCount,
            int unkeyedDocumentCount,
            int updateCandidateCount,
            int sparseDeletedCandidateCount,
            int denseDeletedCandidateCount,
            Map<PrefixSelectivity, Integer> actualPrefixTermCounts,
            String stableReport) {

        GeneratedCorpus {
            Objects.requireNonNull(profile, "profile");
            documents = List.copyOf(documents);
            if (documents.size() != profile.documentCount()) {
                throw new IllegalArgumentException("Generated document count does not match profile metadata.");
            }
            if (keyedDocumentCount + unkeyedDocumentCount != documents.size()) {
                throw new IllegalArgumentException("Keyed and unkeyed counts do not match generated document count.");
            }
            actualPrefixTermCounts = Map.copyOf(actualPrefixTermCounts);
            stableReport = Objects.requireNonNull(stableReport, "stableReport");
        }
    }

    private static void checkPerThousand(final int value, final String name) {
        if (value < 0 || value > 1000) {
            throw new IllegalArgumentException(name + " must be between 0 and 1000: " + value);
        }
    }

    private static String requireNonBlank(final String value, final String name) {
        final String checked = Objects.requireNonNull(value, name);
        if (checked.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return checked;
    }

    private static List<String> copyNonBlankList(final List<String> values, final String name) {
        final List<String> checkedValues = List.copyOf(values);
        for (String value : checkedValues) {
            requireNonBlank(value, name + " entry");
        }
        return checkedValues;
    }
}
