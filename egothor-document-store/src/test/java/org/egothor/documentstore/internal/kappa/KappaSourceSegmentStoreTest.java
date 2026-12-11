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

package org.egothor.documentstore.internal.kappa;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for sealed Kappa source segment payload artifacts.
 */
final class KappaSourceSegmentStoreTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final DocumentStoreDomainId OTHER_DOMAIN_ID = new DocumentStoreDomainId("kds-legal");
    private static final KappaCatalogGenerationId GENERATION_ID = new KappaCatalogGenerationId(1L);
    private static final KappaCatalogGenerationId OTHER_GENERATION_ID = new KappaCatalogGenerationId(2L);
    private static final KappaSourceSegmentId SEGMENT_ID = new KappaSourceSegmentId(7L);
    private static final KappaSourceSegmentId OTHER_SEGMENT_ID = new KappaSourceSegmentId(8L);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void writesReopensAndReadsMultiplePayloadRecordsFromOneSegmentArtifact() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] firstPayload = "first source payload".getBytes(StandardCharsets.UTF_8);
        final byte[] secondPayload = "second source payload".getBytes(StandardCharsets.UTF_8);
        final KappaSourceSegmentPublicationResult publication = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID,
                List.of(firstPayload, secondPayload));
        final KappaSourceSegmentDescriptor descriptor = publication.descriptor();
        final KappaSourceSegmentDescriptor reopened = KappaSourceSegmentStore.openSegment(
                root,
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID);
        final KappaDomainCatalogLayout layout = layout(root);

        assertEquals(1, countFiles(layout.segmentsDirectory()));
        Files.write(layout.segmentsDirectory().resolve("unknown.kpsg"), new byte[] {1, 2, 3});
        Files.write(layout.sourceSegmentStagingFile(GENERATION_ID, new KappaSourceSegmentId(99L)), new byte[] {4, 5, 6});
        final KappaSourceSegmentDescriptor reopenedWithUnknowns = KappaSourceSegmentStore.openSegment(
                root,
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID);

        assertEquals(descriptor, reopened);
        assertEquals(reopened, reopenedWithUnknowns);
        assertTrue(isDirectoryForceClassification(publication.domainDirectoryBeforePublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.segmentsDirectoryBeforePublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.stagingDirectoryBeforePublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.segmentDirectoryAfterPublicationForce()));
        assertEquals(
                "source-segment-g00000000000000000001-s00000000000000000007.kpsg",
                SEGMENT_ID.fileName(GENERATION_ID));
        assertEquals(2, reopened.records().size());
        assertEquals(KappaSha256Fingerprint.digest(firstPayload), reopened.record(0).sourceContentFingerprint());
        assertEquals(KappaSha256Fingerprint.digest(firstPayload), reopened.record(0).storedPayloadFingerprint());
        assertEquals(KappaSha256Fingerprint.digest(secondPayload), reopened.record(1).sourceContentFingerprint());
        assertEquals(KappaSha256Fingerprint.digest(secondPayload), reopened.record(1).storedPayloadFingerprint());
        assertArrayEquals(firstPayload, KappaSourceSegmentStore.readPayloadRecord(root, reopened, 0));
        assertArrayEquals(secondPayload, KappaSourceSegmentStore.readPayloadRecord(root, reopened, 1));
        assertTrue(Files.exists(layout.sourceSegmentFile(GENERATION_ID, SEGMENT_ID)));
    }

    @Test
    void segmentArtifactNamesIncludeOwnerGenerationAndSegmentId() {
        final String fileName = SEGMENT_ID.fileName(GENERATION_ID);
        final KappaSourceSegmentFileName parsed = KappaSourceSegmentId.parseFileName(fileName);

        assertEquals("source-segment-g00000000000000000001-s00000000000000000007.kpsg", fileName);
        assertEquals(GENERATION_ID, parsed.ownerGenerationId());
        assertEquals(SEGMENT_ID, parsed.segmentId());
        assertEquals(fileName, parsed.fileName());
        assertEquals(fileName, SEGMENT_ID.fileName(GENERATION_ID));
    }

    @Test
    void missingSegmentFileFailsClosed() {
        assertThrows(IOException.class, () -> KappaSourceSegmentStore.openSegment(
                root(),
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID));
    }

    @Test
    void malformedSegmentHeadersFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] bytes = writeValidSegment(root);

        assertFailsAfterOverwrite(root, patchByte(bytes, 0, 0x7f));
        assertFailsAfterOverwrite(root, patchByte(bytes, KappaSourceSegmentFormat.VERSION_OFFSET + 1, 0x02));
        assertFailsAfterOverwrite(root, copy(bytes, KappaSourceSegmentFormat.HEADER_LENGTH - 1));
    }

    @Test
    void truncatedDirectoryAndPayloadFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] bytes = writeValidSegment(root);
        final int oneEntryPlusPartialSecond =
                KappaSourceSegmentFormat.HEADER_LENGTH + KappaSourceSegmentFormat.DIRECTORY_ENTRY_LENGTH + 1;

        assertFailsAfterOverwrite(root, copy(bytes, oneEntryPlusPartialSecond));
        assertFailsAfterOverwrite(root, copy(bytes, bytes.length - 1));
    }

    @Test
    void wrongDomainGenerationAndSegmentBindingFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        writeValidSegment(root);

        assertFailsAfterOverwrite(root, KappaSourceSegmentFormat.encode(
                OTHER_DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID,
                payloads()));
        assertFailsAfterOverwrite(root, KappaSourceSegmentFormat.encode(
                DOMAIN_ID,
                OTHER_GENERATION_ID,
                SEGMENT_ID,
                payloads()));
        assertFailsAfterOverwrite(root, KappaSourceSegmentFormat.encode(
                DOMAIN_ID,
                GENERATION_ID,
                OTHER_SEGMENT_ID,
                payloads()));
    }

    @Test
    void malformedRecordDirectoryFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] bytes = writeValidSegment(root);

        assertFailsAfterOverwrite(root, patchLong(
                bytes,
                KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET + KappaSourceSegmentFormat.ENTRY_STORED_LENGTH_OFFSET,
                Long.MAX_VALUE));
        final byte[] outsidePayloadBounds = patchLong(
                patchLong(
                        bytes,
                        KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET
                                + KappaSourceSegmentFormat.ENTRY_STORED_LENGTH_OFFSET,
                        9_999L),
                KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET
                        + KappaSourceSegmentFormat.ENTRY_STORED_LENGTH_OFFSET
                        + Long.BYTES,
                9_999L);
        assertFailsAfterOverwrite(root, outsidePayloadBounds);
        assertFailsAfterOverwrite(root, patchLong(
                bytes,
                KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET
                        + KappaSourceSegmentFormat.DIRECTORY_ENTRY_LENGTH
                        + KappaSourceSegmentFormat.ENTRY_PAYLOAD_OFFSET,
                0L));
        assertFailsAfterOverwrite(root, patchInt(
                bytes,
                KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET + KappaSourceSegmentFormat.ENTRY_COMPRESSION_KIND_OFFSET,
                1));
        assertFailsAfterOverwrite(root, patchInt(
                bytes,
                KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET + KappaSourceSegmentFormat.ENTRY_STORAGE_KIND_OFFSET,
                99));
    }

    @Test
    void fingerprintMismatchFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] bytes = writeValidSegment(root);

        bytes[bytes.length - 1] = (byte) (bytes[bytes.length - 1] ^ 0x01);
        assertFailsAfterOverwrite(root, bytes);
    }

    @Test
    void descriptorsRejectInvalidBoundsAndOrdinals() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID,
                payloads()).descriptor();
        final KappaSha256Fingerprint fingerprint = KappaSha256Fingerprint.digest("x".getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalArgumentException.class, () -> new KappaSourcePayloadRecord(
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID,
                0,
                Long.MAX_VALUE,
                1L,
                1L,
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                fingerprint,
                fingerprint));
        assertThrows(IllegalArgumentException.class, () -> descriptor.record(2));
    }

    @Test
    void unsafeSegmentFileNamesAndPathEscapesAreRejected() {
        final KappaDomainCatalogLayout layout = layout(root());

        assertThrows(IllegalArgumentException.class, () -> layout.sourceSegmentFile("../outside.kpsg"));
        assertThrows(IllegalArgumentException.class, () -> layout.sourceSegmentFile("source-segment-one.kpsg"));
        assertThrows(IllegalArgumentException.class, () -> layout.sourceSegmentFile(
                "source-segment-00000000000000000007.kpsg"));
        assertThrows(IllegalArgumentException.class, () -> KappaSourceSegmentId.parseFileName(
                "source-segment-g00000000000000000001-s00000000000000000007.gdbb"));
    }

    @Test
    void directoryForceClassificationIsExplicit() {
        assertEquals(
                KappaDirectoryForceResult.UNSUPPORTED,
                KappaDirectoryForce.classifyFailure(new UnsupportedOperationException("unsupported")));
        assertEquals(
                KappaDirectoryForceResult.FAILED_BEST_EFFORT,
                KappaDirectoryForce.classifyFailure(new IOException("failed")));
        final KappaSourceSegmentPublicationResult result = new KappaSourceSegmentPublicationResult(
                descriptorForForceResult(),
                KappaDirectoryForceResult.UNSUPPORTED,
                KappaDirectoryForceResult.FAILED_BEST_EFFORT,
                KappaDirectoryForceResult.UNSUPPORTED,
                KappaDirectoryForceResult.FAILED_BEST_EFFORT);

        assertEquals(KappaDirectoryForceResult.FAILED_BEST_EFFORT, result.segmentDirectoryAfterPublicationForce());
        assertFalse(result.toString().contains(temporaryDirectory.toString()));
    }

    private byte[] writeValidSegment(final KappaStorageRoot root) throws IOException {
        KappaSourceSegmentStore.writeSealedSegment(root, DOMAIN_ID, GENERATION_ID, SEGMENT_ID, payloads());
        return Files.readAllBytes(layout(root).sourceSegmentFile(GENERATION_ID, SEGMENT_ID));
    }

    private void assertFailsAfterOverwrite(final KappaStorageRoot root, final byte[] bytes) throws IOException {
        Files.write(layout(root).sourceSegmentFile(GENERATION_ID, SEGMENT_ID), bytes);
        assertThrows(IllegalArgumentException.class, () -> KappaSourceSegmentStore.openSegment(
                root,
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID));
    }

    private static byte[] patchByte(final byte[] source, final int offset, final int value) {
        final byte[] copy = source.clone();
        copy[offset] = (byte) value;
        return copy;
    }

    private static byte[] patchInt(final byte[] source, final int offset, final int value) {
        final byte[] copy = source.clone();
        ByteBuffer.wrap(copy).order(ByteOrder.BIG_ENDIAN).putInt(offset, value);
        return copy;
    }

    private static byte[] patchLong(final byte[] source, final int offset, final long value) {
        final byte[] copy = source.clone();
        ByteBuffer.wrap(copy).order(ByteOrder.BIG_ENDIAN).putLong(offset, value);
        return copy;
    }

    private static byte[] copy(final byte[] source, final int length) {
        final byte[] copy = new byte[length];
        System.arraycopy(source, 0, copy, 0, length);
        return copy;
    }

    private static int countFiles(final Path directory) throws IOException {
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (final Path ignored : stream) {
                count++;
            }
        }
        return count;
    }

    private static boolean isDirectoryForceClassification(final KappaDirectoryForceResult result) {
        return result == KappaDirectoryForceResult.FORCED
                || result == KappaDirectoryForceResult.UNSUPPORTED
                || result == KappaDirectoryForceResult.FAILED_BEST_EFFORT;
    }

    private static KappaSourceSegmentDescriptor descriptorForForceResult() {
        final KappaSha256Fingerprint fingerprint = KappaSha256Fingerprint.digestUtf8("force-result");
        final KappaSourcePayloadRecord record = new KappaSourcePayloadRecord(
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID,
                0,
                0L,
                1L,
                1L,
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                fingerprint,
                fingerprint);
        return new KappaSourceSegmentDescriptor(
                DOMAIN_ID,
                GENERATION_ID,
                SEGMENT_ID,
                SEGMENT_ID.fileName(GENERATION_ID),
                KappaSourceSegmentFormat.HEADER_LENGTH + KappaSourceSegmentFormat.DIRECTORY_ENTRY_LENGTH + 1L,
                KappaSourceSegmentFormat.HEADER_LENGTH + KappaSourceSegmentFormat.DIRECTORY_ENTRY_LENGTH,
                1L,
                fingerprint,
                List.of(record));
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("store"));
    }

    private static KappaDomainCatalogLayout layout(final KappaStorageRoot root) {
        return KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
    }

    private static List<byte[]> payloads() {
        return List.of(
                "first source payload".getBytes(StandardCharsets.UTF_8),
                "second source payload".getBytes(StandardCharsets.UTF_8));
    }
}
