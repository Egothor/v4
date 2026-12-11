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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

final class DocumentIngestCompilerTest {

    private static final AnalyzerId ANALYZER_3 = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final AnalyzerId ANALYZER_7 = new AnalyzerId(0L, 0L, 0L, 7L);

    @Test
    void compilesProjectionAlternativesAndSyntheticAllField() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final LatinAsciiFoldVariantProducer producer = new LatinAsciiFoldVariantProducer(900);
        final StaticFieldProjectionPlan plan = new StaticFieldProjectionPlan(
                List.of(new FieldProjection("title", 1, ANALYZER_7, 0, AcceptAllTokenAdmissionPolicy.INSTANCE, producer),
                        new FieldProjection("title", 100, ANALYZER_7, 10, AcceptAllTokenAdmissionPolicy.INSTANCE, producer),
                        new FieldProjection("body", 2, ANALYZER_7, 0, AcceptAllTokenAdmissionPolicy.INSTANCE, producer),
                        new FieldProjection("body", 100, ANALYZER_7, 10, AcceptAllTokenAdmissionPolicy.INSTANCE, producer)));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(plan, hash,
                IngestProfile.defaultProfile());

        final PreparedIngestDocument prepared = compiler.compile(DocumentInput.withDocumentMetadata(
                "doc-1",
                List.of(field("title", "Příliš"), field("body", "Beta")),
                DocumentMetadata.utf8("doc-1")));
        final byte[] prilis = bytes("prilis");
        final byte[] beta = bytes("beta");

