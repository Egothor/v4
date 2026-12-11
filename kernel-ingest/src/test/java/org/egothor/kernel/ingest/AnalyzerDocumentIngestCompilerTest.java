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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.analysis.internal.RadixorModelLoader;
import org.egothor.kernel.api.analysis.AnalyzedTermKind;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.junit.jupiter.api.Test;

final class AnalyzerDocumentIngestCompilerTest {

    private static final int BODY_FIELD_ID = 2;
    private static final String BASIC_STOPLIST = "org/egothor/kernel/analysis/stoplist/basic.txt";
    private static final String BASIC_STOPLIST_FINGERPRINT =
            "sha256:2180e3a0238073049cb5a93ad46bdb1651f39d3df16bfd7ec65cd4af4c232ce7";

    @Test
    void hashOnlyAnalyzerRouteDoesNotRetainCanonicalEvidence() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_ONLY);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-1", "Alpha Beta"));
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 8, 8));

        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(prepared).status());

        final ResidentBarrel barrel = assembler.seal();
        final byte[] alpha = bytes("alpha");
        final TermHash alphaHash = hash.hash(analyzerPlan.analyzerId(), alpha, 0, alpha.length);

        assertEquals(0, prepared.canonicalTermEvidenceCount());
        assertEquals(0, barrel.canonicalTermEvidenceCount());
        assertTrue(barrel.termOrdinal(BODY_FIELD_ID, alphaHash.high(), alphaHash.low()) >= 0);
    }

    @Test
    void exactLookupRemainsNumericFieldTermKeyLookupWithoutLexiconEvidence() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_ONLY);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 8, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-2", "Alpha"))).status());

        final ResidentBarrel barrel = assembler.seal();
        final byte[] alpha = bytes("alpha");
        final TermHash alphaHash = hash.hash(analyzerPlan.analyzerId(), alpha, 0, alpha.length);

        assertEquals(0, barrel.canonicalTermEvidenceCount());
        assertTrue(barrel.termOrdinal(BODY_FIELD_ID, alphaHash.high(), alphaHash.low()) >= 0);
    }

    @Test
    void analyzerIdentityMismatchFailsBeforeDocumentProcessing() {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerId mismatchedAnalyzerId = new AnalyzerId(0L, 0L, 0L, 7L);

        assertThrows(
                IllegalArgumentException.class,
                () -> new AnalyzerIngestRoute(
                        "body",
                        BODY_FIELD_ID,
                        mismatchedAnalyzerId,
                        0,
                        TokenZoneKind.FIELD_VALUE,
                        1.0f,
                        analyzerPlan,
                        AnalyzerIngestRetentionMode.HASH_ONLY));
    }

    @Test
    void canonicalEvidenceRetentionRouteMaterializesDistinctEvidence() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);
        final PreparedIngestDocument prepared = compiler.compile(document("doc-3", "Beta Alpha alpha"));
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 16, 8));

        assertEquals(2, prepared.canonicalTermEvidenceCount());
        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(prepared).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(2, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, BODY_FIELD_ID, analyzerPlan.analyzerId(), "alpha", hash);
        assertEvidence(barrel, 1, BODY_FIELD_ID, analyzerPlan.analyzerId(), "beta", hash);
    }

    @Test
    void evidenceRouteCapturesCanonicalEvidenceAfterLowercaseStoplistAndRadixor() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercaseStoplistRadixorPlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);
        final PreparedIngestDocument prepared = compiler.compile(document("doc-4", "The ABBEDEN abbed"));
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 16, 8));

        assertEquals(3, prepared.occurrenceCount());
        assertEquals(2, prepared.canonicalTermEvidenceCount());
        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(prepared).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(2, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, BODY_FIELD_ID, analyzerPlan.analyzerId(), "abbed", hash);
        assertEvidence(barrel, 1, BODY_FIELD_ID, analyzerPlan.analyzerId(), "abbeden", hash);
    }

    @Test
    void stopwordsProduceNoOccurrencesOrCanonicalEvidence() {
        final CompiledAnalyzerPlan analyzerPlan = lowercaseStoplistPlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);
        final PreparedIngestDocument prepared = compiler.compile(document("doc-5", "The"));

        assertEquals(0, prepared.occurrenceCount());
        assertEquals(0, prepared.canonicalTermEvidenceCount());
    }

    @Test
    void trailingStopwordAdvancesNextSameTargetValueBasePosition() {
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                lowercaseStoplistPlan(),
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_ONLY,
                acceptedAndDroppedProfile());

        final PreparedIngestDocument prepared = compiler.compile(document("doc-trailing-stopword", "Alpha the", "Beta"));

        assertEquals(2, prepared.occurrenceCount());
        assertEquals(0, prepared.positionAt(0));
        assertEquals(2, prepared.positionAt(1));
        assertFieldLength(prepared, BODY_FIELD_ID, 3);
    }

    @Test
    void allStopwordValueAdvancesFollowingSameTargetValueBasePosition() {
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                lowercaseStoplistPlan(),
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_ONLY,
                acceptedAndDroppedProfile());

        final PreparedIngestDocument prepared = compiler.compile(document("doc-all-stopwords-first", "the THE", "Alpha"));

        assertEquals(1, prepared.occurrenceCount());
        assertEquals(2, prepared.positionAt(0));
        assertFieldLength(prepared, BODY_FIELD_ID, 3);
    }

    @Test
    void allStopwordValueRecordsConsumedLengthWithoutTermOrCanonicalEvidence() {
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                lowercaseStoplistPlan(),
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE,
                acceptedAndDroppedProfile());

        final PreparedIngestDocument prepared = compiler.compile(document("doc-all-stopwords", "the THE"));

        assertEquals(0, prepared.occurrenceCount());
        assertEquals(0, prepared.canonicalTermEvidenceCount());
        assertFieldLength(prepared, BODY_FIELD_ID, 2);
    }

    @Test
    void middleStopwordGapRemainsVisibleInTransientPositions() {
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                lowercaseStoplistPlan(),
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_ONLY,
                acceptedAndDroppedProfile());

        final PreparedIngestDocument prepared = compiler.compile(document("doc-middle-stopword", "Alpha the Beta"));

        assertEquals(2, prepared.occurrenceCount());
        assertEquals(0, prepared.positionAt(0));
        assertEquals(2, prepared.positionAt(1));
        assertFieldLength(prepared, BODY_FIELD_ID, 3);
    }

    @Test
    void consumedPositionAccountingIsIndependentOfRetentionMode() {
        final PreparedIngestDocument hashOnly = compiler(
                lowercaseStoplistPlan(),
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_ONLY,
                acceptedAndDroppedProfile())
                .compile(document("doc-hash-only-parity", "Alpha the", "the Beta"));
        final PreparedIngestDocument evidence = compiler(
                lowercaseStoplistPlan(),
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE,
                acceptedAndDroppedProfile())
                .compile(document("doc-evidence-parity", "Alpha the", "the Beta"));

        assertEquals(hashOnly.occurrenceCount(), evidence.occurrenceCount());
        assertEquals(hashOnly.positionAt(0), evidence.positionAt(0));
        assertEquals(hashOnly.positionAt(1), evidence.positionAt(1));
        assertEquals(fieldLength(hashOnly, BODY_FIELD_ID), fieldLength(evidence, BODY_FIELD_ID));
        assertEquals(0, hashOnly.canonicalTermEvidenceCount());
        assertEquals(2, evidence.canonicalTermEvidenceCount());
    }

    @Test
    void duplicateCanonicalAnalyzerAlternativesDoNotDuplicateRetainedEvidence() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 16, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-6", "Alpha alpha ALPHA"))).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(1, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, BODY_FIELD_ID, analyzerPlan.analyzerId(), "alpha", hash);
    }

    @Test
    void exactLookupRemainsNumericWhenCanonicalEvidenceIsRetained() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 16, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-7", "Alpha"))).status());

        final ResidentBarrel barrel = assembler.seal();
        final byte[] alpha = bytes("alpha");
        final TermHash alphaHash = hash.hash(analyzerPlan.analyzerId(), alpha, 0, alpha.length);

        assertEquals(1, barrel.canonicalTermEvidenceCount());
        assertTrue(barrel.termOrdinal(BODY_FIELD_ID, alphaHash.high(), alphaHash.low()) >= 0);
    }

    @Test
    void canonicalEvidenceRejectsSameFieldSameHashDifferentCanonicalBytes() {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                new ConstantTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);

        assertThrows(IllegalArgumentException.class, () -> compiler.compile(document("doc-8", "Alpha Beta")));
    }

    @Test
    void residentEvidenceRejectsCrossDocumentSameHashDifferentLengthCanonicalBytes() {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                new PrefixCollisionTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(4, 16, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-prefix", "AL PHA"))).status());

        assertThrows(IllegalArgumentException.class,
                () -> assembler.tryAdd(compiler.compile(document("doc-collision", "ALPHA"))));
        assertEquals(1, assembler.localDocumentCount());
        assertEquals(2, assembler.seal().canonicalTermEvidenceCount());
    }

    @Test
    void hashOnlyPreparedEvidenceSurvivesAnalyzerWorkspaceReuseWithoutRetainedBytes() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_ONLY);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-9", "Alpha"));
        compiler.compile(document("doc-scratch", "ZZZZZZZZ"));

        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 8, 8));
        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(prepared).status());

        final ResidentBarrel barrel = assembler.seal();
        final byte[] alpha = bytes("alpha");
        final TermHash alphaHash = hash.hash(analyzerPlan.analyzerId(), alpha, 0, alpha.length);

        assertEquals(0, prepared.canonicalTermEvidenceCount());
        assertEquals(0, barrel.canonicalTermEvidenceCount());
        assertTrue(barrel.termOrdinal(BODY_FIELD_ID, alphaHash.high(), alphaHash.low()) >= 0);
    }

    @Test
    void retainedCanonicalEvidenceSurvivesAnalyzerWorkspaceReuse() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-10", "Alpha"));
        compiler.compile(document("doc-scratch", "ZZZZZZZZ"));

        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 8, 8));
        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(prepared).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(1, prepared.canonicalTermEvidenceCount());
        assertEquals(1, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, BODY_FIELD_ID, analyzerPlan.analyzerId(), "alpha", hash);
    }

    @Test
    void samePositionOriginalAndRadixorStemAlternativesPreserveBoundaryMetadata() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercaseStoplistRadixorPlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_ONLY);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-11", "ABBEDEN"));
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 16, 8));
        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(prepared).status());

        final ResidentBarrel barrel = assembler.seal();
        final byte[] original = bytes("abbeden");
        final byte[] stem = bytes("abbed");
        final TermHash originalHash = hash.hash(analyzerPlan.analyzerId(), original, 0, original.length);
        final TermHash stemHash = hash.hash(analyzerPlan.analyzerId(), stem, 0, stem.length);

        assertEquals(2, prepared.occurrenceCount());
        assertEquals(0, prepared.positionAt(0));
        assertEquals(0, prepared.positionAt(1));
        assertEquals(1, prepared.positionLengthAt(0));
        assertEquals(1, prepared.positionLengthAt(1));
        assertEquals(LexicalVariantKind.PRIMARY.ordinal(), prepared.variantKindAt(0));
        assertEquals(LexicalVariantKind.STEM_CANDIDATE.ordinal(), prepared.variantKindAt(1));
        assertEquals(0, prepared.sourceOrdinalAt(0));
        assertEquals(0, prepared.sourceOrdinalAt(1));
        assertEquals(0, prepared.alternativeIndexAt(0));
        assertEquals(1, prepared.alternativeIndexAt(1));
        assertEquals(2, prepared.alternativeCountAt(0));
        assertEquals(2, prepared.alternativeCountAt(1));
        assertTrue(barrel.termOrdinal(BODY_FIELD_ID, originalHash.high(), originalHash.low()) >= 0);
        assertTrue(barrel.termOrdinal(BODY_FIELD_ID, stemHash.high(), stemHash.low()) >= 0);
        assertEquals(0, barrel.positionAt(0));
        assertEquals(0, barrel.positionAt(1));
        assertEquals(1, barrel.positionLengthAt(0));
        assertEquals(1, barrel.positionLengthAt(1));
        assertEquals(0, barrel.alternativeIndexAt(0));
        assertEquals(1, barrel.alternativeIndexAt(1));
        assertEquals(2, barrel.alternativeCountAt(0));
        assertEquals(2, barrel.alternativeCountAt(1));
        assertFieldLength(prepared, BODY_FIELD_ID, 1);
    }

    @Test
    void repeatedTermsAndStopwordGapsPreserveUniqueSortedPositions() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final CompiledAnalyzerPlan analyzerPlan = lowercaseStoplistPlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                hash,
                AnalyzerIngestRetentionMode.HASH_ONLY);
        final PreparedIngestDocument prepared = compiler.compile(document("doc-12", "Alpha the Alpha"));

        assertEquals(2, prepared.occurrenceCount());
        assertEquals(0, prepared.positionAt(0));
        assertEquals(2, prepared.positionAt(1));
        assertEquals(1, prepared.positionLengthAt(0));
        assertEquals(1, prepared.positionLengthAt(1));
        assertEquals(0, prepared.sourceOrdinalAt(0));
        assertEquals(2, prepared.sourceOrdinalAt(1));

        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(2, 16, 8));
        assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(prepared).status());
        final ResidentBarrel barrel = assembler.seal();
        final byte[] alpha = bytes("alpha");
        final TermHash alphaHash = hash.hash(analyzerPlan.analyzerId(), alpha, 0, alpha.length);
        final int termOrdinal = barrel.termOrdinal(BODY_FIELD_ID, alphaHash.high(), alphaHash.low());

        assertTrue(termOrdinal >= 0);
        assertEquals(termOrdinal, barrel.occurrenceTermOrdinalAt(0));
        assertEquals(termOrdinal, barrel.occurrenceTermOrdinalAt(1));
        assertEquals(0, barrel.positionAt(0));
        assertEquals(2, barrel.positionAt(1));
    }

    @Test
    void samePositionDuplicateIdenticalAlternativesDoNotInflateTransientFrequencyInput() {
        final PreparedDocumentBuilder builder = new PreparedDocumentBuilder(4, 1);

        assertTrue(builder.add(
                BODY_FIELD_ID,
                7,
                1,
                11L,
                13L,
                LexicalVariantKind.PRIMARY.ordinal(),
                3,
                0,
                2,
                17,
                WeightSemantics.RELATIVE_PREFERENCE.ordinal()));
        assertFalse(builder.add(
                BODY_FIELD_ID,
                7,
                1,
                11L,
                13L,
                LexicalVariantKind.PRIMARY.ordinal(),
                3,
                1,
                2,
                17,
                WeightSemantics.RELATIVE_PREFERENCE.ordinal()));

        final PreparedIngestDocument prepared = builder.build(
                "doc-duplicate",
                null,
                org.egothor.kernel.api.doc.DocumentMetadata.utf8("duplicate"));

        assertEquals(1, prepared.occurrenceCount());
        assertEquals(7, prepared.positionAt(0));
        assertEquals(1, prepared.positionLengthAt(0));
        assertEquals(0, prepared.alternativeIndexAt(0));
        assertEquals(2, prepared.alternativeCountAt(0));
    }

    @Test
    void effectiveAnalyzerWeightCrossesBoundaryAsCompactEvidenceWeight() {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerDocumentIngestCompiler compiler = compiler(
                analyzerPlan,
                new Fnv1aTermHashFunction(),
                AnalyzerIngestRetentionMode.HASH_ONLY,
                0.25f);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-13", "Alpha"));

        assertEquals(1, prepared.occurrenceCount());
        assertEquals(256, prepared.evidenceWeightAt(0));
        assertEquals(WeightSemantics.RELATIVE_PREFERENCE.ordinal(), prepared.weightSemanticsAt(0));
    }

    @Test
    void positionalPolicyIsResolvedOnAnalyzerIngestRouteBeforeTokenProcessing() {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerIngestRoute route = route(
                analyzerPlan,
                AnalyzerIngestRetentionMode.HASH_ONLY,
                1.0f,
                true);
        final AnalyzerDocumentIngestCompiler compiler = new AnalyzerDocumentIngestCompiler(
                List.of(route),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());

        final PreparedIngestDocument prepared = compiler.compile(document("doc-positional-route", "Alpha"));

        assertTrue(route.positionalEvidenceRequired());
        assertEquals(1, prepared.occurrenceCount());
        assertEquals(1, prepared.positionLengthAt(0));
    }

    @Test
    void positionalRouteRejectsUnsupportedPositionLengthBeforeHashing() {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerIngestRoute route = route(
                analyzerPlan,
                AnalyzerIngestRetentionMode.HASH_ONLY,
                1.0f,
                true);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> route.requireSupportedPositionLength(2));

        assertTrue(exception.getMessage().contains("positionLength == 1"));
        assertTrue(exception.getMessage().contains("positionLength=2"));
    }

    @Test
    void positionalCompilerRejectsUnsupportedPositionLengthBeforeHashing() throws ReflectiveOperationException {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerIngestRoute route = route(
                analyzerPlan,
                AnalyzerIngestRetentionMode.HASH_ONLY,
                1.0f,
                true);
        final RejectingTermHashFunction hash = new RejectingTermHashFunction();
        final AnalyzerDocumentIngestCompiler compiler = new AnalyzerDocumentIngestCompiler(
                List.of(route),
                hash,
                IngestProfile.defaultProfile());
        final byte[] term = bytes("alpha");

        setCompilerField(compiler, "compilationActive", Boolean.TRUE);
        setCompilerField(compiler, "activeRouteIndex", Integer.valueOf(0));
        try {
            final IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> compiler.emit(
                            BODY_FIELD_ID,
                            analyzerPlan.analyzerId(),
                            0,
                            2,
                            term,
                            0,
                            term.length,
                            AnalyzedTermKind.ORIGINAL,
                            TokenZoneKind.FIELD_VALUE,
                            1.0f,
                            0,
                            0,
                            1));

            assertTrue(exception.getMessage().contains("positionLength == 1"));
            assertEquals(0, hash.hashIntoCallCount);
        } finally {
            setCompilerField(compiler, "activeRouteIndex", Integer.valueOf(-1));
            setCompilerField(compiler, "compilationActive", Boolean.FALSE);
        }
    }

    @Test
    void nonPositionalRouteDoesNotRejectMultiPositionLengthForG5Policy() {
        final CompiledAnalyzerPlan analyzerPlan = lowercasePlan();
        final AnalyzerIngestRoute route = route(
                analyzerPlan,
                AnalyzerIngestRetentionMode.HASH_ONLY,
                1.0f,
                false);

        route.requireSupportedPositionLength(2);

        assertFalse(route.positionalEvidenceRequired());
    }

    private static AnalyzerDocumentIngestCompiler compiler(
            final CompiledAnalyzerPlan analyzerPlan,
            final TermHashFunction hash,
            final AnalyzerIngestRetentionMode retentionMode) {
        return compiler(analyzerPlan, hash, retentionMode, 1.0f);
    }

    private static AnalyzerDocumentIngestCompiler compiler(
            final CompiledAnalyzerPlan analyzerPlan,
            final TermHashFunction hash,
            final AnalyzerIngestRetentionMode retentionMode,
            final float effectiveWeight) {
        return compiler(analyzerPlan, hash, retentionMode, IngestProfile.defaultProfile(), effectiveWeight);
    }

    private static AnalyzerDocumentIngestCompiler compiler(
            final CompiledAnalyzerPlan analyzerPlan,
            final TermHashFunction hash,
            final AnalyzerIngestRetentionMode retentionMode,
            final IngestProfile profile) {
        return compiler(analyzerPlan, hash, retentionMode, profile, 1.0f);
    }

    private static AnalyzerDocumentIngestCompiler compiler(
            final CompiledAnalyzerPlan analyzerPlan,
            final TermHashFunction hash,
            final AnalyzerIngestRetentionMode retentionMode,
            final IngestProfile profile,
            final float effectiveWeight) {
        return new AnalyzerDocumentIngestCompiler(
                List.of(route(analyzerPlan, retentionMode, effectiveWeight)),
                hash,
                profile);
    }

    private static AnalyzerIngestRoute route(
            final CompiledAnalyzerPlan analyzerPlan,
            final AnalyzerIngestRetentionMode retentionMode,
            final float effectiveWeight) {
        return route(analyzerPlan, retentionMode, effectiveWeight, false);
    }

    private static AnalyzerIngestRoute route(
            final CompiledAnalyzerPlan analyzerPlan,
            final AnalyzerIngestRetentionMode retentionMode,
            final float effectiveWeight,
            final boolean positionalEvidenceRequired) {
        return new AnalyzerIngestRoute(
                "body",
                BODY_FIELD_ID,
                analyzerPlan.analyzerId(),
                0,
                TokenZoneKind.FIELD_VALUE,
                effectiveWeight,
                analyzerPlan,
                retentionMode,
                positionalEvidenceRequired);
    }

    private static CompiledAnalyzerPlan lowercasePlan() {
        return compilePlan(
                "g3-lowercase",
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)));
    }

    private static CompiledAnalyzerPlan lowercaseStoplistPlan() {
        return compilePlan(
                "g3-stoplist",
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST)));
    }

    private static CompiledAnalyzerPlan lowercaseStoplistRadixorPlan() {
        return compilePlan(
                "g3-radixor",
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        stoplist(BASIC_STOPLIST),
                        danishRadixorBundled(4)));
    }

    private static CompiledAnalyzerPlan compilePlan(
            final String name,
            final List<TokenFilterDescriptor> filters) {
        final AnalyzerProfileDescriptor descriptor = new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("1", tokenizerOptions()),
                filters,
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return CompiledAnalyzerPlan.compile(descriptor);
    }

    private static TokenFilterDescriptor stoplist(final String resourceName) {
        return TokenFilterDescriptor.stoplist(
                "1",
                AnalyzerLanguage.ENGLISH,
                BASIC_STOPLIST_FINGERPRINT,
                resourceName);
    }

    private static TokenFilterDescriptor danishRadixorBundled(final int maxAlternatives) {
        final String resource = "da_dk/stemmer.gz";
        return TokenFilterDescriptor.radixorStemBundledLanguage(
                "1",
                new AnalyzerLanguage("da"),
                RadixorModelLoader.fingerprintBundledResource(resource),
                "DA_DK",
                resource,
                maxAlternatives,
                "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS");
    }

    private static Map<String, String> tokenizerOptions() {
        return Map.of(
                CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES,
                "64",
                CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY,
                "delimiter",
                CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY,
                "delimiter",
                CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY,
                "delimiter");
    }

    private static IngestProfile acceptedAndDroppedProfile() {
        return new IngestProfile(
                256,
                4096,
                16,
                IngestProfile.DEFAULT_MAX_EVIDENCE_WEIGHT,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_AND_DROPPED_POSITIONS);
    }

    private static DocumentInput document(final String id, final String... bodyValues) {
        final ArrayList<DocumentField> fields = new ArrayList<>(bodyValues.length);
        for (String body : bodyValues) {
            fields.add(new DocumentField("body", body.getBytes(StandardCharsets.UTF_8)));
        }
        return DocumentInput.withDocumentMetadata(id, List.copyOf(fields), DocumentMetadata.utf8(id));
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static void assertEvidence(
            final ResidentBarrel barrel,
            final int evidenceIndex,
            final int fieldId,
            final AnalyzerId analyzerId,
            final String term,
            final TermHashFunction hash) {
        final byte[] expected = bytes(term);
        final byte[] actual = new byte[barrel.canonicalTermEvidenceByteLengthAt(evidenceIndex)];
        final TermHash termHash = hash.hash(analyzerId, expected, 0, expected.length);

        assertEquals(fieldId, barrel.canonicalTermEvidenceFieldIdAt(evidenceIndex));
        assertEquals(analyzerId, barrel.canonicalTermEvidenceAnalyzerIdAt(evidenceIndex));
        assertEquals(termHash.high(), barrel.canonicalTermEvidenceHashHighAt(evidenceIndex));
        assertEquals(termHash.low(), barrel.canonicalTermEvidenceHashLowAt(evidenceIndex));
        assertEquals(expected.length, barrel.copyCanonicalTermEvidenceBytes(evidenceIndex, actual, 0));
        assertEquals(term, new String(actual, StandardCharsets.UTF_8));
    }

    private static void assertFieldLength(
            final PreparedIngestDocument prepared,
            final int fieldId,
            final int expectedLength) {
        assertEquals(expectedLength, fieldLength(prepared, fieldId));
    }

    private static int fieldLength(
            final PreparedIngestDocument prepared,
            final int fieldId) {
        for (int index = 0; index < prepared.fieldLengthCount(); index++) {
            if (prepared.lengthFieldIdAt(index) == fieldId) {
                return prepared.fieldLengthAt(index);
            }
        }
        return 0;
    }

    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private static void setCompilerField(
            final AnalyzerDocumentIngestCompiler compiler,
            final String name,
            final Object value) throws ReflectiveOperationException {
        // Test-only activation avoids adding production hooks to the package-private sink.
        final Field field = AnalyzerDocumentIngestCompiler.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(compiler, value);
    }

    private static final class RejectingTermHashFunction implements TermHashFunction {

        private int hashIntoCallCount;

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            throw new AssertionError("hash must not be called for unsupported positional evidence.");
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            this.hashIntoCallCount++;
            throw new AssertionError("hashInto must not be called for unsupported positional evidence.");
        }
    }

    private static final class ConstantTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            Objects.requireNonNull(analyzerId, "analyzerId");
            return new TermHash(17L, 29L);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            TermHashFunction.requireHashDestination(destination);
            Objects.requireNonNull(analyzerId, "analyzerId");
            destination[0] = 17L;
            destination[1] = 29L;
        }
    }

    private static final class PrefixCollisionTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            final long[] destination = new long[2];
            hashInto(analyzerId, normalizedTermBytes, offset, length, destination);
            return new TermHash(destination[0], destination[1]);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            TermHashFunction.requireTermSlice(normalizedTermBytes, offset, length);
            TermHashFunction.requireHashDestination(destination);
            Objects.requireNonNull(analyzerId, "analyzerId");
            if (matches(normalizedTermBytes, offset, length, "al")
                    || matches(normalizedTermBytes, offset, length, "alpha")) {
                destination[0] = 17L;
                destination[1] = 29L;
            } else {
                destination[0] = 31L;
                destination[1] = 43L;
            }
        }

        private static boolean matches(
                final byte[] bytes,
                final int offset,
                final int length,
                final String expected) {
            if (length != expected.length()) {
                return false;
            }
            for (int index = 0; index < length; index++) {
                if (bytes[offset + index] != (byte) expected.charAt(index)) {
                    return false;
                }
            }
            return true;
        }
    }
}
