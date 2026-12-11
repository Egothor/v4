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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.junit.jupiter.api.Test;

final class ResidentBarrelAssemblerTest {

    private static final AnalyzerId ANALYZER_3 = analyzerId(3);
    private static final AnalyzerId ANALYZER_4 = analyzerId(4);

    @Test
    void assemblesMultipleDocuments() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentIngestCompiler compiler = compiler(hash);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(4, 32, 16));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "Alpha Beta"))).status());
        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-2", "Beta Gamma"))).status());

        final ResidentBarrel barrel = assembler.seal();
        final byte[] beta = bytes("beta");
        final TermHash betaHash = hash.hash(ANALYZER_3, beta, 0, beta.length);

        assertEquals(2, barrel.localDocumentCount());
        assertEquals(4, barrel.occurrenceCount());
        assertTrue(barrel.termOrdinal(2, betaHash.high(), betaHash.low()) >= 0);
        assertEquals(2, barrel.fieldLength(0, 2));
        assertEquals(2, barrel.fieldLength(1, 2));
        assertSame(barrel, assembler.seal());
    }

    @Test
    void rejectsCapacityAndSealedAddsAtomically() {
        final DocumentIngestCompiler compiler = compiler(new Fnv1aTermHashFunction());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(1, 1, 16));

        assertEquals(
                BarrelAddStatus.WOULD_EXCEED_CAPACITY,
                assembler.tryAdd(compiler.compile(document("doc-1", "Alpha Beta"))).status());
        assertEquals(0, assembler.localDocumentCount());

        assembler.seal();

        assertEquals(
                BarrelAddStatus.SEALED,
                assembler.tryAdd(compiler.compile(document("doc-2", "Alpha"))).status());
    }

    @Test
    void preservesVariantMetadataInResidentOccurrences() {
        final DocumentIngestCompiler compiler = compiler(new Fnv1aTermHashFunction());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(2, 8, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "Příliš"))).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(2, barrel.occurrenceCount());
        assertEquals(LexicalVariantKind.PRIMARY.ordinal(), barrel.variantKindAt(0));
        assertEquals(0, barrel.variantGroupIdAt(0));
        assertEquals(WeightSemantics.EXACT.ordinal(), barrel.weightSemanticsAt(0));
        assertEquals(LexicalVariantKind.EQUIVALENT_FORM.ordinal(), barrel.variantKindAt(1));
        assertEquals(0, barrel.variantGroupIdAt(1));
        assertEquals(WeightSemantics.CONFIDENCE.ordinal(), barrel.weightSemanticsAt(1));
    }

    @Test
    void countsDuplicateDocumentTermsOnceForCapacityPreflight() {
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        "body",
                        2,
                        ANALYZER_3,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(1, 4, 1));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "Alpha Alpha Alpha Alpha"))).status());
        assertEquals(1, assembler.uniqueTermCount());
    }

    @Test
    void exposesResidentTermKeyComponentsByLocalOrdinal() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentIngestCompiler compiler = compiler(hash);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(2, 8, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "Alpha Beta"))).status());

        final ResidentBarrel barrel = assembler.seal();
        final byte[] alpha = bytes("alpha");
        final TermHash alphaHash = hash.hash(ANALYZER_3, alpha, 0, alpha.length);
        final int alphaOrdinal = barrel.termOrdinal(2, alphaHash.high(), alphaHash.low());

        assertTrue(alphaOrdinal >= 0);
        assertEquals(2, barrel.termFieldIdAt(alphaOrdinal));
        assertEquals(alphaHash.high(), barrel.termHashHighAt(alphaOrdinal));
        assertEquals(alphaHash.low(), barrel.termHashLowAt(alphaOrdinal));
        assertEquals(alphaOrdinal, barrel.termOrdinal(
                barrel.termFieldIdAt(alphaOrdinal),
                barrel.termHashHighAt(alphaOrdinal),
                barrel.termHashLowAt(alphaOrdinal)));
    }

    @Test
    void rejectsInvalidResidentTermOrdinals() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentIngestCompiler compiler = compiler(hash);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(2, 8, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "Alpha"))).status());

        final ResidentBarrel barrel = assembler.seal();

        assertThrows(IndexOutOfBoundsException.class, () -> barrel.termFieldIdAt(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> barrel.termHashHighAt(barrel.uniqueTermCount()));
        assertThrows(IndexOutOfBoundsException.class, () -> barrel.termHashLowAt(barrel.uniqueTermCount()));
    }

    @Test
    void exactOnlyBarrelDoesNotRetainCanonicalTermEvidence() {
        final DocumentIngestCompiler compiler = compiler(new Fnv1aTermHashFunction());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(2, 8, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "Alpha Alpha"))).status());

        assertEquals(0, assembler.seal().canonicalTermEvidenceCount());
    }

    @Test
    void lazyRebuildableFieldRetainsOneCanonicalEvidenceEntryPerDistinctTerm() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentIngestCompiler compiler = evidenceCompiler(hash);
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(4, 32, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "beta alpha alpha"))).status());
        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-2", "alpha beta"))).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(2, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, 2, 3, "alpha", hash);
        assertEvidence(barrel, 1, 2, 3, "beta", hash);
    }

    @Test
    void sameCanonicalBytesRemainDistinctAcrossFieldAndAnalyzerScopes() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final FieldProjectionPlan plan = new EvidencePlan(List.of(
                new FieldProjection(
                        "body",
                        2,
                        ANALYZER_3,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection(
                        "body",
                        2,
                        ANALYZER_4,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection(
                        "body",
                        5,
                        ANALYZER_3,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                plan,
                hash,
                IngestProfile.defaultProfile());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(2, 16, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "alpha"))).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(3, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, 2, 3, "alpha", hash);
        assertEvidence(barrel, 1, 2, 4, "alpha", hash);
        assertEvidence(barrel, 2, 5, 3, "alpha", hash);
    }

    @Test
    void retainedCanonicalBytesAreStableAfterWorkspaceReuse() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new EvidencePlan(List.of(new FieldProjection(
                        "body",
                        2,
                        ANALYZER_3,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        new LatinAsciiFoldVariantProducer(900)))),
                hash,
                IngestProfile.defaultProfile());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(4, 32, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "Příliš"))).status());
        compiler.compile(document("doc-scratch", "zzzzzzzzzz"));

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(2, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, 2, 3, "prilis", hash);
        assertEvidence(barrel, 1, 2, 3, "příliš", hash);
    }

    @Test
    void sameFieldHashCollisionIsRejectedBeforeAssemblerMutation() {
        final DocumentIngestCompiler compiler = evidenceCompiler(new ConstantTermHashFunction());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(4, 16, 8));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "alpha"))).status());

        assertThrows(IllegalArgumentException.class,
                () -> assembler.tryAdd(compiler.compile(document("doc-2", "beta"))));
        assertEquals(1, assembler.localDocumentCount());
        assertEquals(1, assembler.seal().canonicalTermEvidenceCount());
    }

    @Test
    void evidenceCapacityRejectionLeavesAssemblerStateUnchanged() {
        final DocumentIngestCompiler compiler = evidenceCompiler(new Fnv1aTermHashFunction());
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(
                new ResidentBarrelConfig(2, 16, 1));

        assertEquals(
                BarrelAddStatus.ADDED,
                assembler.tryAdd(compiler.compile(document("doc-1", "alpha"))).status());
        assertEquals(
                BarrelAddStatus.WOULD_EXCEED_CAPACITY,
                assembler.tryAdd(compiler.compile(document("doc-2", "beta"))).status());

        final ResidentBarrel barrel = assembler.seal();

        assertEquals(1, barrel.localDocumentCount());
        assertEquals(1, barrel.canonicalTermEvidenceCount());
        assertEvidence(barrel, 0, 2, 3, "alpha", new Fnv1aTermHashFunction());
    }

    private static DocumentIngestCompiler compiler(final Fnv1aTermHashFunction hash) {
        return DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        "body",
                        2,
                        ANALYZER_3,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        new LatinAsciiFoldVariantProducer(900)))),
                hash,
                IngestProfile.defaultProfile());
    }

    private static DocumentIngestCompiler evidenceCompiler(final TermHashFunction hash) {
        return DocumentIngestCompiler.create(
                new EvidencePlan(List.of(new FieldProjection(
                        "body",
                        2,
                        ANALYZER_3,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                hash,
                IngestProfile.defaultProfile());
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField("body", body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static void assertEvidence(
            final ResidentBarrel barrel,
            final int evidenceIndex,
            final int fieldId,
            final int analyzerId,
            final String term,
            final TermHashFunction hash) {
        final byte[] expected = bytes(term);
        final byte[] actual = new byte[barrel.canonicalTermEvidenceByteLengthAt(evidenceIndex)];
        final AnalyzerId expectedAnalyzerId = analyzerId(analyzerId);
        final TermHash termHash = hash.hash(expectedAnalyzerId, expected, 0, expected.length);

        assertEquals(fieldId, barrel.canonicalTermEvidenceFieldIdAt(evidenceIndex));
        assertEquals(expectedAnalyzerId, barrel.canonicalTermEvidenceAnalyzerIdAt(evidenceIndex));
        assertEquals(termHash.high(), barrel.canonicalTermEvidenceHashHighAt(evidenceIndex));
        assertEquals(termHash.low(), barrel.canonicalTermEvidenceHashLowAt(evidenceIndex));
        assertEquals(expected.length, barrel.copyCanonicalTermEvidenceBytes(evidenceIndex, actual, 0));
        assertEquals(term, new String(actual, StandardCharsets.UTF_8));
    }

    private static final class EvidencePlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate;

        private EvidencePlan(final List<FieldProjection> projections) {
            this.delegate = new StaticFieldProjectionPlan(projections);
        }

        @Override
        public int routeCount(final String sourceFieldName) {
            return this.delegate.routeCount(sourceFieldName);
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            return this.delegate.route(sourceFieldName, routeOrdinal);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(
                final int targetFieldId,
                final AnalyzerId analyzerId) {
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
    }

    private static final class ConstantTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            return new TermHash(11L, 13L);
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            destination[0] = 11L;
            destination[1] = 13L;
        }
    }

    private static AnalyzerId analyzerId(final long value) {
        return new AnalyzerId(0L, 0L, 0L, value);
    }
}
