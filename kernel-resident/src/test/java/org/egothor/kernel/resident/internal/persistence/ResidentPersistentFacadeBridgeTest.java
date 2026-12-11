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

package org.egothor.kernel.resident.internal.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentFieldTermKeyFullHashLookup;
import org.junit.jupiter.api.Test;

final class ResidentPersistentFacadeBridgeTest {

    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);

    @Test
    void facadeStateConversionFailureClosesReopenedFullHashResources() {
        final ResidentEncodedPostingIndex postingIndex = ResidentEncodedPostingIndex.build(barrel("alpha"));
        final CloseTrackingFullHashLookup lookup = new CloseTrackingFullHashLookup(
                postingIndex.termFieldId(0),
                postingIndex.termHashHigh(0),
                postingIndex.termHashLow(0),
                postingIndex.termPostingCount(0),
                true);
        final ResidentPersistentReopenResult result =
                reopenResultWithExtraBarrel(postingIndex.withFieldTermFullHashLookup(lookup));

        final IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> ResidentPersistentFacadeBridge.toFacadeState(
                        result,
                        ResidentPersistentResourceBounds.defaults()));

        assertEquals(1, lookup.closeCount());
        assertEquals(1, failure.getSuppressed().length);
        assertTrue(failure.getSuppressed()[0] instanceof IllegalStateException);
        assertSame(lookup.closeFailure(), failure.getSuppressed()[0].getCause());
    }

    private static ResidentPersistentReopenResult reopenResultWithExtraBarrel(
            final ResidentEncodedPostingIndex postingIndex) {
        final ResidentPersistentManifest manifest = new ResidentPersistentManifest(0L, -1L, 1L, List.of());
        final ResidentPersistentCurrentPointer current = new ResidentPersistentCurrentPointer(
                0L,
                ResidentPersistentFormat.manifestFileName(0L),
                128L,
                1L);
        return new ResidentPersistentReopenResult(
                current,
                new ResidentPersistentManifestFile(manifest, 128L, 1L),
                List.of(new ResidentPersistentReopenedBarrel(
                        encodedBarrel(postingIndex),
                        liveDocsFile(postingIndex.maxDoc()))));
    }

    private static ResidentPersistentEncodedBarrel encodedBarrel(final ResidentEncodedPostingIndex postingIndex) {
        return new ResidentPersistentEncodedBarrel(
                0L,
                0L,
                postingIndex,
                new ResidentPersistentBarrelFileReference(
                        "barrel-0-0.gdbb",
                        0L,
                        0L,
                        postingIndex.maxDoc(),
                        128L,
                        1L,
                        ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                        ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID),
                ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor.absent());
    }

    private static ResidentPersistentLiveDocsFile liveDocsFile(final int maxDoc) {
        return new ResidentPersistentLiveDocsFile(
                0L,
                0L,
                ResidentPersistentLiveDocs.allLive(maxDoc),
                96L,
                1L,
                new ResidentPersistentLiveDocsFileReference(
                        "live-0-0.gdbld",
                        0L,
                        0L,
                        maxDoc,
                        maxDoc,
                        0,
                        96L,
                        1L));
    }

    private static ResidentBarrel barrel(final String... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(16, 128, 32));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        "body",
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                new Fnv1aTermHashFunction(),
                IngestProfile.defaultProfile());
        for (int index = 0; index < documents.length; index++) {
            assertEquals(BarrelAddStatus.ADDED,
                    assembler.tryAdd(compiler.compile(document("doc-" + index, documents[index]))).status());
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField("body", body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static final class CloseTrackingFullHashLookup implements ResidentFieldTermKeyFullHashLookup {

        private final int fieldId;
        private final long termHashHigh;
        private final long termHashLow;
        private final int postingCount;
        private final boolean throwOnClose;
        private final IOException closeFailure;
        private final AtomicInteger closeCount;

        CloseTrackingFullHashLookup(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int postingCount,
                final boolean throwOnClose) {
            this.fieldId = fieldId;
            this.termHashHigh = termHashHigh;
            this.termHashLow = termHashLow;
            this.postingCount = postingCount;
            this.throwOnClose = throwOnClose;
            this.closeFailure = new IOException("tracked full-hash close failure");
            this.closeCount = new AtomicInteger();
        }

        @Override
        public int lookupBucket(final int fieldId, final long termHashHigh, final long termHashLow) {
            if (this.fieldId == fieldId && this.termHashHigh == termHashHigh && this.termHashLow == termHashLow) {
                return 0;
            }
            return MISSING_BUCKET;
        }

        @Override
        public int termCount() {
            return 1;
        }

        @Override
        public int bucketCount() {
            return 1;
        }

        @Override
        public int fieldIdAtBucket(final int bucket) {
            return this.fieldId;
        }

        @Override
        public long termHashHighAtBucket(final int bucket) {
            return this.termHashHigh;
        }

        @Override
        public long termHashLowAtBucket(final int bucket) {
            return this.termHashLow;
        }

        @Override
        public int postingCountAtBucket(final int bucket) {
            return this.postingCount;
        }

        @Override
        public int firstSliceIndexAtBucket(final int bucket) {
            return 0;
        }

        @Override
        public int sliceCountAtBucket(final int bucket) {
            return 1;
        }

        @Override
        public int termIndexAtBucket(final int bucket) {
            return 0;
        }

        @Override
        public int runtimeBytes() {
            return 64;
        }

        @Override
        public void close() throws IOException {
            this.closeCount.incrementAndGet();
            if (this.throwOnClose) {
                throw this.closeFailure;
            }
        }

        int closeCount() {
            return this.closeCount.get();
        }

        IOException closeFailure() {
            return this.closeFailure;
        }
    }
}
