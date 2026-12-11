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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentG5PrimaryMalformedLayoutTest {

    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(1L, 2L, 3L, 4L);
    private static final String BODY_FIELD = "body";
    private static final int BODY_FIELD_ID = 1;
    private static final int RECORD_TERM_INDEX = 0;
    private static final int RECORD_PHYSICAL_PAGE_INDEX = 4;
    private static final int RECORD_PAYLOAD_OFFSET = 8;
    private static final int RECORD_PAGE_OFFSET = 12;
    private static final int RECORD_LOGICAL_LENGTH = 16;
    private static final int RECORD_PAYLOAD_LENGTH = 20;
    private static final int RECORD_STRUCTURAL_BYTES = 24;
    private static final int RECORD_DOC_CODEC = 28;
    private static final int RECORD_VALUE_CODEC = 32;
    private static final int RECORD_POSITION_MODE = 36;
    private static final int RECORD_FLAGS = 40;
    private static final int RECORD_POSTING_COUNT = 44;
    private static final int RECORD_FIRST_LOCAL_DOC_ID = 52;
    private static final int RECORD_LAST_LOCAL_DOC_ID = 56;
    private static final int RECORD_NEXT_FIRST_LOCAL_DOC_ID = 60;
    private static final int RECORD_DOC_LANE_OFFSET = 64;
    private static final int RECORD_DOC_LANE_LENGTH = 68;
    private static final int RECORD_VALUE_LANE_OFFSET = 72;
    private static final int RECORD_VALUE_LANE_LENGTH = 76;
    private static final int RECORD_POSITION_REFERENCE_LANE_OFFSET = 80;
    private static final int RECORD_POSITION_REFERENCE_LANE_LENGTH = 84;
    private static final int RECORD_RESERVED_0 = 88;
    private static final int RECORD_RESERVED_1 = 92;
    private static final int RECORD_EXTERNAL_POSITION_STREAM_OFFSET = 96;
    private static final int RECORD_EXTERNAL_POSITION_STREAM_LENGTH = 104;

    @TempDir
    private Path tempDir;
    private int barrelSequence;

    @Test
    void rejectsLogicalPageStructuralMetadataCorruption() throws IOException {
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(
                bytes,
                RECORD_STRUCTURAL_BYTES,
                ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES - 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_DOC_CODEC, 99));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_VALUE_CODEC, 99));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_POSITION_MODE, 99));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_FLAGS, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_RESERVED_0, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_RESERVED_1, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalLong(
                bytes,
                RECORD_EXTERNAL_POSITION_STREAM_OFFSET,
                1L));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalLong(
                bytes,
                RECORD_EXTERNAL_POSITION_STREAM_LENGTH,
                1L));
    }

    @Test
    void rejectsLogicalPageBoundsOwnershipAndCountCorruption() throws IOException {
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_TERM_INDEX, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_PHYSICAL_PAGE_INDEX, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_PAGE_OFFSET, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(
                bytes,
                RECORD_LOGICAL_LENGTH,
                ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES - 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(
                bytes,
                RECORD_PAYLOAD_LENGTH,
                getLogicalInt(bytes, RECORD_PAYLOAD_LENGTH) + 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_PAYLOAD_OFFSET, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_POSTING_COUNT, 0));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_FIRST_LOCAL_DOC_ID, 1));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_LAST_LOCAL_DOC_ID, 4));
        assertNonPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_NEXT_FIRST_LOCAL_DOC_ID, 0));
    }

    @Test
    void rejectsPhysicalPageDirectoryCorruption() throws IOException {
        assertNonPositionalCorruptionRejected(bytes -> putInt(
                bytes,
                physicalPageDirectoryOffset(bytes),
                1));
        assertNonPositionalCorruptionRejected(bytes -> putInt(
                bytes,
                physicalPageDirectoryOffset(bytes) + 4L,
                getInt(bytes, 60L) + 1));
        assertNonPositionalCorruptionRejected(bytes -> putInt(
                bytes,
                physicalPageDirectoryOffset(bytes) + 8L,
                1));
        assertNonPositionalCorruptionRejected(bytes -> putInt(
                bytes,
                physicalPageDirectoryOffset(bytes) + 12L,
                1));
    }

    @Test
    void rejectsDocIdLaneMalformedPayloadAndMetadata() throws IOException {
        assertMultiPostingCorruptionRejected(bytes -> putPayloadByte(bytes, docLaneAbsoluteOffset(bytes), 0));
        assertMultiPostingCorruptionRejected(bytes -> putPayloadByte(bytes, docLaneAbsoluteOffset(bytes), 0x80));
        assertMultiPostingCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_DOC_LANE_OFFSET, 1));
        assertMultiPostingCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_DOC_LANE_LENGTH, 0));
        assertMultiPostingCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_LAST_LOCAL_DOC_ID, 0));
        assertMultiPostingCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_LAST_LOCAL_DOC_ID, 3));
    }

    @Test
    void rejectsBitmapAndContiguousDocIdCodecCorruption() throws IOException {
        final Path bitmapBarrel = writeAdaptiveNonPositionalBarrel(denseBitmapDocuments());
        assertCorruptionRejected(bitmapBarrel, bytes -> putPayloadByte(
                bytes,
                docLaneAbsoluteOffset(bytes) + getLogicalInt(bytes, RECORD_DOC_LANE_LENGTH) - 1L,
                0x80));
        final Path bitmapMinorBarrel = writeAdaptiveNonPositionalBarrel(denseBitmapDocuments());
        assertCorruptionRejected(bitmapMinorBarrel, bytes -> putInt(bytes, 8L,
                ResidentPersistentFormat.G5_ADAPTIVE_DOC_ID_CODECS_MINOR_VERSION - 1));

        final Path contiguousBarrel = writeAdaptiveNonPositionalBarrel(
                document("doc-0", "alpha"),
                document("doc-1", "alpha"),
                document("doc-2", "filler"));
        assertCorruptionRejected(contiguousBarrel, bytes -> putLogicalInt(bytes, RECORD_LAST_LOCAL_DOC_ID, 2));
    }

    @Test
    void rejectsOccurrenceValueLaneMalformedPayloadAndMetadata() throws IOException {
        assertMultiPostingCorruptionRejected(bytes -> putPayloadByte(bytes, valueLaneAbsoluteOffset(bytes), 0));
        assertMultiPostingCorruptionRejected(bytes -> putPayloadByte(bytes, valueLaneAbsoluteOffset(bytes), 0x80));
        assertMultiPostingCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_VALUE_LANE_OFFSET, 0));
        assertMultiPostingCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_VALUE_LANE_LENGTH, 0));
        assertMultiPostingCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_POSTING_COUNT, 3));
    }

    @Test
    void enforcesPositionNoneAndPositionExternalLaneConsistency() throws IOException {
        assertNonPositionalCorruptionRejected(bytes -> {
            putLogicalInt(bytes, RECORD_POSITION_REFERENCE_LANE_LENGTH, 1);
            putLogicalInt(bytes, RECORD_PAYLOAD_LENGTH, getLogicalInt(bytes, RECORD_PAYLOAD_LENGTH) + 1);
            putLogicalInt(bytes, RECORD_LOGICAL_LENGTH, getLogicalInt(bytes, RECORD_LOGICAL_LENGTH) + 1);
        });
        assertPositionalCorruptionRejected(bytes -> putLogicalInt(
                bytes,
                RECORD_POSITION_MODE,
                ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID));
        assertPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_POSITION_REFERENCE_LANE_LENGTH, 0));
        assertPositionalCorruptionRejected(bytes -> putLogicalInt(
                bytes,
                RECORD_POSITION_MODE,
                ResidentPersistentFormat.G5_POSITION_EXTERNAL_MODE_ID + 1));

        final ResidentPersistentEncodedBarrel read = ResidentPersistentBarrelReader.read(writeNonPositionalBarrel(
                document("doc-0", "alpha beta"),
                document("doc-1", "alpha")));
        assertFalse(read.externalPositionsPresent());
    }

    @Test
    void rejectsPositionReferenceLaneMalformedPayloadAndCountMismatch() throws IOException {
        assertPositionalCorruptionRejected(bytes -> {
            final long firstReferenceOffset = positionReferenceLaneAbsoluteOffset(bytes);
            putPayloadByte(bytes, firstReferenceOffset, 0x80);
            putPayloadByte(bytes, firstReferenceOffset + 1L, 0);
        });
        assertPositionalCorruptionRejected(bytes -> {
            final int secondReferenceOffset = secondPositionReferenceAbsoluteOffset(bytes);
            putPayloadByte(bytes, secondReferenceOffset, 0);
        });
        assertPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_POSITION_REFERENCE_LANE_OFFSET, 0));
        assertPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_POSITION_REFERENCE_LANE_LENGTH, 1));
        assertPositionalCorruptionRejected(bytes -> putLogicalInt(bytes, RECORD_POSTING_COUNT, 3));
    }

    @Test
    void ordinaryTraversalReadsPositionNoneAndExternalPagesWithoutPositionLists() throws IOException {
        final Path nonPositionalFile = writeNonPositionalBarrel(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha"));
        final ResidentPersistentEncodedBarrel nonPositional = ResidentPersistentBarrelReader.read(nonPositionalFile);
        assertDecoded(nonPositional.postingIndex().cursor(bodyKey("alpha")), new int[] {0, 1}, new int[] {1, 2});

        final ResidentPersistentEncodedBarrel positional = ResidentPersistentBarrelReader.read(writePositionalBarrel(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha")));
        assertTrue(positional.externalPositionsPresent());
        assertDecoded(positional.postingIndex().cursor(bodyKey("alpha")), new int[] {0, 1}, new int[] {1, 2});
    }

    @Test
    void g5DirectoryRuntimeAccountingIncludesAllLogicalPageArrays() {
        final long bytes = ResidentPersistentBarrelReader.checkedG5DirectoryRuntimeBytes(0, 0, 1, 0);

        assertEquals(ResidentPersistentG5PrimaryLayout.LOGICAL_PAGE_RECORD_BYTES
                + 19L * Integer.BYTES, bytes);
    }

    private void assertNonPositionalCorruptionRejected(final BarrelMutation mutation) throws IOException {
        assertCorruptionRejected(writeNonPositionalBarrel(
                document("doc-0", "alpha"),
                document("doc-1", "alpha")), mutation);
    }

    private void assertMultiPostingCorruptionRejected(final BarrelMutation mutation) throws IOException {
        assertCorruptionRejected(writeNonPositionalBarrel(
                document("doc-0", "alpha"),
                document("doc-1", "alpha")), mutation);
    }

    private void assertPositionalCorruptionRejected(final BarrelMutation mutation) throws IOException {
        assertCorruptionRejected(writePositionalBarrel(
                document("doc-0", "alpha"),
                document("doc-1", "alpha alpha")), mutation);
    }

    private static void assertCorruptionRejected(
            final Path file,
            final BarrelMutation mutation) throws IOException {
        final byte[] bytes = Files.readAllBytes(file);
        mutation.mutate(bytes);
        refreshFooterChecksum(bytes);
        Files.write(file, bytes);

        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentBarrelReader.read(file));
    }

    private Path writeNonPositionalBarrel(final DocumentInput... documents) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(documents));
        return writeBarrel(index);
    }

    private Path writePositionalBarrel(final DocumentInput... documents) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(documents),
                positionalBodySchema());
        return writeBarrel(index);
    }

    private Path writeAdaptiveNonPositionalBarrel(final DocumentInput... documents) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(barrel(documents));
        final int sequence = this.barrelSequence;
        this.barrelSequence++;
        return ResidentPersistentBarrelWriter.write(this.tempDir.resolve("adaptive-barrels-" + sequence),
                200L + sequence, 0L, index);
    }

    private Path writeBarrel(final ResidentEncodedPostingIndex index) throws IOException {
        final int sequence = this.barrelSequence;
        this.barrelSequence++;
        return ResidentPersistentBarrelWriter.write(this.tempDir.resolve("barrels-" + sequence), 100L + sequence, 0L,
                index,
                org.egothor.kernel.resident.ResidentG5DocIdCodecProfile.deltaOnly(),
                ResidentG5PositionProfile.externalOnly());
    }

    private static ResidentBarrel barrel(final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        BODY_FIELD,
                        BODY_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String id, final String body) {
        return DocumentInput.withDocumentMetadata(
                id,
                List.of(new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static DocumentInput[] denseBitmapDocuments() {
        final DocumentInput[] documents = new DocumentInput[23];
        for (int localDocId = 0; localDocId < documents.length; localDocId++) {
            final boolean alpha = localDocId % 4 != 3;
            documents[localDocId] = document("doc-" + localDocId, alpha ? "alpha" : "filler");
        }
        return documents;
    }

    private static SchemaSnapshot positionalBodySchema() {
        final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                "identity",
                FormatTokenizerDescriptor.plainText("identity-config-v1", Map.of()),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(
                        new FieldId(BODY_FIELD_ID),
                        BODY_FIELD,
                        analyzer.analyzerId(),
                        List.of(
                                FieldCapability.EXACT_TERM_SEARCH,
                                FieldCapability.FULL_TEXT_SEARCH,
                                FieldCapability.POSITIONAL_SEARCH))),
                List.of(),
                List.of(analyzer));
    }

    private static void assertDecoded(
            final PostingCursor cursor,
            final int[] expectedLocalDocIds,
            final int[] expectedFrequencies) {
        final int[] localDocIds = new int[4];
        final int[] frequencies = new int[4];
        final int decoded = cursor.decodeNext(localDocIds, frequencies);
        assertArrayEquals(expectedLocalDocIds, Arrays.copyOf(localDocIds, decoded));
        assertArrayEquals(expectedFrequencies, Arrays.copyOf(frequencies, decoded));
        assertEquals(0, cursor.decodeNext(localDocIds, frequencies));
    }

    private static FieldTermKey bodyKey(final String term) {
        final FixedTermHashFunction hash = new FixedTermHashFunction();
        return new FieldTermKey(BODY_FIELD_ID, hash.high(term), hash.low(term));
    }

    private static long physicalPageDirectoryOffset(final byte[] bytes) {
        return regionOffset(bytes, ResidentPersistentRegionKind.PAGE_DIRECTORY);
    }

    private static long logicalPageDirectoryOffset(final byte[] bytes) {
        return regionOffset(bytes, ResidentPersistentRegionKind.SLICE_DIRECTORY);
    }

    private static long payloadRegionOffset(final byte[] bytes) {
        return regionOffset(bytes, ResidentPersistentRegionKind.PAYLOAD);
    }

    private static long regionOffset(final byte[] bytes, final ResidentPersistentRegionKind kind) {
        final ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final long regionTableOffset = header.getLong(64);
        final int regionCount = header.getInt(72);
        final ByteBuffer table = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        for (int index = 0; index < regionCount; index++) {
            final int recordOffset = Math.toIntExact(regionTableOffset
                    + (long) index * ResidentPersistentBarrelWriter.REGION_RECORD_BYTES);
            if (table.getInt(recordOffset) == kind.code()) {
                return table.getLong(recordOffset + 8);
            }
        }
        throw new AssertionError("Region not found: " + kind);
    }

    private static long docLaneAbsoluteOffset(final byte[] bytes) {
        return payloadLaneAbsoluteOffset(bytes, RECORD_DOC_LANE_OFFSET);
    }

    private static long valueLaneAbsoluteOffset(final byte[] bytes) {
        return payloadLaneAbsoluteOffset(bytes, RECORD_VALUE_LANE_OFFSET);
    }

    private static long positionReferenceLaneAbsoluteOffset(final byte[] bytes) {
        return payloadLaneAbsoluteOffset(bytes, RECORD_POSITION_REFERENCE_LANE_OFFSET);
    }

    private static long payloadLaneAbsoluteOffset(final byte[] bytes, final int laneOffsetRecordField) {
        return payloadRegionOffset(bytes)
                + getLogicalInt(bytes, RECORD_PAYLOAD_OFFSET)
                + getLogicalInt(bytes, laneOffsetRecordField);
    }

    private static int secondPositionReferenceAbsoluteOffset(final byte[] bytes) {
        final int start = Math.toIntExact(positionReferenceLaneAbsoluteOffset(bytes));
        final int limit = start + getLogicalInt(bytes, RECORD_POSITION_REFERENCE_LANE_LENGTH);
        final long first = ResidentDeltaPack7CodecV0.readUnsignedInt(bytes, start, limit);
        return ResidentDeltaPack7CodecV0.nextOffset(first);
    }

    private static int getLogicalInt(final byte[] bytes, final int relativeOffset) {
        return getInt(bytes, logicalPageDirectoryOffset(bytes) + relativeOffset);
    }

    private static void putLogicalInt(
            final byte[] bytes,
            final int relativeOffset,
            final int value) {
        putInt(bytes, logicalPageDirectoryOffset(bytes) + relativeOffset, value);
    }

    private static void putLogicalLong(
            final byte[] bytes,
            final int relativeOffset,
            final long value) {
        putLong(bytes, logicalPageDirectoryOffset(bytes) + relativeOffset, value);
    }

    private static int getInt(final byte[] bytes, final long offset) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(Math.toIntExact(offset));
    }

    private static void putInt(final byte[] bytes, final long offset, final int value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(Math.toIntExact(offset), value);
    }

    private static void putLong(final byte[] bytes, final long offset, final long value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong(Math.toIntExact(offset), value);
    }

    private static void putPayloadByte(final byte[] bytes, final long offset, final int value) {
        bytes[Math.toIntExact(offset)] = (byte) value;
    }

    private static void refreshFooterChecksum(final byte[] bytes) {
        final int footerOffset = bytes.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES;
        final CRC32C checksum = new CRC32C();
        checksum.update(bytes, 0, footerOffset);
        putLong(bytes, footerOffset + 24L, checksum.getValue());
    }

    private interface BarrelMutation {

        void mutate(byte[] bytes) throws IOException;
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
            final String value = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            return new TermHash(high(value), low(value));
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

        private long high(final String term) {
            return "alpha".equals(term) ? 10L : 20L;
        }

        private long low(final String term) {
            return "alpha".equals(term) ? 10L : 20L;
        }
    }
}
