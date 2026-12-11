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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.egothor.kernel.api.analysis.AnalyzerId;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.identity.DocumentLocationVerificationState;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.CanonicalTermEvidenceMode;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentLiveDocsRepresentationPolicy;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidenceCursor;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentFieldLengthEvidence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentBarrelRoundTripTest {

    private static final String TITLE_FIELD = "title";
    private static final String BODY_FIELD = "body";
    private static final int TITLE_FIELD_ID = 1;
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final long BARREL_ID = 7L;
    private static final long BARREL_GENERATION = 2L;

    @TempDir
    private Path tempDir;
    private int writeSequence;

    @Test
    void writesAndReopensEncodedBarrelForExactHitAndMiss() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(256, document("doc-0", "", "alpha beta"));

        final ResidentEncodedPostingIndex reopened = roundTrip(index);

        assertDecoded(reopened.cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
        assertEquals(0, decode(reopened.cursor(bodyKey("missing"))).localDocIds.length);
    }

    @Test
    void stagedPublicationEmitsValidatedFullHashSidecarWhenPolicySelectsFullHash() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(256, document("doc-0", "", "alpha beta"));
        final ResidentPersistentFieldTermLookupSelectionPolicy fullHashPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, 64, 64, 64);
        final Path directory = this.tempDir.resolve("field-term-full-hash");
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(
                        directory,
                        BARREL_ID,
                        BARREL_GENERATION,
                        index,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.unboundedInternal(),
                        ResidentG5DocIdCodecProfile.defaults(),
                        ResidentSkipDirectoryProfile.disabled(),
                        ResidentG5PositionProfile.defaults(),
                        ResidentPersistentPublicationFaultHook.NO_OP,
                        fullHashPolicy);
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        staged.fileReference().barrelId(),
                        staged.fileReference().barrelGeneration(),
                        staged.fileReference().fileLength(),
                        staged.fileReference().checksumCrc32c());

        assertEquals(ResidentPersistentFieldTermLookupMode.FULL_HASH, staged.fieldTermLookupMode());
        assertTrue(Files.exists(staged.stagedFieldTermLookupFile()));
        final ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.read(
                        staged.stagedFieldTermLookupFile(),
                        owner,
                        fullHashPolicy.policyFingerprint());
        assertEquals(index.termCount(), descriptor.header().termCount());
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentFieldTermFullHashSidecar.read(
                staged.stagedFieldTermLookupFile(),
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        BARREL_ID,
                        BARREL_GENERATION + 1L,
                        staged.fileReference().fileLength(),
                        staged.fileReference().checksumCrc32c()),
                fullHashPolicy.policyFingerprint()));

        staged.publish(ResidentManifestPublicationPolicy.DEFAULT_ROBUST);

        assertTrue(Files.exists(staged.targetFieldTermLookupFile()));
        final ResidentEncodedPostingIndex reopened =
                ResidentPersistentBarrelReader.read(staged.targetFile()).postingIndex();
        assertDecoded(reopened.cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
        assertEquals(0, decode(reopened.cursor(bodyKey("missing"))).localDocIds.length);
    }

    @Test
    void stagedPublicationDoesNotEmitFullHashSidecarForNoneOrPartialPolicy() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(256, document("doc-0", "", "alpha beta"));
        final ResidentPersistentFieldTermLookupSelectionPolicy nonePolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(64, 128, 32, 64);
        final ResidentPersistentFieldTermLookupSelectionPolicy partialPolicy =
                new ResidentPersistentFieldTermLookupSelectionPolicy(64, 128, 1, 64);

        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel noneStaged =
                staged(index, this.tempDir.resolve("field-term-none"), nonePolicy);
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel partialStaged =
                staged(index, this.tempDir.resolve("field-term-partial"), partialPolicy);

        assertEquals(ResidentPersistentFieldTermLookupMode.NONE, noneStaged.fieldTermLookupMode());
        assertNull(noneStaged.stagedFieldTermLookupFile());
        assertEquals(ResidentPersistentFieldTermLookupMode.PARTIAL_HASH, partialStaged.fieldTermLookupMode());
        assertNull(partialStaged.stagedFieldTermLookupFile());

        noneStaged.discard();
        partialStaged.discard();
    }

    @Test
    void reopensPackedMultiTermPageWithoutScanningUnrelatedPayload() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(256, document("doc-0", "", "alpha beta gamma"));

        final ResidentEncodedPostingIndex reopened = roundTrip(index);

        assertDecoded(reopened.cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
        assertDecoded(reopened.cursor(bodyKey("beta")), new int[] {0}, new int[] {1});
        assertDecoded(reopened.cursor(bodyKey("gamma")), new int[] {0}, new int[] {1});
    }

    @Test
    void reopensLargeTermSpanningMultipleSlicesAndPages() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(128, repeatedBodyDocuments("alpha", 24));

        final ResidentEncodedPostingIndex reopened = roundTrip(index);

        assertDecoded(reopened.cursor(bodyKey("alpha")), sequential(24), repeatedInt(1, 24));
    }

    @Test
    void reopensDocDeltasAndFrequenciesExactly() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(
                256,
                document("doc-0", "", "alpha alpha alpha"),
                document("doc-1", "", "alpha beta beta"),
                document("doc-2", "", "beta"));

        final ResidentEncodedPostingIndex reopened = roundTrip(index);

        assertDecoded(reopened.cursor(bodyKey("alpha")), new int[] {0, 1}, new int[] {3, 1});
        assertDecoded(reopened.cursor(bodyKey("beta")), new int[] {1, 2}, new int[] {2, 1});
    }

    @Test
    void persistentRoundTripPreservesCanonicalTermEvidenceForEvidenceEnabledFields() throws IOException {
        final ResidentBarrel barrel = evidenceBarrel(new FixedTermHashFunction(), document("doc-0", "", "alpha beta"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 256);

        final Path file = write(index);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(file);
        final byte[] bytes = Files.readAllBytes(file);

        assertEquals(2, barrel.canonicalTermEvidenceCount());
        assertTrue(regionTableContainsKind(bytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE.code()));
        assertEquals(2, reopened.canonicalTermEvidence().entryCount());
        assertTrue(reopened.canonicalTermEvidence().present());
        assertDescriptorEvidence(reopened.canonicalTermEvidence(), 0, BODY_FIELD_ID, "alpha");
        assertDescriptorEvidence(reopened.canonicalTermEvidence(), 1, BODY_FIELD_ID, "beta");
        assertDecoded(reopened.postingIndex().cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
        assertDecoded(reopened.postingIndex().cursor(bodyKey("beta")), new int[] {0}, new int[] {1});
    }

    @Test
    void exactOnlyPersistentRoundTripHasNoCanonicalTermEvidenceRegion() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(256, document("doc-0", "", "alpha beta"));

        final Path file = write(index);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(file);
        final byte[] bytes = Files.readAllBytes(file);

        assertFalse(regionTableContainsKind(bytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE.code()));
        assertFalse(reopened.canonicalTermEvidence().present());
        assertEquals(0, reopened.canonicalTermEvidence().entryCount());
        assertDecoded(reopened.postingIndex().cursor(bodyKey("alpha")), new int[] {0}, new int[] {1});
    }

    @Test
    void persistentRoundTripPreservesFieldLengthEvidence() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(
                256,
                document("doc-0", "alpha", "alpha beta"),
                document("doc-1", "", "alpha beta beta"),
                document("doc-2", "alpha beta", ""));

        final Path file = write(index);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(file);
        final byte[] bytes = Files.readAllBytes(file);

        assertTrue(regionTableContainsKind(bytes, ResidentPersistentRegionKind.SCORING_STATISTICS.code()));
        assertEquals(1, reopened.postingIndex().fieldLengthOrUnavailable(0, TITLE_FIELD_ID));
        assertEquals(0, reopened.postingIndex().fieldLengthOrUnavailable(1, TITLE_FIELD_ID));
        assertEquals(2, reopened.postingIndex().fieldLengthOrUnavailable(2, TITLE_FIELD_ID));
        assertEquals(2, reopened.postingIndex().fieldLengthOrUnavailable(0, BODY_FIELD_ID));
        assertEquals(3, reopened.postingIndex().fieldLengthOrUnavailable(1, BODY_FIELD_ID));
        assertEquals(0, reopened.postingIndex().fieldLengthOrUnavailable(2, BODY_FIELD_ID));
        assertEquals(ResidentFieldLengthEvidence.UNAVAILABLE,
                reopened.postingIndex().fieldLengthOrUnavailable(0, 999));
    }

    @Test
    void rejectsMalformedFieldLengthEvidence() throws IOException {
        final Path magicFile = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] magicBytes = Files.readAllBytes(magicFile);
        final long fieldLengthOffset = regionOffset(magicBytes, ResidentPersistentRegionKind.SCORING_STATISTICS);
        putInt(magicBytes, fieldLengthOffset, 0x1234_5678);
        refreshChecksum(magicBytes);
        Files.write(magicFile, magicBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(magicFile));

        final Path ownerFile = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] ownerBytes = Files.readAllBytes(ownerFile);
        final long ownerFieldLengthOffset = regionOffset(ownerBytes, ResidentPersistentRegionKind.SCORING_STATISTICS);
        putLong(ownerBytes, ownerFieldLengthOffset + 64L, BARREL_ID + 1L);
        refreshChecksum(ownerBytes);
        Files.write(ownerFile, ownerBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(ownerFile));

        final Path negativeFile = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] negativeBytes = Files.readAllBytes(negativeFile);
        final long negativeFieldLengthOffset = regionOffset(negativeBytes, ResidentPersistentRegionKind.SCORING_STATISTICS);
        final long payloadOffset = negativeFieldLengthOffset + getLong(negativeBytes, negativeFieldLengthOffset + 48L);
        putInt(negativeBytes, payloadOffset, -1);
        refreshChecksum(negativeBytes);
        Files.write(negativeFile, negativeBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(negativeFile));
    }

    @Test
    void persistentRoundTripPreservesKeyOnlyMetadataOnlyAndMixedMetadata() throws IOException {
        final DocumentKey keyOnly = documentKey("key-only", 11L, 17L);
        final DocumentKey mixedKey = documentKey("mixed", 19L, 23L);
        final DocumentMetadata binaryMetadata = DocumentMetadata.of(200, new byte[] {(byte) 0xff, 7});
        final DocumentMetadata mixedMetadata = DocumentMetadata.utf8("mixed-metadata");
        final ResidentEncodedPostingIndex index = encodedIndex(
                256,
                documentWithKey("doc-0", "", "alpha", keyOnly),
                documentWithMetadata("doc-1", "", "alpha", binaryMetadata),
                documentWithKeyAndMetadata("doc-2", "", "alpha", mixedKey, mixedMetadata));

        final ResidentEncodedPostingIndex reopened = roundTrip(index);

        assertTrue(reopened.identityIndex().hasKey(0));
        assertFalse(reopened.metadataIndex().hasMetadata(0));
        assertFalse(reopened.identityIndex().hasKey(1));
        assertEquals(binaryMetadata, reopened.metadataIndex().metadata(1));
        assertTrue(reopened.identityIndex().hasKey(2));
        assertEquals(mixedMetadata, reopened.metadataIndex().metadata(2));
        assertDecoded(reopened.cursor(bodyKey("alpha")), new int[] {0, 1, 2}, new int[] {1, 1, 1});
    }

    @Test
    void rejectsMalformedDocumentMetadataRegion() throws IOException {
        final Path file = write(encodedIndex(
                256,
                document("doc-0", "", "alpha"),
                document("doc-1", "", "alpha")));
        final byte[] bytes = Files.readAllBytes(file);
        final long metadataRegionOffset = regionOffset(bytes, ResidentPersistentRegionKind.DOCUMENT_METADATA);
        final long firstEntryOffset = metadataDirectoryEntryOffset(bytes, 0);
        final long secondEntryOffset = metadataDirectoryEntryOffset(bytes, 1);
        final long firstBlockOffset = metadataArenaBlockOffset(bytes, 0);

        assertCorruptAfterMetadataMutation(bytes, metadataRegionOffset + 24L, 3);
        assertCorruptAfterMetadataOffsetMutation(bytes, firstEntryOffset, 1L);
        assertCorruptAfterMetadataMutation(bytes, firstEntryOffset + Long.BYTES, Integer.BYTES);
        assertCorruptAfterMetadataMutation(bytes, firstBlockOffset, 99);
        assertCorruptAfterMetadataMutation(bytes, firstBlockOffset, Integer.MAX_VALUE);
        assertCorruptAfterMetadataOffsetMutation(bytes, secondEntryOffset, 1L);

        final byte[] neitherBytes = Arrays.copyOf(bytes, bytes.length);
        putInt(neitherBytes, metadataRegionOffset + 24L, 1);
        putLong(neitherBytes, firstEntryOffset, ResidentPersistentDocumentMetadata.ABSENT_OFFSET);
        putInt(neitherBytes, firstEntryOffset + Long.BYTES, 0);
        refreshChecksum(neitherBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(writeCorruptCopy(neitherBytes)));
    }

    @Test
    void metadataRegionIsCoveredByBarrelChecksum() throws IOException {
        final Path file = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] bytes = Files.readAllBytes(file);
        final long blockOffset = metadataArenaBlockOffset(bytes, 0);

        putInt(bytes, blockOffset, getInt(bytes, blockOffset) + 1);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(writeCorruptCopy(bytes)));
    }

    @Test
    void metadataMaterializationLimitIsEnforcedBeforePublication() {
        final DocumentMetadata metadata = DocumentMetadata.binary(new byte[] {1, 2, 3, 4, 5, 6, 7, 8});
        final ResidentEncodedPostingIndex index = encodedIndex(256, documentWithMetadata("doc-0", "", "alpha", metadata));
        final ResidentPersistentResourceBounds bounds = metadataBounds(64, 1024L, 1024L, 4L);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelWriter.writeAndRead(
                this.tempDir.resolve("metadata-materialization-limit"),
                BARREL_ID,
                BARREL_GENERATION,
                index,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                bounds));
    }

    @Test
    void metadataAggregateRegionLimitIsRejectedBeforeMaterializationAllocation() throws IOException {
        final Path file = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final ResidentPersistentResourceBounds bounds = metadataBounds(64, 1L, 1L, 64L);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file, bounds));
    }

    @Test
    void persistentCursorMatchesResidentEvidenceOrderAndHashesAfterReopen() throws IOException {
        final ResidentBarrel barrel = evidenceBarrel(
                new FixedTermHashFunction(),
                document("doc-0", "", "alpha beta"),
                document("doc-1", "", "alpha gamma"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 256);

        final Path file = write(index);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(file);
        final byte[] emptyPrefix = new byte[0];

        try (ResidentLocalLexiconCursor resident = ResidentCanonicalTermEvidenceCursor.open(index);
                ResidentLocalLexiconCursor persistent = ResidentPersistentCanonicalTermEvidenceCursor.open(reopened)) {
            assertTrue(resident.seekCeiling(BODY_FIELD_ID, ANALYZER_ID, emptyPrefix, 0, 0));
            assertTrue(persistent.seekCeiling(BODY_FIELD_ID, ANALYZER_ID, emptyPrefix, 0, 0));
            boolean residentValid = true;
            boolean persistentValid = true;
            while (residentValid && persistentValid) {
                assertEquals(resident.currentFieldId(), persistent.currentFieldId());
                assertEquals(resident.currentAnalyzerId(), persistent.currentAnalyzerId());
                assertEquals(resident.currentTermHashHigh(), persistent.currentTermHashHigh());
                assertEquals(resident.currentTermHashLow(), persistent.currentTermHashLow());
                assertEquals(resident.currentPostingCount(), persistent.currentPostingCount());
                assertArrayEquals(currentTermBytes(resident), currentTermBytes(persistent));
                residentValid = resident.next();
                persistentValid = persistent.next();
                assertEquals(residentValid, persistentValid);
            }
        }
    }

    @Test
    void persistentCursorReportsPhysicalPostingCountWithoutDecodingPayload() throws IOException {
        final ResidentBarrel barrel = evidenceBarrel(
                new FixedTermHashFunction(),
                document("doc-0", "", "alpha"),
                document("doc-1", "", "alpha"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 256);

        final Path file = write(index);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(file);

        try (ResidentLocalLexiconCursor cursor = ResidentPersistentCanonicalTermEvidenceCursor.open(reopened)) {
            final byte[] alpha = "alpha".getBytes(StandardCharsets.UTF_8);
            assertTrue(cursor.seekCeiling(BODY_FIELD_ID, ANALYZER_ID, alpha, 0, alpha.length));
            assertEquals(2, cursor.currentPostingCount());
            assertArrayEquals(alpha, currentTermBytes(cursor));
        }
    }

    @Test
    void persistentCursorHandlesTermBytesAcrossReadBufferChunks() throws IOException {
        final String longTerm = repeatedCharacter('a', 5000);
        final ResidentBarrel barrel = evidenceBarrel(
                new FixedTermHashFunction(),
                document("doc-0", "", longTerm));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 256);

        final Path file = write(index);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(file);
        final byte[] longTermBytes = longTerm.getBytes(StandardCharsets.UTF_8);
        final byte[] chunkCrossingPrefix = longTerm.substring(0, 4097).getBytes(StandardCharsets.UTF_8);

        try (ResidentLocalLexiconCursor cursor = ResidentPersistentCanonicalTermEvidenceCursor.open(reopened)) {
            assertTrue(cursor.seekCeiling(BODY_FIELD_ID, ANALYZER_ID, chunkCrossingPrefix, 0,
                    chunkCrossingPrefix.length));
            assertEquals(0, cursor.compareCurrentTermBytes(longTermBytes, 0, longTermBytes.length));
            assertTrue(cursor.currentTermHasPrefix(chunkCrossingPrefix, 0, chunkCrossingPrefix.length));
            assertArrayEquals(longTermBytes, currentTermBytes(cursor));
        }
    }

    @Test
    void duplicateOccurrencesProduceOneCursorVisibleTerm() throws IOException {
        final ResidentBarrel barrel = evidenceBarrel(
                new FixedTermHashFunction(),
                document("doc-0", "", "alpha alpha alpha"));
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel, 256);

        try (ResidentLocalLexiconCursor cursor = ResidentCanonicalTermEvidenceCursor.open(index)) {
            final byte[] alpha = "alpha".getBytes(StandardCharsets.UTF_8);
            assertTrue(cursor.seekCeiling(BODY_FIELD_ID, ANALYZER_ID, alpha, 0, alpha.length));
            assertArrayEquals(alpha, currentTermBytes(cursor));
            assertEquals(1, cursor.currentPostingCount());
            assertFalse(cursor.next());
        }
    }

    @Test
    void reopensAuthoritativeDocumentIdentityMetadataFromBarrel() throws IOException {
        final DocumentKey key = documentKey("key-0", 71L, 73L);
        final ResidentEncodedPostingIndex index = encodedIndex(
                256,
                documentWithKey("doc-0", "", "alpha", key),
                document("doc-1", "", "beta"));

        final ResidentEncodedPostingIndex reopened = roundTrip(index);

        assertEquals(2, reopened.identityIndex().maxDoc());
        assertEquals(1, reopened.identityIndex().keyCount());
        assertTrue(reopened.identityIndex().hasKey(0));
        assertFalse(reopened.identityIndex().hasKey(1));
        assertEquals(key.keyHash(), reopened.identityIndex().entry(0).toDocumentKey().keyHash());
        assertArrayEquals(key.copyNormalizedKeyBytes(),
                reopened.identityIndex().entry(0).toDocumentKey().copyNormalizedKeyBytes());
    }

    @Test
    void documentKeyIndexWriterReaderResolveDuplicatesMissesAndHashOnlyMatches() throws IOException {
        final DocumentKey key = documentKey("key-duplicate", 101L, 103L);
        final ResidentEncodedPostingIndex index = encodedIndex(
                256,
                documentWithKey("doc-0", "", "alpha", key),
                documentWithKey("doc-1", "", "beta", key));
        final ResidentDocumentKeyLookupIndex lookupIndex = ResidentDocumentKeyLookupIndex.fromIdentity(
                BARREL_ID,
                BARREL_GENERATION,
                index.identityIndex());

        final Path path = ResidentPersistentDocumentKeyIndexWriter.write(
                this.tempDir,
                lookupIndex,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentDocumentKeyIndexFile file = ResidentPersistentDocumentKeyIndexReader.read(
                path,
                BARREL_ID,
                BARREL_GENERATION,
                index.maxDoc());
        final int[] localDocIds = new int[3];
        final DocumentLocationVerificationState[] states = new DocumentLocationVerificationState[3];

        assertEquals(2, file.lookupIndex().lookup(key, localDocIds, states));
        assertArrayEquals(new int[] {0, 1}, Arrays.copyOf(localDocIds, 2));
        assertEquals(DocumentLocationVerificationState.CANONICAL_KEY_VERIFIED, states[0]);
        assertEquals(0, file.lookupIndex().lookup(documentKey("missing-key", 201L, 203L), localDocIds, states));
        assertEquals(2, file.lookupIndex().lookup(key, false, localDocIds, states));
        assertEquals(DocumentLocationVerificationState.HASH_MATCH_ONLY, states[0]);
    }

    @Test
    void documentKeyLookupInMixedSameBarrelReturnsOnlyKeyedLocalDocuments() {
        final DocumentKey key = documentKey("key-mixed-barrel", 151L, 157L);
        final ResidentEncodedPostingIndex index = encodedIndex(
                256,
                document("doc-0", "", "alpha"),
                documentWithKey("doc-1", "", "beta", key),
                document("doc-2", "", "gamma"));
        final ResidentDocumentKeyLookupIndex lookupIndex = ResidentDocumentKeyLookupIndex.fromIdentity(
                BARREL_ID,
                BARREL_GENERATION,
                index.identityIndex());
        final int[] localDocIds = new int[2];
        final DocumentLocationVerificationState[] states = new DocumentLocationVerificationState[2];

        assertEquals(3, index.identityIndex().maxDoc());
        assertEquals(1, index.identityIndex().keyCount());
        assertFalse(index.identityIndex().hasKey(0));
        assertTrue(index.identityIndex().hasKey(1));
        assertFalse(index.identityIndex().hasKey(2));
        assertEquals(1, lookupIndex.lookup(key, localDocIds, states));
        assertEquals(1, localDocIds[0]);
        assertEquals(DocumentLocationVerificationState.CANONICAL_KEY_VERIFIED, states[0]);
    }

    @Test
    void documentKeyIndexReaderRejectsMalformedMetadata() throws IOException {
        final ResidentEncodedPostingIndex index = encodedIndex(
                256,
                documentWithKey("doc-0", "", "alpha", documentKey("key-corrupt", 301L, 307L)));
        final ResidentDocumentKeyLookupIndex lookupIndex = ResidentDocumentKeyLookupIndex.fromIdentity(
                BARREL_ID,
                BARREL_GENERATION,
                index.identityIndex());
        final Path path = ResidentPersistentDocumentKeyIndexWriter.write(
                this.tempDir.resolve("gdbdk-corrupt"),
                lookupIndex,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final byte[] bytes = Files.readAllBytes(path);

        final byte[] badMagic = Arrays.copyOf(bytes, bytes.length);
        putInt(badMagic, 0, 0x1234_5678);
        assertThrows(CorruptBarrelException.class, () -> readDocumentKeyCopy(badMagic, index.maxDoc()));

        final byte[] badChecksum = Arrays.copyOf(bytes, bytes.length);
        badChecksum[badChecksum.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES - 1] ^= 0x01;
        assertThrows(CorruptBarrelException.class, () -> readDocumentKeyCopy(badChecksum, index.maxDoc()));

        final byte[] truncated = Arrays.copyOf(bytes, bytes.length - 1);
        assertThrows(CorruptBarrelException.class, () -> readDocumentKeyCopy(truncated, index.maxDoc()));

        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentDocumentKeyIndexReader.read(path, BARREL_ID + 1L, BARREL_GENERATION, index.maxDoc()));
    }

    @Test
    void rejectsFooterChecksumMismatch() throws IOException {
        final Path file = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES - 1] ^= 0x01;
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void rejectsTruncatedBarrel() throws IOException {
        final Path file = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] bytes = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(bytes, bytes.length - 1));

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void rejectsBadMagicVersionAndByteOrderMarker() throws IOException {
        final Path file = write(encodedIndex(256, document("doc-0", "", "alpha")));

        assertCorruptAfterIntMutation(file, 0, 0x1234_5678, false);
        assertCorruptAfterIntMutation(file, 4, ResidentPersistentFormat.MAJOR_VERSION + 1, true);
        assertCorruptAfterIntMutation(file, 12, 0x4245_3030, true);
    }

    @Test
    void rejectsRegionOverlapAndOverflow() throws IOException {
        final Path file = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] bytes = Files.readAllBytes(file);
        putLong(bytes, regionRecordOffset(0) + 8, 100L);
        refreshChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void rejectsUnsortedOrDuplicateTermMetadata() throws IOException {
        final Path file = write(encodedIndex(256, document("doc-0", "", "alpha beta")));
        final byte[] bytes = Files.readAllBytes(file);
        final long termTableOffset = regionOffset(bytes, ResidentPersistentRegionKind.TERM_TABLE);
        copyTermKey(bytes, termTableOffset, termTableOffset + ResidentPersistentBarrelWriter.TERM_RECORD_BYTES);
        refreshChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void rejectsSliceGapsOrphansAndOutOfRangeOwners() throws IOException {
        final Path gapFile = write(encodedIndex(256, document("doc-0", "", "alpha beta")));
        final byte[] gapBytes = Files.readAllBytes(gapFile);
        final long termTableOffset = regionOffset(gapBytes, ResidentPersistentRegionKind.TERM_TABLE);
        putInt(gapBytes, termTableOffset + ResidentPersistentBarrelWriter.TERM_RECORD_BYTES + 24L, 2);
        refreshChecksum(gapBytes);
        Files.write(gapFile, gapBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(gapFile));

        final Path orphanFile = write(encodedIndex(256, document("doc-0", "", "alpha beta")));
        final byte[] orphanBytes = Files.readAllBytes(orphanFile);
        final long orphanTermTableOffset = regionOffset(orphanBytes, ResidentPersistentRegionKind.TERM_TABLE);
        putInt(orphanBytes, orphanTermTableOffset + ResidentPersistentBarrelWriter.TERM_RECORD_BYTES + 28L, 0);
        putInt(orphanBytes, orphanTermTableOffset + ResidentPersistentBarrelWriter.TERM_RECORD_BYTES + 32L, 0);
        refreshChecksum(orphanBytes);
        Files.write(orphanFile, orphanBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(orphanFile));

        final Path ownerFile = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] ownerBytes = Files.readAllBytes(ownerFile);
        final long sliceDirectoryOffset = regionOffset(ownerBytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);
        putInt(ownerBytes, sliceDirectoryOffset, 9);
        refreshChecksum(ownerBytes);
        Files.write(ownerFile, ownerBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(ownerFile));
    }

    @Test
    void wrapsMalformedSliceArithmeticOverflowAsCorruptBarrel() throws IOException {
        final Path overflowFile = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] overflowBytes = Files.readAllBytes(overflowFile);
        final long termTableOffset = regionOffset(overflowBytes, ResidentPersistentRegionKind.TERM_TABLE);
        putInt(overflowBytes, termTableOffset + 24L, Integer.MAX_VALUE);
        putInt(overflowBytes, termTableOffset + 28L, 1);
        refreshChecksum(overflowBytes);
        Files.write(overflowFile, overflowBytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(overflowFile));
    }

    @Test
    void rejectsInvalidPageAndSliceBounds() throws IOException {
        final Path pageFile = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] pageBytes = Files.readAllBytes(pageFile);
        final long pageDirectoryOffset = regionOffset(pageBytes, ResidentPersistentRegionKind.PAGE_DIRECTORY);
        putInt(pageBytes, pageDirectoryOffset + 4L, 4096);
        refreshChecksum(pageBytes);
        Files.write(pageFile, pageBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(pageFile));

        final Path sliceFile = write(encodedIndex(256, document("doc-1", "", "alpha")));
        final byte[] sliceBytes = Files.readAllBytes(sliceFile);
        final long sliceDirectoryOffset = regionOffset(sliceBytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);
        putInt(sliceBytes, sliceDirectoryOffset + 16L, 4096);
        refreshChecksum(sliceBytes);
        Files.write(sliceFile, sliceBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(sliceFile));
    }

    @Test
    void rejectsMalformedPack7AndTrailingBytes() throws IOException {
        final Path malformedFile = write(encodedIndex(256, document("doc-0", "", "alpha")));
        final byte[] malformedBytes = Files.readAllBytes(malformedFile);
        final long payloadOffset = regionOffset(malformedBytes, ResidentPersistentRegionKind.PAYLOAD);
        malformedBytes[(int) payloadOffset] = (byte) 0x80;
        refreshChecksum(malformedBytes);
        Files.write(malformedFile, malformedBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(malformedFile));

        final Path trailingFile = write(encodedIndex(256, document("doc-1", "", "alpha")));
        final byte[] trailingBytes = Files.readAllBytes(trailingFile);
        final long sliceDirectoryOffset = regionOffset(trailingBytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);
        putInt(trailingBytes, sliceDirectoryOffset + 20L, 2);
        refreshChecksum(trailingBytes);
        Files.write(trailingFile, trailingBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(trailingFile));
    }

    @Test
    void rejectsMalformedCanonicalTermEvidenceRegion() throws IOException {
        final Path magicFile = write(evidenceIndex());
        final byte[] magicBytes = Files.readAllBytes(magicFile);
        final long magicEvidenceOffset = regionOffset(magicBytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putInt(magicBytes, magicEvidenceOffset, 0x1234_5678);
        refreshChecksum(magicBytes);
        Files.write(magicFile, magicBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(magicFile));

        final Path versionFile = write(evidenceIndex());
        final byte[] versionBytes = Files.readAllBytes(versionFile);
        final long versionEvidenceOffset = regionOffset(versionBytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putInt(versionBytes, versionEvidenceOffset + 4L, ResidentPersistentCanonicalTermEvidence.VERSION + 1);
        refreshChecksum(versionBytes);
        Files.write(versionFile, versionBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(versionFile));

        final Path byteOrderFile = write(evidenceIndex());
        final byte[] byteOrderBytes = Files.readAllBytes(byteOrderFile);
        final long byteOrderEvidenceOffset = regionOffset(byteOrderBytes,
                ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putInt(byteOrderBytes, byteOrderEvidenceOffset + 8L, 0x4245_3030);
        refreshChecksum(byteOrderBytes);
        Files.write(byteOrderFile, byteOrderBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(byteOrderFile));

        final Path headerLengthFile = write(evidenceIndex());
        final byte[] headerLengthBytes = Files.readAllBytes(headerLengthFile);
        final long headerLengthEvidenceOffset = regionOffset(
                headerLengthBytes,
                ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putInt(headerLengthBytes, headerLengthEvidenceOffset + 12L,
                ResidentPersistentCanonicalTermEvidence.HEADER_BYTES + 8);
        refreshChecksum(headerLengthBytes);
        Files.write(headerLengthFile, headerLengthBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(headerLengthFile));

        final Path ownerFile = write(evidenceIndex());
        final byte[] ownerBytes = Files.readAllBytes(ownerFile);
        final long ownerEvidenceOffset = regionOffset(ownerBytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putLong(ownerBytes, ownerEvidenceOffset + 16L, BARREL_ID + 1L);
        refreshChecksum(ownerBytes);
        Files.write(ownerFile, ownerBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(ownerFile));

        final Path countFile = write(evidenceIndex());
        final byte[] countBytes = Files.readAllBytes(countFile);
        final long countEvidenceOffset = regionOffset(countBytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putInt(countBytes, countEvidenceOffset + 32L, 3);
        refreshChecksum(countBytes);
        Files.write(countFile, countBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(countFile));

        final Path entryWidthFile = write(evidenceIndex());
        final byte[] entryWidthBytes = Files.readAllBytes(entryWidthFile);
        final long entryWidthEvidenceOffset = regionOffset(
                entryWidthBytes,
                ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putInt(entryWidthBytes, entryWidthEvidenceOffset + 36L, ResidentPersistentCanonicalTermEvidence.ENTRY_BYTES + 8);
        refreshChecksum(entryWidthBytes);
        Files.write(entryWidthFile, entryWidthBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(entryWidthFile));

        final Path analyzerCountFile = write(evidenceIndex());
        final byte[] analyzerCountBytes = Files.readAllBytes(analyzerCountFile);
        final long analyzerCountEvidenceOffset = regionOffset(
                analyzerCountBytes,
                ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        putInt(analyzerCountBytes, analyzerCountEvidenceOffset + 44L, 0);
        refreshChecksum(analyzerCountBytes);
        Files.write(analyzerCountFile, analyzerCountBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(analyzerCountFile));

        final Path analyzerOrdinalFile = write(evidenceIndex());
        final byte[] analyzerOrdinalBytes = Files.readAllBytes(analyzerOrdinalFile);
        final long analyzerOrdinalEntry = canonicalEvidenceEntryOffset(analyzerOrdinalBytes, 0);
        putInt(analyzerOrdinalBytes, analyzerOrdinalEntry + 4L, 1);
        refreshChecksum(analyzerOrdinalBytes);
        Files.write(analyzerOrdinalFile, analyzerOrdinalBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(analyzerOrdinalFile));

        final Path reservedFile = write(evidenceIndex());
        final byte[] reservedBytes = Files.readAllBytes(reservedFile);
        final long reservedEntry = canonicalEvidenceEntryOffset(reservedBytes, 0);
        putInt(reservedBytes, reservedEntry + 32L, 1);
        refreshChecksum(reservedBytes);
        Files.write(reservedFile, reservedBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(reservedFile));
    }

    @Test
    void rejectsCanonicalTermEvidenceBoundsOrderingAndChecksumFailures() throws IOException {
        final Path offsetFile = write(evidenceIndex());
        final byte[] offsetBytes = Files.readAllBytes(offsetFile);
        final long offsetEntry = canonicalEvidenceEntryOffset(offsetBytes, 0);
        putInt(offsetBytes, offsetEntry + 24L, 1);
        refreshChecksum(offsetBytes);
        Files.write(offsetFile, offsetBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(offsetFile));

        final Path lengthFile = write(evidenceIndex());
        final byte[] lengthBytes = Files.readAllBytes(lengthFile);
        final long lengthEntry = canonicalEvidenceEntryOffset(lengthBytes, 1);
        putInt(lengthBytes, lengthEntry + 28L, 4096);
        refreshChecksum(lengthBytes);
        Files.write(lengthFile, lengthBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(lengthFile));

        final Path orderingFile = write(evidenceIndex());
        final byte[] orderingBytes = Files.readAllBytes(orderingFile);
        orderingBytes[(int) canonicalEvidenceArenaOffset(orderingBytes) + 5] = (byte) 'a';
        refreshChecksum(orderingBytes);
        Files.write(orderingFile, orderingBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(orderingFile));

        final Path checksumFile = write(evidenceIndex());
        final byte[] checksumBytes = Files.readAllBytes(checksumFile);
        checksumBytes[(int) canonicalEvidenceArenaOffset(checksumBytes)] ^= 0x01;
        Files.write(checksumFile, checksumBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(checksumFile));

        final Path absentTermFile = write(evidenceIndex());
        final byte[] absentTermBytes = Files.readAllBytes(absentTermFile);
        final long absentTermEntry = canonicalEvidenceEntryOffset(absentTermBytes, 0);
        putLong(absentTermBytes, absentTermEntry + 8L, 123_456L);
        refreshChecksum(absentTermBytes);
        Files.write(absentTermFile, absentTermBytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(absentTermFile));
    }

    @Test
    void rejectsNonAdjacentCanonicalEvidenceTermsWithSameScopeAndHash() throws IOException {
        final Path file = write(evidenceIndex("alpha bravo gamma"));
        final byte[] bytes = Files.readAllBytes(file);
        final long alphaEntry = canonicalEvidenceEntryOffset(bytes, 0);
        final long gammaEntry = canonicalEvidenceEntryOffset(bytes, 2);
        putLong(bytes, gammaEntry + 8L, getLong(bytes, alphaEntry + 8L));
        putLong(bytes, gammaEntry + 16L, getLong(bytes, alphaEntry + 16L));
        refreshChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    @Test
    void rejectsCanonicalEvidencePhysicalFieldTermKeyCollisionAcrossAnalyzerIds() throws IOException {
        final Path arena = this.tempDir.resolve("canonical-collision-arena.bin");
        Files.write(arena, "alphabeta".getBytes(StandardCharsets.UTF_8));
        final AnalyzerId otherAnalyzer = new AnalyzerId(0L, 0L, 0L, 4L);

        try (FileChannel channel = FileChannel.open(arena, StandardOpenOption.READ)) {
            assertThrows(CorruptBarrelException.class,
                    () -> ResidentPersistentTermHashCollisionValidator.rejectSameScopeHashWithDifferentBytes(
                            channel,
                            0L,
                            new int[] { BODY_FIELD_ID, BODY_FIELD_ID },
                            new AnalyzerId[] { ANALYZER_ID, otherAnalyzer },
                            new long[] { 10L, 10L },
                            new long[] { 20L, 20L },
                            new int[] { 0, 5 },
                            new int[] { 5, 4 },
                            "collision"));
        }
    }

    @Test
    void rejectsCanonicalTermEvidenceResourceLimit() throws IOException {
        final Path file = write(evidenceIndex());
        final ResidentPersistentResourceBounds bounds = new ResidentPersistentResourceBounds(
                1_000,
                1_000,
                1_000,
                1_000,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                1024L,
                8L,
                1024L * 1024L,
                256);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file, bounds));
    }

    @Test
    void moduleInfoStillExportsOnlyResidentFacade() throws IOException {
        final String moduleInfo = Files.readString(moduleInfoPath(), StandardCharsets.UTF_8);

        assertTrue(moduleInfo.contains("exports org.egothor.kernel.resident;"));
        assertFalse(moduleInfo.contains("exports org.egothor.kernel.resident.internal.persistence"));
        assertFalse(moduleInfo.contains("exports org.egothor.kernel.resident.internal.posting"));
    }

    private ResidentEncodedPostingIndex roundTrip(final ResidentEncodedPostingIndex index) throws IOException {
        final Path file = write(index);
        final ResidentPersistentEncodedBarrel reopened = ResidentPersistentBarrelReader.read(file);
        assertEquals(BARREL_ID, reopened.barrelId());
        assertEquals(BARREL_GENERATION, reopened.barrelGeneration());
        return reopened.postingIndex();
    }

    private Path write(final ResidentEncodedPostingIndex index) throws IOException {
        final Path directory = this.tempDir.resolve("barrel-write-" + this.writeSequence);
        this.writeSequence++;
        return ResidentPersistentBarrelWriter.write(directory, BARREL_ID, BARREL_GENERATION, index);
    }

    private static ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged(
            final ResidentEncodedPostingIndex index,
            final Path directory,
            final ResidentPersistentFieldTermLookupSelectionPolicy fieldTermLookupPolicy) throws IOException {
        return ResidentPersistentBarrelWriter.stageAndReadReference(
                directory,
                BARREL_ID,
                BARREL_GENERATION,
                index,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.unboundedInternal(),
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                ResidentPersistentPublicationFaultHook.NO_OP,
                fieldTermLookupPolicy);
    }

    private static ResidentEncodedPostingIndex encodedIndex(final int pageTargetBytes, final DocumentInput... documents) {
        return ResidentEncodedPostingIndex.build(barrel(new FixedTermHashFunction(), documents), pageTargetBytes);
    }

    private static ResidentEncodedPostingIndex evidenceIndex() {
        return evidenceIndex("alpha beta");
    }

    private static ResidentEncodedPostingIndex evidenceIndex(final String body) {
        return ResidentEncodedPostingIndex.build(
                evidenceBarrel(new FixedTermHashFunction(), document("doc-0", "", body)),
                256);
    }

    private static void assertDescriptorEvidence(
            final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor descriptor,
            final int evidenceIndex,
            final int fieldId,
            final String term) throws IOException {
        final byte[] expected = term.getBytes(StandardCharsets.UTF_8);
        final byte[] actual = new byte[expected.length];
        assertEquals(fieldId, descriptor.fieldIdAt(evidenceIndex));
        assertEquals(ANALYZER_ID, descriptor.analyzerIdAt(evidenceIndex));
        assertEquals(new FixedTermHashFunction().high(term), descriptor.hashHighAt(evidenceIndex));
        assertEquals(new FixedTermHashFunction().low(term), descriptor.hashLowAt(evidenceIndex));
        assertEquals(expected.length, descriptor.byteLengthAt(evidenceIndex));
        assertEquals(expected.length, descriptor.copyBytes(evidenceIndex, actual, 0));
        assertArrayEquals(expected, actual);
    }

    private static byte[] currentTermBytes(final ResidentLocalLexiconCursor cursor) throws IOException {
        final byte[] bytes = new byte[cursor.currentTermByteLength()];
        cursor.copyCurrentTermBytes(bytes, 0);
        return bytes;
    }

    private static boolean regionTableContainsKind(final byte[] bytes, final int kindCode) {
        final long regionTableOffset = getLong(bytes, 64);
        final int regionCount = getInt(bytes, 72);
        for (int index = 0; index < regionCount; index++) {
            final long recordOffset = regionTableOffset + (long) index * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES;
            if (getInt(bytes, recordOffset) == kindCode) {
                return true;
            }
        }
        return false;
    }

    private static void assertDecoded(
            final PostingCursor cursor,
            final int[] expectedLocalDocIds,
            final int[] expectedFrequencies) {
        final DecodedPostings decoded = decode(cursor);
        assertArrayEquals(expectedLocalDocIds, decoded.localDocIds);
        assertArrayEquals(expectedFrequencies, decoded.frequencies);
    }

    private static DecodedPostings decode(final PostingCursor cursor) {
        final int[] localDocIdsBatch = new int[3];
        final int[] frequenciesBatch = new int[3];
        int[] localDocIds = new int[8];
        int[] frequencies = new int[8];
        int count = 0;
        int decoded = cursor.decodeNext(localDocIdsBatch, frequenciesBatch);
        while (decoded > 0) {
            if (count + decoded > localDocIds.length) {
                final int newLength = (count + decoded) << 1;
                localDocIds = Arrays.copyOf(localDocIds, newLength);
                frequencies = Arrays.copyOf(frequencies, newLength);
            }
            System.arraycopy(localDocIdsBatch, 0, localDocIds, count, decoded);
            System.arraycopy(frequenciesBatch, 0, frequencies, count, decoded);
            count += decoded;
            decoded = cursor.decodeNext(localDocIdsBatch, frequenciesBatch);
        }
        return new DecodedPostings(Arrays.copyOf(localDocIds, count), Arrays.copyOf(frequencies, count));
    }

    private void assertCorruptAfterIntMutation(
            final Path original,
            final int offset,
            final int value,
            final boolean refreshChecksum) throws IOException {
        final byte[] bytes = Files.readAllBytes(original);
        putInt(bytes, offset, value);
        if (refreshChecksum) {
            refreshChecksum(bytes);
        }
        final Path file = writeCorruptCopy(bytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    private void assertCorruptAfterMetadataMutation(
            final byte[] source,
            final long offset,
            final int value) throws IOException {
        final byte[] bytes = Arrays.copyOf(source, source.length);
        putInt(bytes, offset, value);
        refreshChecksum(bytes);
        final Path file = writeCorruptCopy(bytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    private void assertCorruptAfterMetadataOffsetMutation(
            final byte[] source,
            final long offset,
            final long value) throws IOException {
        final byte[] bytes = Arrays.copyOf(source, source.length);
        putLong(bytes, offset, value);
        refreshChecksum(bytes);
        final Path file = writeCorruptCopy(bytes);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    private Path writeCorruptCopy(final byte[] bytes) throws IOException {
        final Path directory = this.tempDir.resolve("corrupt-write-" + this.writeSequence);
        this.writeSequence++;
        Files.createDirectories(directory);
        final Path file = directory.resolve(ResidentPersistentFormat.barrelFileName(BARREL_ID, BARREL_GENERATION));
        Files.write(file, bytes);
        return file;
    }

    private ResidentPersistentDocumentKeyIndexFile readDocumentKeyCopy(
            final byte[] bytes,
            final int maxDoc) throws IOException {
        final Path directory = this.tempDir.resolve("document-key-copy-" + this.writeSequence);
        this.writeSequence++;
        Files.createDirectories(directory);
        final Path file = directory.resolve(ResidentPersistentFormat.documentKeyIndexFileName(
                BARREL_ID,
                BARREL_GENERATION));
        Files.write(file, bytes);
        return ResidentPersistentDocumentKeyIndexReader.read(file, BARREL_ID, BARREL_GENERATION, maxDoc);
    }

    private static long regionOffset(final byte[] bytes, final ResidentPersistentRegionKind kind) {
        final long regionTableOffset = getLong(bytes, 64);
        final int regionCount = getInt(bytes, 72);
        for (int index = 0; index < regionCount; index++) {
            final long recordOffset = regionTableOffset + (long) index * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES;
            if (getInt(bytes, recordOffset) == kind.code()) {
                return getLong(bytes, recordOffset + 8L);
            }
        }
        throw new IllegalArgumentException("Region not found: " + kind);
    }

    private static long regionRecordOffset(final int regionIndex) {
        return ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES
                + (long) regionIndex * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES;
    }

    private static long canonicalEvidenceEntryOffset(final byte[] bytes, final int entryIndex) {
        final long evidenceOffset = regionOffset(bytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        return evidenceOffset
                + getLong(bytes, evidenceOffset + 56L)
                + (long) entryIndex * ResidentPersistentCanonicalTermEvidence.ENTRY_BYTES;
    }

    private static long canonicalEvidenceArenaOffset(final byte[] bytes) {
        final long evidenceOffset = regionOffset(bytes, ResidentPersistentRegionKind.CANONICAL_TERM_EVIDENCE);
        final int entryCount = getInt(bytes, evidenceOffset + 32L);
        return evidenceOffset
                + getLong(bytes, evidenceOffset + 56L)
                + (long) entryCount * ResidentPersistentCanonicalTermEvidence.ENTRY_BYTES;
    }

    private static long metadataDirectoryEntryOffset(final byte[] bytes, final int localDocId) {
        final long metadataRegionOffset = regionOffset(bytes, ResidentPersistentRegionKind.DOCUMENT_METADATA);
        return metadataRegionOffset
                + ResidentPersistentDocumentMetadata.HEADER_BYTES
                + (long) localDocId * ResidentPersistentDocumentMetadata.ENTRY_BYTES;
    }

    private static long metadataArenaBlockOffset(final byte[] bytes, final int localDocId) {
        final long metadataRegionOffset = regionOffset(bytes, ResidentPersistentRegionKind.DOCUMENT_METADATA);
        final long entryOffset = metadataDirectoryEntryOffset(bytes, localDocId);
        return metadataRegionOffset
                + getLong(bytes, metadataRegionOffset + 48L)
                + getLong(bytes, entryOffset);
    }

    private static void copyTermKey(final byte[] bytes, final long sourceOffset, final long targetOffset) {
        putInt(bytes, targetOffset, getInt(bytes, sourceOffset));
        putLong(bytes, targetOffset + 8L, getLong(bytes, sourceOffset + 8L));
        putLong(bytes, targetOffset + 16L, getLong(bytes, sourceOffset + 16L));
    }

    private static void refreshChecksum(final byte[] bytes) {
        final int footerOffset = bytes.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES;
        final CRC32C checksum = new CRC32C();
        checksum.update(bytes, 0, footerOffset);
        putLong(bytes, footerOffset + 24L, checksum.getValue());
    }

    private static int getInt(final byte[] bytes, final long offset) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt((int) offset);
    }

    private static long getLong(final byte[] bytes, final long offset) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong((int) offset);
    }

    private static void putInt(final byte[] bytes, final long offset, final int value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt((int) offset, value);
    }

    private static void putLong(final byte[] bytes, final long offset, final long value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong((int) offset, value);
    }

    private static Path moduleInfoPath() {
        final Path projectRelativePath = Path.of("src/main/java/module-info.java");
        if (Files.exists(projectRelativePath)) {
            return projectRelativePath;
        }
        return Path.of("kernel-resident/src/main/java/module-info.java");
    }

    private static FieldTermKey bodyKey(final String term) {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        return new FieldTermKey(BODY_FIELD_ID, hash.high(term), hash.low(term));
    }

    private static ResidentBarrel barrel(final TermHashFunction hash, final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(
                        new FieldProjection(
                                TITLE_FIELD,
                                TITLE_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE),
                        new FieldProjection(
                                BODY_FIELD,
                                BODY_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE))),
                hash,
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static ResidentBarrel evidenceBarrel(final TermHashFunction hash, final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new EvidenceProjectionPlan(),
                hash,
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String id, final String title, final String body) {
        return documentWithMetadata(id, title, body, DocumentMetadata.utf8(id));
    }

    private static DocumentInput documentWithMetadata(
            final String id,
            final String title,
            final String body,
            final DocumentMetadata metadata) {
        return DocumentInput.withDocumentMetadata(id, List.of(
                new DocumentField(TITLE_FIELD, title.getBytes(StandardCharsets.UTF_8)),
                new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                metadata);
    }

    private static DocumentInput documentWithKey(
            final String id,
            final String title,
            final String body,
            final DocumentKey key) {
        return DocumentInput.withDocumentKey(
                id,
                List.of(
                        new DocumentField(TITLE_FIELD, title.getBytes(StandardCharsets.UTF_8)),
                        new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                key);
    }

    private static DocumentInput documentWithKeyAndMetadata(
            final String id,
            final String title,
            final String body,
            final DocumentKey key,
            final DocumentMetadata metadata) {
        return DocumentInput.withDocumentKeyAndMetadata(
                id,
                List.of(
                        new DocumentField(TITLE_FIELD, title.getBytes(StandardCharsets.UTF_8)),
                        new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                key,
                metadata);
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate = new StaticFieldProjectionPlan(List.of(
                new FieldProjection(
                        TITLE_FIELD,
                        TITLE_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection(
                        BODY_FIELD,
                        BODY_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));

        @Override
        public int routeCount(final String sourceFieldName) {
            return this.delegate.routeCount(sourceFieldName);
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            return this.delegate.route(sourceFieldName, routeOrdinal);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
    }

    private static DocumentKey documentKey(final String value, final long high, final long low) {
        return DocumentKey.of(
                "resident-roundtrip-key-policy-v1",
                value.getBytes(StandardCharsets.UTF_8),
                new TermHash(high, low));
    }

    private static ResidentPersistentResourceBounds metadataBounds(
            final int maxBlockBytes,
            final long maxArenaBytes,
            final long maxDirectoryBytes,
            final long maxMaterializationBytes) {
        return new ResidentPersistentResourceBounds(
                4096,
                1_000_000,
                1_000_000,
                2_000_000,
                8L * 1024L * 1024L,
                128L * 1024L * 1024L,
                16L * 1024L * 1024L,
                16L * 1024L,
                96L * 1024L * 1024L,
                maxBlockBytes,
                maxArenaBytes,
                maxDirectoryBytes,
                maxMaterializationBytes,
                512L * 1024L * 1024L,
                256,
                ResidentLiveDocsRepresentationPolicy.defaults());
    }

    private static DocumentInput[] repeatedBodyDocuments(final String body, final int count) {
        final DocumentInput[] documents = new DocumentInput[count];
        for (int index = 0; index < count; index++) {
            documents[index] = document("doc-" + index, "", body);
        }
        return documents;
    }

    private static int[] sequential(final int count) {
        final int[] values = new int[count];
        for (int index = 0; index < count; index++) {
            values[index] = index;
        }
        return values;
    }

    private static int[] repeatedInt(final int value, final int count) {
        final int[] values = new int[count];
        Arrays.fill(values, value);
        return values;
    }

    private static String repeatedCharacter(final char value, final int count) {
        final char[] values = new char[count];
        Arrays.fill(values, value);
        return new String(values);
    }

    private record DecodedPostings(int[] localDocIds, int[] frequencies) {
    }

    private static final class FixedTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            if (!analyzerId.equals(ANALYZER_ID)) {
                throw new IllegalArgumentException("Unexpected analyzer id: " + analyzerId);
            }
            final String term = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            return new TermHash(high(term), low(term));
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            final TermHash hash = hash(analyzerId, normalizedTermBytes, offset, length);
            destination[0] = hash.high();
            destination[1] = hash.low();
        }

        long high(final String term) {
            if (term.length() > 4096) {
                return 12L;
            }
            return switch (term) {
                case "alpha", "missing" -> 10L;
                case "beta" -> 10L;
                case "bravo" -> 12L;
                case "gamma" -> 11L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }

        long low(final String term) {
            if (term.length() > 4096) {
                return 50L;
            }
            return switch (term) {
                case "alpha" -> 10L;
                case "beta" -> 20L;
                case "gamma" -> 30L;
                case "missing" -> 40L;
                case "bravo" -> 60L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }
    }
}
