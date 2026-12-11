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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for Kappa-owned catalog publication and reopen.
 */
final class KappaCatalogStoreTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final DocumentStoreDomainId OTHER_DOMAIN_ID = new DocumentStoreDomainId("kds-legal");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT =
            KappaSha256Fingerprint.digestUtf8("basic-standard-policy");
    private static final KappaCatalogGenerationId FIRST_GENERATION = new KappaCatalogGenerationId(1L);
    private static final KappaCatalogGenerationId SECOND_GENERATION = new KappaCatalogGenerationId(2L);
    private static final KappaSourceSegmentId FIRST_SEGMENT = new KappaSourceSegmentId(7L);
    private static final KappaSourceSegmentId SECOND_SEGMENT = new KappaSourceSegmentId(8L);
    private static final StoredItemId FIRST_ITEM = new StoredItemId("itm-contract");
    private static final StoredItemId SECOND_ITEM = new StoredItemId("itm-invoice");
    private static final StoredItemVersionId FIRST_ITEM_VERSION = new StoredItemVersionId("ivn-contract-v1");
    private static final StoredItemVersionId SECOND_ITEM_VERSION = new StoredItemVersionId("ivn-invoice-v1");
    private static final StoredFileEntryId FIRST_FILE = new StoredFileEntryId("fle-main");
    private static final StoredFileEntryId SECOND_FILE = new StoredFileEntryId("fle-attachment");
    private static final StoredFileVersionId FIRST_FILE_VERSION = new StoredFileVersionId("fvn-main-v1");
    private static final StoredFileVersionId SECOND_FILE_VERSION = new StoredFileVersionId("fvn-attachment-v1");

    @TempDir
    private Path temporaryDirectory;

    @Test
    void publishesAndReopensEmptyDomainThroughCurrentPointerOnly() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaCatalogPublicationResult firstPublication = KappaCatalogStore.publishNextEmptyDomain(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT);
        final KappaDomainCatalogSnapshot first = firstPublication.snapshot();

        Files.write(layout.generationsDirectory().resolve("unknown-file"), new byte[] {1, 2, 3});
        Files.write(layout.generationStagingFile(new KappaCatalogGenerationId(99L)), new byte[] {4, 5, 6});
        Files.write(layout.currentStagingFile(), new byte[] {7, 8, 9});

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final KappaDomainCatalogSnapshot second = KappaCatalogStore.publishNextEmptyDomain(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT).snapshot();

        assertEquals(FIRST_GENERATION, first.generationId());
        assertTrue(isDirectoryForceClassification(firstPublication.generationDirectoryAfterPublicationForce()));
        assertTrue(isDirectoryForceClassification(firstPublication.currentPointerDirectoryAfterPublicationForce()));
        assertEquals(List.of(), first.segmentEntries());
        assertEquals(first, reopened);
        assertEquals(SECOND_GENERATION, second.generationId());
        assertEquals(List.of(), second.segmentEntries());
    }

    @Test
    void publishesAndReopensCatalogWithOneSegmentEntry() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");

        final KappaDomainCatalogSnapshot published = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(entry)).snapshot();
        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(List.of(entry), published.segmentEntries());
        assertEquals(published, reopened);
    }

    @Test
    void publishesAndReopensCatalogWithMultipleSegmentEntries() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry first = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final KappaCatalogSegmentEntry second = writeSegmentEntry(root, FIRST_GENERATION, SECOND_SEGMENT, "second");

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(first, second)).snapshot();

        assertEquals(List.of(first, second), reopened.segmentEntries());
    }

    @Test
    void activeSegmentsAreCatalogSelectedNotDirectoryScanned() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaCatalogSegmentEntry selected = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "selected");

        KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                SECOND_SEGMENT,
                payloads("orphan"));
        Files.write(layout.segmentsDirectory().resolve(
                        "source-segment-g00000000000000000001-s00000000000000000088.kpsg"),
                new byte[] {1, 2, 3});
        Files.write(layout.sourceSegmentStagingFile(FIRST_GENERATION, new KappaSourceSegmentId(89L)),
                new byte[] {4, 5, 6});

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(selected)).snapshot();

        assertEquals(List.of(selected), reopened.segmentEntries());
        assertTrue(Files.exists(layout.sourceSegmentFile(FIRST_GENERATION, SECOND_SEGMENT)));
        assertTrue(Files.exists(layout.sourceSegmentStagingFile(FIRST_GENERATION, new KappaSourceSegmentId(89L))));
    }

    @Test
    void missingReferencedSegmentFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        KappaCatalogStore.publishDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT, List.of(entry));

        Files.delete(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                .sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT));

        assertThrows(IOException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void malformedReferencedSegmentFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        KappaCatalogStore.publishDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT, List.of(entry));

        Files.write(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                        .sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT),
                new byte[] {1, 2, 3});

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void referencedSegmentWithWrongDomainGenerationOrSegmentBindingFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        KappaCatalogStore.publishDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT, List.of(entry));

        Files.write(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT), KappaSourceSegmentFormat.encode(
                OTHER_DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                payloads("wrong-domain")));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        Files.write(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT), KappaSourceSegmentFormat.encode(
                DOMAIN_ID,
                SECOND_GENERATION,
                FIRST_SEGMENT,
                payloads("wrong-generation")));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        Files.write(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT), KappaSourceSegmentFormat.encode(
                DOMAIN_ID,
                FIRST_GENERATION,
                SECOND_SEGMENT,
                payloads("wrong-segment")));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void referencedSegmentWithMalformedDirectoryFailsClosedDuringCatalogReopen() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        KappaCatalogStore.publishDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT, List.of(entry));

        Files.write(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT), patchInt(
                Files.readAllBytes(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT)),
                KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET + KappaSourceSegmentFormat.ENTRY_COMPRESSION_KIND_OFFSET,
                1));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        Files.write(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT), patchInt(
                KappaSourceSegmentFormat.encode(DOMAIN_ID, FIRST_GENERATION, FIRST_SEGMENT, payloads("first")),
                KappaSourceSegmentFormat.FIRST_ENTRY_OFFSET + KappaSourceSegmentFormat.ENTRY_STORAGE_KIND_OFFSET,
                99));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void referencedSegmentWithWrongLengthOrFingerprintFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final KappaCatalogSegmentEntry wrongLength = new KappaCatalogSegmentEntry(
                entry.domainId(),
                entry.catalogGenerationId(),
                entry.segmentOwnerGenerationId(),
                entry.segmentId(),
                entry.fileName(),
                entry.artifactLength() + 1L,
                entry.recordCount(),
                entry.segmentFormatVersion(),
                entry.segmentFingerprint(),
                entry.domainBindingFingerprint());
        final KappaCatalogSegmentEntry wrongFingerprint = new KappaCatalogSegmentEntry(
                entry.domainId(),
                entry.catalogGenerationId(),
                entry.segmentOwnerGenerationId(),
                entry.segmentId(),
                entry.fileName(),
                entry.artifactLength(),
                entry.recordCount(),
                entry.segmentFormatVersion(),
                KappaSha256Fingerprint.digestUtf8("not-the-segment"),
                entry.domainBindingFingerprint());

        writeGenerationAndCurrent(root, FIRST_GENERATION, KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(wrongLength)));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        writeGenerationAndCurrent(root, FIRST_GENERATION, KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(wrongFingerprint)));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void referencedSegmentWithWrongHeaderFingerprintFailsDuringCatalogReopen() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        KappaCatalogStore.publishDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT, List.of(entry));

        Files.write(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT), patchByteXor(
                Files.readAllBytes(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT)),
                KappaSourceSegmentFormat.SEGMENT_FINGERPRINT_OFFSET,
                0x7f));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void catalogReopenIsShallowAndPayloadCorruptionFailsWhenPayloadIsRead() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "first");
        final KappaCatalogSegmentEntry entry = KappaCatalogSegmentEntry.fromDescriptor(descriptor);
        KappaCatalogStore.publishDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT, List.of(entry));
        final Path segmentFile = layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT);
        final byte[] corrupted = Files.readAllBytes(segmentFile);
        corrupted[corrupted.length - 1] = (byte) (corrupted[corrupted.length - 1] ^ 0x01);
        Files.write(segmentFile, corrupted);

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor shallowDescriptor = KappaSourceSegmentStore.openSegmentShallow(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT);

        assertEquals(List.of(entry), reopened.segmentEntries());
        assertEquals(descriptor, shallowDescriptor);
        assertThrows(IllegalArgumentException.class, () -> KappaSourceSegmentStore.readPayloadRecord(
                root,
                shallowDescriptor,
                0));
        assertThrows(IllegalArgumentException.class, () -> KappaSourceSegmentStore.openSegment(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT));
    }

    @Test
    void duplicateSegmentIdAndFileNameInCatalogFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry first = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final KappaCatalogSegmentEntry second = writeSegmentEntry(root, FIRST_GENERATION, SECOND_SEGMENT, "second");

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(first, first)));

        final byte[] generation = KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(first, second));
        final int secondEntry = KappaCatalogFormat.FIRST_SEGMENT_ENTRY_OFFSET + KappaCatalogFormat.SEGMENT_ENTRY_LENGTH;
        ByteBuffer.wrap(generation).order(ByteOrder.BIG_ENDIAN).putLong(secondEntry, FIRST_SEGMENT.sequence());
        patchEntryFileName(generation, secondEntry, FIRST_SEGMENT.fileName(FIRST_GENERATION));
        rewriteGenerationFingerprint(generation);
        writeGenerationAndCurrent(root, FIRST_GENERATION, generation);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void unsafeSegmentFileNameInCatalogFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final byte[] generation = KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(entry));
        patchEntryFileName(generation, KappaCatalogFormat.FIRST_SEGMENT_ENTRY_OFFSET, "../bad-name.kpsg");
        rewriteGenerationFingerprint(generation);
        writeGenerationAndCurrent(root, FIRST_GENERATION, generation);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void catalogSegmentEntryRejectsOwnerGenerationFilenameMismatch() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");

        assertThrows(IllegalArgumentException.class, () -> new KappaCatalogSegmentEntry(
                entry.domainId(),
                entry.catalogGenerationId(),
                entry.segmentOwnerGenerationId(),
                entry.segmentId(),
                entry.segmentId().fileName(SECOND_GENERATION),
                entry.artifactLength(),
                entry.recordCount(),
                entry.segmentFormatVersion(),
                entry.segmentFingerprint(),
                entry.domainBindingFingerprint()));
        assertThrows(IllegalArgumentException.class, () -> new KappaCatalogSegmentEntry(
                entry.domainId(),
                entry.catalogGenerationId(),
                SECOND_GENERATION,
                entry.segmentId(),
                entry.fileName(),
                entry.artifactLength(),
                entry.recordCount(),
                entry.segmentFormatVersion(),
                entry.segmentFingerprint(),
                entry.domainBindingFingerprint()));
    }

    @Test
    void catalogSegmentCountLimitIsEnforced() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final KappaCatalogSegmentEntry[] tooMany = new KappaCatalogSegmentEntry[
                KappaCatalogFormat.MAX_SEGMENT_COUNT + 1];
        Arrays.fill(tooMany, entry);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(tooMany)));
    }

    @Test
    void malformedSegmentDirectoryFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final byte[] generation = KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(entry));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.decodeGeneration(
                Arrays.copyOf(generation, generation.length - 1),
                DOMAIN_ID));

        final byte[] badEntryLength = generation.clone();
        ByteBuffer.wrap(badEntryLength).order(ByteOrder.BIG_ENDIAN).putInt(
                KappaCatalogFormat.GENERATION_SEGMENT_ENTRY_LENGTH_OFFSET,
                KappaCatalogFormat.SEGMENT_ENTRY_LENGTH + 1);
        rewriteGenerationFingerprint(badEntryLength);
        writeGenerationAndCurrent(root, FIRST_GENERATION, badEntryLength);
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void nonzeroReservedFieldsInSegmentEntryFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final byte[] generation = KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(entry));
        final int reservedIntOffset = KappaCatalogFormat.FIRST_SEGMENT_ENTRY_OFFSET
                + KappaCatalogFormat.ENTRY_RESERVED_INT_OFFSET;
        final int reservedLongOffset = KappaCatalogFormat.FIRST_SEGMENT_ENTRY_OFFSET
                + KappaCatalogFormat.ENTRY_RESERVED_LONGS_OFFSET;

        ByteBuffer.wrap(generation).order(ByteOrder.BIG_ENDIAN).putInt(reservedIntOffset, 1);
        rewriteGenerationFingerprint(generation);
        writeGenerationAndCurrent(root, FIRST_GENERATION, generation);
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        final byte[] secondGeneration = KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(entry));
        ByteBuffer.wrap(secondGeneration).order(ByteOrder.BIG_ENDIAN).putLong(reservedLongOffset, 1L);
        rewriteGenerationFingerprint(secondGeneration);
        writeGenerationAndCurrent(root, FIRST_GENERATION, secondGeneration);
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void secondPublicationAdvancesGenerationAndSelectsNewDirectory() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry first = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        KappaCatalogStore.publishDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT, List.of(first));
        final KappaCatalogSegmentEntry second = writeSegmentEntry(root, SECOND_GENERATION, SECOND_SEGMENT, "second");

        final KappaDomainCatalogSnapshot secondSnapshot = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                SECOND_GENERATION,
                POLICY_FINGERPRINT,
                List.of(second)).snapshot();
        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(SECOND_GENERATION, secondSnapshot.generationId());
        assertEquals(List.of(second), secondSnapshot.segmentEntries());
        assertEquals(secondSnapshot, reopened);
        assertTrue(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                .generationFile(FIRST_GENERATION)));
    }

    @Test
    void finalGenerationCatalogFilesAreCreateOnce() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaDomainCatalogSnapshot first = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of()).snapshot();
        final byte[] originalGeneration = Files.readAllBytes(layout.generationFile(FIRST_GENERATION));
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");

        assertThrows(IOException.class, () -> KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(entry)));

        assertEquals(first, KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
        assertArrayEquals(originalGeneration, Files.readAllBytes(layout.generationFile(FIRST_GENERATION)));
    }

    @Test
    void finalSourceSegmentFilesAreCreateOnce() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor first = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "first");
        final byte[] originalSegment = Files.readAllBytes(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT));

        assertThrows(IOException.class, () -> KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                payloads("replacement")));

        assertEquals(first, KappaSourceSegmentStore.openSegment(root, DOMAIN_ID, FIRST_GENERATION, FIRST_SEGMENT));
        assertEquals("first", new String(KappaSourceSegmentStore.readPayloadRecord(root, first, 0), StandardCharsets.UTF_8));
        assertArrayEquals(originalSegment, Files.readAllBytes(layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT)));
    }

    @Test
    void laterCatalogGenerationCarriesForwardOlderSealedSegment() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor firstDescriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "first");
        final KappaCatalogSegmentEntry firstInFirstGeneration =
                KappaCatalogSegmentEntry.fromDescriptor(FIRST_GENERATION, firstDescriptor);
        KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(firstInFirstGeneration));
        final KappaCatalogSegmentEntry carriedForward =
                KappaCatalogSegmentEntry.fromDescriptor(SECOND_GENERATION, firstDescriptor);
        final KappaCatalogSegmentEntry second = writeSegmentEntry(root, SECOND_GENERATION, SECOND_SEGMENT, "second");

        final KappaDomainCatalogSnapshot secondSnapshot = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                SECOND_GENERATION,
                POLICY_FINGERPRINT,
                List.of(carriedForward, second)).snapshot();
        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(List.of(carriedForward, second), secondSnapshot.segmentEntries());
        assertEquals(secondSnapshot, reopened);
        assertEquals(SECOND_GENERATION, reopened.segmentEntries().get(0).catalogGenerationId());
        assertEquals(FIRST_GENERATION, reopened.segmentEntries().get(0).segmentOwnerGenerationId());
        assertTrue(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                .sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT)));
        assertEquals("first", new String(KappaSourceSegmentStore.readPayloadRecord(root, firstDescriptor, 0),
                StandardCharsets.UTF_8));
    }

    @Test
    void publishesReopensAndReadsOneItemWithOneCurrentFile() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final KappaCatalogSegmentEntry segmentEntry = KappaCatalogSegmentEntry.fromDescriptor(descriptor);
        final KappaCatalogFileVersionEntry fileVersion = fileVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                FIRST_FILE,
                FIRST_FILE_VERSION,
                0,
                descriptor.record(0));

        final KappaDomainCatalogSnapshot snapshot = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(segmentEntry),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersion)).snapshot();
        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(snapshot, reopened);
        assertEquals(List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)), reopened.itemEntries());
        assertEquals(List.of(fileVersion), reopened.currentFileVersions(FIRST_ITEM));
        assertArrayEquals(
                "contract-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE));
    }

    @Test
    void multiFileCurrentItemPreservesDeterministicFileOrder() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                List.of(
                        "main-payload".getBytes(StandardCharsets.UTF_8),
                        "attachment-payload".getBytes(StandardCharsets.UTF_8))).descriptor();
        final KappaCatalogSegmentEntry segmentEntry = KappaCatalogSegmentEntry.fromDescriptor(descriptor);
        final KappaCatalogFileVersionEntry main = fileVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                FIRST_FILE,
                FIRST_FILE_VERSION,
                0,
                descriptor.record(0));
        final KappaCatalogFileVersionEntry attachment = fileVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                SECOND_FILE,
                SECOND_FILE_VERSION,
                1,
                descriptor.record(1));

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(segmentEntry),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 2)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 2)),
                List.of(main, attachment)).snapshot();

        assertEquals(List.of(main, attachment), reopened.currentFileVersions(FIRST_ITEM));
        assertArrayEquals(
                "main-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE));
        assertArrayEquals(
                "attachment-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, SECOND_FILE));
    }

    @Test
    void publishesAndReopensMultipleCurrentItems() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor firstDescriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final KappaSourceSegmentDescriptor secondDescriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                SECOND_SEGMENT,
                "invoice-payload");
        final KappaCatalogFileVersionEntry firstFile = fileVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                FIRST_FILE,
                FIRST_FILE_VERSION,
                0,
                firstDescriptor.record(0));
        final KappaCatalogFileVersionEntry secondFile = fileVersion(
                SECOND_ITEM,
                SECOND_ITEM_VERSION,
                SECOND_FILE,
                SECOND_FILE_VERSION,
                0,
                secondDescriptor.record(0));

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(
                        KappaCatalogSegmentEntry.fromDescriptor(firstDescriptor),
                        KappaCatalogSegmentEntry.fromDescriptor(secondDescriptor)),
                List.of(
                        item(FIRST_ITEM, FIRST_ITEM_VERSION, 1),
                        item(SECOND_ITEM, SECOND_ITEM_VERSION, 1)),
                List.of(
                        itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1),
                        itemVersion(SECOND_ITEM, SECOND_ITEM_VERSION, FIRST_GENERATION, 1, 1)),
                List.of(firstFile, secondFile)).snapshot();

        assertEquals(2, reopened.itemEntries().size());
        assertArrayEquals(
                "contract-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE));
        assertArrayEquals(
                "invoice-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, SECOND_ITEM, SECOND_FILE));
    }

    @Test
    void activeItemPayloadReferencesAreCatalogSelectedNotDirectoryScanned() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor selected = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "selected-payload");
        KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                SECOND_SEGMENT,
                payloads("orphan-payload"));
        Files.write(layout.segmentsDirectory().resolve(
                        "source-segment-g00000000000000000001-s00000000000000000088.kpsg"),
                new byte[] {1, 2, 3});
        final KappaCatalogFileVersionEntry fileVersion = fileVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                FIRST_FILE,
                FIRST_FILE_VERSION,
                0,
                selected.record(0));

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(selected)),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersion)).snapshot();

        assertEquals(List.of(KappaCatalogSegmentEntry.fromDescriptor(selected)), reopened.segmentEntries());
        assertEquals(List.of(fileVersion), reopened.fileVersionEntries());
        assertArrayEquals(
                "selected-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE));
    }

    @Test
    void logicalPayloadReferenceMismatchesFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final KappaCatalogSegmentEntry segmentEntry = KappaCatalogSegmentEntry.fromDescriptor(descriptor);
        final KappaCatalogFileVersionEntry validFile = fileVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                FIRST_FILE,
                FIRST_FILE_VERSION,
                0,
                descriptor.record(0));

        writeGenerationAndCurrent(root, FIRST_GENERATION, KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(validFile)));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        writeGenerationAndCurrent(root, FIRST_GENERATION, KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(segmentEntry),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersionWithReference(validFile, new KappaCatalogPayloadReference(
                        DOMAIN_ID,
                        FIRST_GENERATION,
                        FIRST_SEGMENT,
                        1,
                        descriptor.record(0).payloadOffset(),
                        descriptor.record(0).storedLength(),
                        descriptor.record(0).originalLength(),
                        KappaVersionStorageKind.FULL_PAYLOAD,
                        KappaCompressionKind.NONE,
                        descriptor.record(0).sourceContentFingerprint(),
                        descriptor.record(0).storedPayloadFingerprint())))));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        assertMalformedReferenceFails(root, segmentEntry, validFile, descriptor.record(0).storedLength() + 1L,
                descriptor.record(0).sourceContentFingerprint(), descriptor.record(0).storedPayloadFingerprint());
        assertThrows(IllegalArgumentException.class, () -> new KappaCatalogPayloadReference(
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                descriptor.record(0).recordOrdinal(),
                descriptor.record(0).payloadOffset(),
                descriptor.record(0).storedLength(),
                descriptor.record(0).originalLength(),
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                KappaSha256Fingerprint.digestUtf8("wrong-source"),
                descriptor.record(0).storedPayloadFingerprint()));
        assertThrows(IllegalArgumentException.class, () -> new KappaCatalogPayloadReference(
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                descriptor.record(0).recordOrdinal(),
                descriptor.record(0).payloadOffset(),
                descriptor.record(0).storedLength(),
                descriptor.record(0).originalLength(),
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                descriptor.record(0).sourceContentFingerprint(),
                KappaSha256Fingerprint.digestUtf8("wrong-stored")));
        final KappaSha256Fingerprint wrongFingerprint = KappaSha256Fingerprint.digestUtf8("wrong-payload");
        assertMalformedReferenceFails(root, segmentEntry, validFile, descriptor.record(0).storedLength(),
                wrongFingerprint, wrongFingerprint);
    }

    @Test
    void malformedLogicalCatalogDirectoriesFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final KappaCatalogSegmentEntry segmentEntry = KappaCatalogSegmentEntry.fromDescriptor(descriptor);
        final KappaCatalogFileVersionEntry fileVersion = fileVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                FIRST_FILE,
                FIRST_FILE_VERSION,
                0,
                descriptor.record(0));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(segmentEntry),
                List.of(
                        item(FIRST_ITEM, FIRST_ITEM_VERSION, 1),
                        item(FIRST_ITEM, SECOND_ITEM_VERSION, 1)),
                List.of(
                        itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1),
                        itemVersion(FIRST_ITEM, SECOND_ITEM_VERSION, FIRST_GENERATION, 1, 1)),
                List.of(fileVersion, fileVersion(
                        FIRST_ITEM,
                        SECOND_ITEM_VERSION,
                        SECOND_FILE,
                        SECOND_FILE_VERSION,
                        0,
                        descriptor.record(0)))));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(segmentEntry),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(),
                List.of(fileVersion)));
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(segmentEntry),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 1, 1)),
                List.of(fileVersion)));
        assertThrows(IllegalArgumentException.class, () -> new KappaCatalogItemEntry(
                DOMAIN_ID,
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                KappaStoredItemKind.STORED_ITEM,
                0));
    }

    @Test
    void logicalCatalogItemCountLimitIsEnforced() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final KappaCatalogItemEntry[] tooManyItems = new KappaCatalogItemEntry[KappaCatalogFormat.MAX_ITEM_COUNT + 1];
        Arrays.fill(tooManyItems, item(FIRST_ITEM, FIRST_ITEM_VERSION, 1));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(descriptor)),
                List.of(tooManyItems),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersion(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        FIRST_FILE,
                        FIRST_FILE_VERSION,
                        0,
                        descriptor.record(0)))));
    }

    @Test
    void logicalCatalogFileVersionCountLimitIsEnforced() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                payloads(KappaCatalogFormat.MAX_FILE_VERSION_COUNT + 1)).descriptor();
        final LogicalCatalogParts tooManyFileVersions = logicalCatalogParts(descriptor, 5, 13);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(descriptor)),
                tooManyFileVersions.items(),
                tooManyFileVersions.itemVersions(),
                tooManyFileVersions.fileVersions()));
    }

    @Test
    void logicalCatalogMaxFilesPerItemVersionLimitIsEnforced() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                payloads(KappaCatalogFormat.MAX_FILES_PER_ITEM_VERSION)).descriptor();
        final LogicalCatalogParts boundary = logicalCatalogParts(
                descriptor,
                1,
                KappaCatalogFormat.MAX_FILES_PER_ITEM_VERSION);

        final KappaDomainCatalogSnapshot snapshot = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(descriptor)),
                boundary.items(),
                boundary.itemVersions(),
                boundary.fileVersions()).snapshot();

        assertEquals(KappaCatalogFormat.MAX_FILES_PER_ITEM_VERSION, snapshot.currentFileVersions(
                boundary.items().get(0).itemId()).size());
        assertThrows(IllegalArgumentException.class, () -> item(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                KappaCatalogFormat.MAX_FILES_PER_ITEM_VERSION + 1));
        assertThrows(IllegalArgumentException.class, () -> itemVersion(
                FIRST_ITEM,
                FIRST_ITEM_VERSION,
                FIRST_GENERATION,
                0,
                KappaCatalogFormat.MAX_FILES_PER_ITEM_VERSION + 1));
    }

    @Test
    void unsupportedFileVersionStorageOrCompressionFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final byte[] generation = logicalGenerationBytes(descriptor);
        final int fileEntryOffset = ByteBuffer.wrap(generation).order(ByteOrder.BIG_ENDIAN).getInt(
                KappaCatalogFormat.GENERATION_FILE_VERSION_DIRECTORY_OFFSET_OFFSET);

        ByteBuffer.wrap(generation).order(ByteOrder.BIG_ENDIAN).putInt(
                fileEntryOffset + KappaCatalogFormat.FILE_ENTRY_STORAGE_KIND_OFFSET,
                99);
        rewriteGenerationFingerprint(generation);
        writeGenerationAndCurrent(root, FIRST_GENERATION, generation);
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));

        final byte[] secondGeneration = logicalGenerationBytes(descriptor);
        final int secondFileEntryOffset = ByteBuffer.wrap(secondGeneration).order(ByteOrder.BIG_ENDIAN).getInt(
                KappaCatalogFormat.GENERATION_FILE_VERSION_DIRECTORY_OFFSET_OFFSET);
        ByteBuffer.wrap(secondGeneration).order(ByteOrder.BIG_ENDIAN).putInt(
                secondFileEntryOffset + KappaCatalogFormat.FILE_ENTRY_COMPRESSION_KIND_OFFSET,
                1);
        rewriteGenerationFingerprint(secondGeneration);
        writeGenerationAndCurrent(root, FIRST_GENERATION, secondGeneration);
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void logicalPayloadReadVerifiesSha256BeforeReturningBytes() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final KappaDomainCatalogSnapshot snapshot = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(descriptor)),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersion(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        FIRST_FILE,
                        FIRST_FILE_VERSION,
                        0,
                        descriptor.record(0)))).snapshot();
        final Path segmentFile = layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT);
        final byte[] corrupted = Files.readAllBytes(segmentFile);
        corrupted[corrupted.length - 1] = (byte) (corrupted[corrupted.length - 1] ^ 0x01);
        Files.write(segmentFile, corrupted);

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(snapshot, reopened);
        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.readCurrentFilePayload(
                root,
                reopened,
                FIRST_ITEM,
                FIRST_FILE));
    }

    @Test
    void logicalPayloadReadRebindsDescriptorToCatalogSelectedSegmentEntry() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor descriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "contract-payload");
        final KappaDomainCatalogSnapshot snapshot = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(descriptor)),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersion(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        FIRST_FILE,
                        FIRST_FILE_VERSION,
                        0,
                        descriptor.record(0)))).snapshot();
        final Path segmentFile = layout.sourceSegmentFile(FIRST_GENERATION, FIRST_SEGMENT);
        final byte[] mismatchedHeader = Files.readAllBytes(segmentFile);
        final byte[] replacementFingerprint = KappaSha256Fingerprint.digestUtf8(
                "descriptor-catalog-entry-mismatch").bytes();
        System.arraycopy(
                replacementFingerprint,
                0,
                mismatchedHeader,
                KappaSourceSegmentFormat.SEGMENT_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
        Files.write(segmentFile, mismatchedHeader);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.readCurrentFilePayload(
                root,
                snapshot,
                FIRST_ITEM,
                FIRST_FILE));
    }

    @Test
    void newerCatalogGenerationCarriesForwardOlderSegmentForCurrentItem() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor firstDescriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "carried-forward-payload");
        KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(firstDescriptor)));

        final KappaCatalogSegmentEntry carriedForward =
                KappaCatalogSegmentEntry.fromDescriptor(SECOND_GENERATION, firstDescriptor);
        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                SECOND_GENERATION,
                POLICY_FINGERPRINT,
                List.of(carriedForward),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, SECOND_GENERATION, 0, 1)),
                List.of(fileVersion(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        FIRST_FILE,
                        FIRST_FILE_VERSION,
                        0,
                        firstDescriptor.record(0)))).snapshot();

        assertEquals(SECOND_GENERATION, reopened.generationId());
        assertEquals(FIRST_GENERATION, reopened.segmentEntries().get(0).segmentOwnerGenerationId());
        assertArrayEquals(
                "carried-forward-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE));
    }

    @Test
    void newerLogicalCatalogGenerationSelectsNewCurrentItemsOnly() throws IOException {
        final KappaStorageRoot root = root();
        final KappaSourceSegmentDescriptor firstDescriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "first-generation-payload");
        KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(firstDescriptor)),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersion(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        FIRST_FILE,
                        FIRST_FILE_VERSION,
                        0,
                        firstDescriptor.record(0))));
        final KappaSourceSegmentDescriptor secondDescriptor = writeSegmentDescriptor(
                root,
                SECOND_GENERATION,
                SECOND_SEGMENT,
                "second-generation-payload");

        final KappaDomainCatalogSnapshot reopened = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                SECOND_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(SECOND_GENERATION, secondDescriptor)),
                List.of(item(SECOND_ITEM, SECOND_ITEM_VERSION, 1)),
                List.of(itemVersion(SECOND_ITEM, SECOND_ITEM_VERSION, SECOND_GENERATION, 0, 1)),
                List.of(fileVersion(
                        SECOND_ITEM,
                        SECOND_ITEM_VERSION,
                        SECOND_FILE,
                        SECOND_FILE_VERSION,
                        0,
                        secondDescriptor.record(0)))).snapshot();

        assertEquals(List.of(item(SECOND_ITEM, SECOND_ITEM_VERSION, 1)), reopened.itemEntries());
        assertThrows(IllegalArgumentException.class, () -> reopened.itemEntry(FIRST_ITEM));
        assertArrayEquals(
                "second-generation-payload".getBytes(StandardCharsets.UTF_8),
                KappaCatalogStore.readCurrentFilePayload(root, reopened, SECOND_ITEM, SECOND_FILE));
    }

    @Test
    void catalogEntryWithWrongSegmentOwnerGenerationFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor firstDescriptor = writeSegmentDescriptor(
                root,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                "first");
        Files.write(layout.sourceSegmentFile(SECOND_GENERATION, FIRST_SEGMENT), KappaSourceSegmentFormat.encode(
                DOMAIN_ID,
                FIRST_GENERATION,
                FIRST_SEGMENT,
                payloads("first")));
        final KappaCatalogSegmentEntry wrongOwner = new KappaCatalogSegmentEntry(
                DOMAIN_ID,
                SECOND_GENERATION,
                SECOND_GENERATION,
                FIRST_SEGMENT,
                FIRST_SEGMENT.fileName(SECOND_GENERATION),
                firstDescriptor.totalLength(),
                firstDescriptor.records().size(),
                KappaSourceSegmentFormat.FORMAT_VERSION,
                firstDescriptor.segmentFingerprint(),
                KappaSha256Fingerprint.fromBytes(KappaCatalogFormat.domainBindingBytes(DOMAIN_ID)));

        writeGenerationAndCurrent(root, SECOND_GENERATION, KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                SECOND_GENERATION,
                POLICY_FINGERPRINT,
                List.of(wrongOwner)));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void directoryForceClassificationIsObservableForPublicationDirectories() throws IOException {
        final KappaStorageRoot root = root();
        final KappaCatalogSegmentEntry entry = writeSegmentEntry(root, FIRST_GENERATION, FIRST_SEGMENT, "first");
        final KappaCatalogPublicationResult publication = KappaCatalogStore.publishDomain(
                root,
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(entry));

        assertTrue(isDirectoryForceClassification(publication.domainDirectoryBeforePublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.generationsDirectoryBeforePublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.segmentsDirectoryBeforePublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.stagingDirectoryBeforePublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.generationDirectoryAfterPublicationForce()));
        assertTrue(isDirectoryForceClassification(publication.currentPointerDirectoryAfterPublicationForce()));
        assertEquals(
                KappaDirectoryForceResult.UNSUPPORTED,
                KappaDirectoryForce.classifyFailure(new UnsupportedOperationException("unsupported")));
        assertEquals(
                KappaDirectoryForceResult.FAILED_BEST_EFFORT,
                KappaDirectoryForce.classifyFailure(new IOException("failed")));
        final KappaCatalogPublicationResult failedBestEffortResult = new KappaCatalogPublicationResult(
                publication.snapshot(),
                KappaDirectoryForceResult.UNSUPPORTED,
                KappaDirectoryForceResult.FAILED_BEST_EFFORT,
                KappaDirectoryForceResult.UNSUPPORTED,
                KappaDirectoryForceResult.FAILED_BEST_EFFORT,
                KappaDirectoryForceResult.UNSUPPORTED,
                KappaDirectoryForceResult.FAILED_BEST_EFFORT);

        assertEquals(
                KappaDirectoryForceResult.FAILED_BEST_EFFORT,
                failedBestEffortResult.currentPointerDirectoryAfterPublicationForce());
        assertFalse(failedBestEffortResult.toString().contains(temporaryDirectory.toString()));
    }

    @Test
    void missingCurrentPointerFailsClosed() {
        final KappaStorageRoot root = root();

        assertThrows(IOException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void malformedCurrentPointersFailClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = publishFirstEmpty(root);
        final byte[] current = Files.readAllBytes(layout.currentPointerFile());

        assertThrows(IllegalArgumentException.class, () -> {
            final byte[] badMagic = current.clone();
            badMagic[0] = (byte) (badMagic[0] ^ 0x7f);
            Files.write(layout.currentPointerFile(), badMagic);
            KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        });
        Files.write(layout.currentPointerFile(), current);

        assertThrows(IllegalArgumentException.class, () -> {
            final byte[] unsupportedVersion = current.clone();
            unsupportedVersion[5] = 4;
            Files.write(layout.currentPointerFile(), unsupportedVersion);
            KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        });
        Files.write(layout.currentPointerFile(), current);

        assertThrows(IllegalArgumentException.class, () -> {
            Files.write(layout.currentPointerFile(), Arrays.copyOf(current, KappaCatalogFormat.CURRENT_HEADER_LENGTH - 1));
            KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        });
    }

    @Test
    void v2CatalogGenerationAndCurrentPointerAreRejected() throws IOException {
        final KappaStorageRoot generationRoot = new KappaStorageRoot(
                temporaryDirectory.resolve("store-generation-v2"));
        final KappaDomainCatalogLayout generationLayout = publishFirstEmpty(generationRoot);
        final byte[] generation = Files.readAllBytes(generationLayout.generationFile(FIRST_GENERATION));
        ByteBuffer.wrap(generation).order(ByteOrder.BIG_ENDIAN).putShort(
                KappaCatalogFormat.GENERATION_VERSION_OFFSET,
                (short) 2);
        rewriteGenerationFingerprint(generation);
        Files.write(generationLayout.generationFile(FIRST_GENERATION), generation);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(
                generationRoot,
                DOMAIN_ID));

        final KappaStorageRoot currentRoot = new KappaStorageRoot(temporaryDirectory.resolve("store-current-v2"));
        final KappaDomainCatalogLayout currentLayout = publishFirstEmpty(currentRoot);
        final byte[] current = Files.readAllBytes(currentLayout.currentPointerFile());
        ByteBuffer.wrap(current).order(ByteOrder.BIG_ENDIAN).putShort(
                KappaCatalogFormat.CURRENT_VERSION_OFFSET,
                (short) 2);
        rewriteCurrentPointerFingerprint(current);
        Files.write(currentLayout.currentPointerFile(), current);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(
                currentRoot,
                DOMAIN_ID));
    }

    @Test
    void currentPointerReferencingMissingGenerationFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = publishFirstEmpty(root);

        Files.delete(layout.generationFile(FIRST_GENERATION));

        assertThrows(IOException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void currentPointerReferencingMalformedGenerationFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = publishFirstEmpty(root);

        Files.write(layout.generationFile(FIRST_GENERATION), new byte[] {1, 2, 3});

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void generationWithWrongDomainBindingFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = publishFirstEmpty(root);
        final byte[] otherDomainGeneration = KappaCatalogFormat.encodeEmptyGeneration(
                OTHER_DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT);
        final KappaDomainCatalogSnapshot otherSnapshot =
                KappaCatalogFormat.decodeEmptyGeneration(otherDomainGeneration, OTHER_DOMAIN_ID);

        Files.write(layout.generationFile(FIRST_GENERATION), otherDomainGeneration);
        Files.write(layout.currentPointerFile(), KappaCatalogFormat.encodeCurrentPointer(
                DOMAIN_ID,
                FIRST_GENERATION,
                otherSnapshot.generationFingerprint()));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void generationFingerprintMismatchFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = publishFirstEmpty(root);
        final Path generationFile = layout.generationFile(FIRST_GENERATION);
        final byte[] generation = Files.readAllBytes(generationFile);

        generation[100] = (byte) (generation[100] ^ 0x01);
        Files.write(generationFile, generation);

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void truncatedGenerationFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = publishFirstEmpty(root);
        final Path generationFile = layout.generationFile(FIRST_GENERATION);
        final byte[] generation = Files.readAllBytes(generationFile);

        Files.write(generationFile, Arrays.copyOf(generation, generation.length - 1));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void invalidGenerationFileNamesAndEscapingPathsAreRejected() {
        final KappaStorageRoot root = root();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);

        assertThrows(IllegalArgumentException.class, () -> layout.generationFile("../outside"));
        assertThrows(IllegalArgumentException.class, () -> layout.generationFile("domain-generation-one.kdcg"));
        assertThrows(IllegalArgumentException.class, () -> root.resolveOwnedRelative(Path.of("../outside")));
        assertThrows(IllegalArgumentException.class, () -> new KappaStorageRoot(Path.of("relative-root")));
    }

    private KappaCatalogSegmentEntry writeSegmentEntry(
            final KappaStorageRoot root,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId,
            final String payloadText) throws IOException {
        return KappaCatalogSegmentEntry.fromDescriptor(writeSegmentDescriptor(
                root,
                generationId,
                segmentId,
                payloadText));
    }

    private KappaSourceSegmentDescriptor writeSegmentDescriptor(
            final KappaStorageRoot root,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId,
            final String payloadText) throws IOException {
        return KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                generationId,
                segmentId,
                payloads(payloadText)).descriptor();
    }

    private void assertMalformedReferenceFails(
            final KappaStorageRoot root,
            final KappaCatalogSegmentEntry segmentEntry,
            final KappaCatalogFileVersionEntry validFile,
            final long storedLength,
            final KappaSha256Fingerprint sourceFingerprint,
            final KappaSha256Fingerprint storedFingerprint) throws IOException {
        final KappaCatalogPayloadReference validReference = validFile.payloadReference();
        final KappaCatalogFileVersionEntry malformed = fileVersionWithReference(validFile, new KappaCatalogPayloadReference(
                DOMAIN_ID,
                validReference.segmentOwnerGenerationId(),
                validReference.segmentId(),
                validReference.recordOrdinal(),
                validReference.payloadOffset(),
                storedLength,
                storedLength,
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                sourceFingerprint,
                storedFingerprint));

        writeGenerationAndCurrent(root, FIRST_GENERATION, KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(segmentEntry),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(malformed)));

        assertThrows(IllegalArgumentException.class, () -> KappaCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    private byte[] logicalGenerationBytes(final KappaSourceSegmentDescriptor descriptor) {
        return KappaCatalogFormat.encodeGeneration(
                DOMAIN_ID,
                FIRST_GENERATION,
                POLICY_FINGERPRINT,
                List.of(KappaCatalogSegmentEntry.fromDescriptor(descriptor)),
                List.of(item(FIRST_ITEM, FIRST_ITEM_VERSION, 1)),
                List.of(itemVersion(FIRST_ITEM, FIRST_ITEM_VERSION, FIRST_GENERATION, 0, 1)),
                List.of(fileVersion(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        FIRST_FILE,
                        FIRST_FILE_VERSION,
                        0,
                        descriptor.record(0))));
    }

    private static LogicalCatalogParts logicalCatalogParts(
            final KappaSourceSegmentDescriptor descriptor,
            final int itemCount,
            final int filesPerItem) {
        final ArrayList<KappaCatalogItemEntry> items = new ArrayList<>(itemCount);
        final ArrayList<KappaCatalogItemVersionEntry> itemVersions = new ArrayList<>(itemCount);
        final ArrayList<KappaCatalogFileVersionEntry> fileVersions =
                new ArrayList<>(Math.multiplyExact(itemCount, filesPerItem));
        int firstFileIndex = 0;
        int recordOrdinal = 0;
        for (int itemIndex = 0; itemIndex < itemCount; itemIndex++) {
            final StoredItemId itemId = boundItemId(itemIndex);
            final StoredItemVersionId itemVersionId = boundItemVersionId(itemIndex);
            items.add(item(itemId, itemVersionId, filesPerItem));
            itemVersions.add(itemVersion(
                    itemId,
                    itemVersionId,
                    FIRST_GENERATION,
                    firstFileIndex,
                    filesPerItem));
            for (int fileIndex = 0; fileIndex < filesPerItem; fileIndex++) {
                final int currentRecordOrdinal = recordOrdinal;
                fileVersions.add(fileVersion(
                        itemId,
                        itemVersionId,
                        boundFileEntryId(currentRecordOrdinal),
                        boundFileVersionId(currentRecordOrdinal),
                        fileIndex,
                        descriptor.record(currentRecordOrdinal)));
                recordOrdinal++;
            }
            firstFileIndex += filesPerItem;
        }
        return new LogicalCatalogParts(
                List.copyOf(items),
                List.copyOf(itemVersions),
                List.copyOf(fileVersions));
    }

    private static StoredItemId boundItemId(final int itemIndex) {
        return new StoredItemId("itm-bound-" + itemIndex);
    }

    private static StoredItemVersionId boundItemVersionId(final int itemIndex) {
        return new StoredItemVersionId("ivn-bound-" + itemIndex);
    }

    private static StoredFileEntryId boundFileEntryId(final int recordOrdinal) {
        return new StoredFileEntryId("fle-bound-" + recordOrdinal);
    }

    private static StoredFileVersionId boundFileVersionId(final int recordOrdinal) {
        return new StoredFileVersionId("fvn-bound-" + recordOrdinal);
    }

    private static KappaCatalogItemEntry item(
            final StoredItemId itemId,
            final StoredItemVersionId currentItemVersionId,
            final int fileCount) {
        return new KappaCatalogItemEntry(
                DOMAIN_ID,
                itemId,
                currentItemVersionId,
                KappaStoredItemKind.STORED_ITEM,
                fileCount);
    }

    private static KappaCatalogItemVersionEntry itemVersion(
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final KappaCatalogGenerationId generationId,
            final int firstFileIndex,
            final int fileCount) {
        return new KappaCatalogItemVersionEntry(
                DOMAIN_ID,
                itemId,
                itemVersionId,
                generationId,
                firstFileIndex,
                fileCount,
                KappaVersionStorageKind.FULL_PAYLOAD);
    }

    private static KappaCatalogFileVersionEntry fileVersion(
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId,
            final int fileOrdinal,
            final KappaSourcePayloadRecord record) {
        return new KappaCatalogFileVersionEntry(
                DOMAIN_ID,
                itemId,
                itemVersionId,
                fileEntryId,
                fileVersionId,
                fileOrdinal,
                KappaCatalogPayloadReference.fromRecord(record));
    }

    private static KappaCatalogFileVersionEntry fileVersionWithReference(
            final KappaCatalogFileVersionEntry fileVersion,
            final KappaCatalogPayloadReference payloadReference) {
        return new KappaCatalogFileVersionEntry(
                fileVersion.domainId(),
                fileVersion.itemId(),
                fileVersion.itemVersionId(),
                fileVersion.fileEntryId(),
                fileVersion.fileVersionId(),
                fileVersion.fileOrdinal(),
                payloadReference);
    }

    private KappaDomainCatalogLayout publishFirstEmpty(final KappaStorageRoot root) throws IOException {
        KappaCatalogStore.publishNextEmptyDomain(root, DOMAIN_ID, POLICY_FINGERPRINT);
        return KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
    }

    private void writeGenerationAndCurrent(
            final KappaStorageRoot root,
            final KappaCatalogGenerationId generationId,
            final byte[] generationBytes) throws IOException {
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final byte[] fingerprintBytes = Arrays.copyOfRange(
                generationBytes,
                KappaCatalogFormat.GENERATION_FINGERPRINT_OFFSET,
                KappaCatalogFormat.GENERATION_FINGERPRINT_OFFSET + KappaSha256Fingerprint.BYTE_LENGTH);
        Files.createDirectories(layout.generationsDirectory());
        Files.write(layout.generationFile(generationId), generationBytes);
        Files.write(layout.currentPointerFile(), KappaCatalogFormat.encodeCurrentPointer(
                DOMAIN_ID,
                generationId,
                KappaSha256Fingerprint.fromBytes(fingerprintBytes)));
    }

    private static void patchEntryFileName(final byte[] generation, final int entryOffset, final String fileName) {
        final byte[] fileNameBytes = fileName.getBytes(StandardCharsets.UTF_8);
        if (fileNameBytes.length > KappaCatalogFormat.ENTRY_FILE_NAME_BYTES) {
            throw new IllegalArgumentException("Test file name is too long.");
        }
        final ByteBuffer buffer = ByteBuffer.wrap(generation).order(ByteOrder.BIG_ENDIAN);
        buffer.putInt(entryOffset + KappaCatalogFormat.ENTRY_FILE_NAME_LENGTH_OFFSET, fileNameBytes.length);
        Arrays.fill(
                generation,
                entryOffset + KappaCatalogFormat.ENTRY_FILE_NAME_OFFSET,
                entryOffset + KappaCatalogFormat.ENTRY_FILE_NAME_OFFSET + KappaCatalogFormat.ENTRY_FILE_NAME_BYTES,
                (byte) 0);
        System.arraycopy(
                fileNameBytes,
                0,
                generation,
                entryOffset + KappaCatalogFormat.ENTRY_FILE_NAME_OFFSET,
                fileNameBytes.length);
    }

    private static byte[] patchByteXor(final byte[] source, final int offset, final int mask) {
        final byte[] copy = source.clone();
        copy[offset] = (byte) (copy[offset] ^ mask);
        return copy;
    }

    private static byte[] patchInt(final byte[] source, final int offset, final int value) {
        final byte[] copy = source.clone();
        ByteBuffer.wrap(copy).order(ByteOrder.BIG_ENDIAN).putInt(offset, value);
        return copy;
    }

    private static void rewriteGenerationFingerprint(final byte[] generation) {
        Arrays.fill(
                generation,
                KappaCatalogFormat.GENERATION_FINGERPRINT_OFFSET,
                KappaCatalogFormat.GENERATION_FINGERPRINT_OFFSET + KappaSha256Fingerprint.BYTE_LENGTH,
                (byte) 0);
        final KappaSha256Fingerprint fingerprint = KappaSha256Fingerprint.digest(generation);
        System.arraycopy(
                fingerprint.bytes(),
                0,
                generation,
                KappaCatalogFormat.GENERATION_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
    }

    private static void rewriteCurrentPointerFingerprint(final byte[] currentPointer) {
        Arrays.fill(
                currentPointer,
                KappaCatalogFormat.CURRENT_FINGERPRINT_OFFSET,
                KappaCatalogFormat.CURRENT_FINGERPRINT_OFFSET + KappaSha256Fingerprint.BYTE_LENGTH,
                (byte) 0);
        final KappaSha256Fingerprint fingerprint = KappaSha256Fingerprint.digest(currentPointer);
        System.arraycopy(
                fingerprint.bytes(),
                0,
                currentPointer,
                KappaCatalogFormat.CURRENT_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
    }

    private static boolean isDirectoryForceClassification(final KappaDirectoryForceResult result) {
        return result == KappaDirectoryForceResult.FORCED
                || result == KappaDirectoryForceResult.UNSUPPORTED
                || result == KappaDirectoryForceResult.FAILED_BEST_EFFORT;
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("store"));
    }

    private static List<byte[]> payloads(final String text) {
        return List.of(text.getBytes(StandardCharsets.UTF_8));
    }

    private static List<byte[]> payloads(final int count) {
        final ArrayList<byte[]> payloads = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            payloads.add(("payload-bound-" + index).getBytes(StandardCharsets.UTF_8));
        }
        return List.copyOf(payloads);
    }

    private record LogicalCatalogParts(
            List<KappaCatalogItemEntry> items,
            List<KappaCatalogItemVersionEntry> itemVersions,
            List<KappaCatalogFileVersionEntry> fileVersions) {
    }
}