        assertEquals(6, prepared.occurrenceCount());
        assertEquals(1, fieldLength(prepared, 1));
        assertEquals(1, fieldLength(prepared, 2));
        assertEquals(2, fieldLength(prepared, 100));
        assertTrue(contains(prepared, 1, hash.hash(ANALYZER_7, prilis, 0, prilis.length)));
        assertTrue(contains(prepared, 100, hash.hash(ANALYZER_7, beta, 0, beta.length)));
    }

    @Test
    void removedStopWordDoesNotAdvancePositionOrLength() {
        final IngestProfile profile = new IngestProfile(32, 256, 8, 1023, DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentIngestCompiler compiler = compiler(profile, hash);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-2", "Alpha and Beta"));
        final byte[] beta = bytes("beta");

        assertEquals(2, fieldLength(prepared, 2));
        assertEquals(1, position(prepared, 2, hash.hash(ANALYZER_3, beta, 0, beta.length)));
    }

    @Test
    void preservedStopWordCanAdvancePositionAndLength() {
        final IngestProfile profile = new IngestProfile(32, 256, 8, 1023, DroppedTokenPolicy.PRESERVE_POSITION,
                FieldLengthPolicy.ACCEPTED_AND_DROPPED_POSITIONS);
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final DocumentIngestCompiler compiler = compiler(profile, hash);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-3", "Alpha and Beta"));
        final byte[] beta = bytes("beta");

        assertEquals(3, fieldLength(prepared, 2));
        assertEquals(2, position(prepared, 2, hash.hash(ANALYZER_3, beta, 0, beta.length)));
    }

    @Test
    void invalidProducerWeightIsRejected() {
        final LexicalVariantProducer producer = (_, sourceBytes, offset, length, maxEvidenceWeight, sink) -> sink
                .acceptVariant(sourceBytes, offset, length, LexicalVariantKind.PRIMARY.ordinal(), maxEvidenceWeight + 1,
                        WeightSemantics.EXACT.ordinal());
        final StaticFieldProjectionPlan plan = new StaticFieldProjectionPlan(
                List.of(new FieldProjection("body", 2, ANALYZER_3, 0, AcceptAllTokenAdmissionPolicy.INSTANCE, producer)));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(plan, new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());

        assertThrows(IllegalArgumentException.class, () -> compiler.compile(document("doc-4", "Alpha")));
    }

    @Test
    void compilerUsesPrimitiveHashIntoPath() {
        final HashIntoOnlyTermHashFunction hash = new HashIntoOnlyTermHashFunction();
        final DocumentIngestCompiler compiler = compiler(IngestProfile.defaultProfile(), hash);

        final PreparedIngestDocument prepared = compiler.compile(document("doc-5", "Alpha"));

        assertEquals(1, prepared.occurrenceCount());
        assertEquals(3L, prepared.termHashHighAt(0));
        assertEquals(5L, prepared.termHashLowAt(0));
    }

    @Test
    void fullAnalyzerIdentityParticipatesInTermHashPreimage() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final byte[] term = bytes("alpha");
        final AnalyzerId sameLowWord = new AnalyzerId(1L, 0L, 0L, 3L);

        assertNotEquals(
                hash.hash(ANALYZER_3, term, 0, term.length),
                hash.hash(sameLowWord, term, 0, term.length));
    }

    @Test
    void baselineTermHashUsesCanonicalAnalyzerIdByteOrder() {
        final Fnv1aTermHashFunction hash = new Fnv1aTermHashFunction();
        final byte[] term = bytes("alpha");
        final AnalyzerId analyzerId = new AnalyzerId(
                0x0102_0304_0506_0708L,
                0x1112_1314_1516_1718L,
                0x2122_2324_2526_2728L,
                0x3132_3334_3536_3738L);

        final TermHash termHash = hash.hash(analyzerId, term, 0, term.length);

        assertEquals(0xede0_dd84_403c_42abL, termHash.high());
        assertEquals(0x9ca5_9b60_c802_3499L, termHash.low());
    }

    @Test
    void canonicalEvidenceModeIsResolvedOncePerProjectionRoute() {
        final CountingEvidencePlan plan = new CountingEvidencePlan();
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                plan,
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());

        compiler.compile(document("doc-6", "Alpha Beta Gamma"));

        assertEquals(1, plan.modeLookups);
    }

    private static DocumentIngestCompiler compiler(final IngestProfile profile, final Fnv1aTermHashFunction hash) {

        return DocumentIngestCompiler.create(new StaticFieldProjectionPlan(List.of(new FieldProjection("body", 2, ANALYZER_3, 0,
                new AsciiStopWordSet(List.of("and")), new LatinAsciiFoldVariantProducer(900)))), hash, profile);
    }

    private static DocumentIngestCompiler compiler(final IngestProfile profile, final TermHashFunction hash) {

        return DocumentIngestCompiler.create(new StaticFieldProjectionPlan(List.of(new FieldProjection("body", 2, ANALYZER_3, 0,
                new AsciiStopWordSet(List.of("and")), IdentityVariantProducer.INSTANCE))), hash, profile);
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(id, List.of(field("body", body)), DocumentMetadata.utf8(id));
    }

    private static DocumentField field(final String name, final String value) {
        return new DocumentField(name, value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static int fieldLength(final PreparedIngestDocument prepared, final int field) {
        for (int index = 0; index < prepared.fieldLengthCount(); index++) {
            if (prepared.lengthFieldIdAt(index) == field) {
                return prepared.fieldLengthAt(index);
            }
        }
        return 0;
    }

    private static boolean contains(final PreparedIngestDocument prepared, final int field, final TermHash hash) {
        return position(prepared, field, hash) >= 0;
    }

    private static int position(final PreparedIngestDocument prepared, final int field, final TermHash hash) {
        for (int index = 0; index < prepared.occurrenceCount(); index++) {
            if (prepared.fieldIdAt(index) == field && prepared.termHashHighAt(index) == hash.high()
                    && prepared.termHashLowAt(index) == hash.low()) {
                return prepared.positionAt(index);
            }
        }
        return -1;
    }

    private static final class HashIntoOnlyTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            throw new AssertionError("DocumentIngestCompiler must use TermHashFunction.hashInto in the hot path.");
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            destination[0] = analyzerId.lowLow();
            destination[1] = length;
        }
    }

    private static final class CountingEvidencePlan implements FieldProjectionPlan {

        private int modeLookups;

        @Override
        public int routeCount(final String sourceFieldName) {
            if ("body".equals(sourceFieldName)) {
                return 1;
            }
            return 0;
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            if (!"body".equals(sourceFieldName) || routeOrdinal != 0) {
                throw new IndexOutOfBoundsException("No test route exists for the supplied source field.");
            }
            return new FieldProjection(
                    "body",
                    2,
                    ANALYZER_3,
                    0,
                    AcceptAllTokenAdmissionPolicy.INSTANCE,
                    IdentityVariantProducer.INSTANCE);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(
                final int targetFieldId,
                final AnalyzerId analyzerId) {
            this.modeLookups++;
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
    }
}
