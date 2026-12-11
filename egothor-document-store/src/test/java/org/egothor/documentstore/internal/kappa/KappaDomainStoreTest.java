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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for internal Kappa domain store and current-read operations.
 */
final class KappaDomainStoreTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT =
            KappaSha256Fingerprint.digestUtf8("basic-standard-policy");
    private static final KappaCatalogGenerationId FIRST_GENERATION = new KappaCatalogGenerationId(1L);
    private static final KappaSourceSegmentId FIRST_SEGMENT_ID = new KappaSourceSegmentId(1L);
    private static final StoredItemId FIRST_ITEM = new StoredItemId("itm-contract");
    private static final StoredItemId SECOND_ITEM = new StoredItemId("itm-invoice");
    private static final StoredItemVersionId FIRST_ITEM_VERSION = new StoredItemVersionId("ivn-contract-v1");
    private static final StoredItemVersionId FIRST_ITEM_VERSION_2 = new StoredItemVersionId("ivn-contract-v2");
    private static final StoredItemVersionId SECOND_ITEM_VERSION = new StoredItemVersionId("ivn-invoice-v1");
    private static final StoredFileEntryId FIRST_FILE = new StoredFileEntryId("fle-main");
    private static final StoredFileEntryId SECOND_FILE = new StoredFileEntryId("fle-attachment");
    private static final StoredFileVersionId FIRST_FILE_VERSION = new StoredFileVersionId("fvn-main-v1");
    private static final StoredFileVersionId FIRST_FILE_VERSION_2 = new StoredFileVersionId("fvn-main-v2");
    private static final StoredFileVersionId SECOND_FILE_VERSION = new StoredFileVersionId("fvn-attachment-v1");

    @TempDir
    private Path temporaryDirectory;

    @Test
    void storesOneItemWithOneFileReopensAndReadsCurrentPayload() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] payload = bytes("contract-payload");

        final KappaStoreItemResult result = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, payload)));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final KappaCurrentFilePayload currentPayload = KappaDomainStore.readCurrentFilePayload(
                root,
                reopened,
                FIRST_ITEM,
                FIRST_FILE);

        assertEquals(result.snapshot(), reopened);
        assertEquals(FIRST_ITEM_VERSION, currentPayload.itemVersionId());
        assertEquals(FIRST_FILE_VERSION, currentPayload.fileVersionId());
        assertArrayEquals(payload, currentPayload.payload());
        assertTrue(isDirectoryForceClassification(
                result.catalogPublication().currentPointerDirectoryAfterPublicationForce()));
        assertTrue(isDirectoryForceClassification(
                result.sourceSegmentPublication().segmentDirectoryAfterPublicationForce()));
    }

    @Test
    void storesOneItemWithMultipleFilesAsOneSourceSegmentAndPreservesOrder() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] main = bytes("main-payload");
        final byte[] attachment = bytes("attachment-payload");

        final KappaStoreItemResult result = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        file(FIRST_FILE, FIRST_FILE_VERSION, main),
                        file(SECOND_FILE, SECOND_FILE_VERSION, attachment)));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(1L, reopened.accounting().sourceSegmentArtifactCount());
        assertEquals(main.length + attachment.length, reopened.accounting().currentPayloadBytes());
        assertEquals(main.length + attachment.length, reopened.accounting().retainedPayloadBytes());
        assertEquals(2, result.sourceSegmentPublication().descriptor().records().size());
        assertEquals(List.of(FIRST_FILE, SECOND_FILE), List.of(
                KappaScalableCatalogStore.currentFileVersions(root, reopened, FIRST_ITEM).get(0).fileEntryId(),
                KappaScalableCatalogStore.currentFileVersions(root, reopened, FIRST_ITEM).get(1).fileEntryId()));
        assertArrayEquals(main, KappaDomainStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE).payload());
        assertArrayEquals(
                attachment,
                KappaDomainStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, SECOND_FILE).payload());
    }

    @Test
    void storesMultipleItemsAndReadsEachCurrentPayloadAfterReopen() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] contract = bytes("contract-payload");
        final byte[] invoice = bytes("invoice-payload");

        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, contract)));
        final KappaStoreItemResult second = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(SECOND_ITEM, SECOND_ITEM_VERSION, file(SECOND_FILE, SECOND_FILE_VERSION, invoice)));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(2L, reopened.accounting().currentItemCount());
        assertEquals(second.snapshot(), reopened);
        assertArrayEquals(contract, KappaDomainStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE).payload());
        assertArrayEquals(invoice, KappaDomainStore.readCurrentFilePayload(root, reopened, SECOND_ITEM, SECOND_FILE).payload());
    }

    @Test
    void storesDocsIndexRepoDocSourceKeyWithBoundedDocumentationPayload() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey(
                "repo-doc:docs/kernel/index.md");
        final byte[] payload = repeatedAsciiPayload(59_148);

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                new StoredItemVersionId("ivn-docs-index-alpha"),
                List.of(file(FIRST_FILE, new StoredFileVersionId("fvn-docs-index-alpha"), payload)));
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final DocumentSourceKeyResolution resolution = KappaDomainStore.resolveSourceKey(root, DOMAIN_ID, sourceKey);

        assertArrayEquals(payload, KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                resolution.itemId(),
                FIRST_FILE)
                .payload());
    }

    @Test
    void currentReplacementSelectsNewPayloadWithoutHistoricalReplay() throws IOException {
        final KappaStorageRoot root = root();
        final KappaStoreItemResult first = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("old-payload"))));
        final KappaStoreItemResult second = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION_2, file(FIRST_FILE, FIRST_FILE_VERSION_2, bytes("new-payload"))));
        assertArrayEquals(
                bytes("old-payload"),
                KappaDomainStore.readHistoricalFilePayload(
                        root,
                        second.snapshot(),
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        FIRST_FILE).payload());
        corruptPayloadByte(root, first.sourceSegmentPublication().descriptor());
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(new KappaCatalogGenerationId(2L), reopened.generationId());
        assertEquals(second.snapshot(), reopened);
        assertEquals(1L, reopened.accounting().currentItemCount());
        assertEquals(2L, reopened.accounting().sourceSegmentArtifactCount());
        assertEquals(bytes("new-payload").length, reopened.accounting().currentPayloadBytes());
        assertEquals(bytes("old-payload").length + bytes("new-payload").length,
                reopened.accounting().retainedPayloadBytes());
        assertArrayEquals(
                bytes("new-payload"),
                KappaDomainStore.readCurrentFilePayload(root, reopened, FIRST_ITEM, FIRST_FILE).payload());
        assertTrue(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                .generationFile(new KappaCatalogGenerationId(1L))));
    }

    @Test
    void currentReadFailsClosedForMissingLogicalIdentifiers() throws IOException {
        final KappaStorageRoot root = root();
        final KappaScalableDomainSnapshot snapshot = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("payload"))))
                .snapshot();

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                SECOND_ITEM,
                FIRST_FILE));
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                FIRST_ITEM,
                SECOND_FILE));
    }

    @Test
    void storeRejectsMalformedRequestsBeforeSegmentPublication() throws IOException {
        final KappaStorageRoot root = root();
        assertThrows(IllegalArgumentException.class, () -> request(FIRST_ITEM, FIRST_ITEM_VERSION));
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        file(FIRST_FILE, FIRST_FILE_VERSION, bytes("one")),
                        file(FIRST_FILE, SECOND_FILE_VERSION, bytes("two")))));
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        file(FIRST_FILE, FIRST_FILE_VERSION, bytes("one")),
                        file(SECOND_FILE, FIRST_FILE_VERSION, bytes("two")))));
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).segmentsDirectory()));
    }

    @Test
    void storeRejectsPayloadBoundsBeforeSegmentPublication() throws IOException {
        final KappaStorageRoot root = root();
        final byte[] oversizedFile = new byte[KappaDomainStore.MAX_PAYLOAD_BYTES_PER_FILE + 1];
        final byte[] boundedFile = new byte[KappaDomainStore.MAX_PAYLOAD_BYTES_PER_FILE];

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, oversizedFile))));
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(
                        FIRST_ITEM,
                        FIRST_ITEM_VERSION,
                        file(new StoredFileEntryId("fle-one"), new StoredFileVersionId("fvn-one"), boundedFile),
                        file(new StoredFileEntryId("fle-two"), new StoredFileVersionId("fvn-two"), boundedFile),
                        file(new StoredFileEntryId("fle-three"), new StoredFileVersionId("fvn-three"), boundedFile),
                        file(new StoredFileEntryId("fle-four"), new StoredFileVersionId("fvn-four"), boundedFile),
                        file(new StoredFileEntryId("fle-five"), new StoredFileVersionId("fvn-five"), boundedFile))));
        assertFalse(Files.exists(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).segmentsDirectory()));
    }

    @Test
    void storeRejectsCatalogConflictsBeforeWritingNewSegment() throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(SECOND_ITEM, SECOND_ITEM_VERSION, file(SECOND_FILE, SECOND_FILE_VERSION, bytes("invoice"))));
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        final KappaSourceSegmentDescriptor firstSegment = KappaSourceSegmentStore.openSegmentShallow(
                root,
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                new KappaSourceSegmentId(1L));
        final byte[] firstSegmentBytes = Files.readAllBytes(layout.sourceSegmentFile(
                firstSegment.generationId(),
                firstSegment.segmentId()));

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(SECOND_ITEM, SECOND_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("contract")))));
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(SECOND_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, SECOND_FILE_VERSION, bytes("contract")))));
        assertArrayEquals(firstSegmentBytes, Files.readAllBytes(layout.sourceSegmentFile(
                firstSegment.generationId(),
                firstSegment.segmentId())));
        assertEquals(1L, KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID)
                .accounting()
                .sourceSegmentArtifactCount());
    }

    @Test
    void unknownOrphanSegmentsAreIgnoredUnlessCatalogSelected() throws IOException {
        final KappaStorageRoot root = root();
        KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                new KappaCatalogGenerationId(99L),
                new KappaSourceSegmentId(99L),
                List.of(bytes("orphan")));

        final KappaScalableDomainSnapshot snapshot = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("selected"))))
                .snapshot();

        assertEquals(1L, snapshot.accounting().sourceSegmentArtifactCount());
        assertArrayEquals(
                bytes("selected"),
                KappaDomainStore.readCurrentFilePayload(root, snapshot, FIRST_ITEM, FIRST_FILE).payload());
    }

    @Test
    void payloadCorruptionAfterReopenFailsBeforeReturningBytes() throws IOException {
        final KappaStorageRoot root = root();
        final KappaStoreItemResult result = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("payload"))));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        corruptPayloadByte(root, result.sourceSegmentPublication().descriptor());

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.readCurrentFilePayload(
                root,
                reopened,
                FIRST_ITEM,
                FIRST_FILE));
    }

    @Test
    void descriptorCatalogSegmentMismatchFailsBeforeCurrentPayloadRead() throws IOException {
        final KappaStorageRoot root = root();
        final KappaStoreItemResult result = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("payload"))));
        final KappaSourceSegmentDescriptor descriptor = result.sourceSegmentPublication().descriptor();
        final Path segmentFile = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                .sourceSegmentFile(descriptor.generationId(), descriptor.segmentId());
        final byte[] mismatched = Files.readAllBytes(segmentFile);
        final byte[] replacementFingerprint = KappaSha256Fingerprint.digestUtf8("mismatch").bytes();
        System.arraycopy(
                replacementFingerprint,
                0,
                mismatched,
                KappaSourceSegmentFormat.SEGMENT_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
        Files.write(segmentFile, mismatched);

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.readCurrentFilePayload(
                root,
                result.snapshot(),
                FIRST_ITEM,
                FIRST_FILE));
    }

    @Test
    void reopenedSnapshotRetainsOnlyBoundedRootPageDescriptorsForManyItems() throws IOException {
        final KappaStorageRoot root = root();
        for (int index = 0; index < 10; index++) {
            KappaDomainStore.storeCurrentItem(
                    root,
                    DOMAIN_ID,
                    POLICY_FINGERPRINT,
                    request(
                            item(index),
                            itemVersion(index, 1),
                            file(fileEntry(index), fileVersion(index, 1), bytes("payload-" + index))));
        }

        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(10L, snapshot.accounting().currentItemCount());
        assertTrue(snapshot.directoryPageDescriptors().size()
                <= KappaScalableCatalogFormat.ROOT_DIRECTORY_DESCRIPTOR_COUNT);
    }

    @Test
    void unrelatedCurrentItemPageIsCarriedForwardByDescriptorReference() throws IOException {
        final KappaStorageRoot root = root();
        final StoredItemId first = itemInBucket(0);
        final StoredItemId second = itemInDifferentBucket(first, 1);
        final KappaStoreItemResult firstResult = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(first, new StoredItemVersionId("ivn-bucket-first-v1"),
                        file(FIRST_FILE, FIRST_FILE_VERSION, bytes("first"))));
        final KappaCatalogPageDescriptor firstPageBefore = firstResult.snapshot().directoryPageDescriptor(
                KappaCatalogPageKind.CURRENT_ITEMS,
                KappaScalableCatalogFormat.bucketForItem(first));

        final KappaScalableDomainSnapshot secondSnapshot = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(second, new StoredItemVersionId("ivn-bucket-second-v1"),
                        file(SECOND_FILE, SECOND_FILE_VERSION, bytes("second"))))
                .snapshot();
        final KappaCatalogPageDescriptor firstPageAfter = secondSnapshot.directoryPageDescriptor(
                KappaCatalogPageKind.CURRENT_ITEMS,
                KappaScalableCatalogFormat.bucketForItem(first));

        assertEquals(firstPageBefore.fileName(), firstPageAfter.fileName());
        assertEquals(firstPageBefore.pageFingerprint(), firstPageAfter.pageFingerprint());
        assertArrayEquals(bytes("first"), KappaDomainStore.readCurrentFilePayload(root, secondSnapshot, first, FIRST_FILE)
                .payload());
    }

    @Test
    void previousGenerationRemainsReadableThroughExplicitGenerationSelection() throws IOException {
        final KappaStorageRoot root = root();
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("old"))));
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION_2, file(FIRST_FILE, FIRST_FILE_VERSION_2, bytes("new"))));

        final KappaScalableDomainSnapshot previous = KappaScalableCatalogStore.openGeneration(
                root,
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L));
        final KappaScalableDomainSnapshot current = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertArrayEquals(bytes("old"), KappaDomainStore.readCurrentFilePayload(root, previous, FIRST_ITEM, FIRST_FILE)
                .payload());
        assertArrayEquals(bytes("new"), KappaDomainStore.readCurrentFilePayload(root, current, FIRST_ITEM, FIRST_FILE)
                .payload());
    }

    @Test
    void cleanupClassificationUsesCatalogMetadataWithoutActivatingOrphans() throws IOException {
        final KappaStorageRoot root = root();
        final KappaScalableDomainSnapshot snapshot = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("payload"))))
                .snapshot();
        final String activePage = snapshot.directoryPageDescriptors().get(0).fileName();
        final KappaSourceSegmentDescriptor selectedSegment = KappaSourceSegmentStore.openSegmentShallow(
                root,
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                new KappaSourceSegmentId(1L));
        final KappaSourceSegmentDescriptor orphanSegment = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                new KappaCatalogGenerationId(99L),
                new KappaSourceSegmentId(99L),
                List.of(bytes("orphan")))
                .descriptor();

        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(snapshot, activePage));
        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(
                root,
                snapshot,
                activePage));
        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(
                root,
                snapshot,
                selectedSegment.fileName()));
        assertEquals(KappaCleanupClassification.ORPHAN, KappaScalableCatalogStore.classifyCandidate(
                root,
                snapshot,
                orphanSegment.fileName()));
        assertEquals(KappaCleanupClassification.STAGED, KappaScalableCatalogStore.classifyCandidate(
                snapshot,
                "catalog-page-g00000000000000000001-k01-b00-sdir.kpcp.staging"));
        assertEquals(KappaCleanupClassification.ORPHAN, KappaScalableCatalogStore.classifyCandidate(
                snapshot,
                "catalog-page-g00000000000000000099-k01-b00-sdir.kpcp"));
        assertEquals(KappaCleanupClassification.UNKNOWN_PRESERVED, KappaScalableCatalogStore.classifyCandidate(
                snapshot,
                "operator-note.txt"));
    }

    @Test
    void cleanupClassificationUsesValidatedRetainedGenerationMetadata() throws IOException {
        final KappaStorageRoot root = root();
        final KappaStoreItemResult firstResult = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("old"))));
        final KappaScalableDomainSnapshot firstSnapshot = firstResult.snapshot();
        final int bucket = KappaScalableCatalogFormat.bucketForItem(FIRST_ITEM);
        final int slot = KappaScalableCatalogFormat.slotForItem(FIRST_ITEM);
        final KappaCatalogPageDescriptor retainedDirectory = firstSnapshot.directoryPageDescriptor(
                KappaCatalogPageKind.CURRENT_ITEMS,
                bucket);
        final KappaCatalogPageDescriptor retainedLeaf = KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                firstSnapshot,
                KappaCatalogPageKind.CURRENT_ITEMS,
                bucket,
                slot)
                .get(0);

        final KappaStoreItemResult secondResult = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION_2, file(FIRST_FILE, FIRST_FILE_VERSION_2, bytes("new"))));
        final KappaScalableDomainSnapshot activeSnapshot = secondResult.snapshot();
        final RetainedArtifacts retained = writeRetainedGenerationWithOverflowAndSegment(
                root,
                new KappaCatalogGenerationId(50L));
        final KappaSourceSegmentDescriptor orphanSegment = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                new KappaCatalogGenerationId(99L),
                new KappaSourceSegmentId(99L),
                List.of(bytes("orphan")))
                .descriptor();
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        Files.write(layout.generationFile(new KappaCatalogGenerationId(88L)), bytes("not-a-valid-root"));

        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                activeSnapshot.generationId().fileName()));
        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                activeSnapshot.directoryPageDescriptor(KappaCatalogPageKind.CURRENT_ITEMS, bucket).fileName()));
        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                secondResult.sourceSegmentPublication().descriptor().fileName()));
        assertEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                firstSnapshot.generationId().fileName()));
        assertEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                retainedDirectory.fileName()));
        assertEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                retainedLeaf.fileName()));
        assertEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                retained.directoryPage().fileName()));
        assertEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                retained.leafHead().fileName()));
        assertEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                retained.leafOverflow().fileName()));
        assertEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                retained.segmentDescriptor().fileName()));
        assertEquals(KappaCleanupClassification.ORPHAN, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                orphanSegment.fileName()));
        assertEquals(KappaCleanupClassification.ORPHAN, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                KappaCatalogPageDescriptor.fileName(
                        new KappaCatalogGenerationId(77L),
                        KappaCatalogPageKind.CURRENT_ITEMS,
                        0,
                        0)));
        assertNotEquals(KappaCleanupClassification.RETAINED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                new KappaCatalogGenerationId(88L).fileName()));
        assertEquals(KappaCleanupClassification.UNKNOWN_PRESERVED, KappaScalableCatalogStore.classifyCandidate(
                root,
                activeSnapshot,
                "operator-note.txt"));
    }

    @Test
    void storeAccountingUsesBoundedDeltaWhenUnrelatedLeafPageIsCorrupt() throws IOException {
        final KappaStorageRoot root = root();
        final StoredItemId first = item(1);
        final StoredItemId second = itemInDifferentSlot(first);
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(first, itemVersion(1, 1), file(fileEntry(1), fileVersion(1, 1), bytes("first"))));
        final KappaScalableDomainSnapshot firstSnapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final KappaCatalogPageDescriptor unrelatedPage = KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                firstSnapshot,
                KappaCatalogPageKind.CURRENT_ITEMS,
                KappaScalableCatalogFormat.bucketForItem(first),
                KappaScalableCatalogFormat.slotForItem(first))
                .get(0);
        corruptCatalogPage(root, unrelatedPage);

        final KappaScalableDomainSnapshot secondSnapshot = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(second, itemVersion(2, 1), file(fileEntry(2), fileVersion(2, 1), bytes("second"))))
                .snapshot();

        assertEquals(2L, secondSnapshot.accounting().currentItemCount());
        assertEquals(bytes("first").length + bytes("second").length,
                secondSnapshot.accounting().currentPayloadBytes());
        assertArrayEquals(bytes("second"), KappaDomainStore.readCurrentFilePayload(
                root,
                secondSnapshot,
                second,
                fileEntry(2))
                .payload());
    }

    @Test
    void currentItemOverflowChainSupportsCurrentLookupAndCleanupClassification() throws IOException {
        final KappaStorageRoot root = root();
        final List<StoredItemId> items = itemIdsInSameSlot(KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES + 1);
        for (int index = 0; index < items.size(); index++) {
            KappaDomainStore.storeCurrentItem(
                    root,
                    DOMAIN_ID,
                    POLICY_FINGERPRINT,
                    request(
                            items.get(index),
                            itemVersion(index, 1),
                            file(fileEntry(index), fileVersion(index, 1), bytes("payload-" + index))));
        }
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final int bucket = KappaScalableCatalogFormat.bucketForItem(items.get(0));
        final int slot = KappaScalableCatalogFormat.slotForItem(items.get(0));
        final List<KappaCatalogPageDescriptor> chain = KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                snapshot,
                KappaCatalogPageKind.CURRENT_ITEMS,
                bucket,
                slot);

        assertEquals(2, chain.size());
        assertArrayEquals(bytes("payload-0"), KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                items.get(0),
                fileEntry(0))
                .payload());
        assertArrayEquals(bytes("payload-64"), KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                items.get(KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES),
                fileEntry(KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES))
                .payload());
        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(
                root,
                snapshot,
                chain.get(0).fileName()));
        assertEquals(KappaCleanupClassification.ACTIVE, KappaScalableCatalogStore.classifyCandidate(
                root,
                snapshot,
                chain.get(1).fileName()));
    }

    @Test
    void itemAndFileVersionOverflowChainsSupportCurrentAndHistoricalLookup() throws IOException {
        final KappaStorageRoot root = root();
        for (int index = 0; index <= KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES; index++) {
            KappaDomainStore.storeCurrentItem(
                    root,
                    DOMAIN_ID,
                    POLICY_FINGERPRINT,
                    request(
                            FIRST_ITEM,
                            itemVersion(1, index),
                            file(FIRST_FILE, fileVersion(1, index), bytes("payload-" + index))));
        }
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final int bucket = KappaScalableCatalogFormat.bucketForItem(FIRST_ITEM);
        final int slot = KappaScalableCatalogFormat.slotForItem(FIRST_ITEM);

        assertEquals(2, KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                snapshot,
                KappaCatalogPageKind.ITEM_VERSIONS,
                bucket,
                slot).size());
        assertEquals(2, KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                snapshot,
                KappaCatalogPageKind.FILE_VERSIONS,
                bucket,
                slot).size());
        assertArrayEquals(bytes("payload-0"), KappaDomainStore.readHistoricalFilePayload(
                root,
                snapshot,
                FIRST_ITEM,
                itemVersion(1, 0),
                FIRST_FILE)
                .payload());
        assertArrayEquals(bytes("payload-64"), KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                FIRST_ITEM,
                FIRST_FILE)
                .payload());
    }

    @Test
    void segmentRegistryOverflowChainSupportsSelectedOlderSegments() throws IOException {
        final KappaStorageRoot root = root();
        final List<KappaCatalogGenerationId> ownerGenerations = segmentOwnersInSameSlot(
                KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES + 1);
        for (int index = 0; index < ownerGenerations.size(); index++) {
            final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.writeSealedSegment(
                    root,
                    DOMAIN_ID,
                    ownerGenerations.get(index),
                    FIRST_SEGMENT_ID,
                    List.of(bytes("segment-" + index)))
                    .descriptor();
            KappaScalableCatalogStore.publishStoreOperation(
                    root,
                    DOMAIN_ID,
                    POLICY_FINGERPRINT,
                    request(item(index), itemVersion(index, 1), file(fileEntry(index), fileVersion(index, 1),
                            bytes("segment-" + index))),
                    descriptor);
        }
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final int bucket = KappaScalableCatalogFormat.bucketForSegment(
                ownerGenerations.get(0),
                FIRST_SEGMENT_ID);
        final int slot = KappaScalableCatalogFormat.slotForSegment(
                ownerGenerations.get(0),
                FIRST_SEGMENT_ID);

        assertEquals(2, KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                snapshot,
                KappaCatalogPageKind.SEGMENTS,
                bucket,
                slot).size());
        assertArrayEquals(bytes("segment-0"), KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                item(0),
                fileEntry(0))
                .payload());
    }

    @Test
    void malformedOverflowLinkFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final List<StoredItemId> items = itemIdsInSameSlot(KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES + 1);
        for (int index = 0; index < items.size(); index++) {
            KappaDomainStore.storeCurrentItem(
                    root,
                    DOMAIN_ID,
                    POLICY_FINGERPRINT,
                    request(
                            items.get(index),
                            itemVersion(index, 1),
                            file(fileEntry(index), fileVersion(index, 1), bytes("payload-" + index))));
        }
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final List<KappaCatalogPageDescriptor> chain = KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                snapshot,
                KappaCatalogPageKind.CURRENT_ITEMS,
                KappaScalableCatalogFormat.bucketForItem(items.get(0)),
                KappaScalableCatalogFormat.slotForItem(items.get(0)));
        corruptCatalogPage(root, chain.get(0));

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                items.get(0),
                fileEntry(0)));
    }

    @Test
    void missingOverflowPageFailsClosed() throws IOException {
        final KappaStorageRoot root = root();
        final List<StoredItemId> items = itemIdsInSameSlot(KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES + 1);
        for (int index = 0; index < items.size(); index++) {
            KappaDomainStore.storeCurrentItem(
                    root,
                    DOMAIN_ID,
                    POLICY_FINGERPRINT,
                    request(
                            items.get(index),
                            itemVersion(index, 1),
                            file(fileEntry(index), fileVersion(index, 1), bytes("payload-" + index))));
        }
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final List<KappaCatalogPageDescriptor> chain = KappaScalableCatalogStore.catalogPageChainDescriptors(
                root,
                snapshot,
                KappaCatalogPageKind.CURRENT_ITEMS,
                KappaScalableCatalogFormat.bucketForItem(items.get(0)),
                KappaScalableCatalogFormat.slotForItem(items.get(0)));
        Files.delete(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).catalogPageFile(chain.get(1)));

        assertThrows(IOException.class, () -> KappaDomainStore.readCurrentFilePayload(
                root,
                snapshot,
                items.get(0),
                fileEntry(0)));
    }

    @Test
    void unsupportedCapabilitiesRemainDisabled() {
        assertFalse(KappaScalableCatalogStore.isImplemented(KappaStorageCapability.GZIP_DEFLATE));
        assertFalse(KappaScalableCatalogStore.isImplemented(KappaStorageCapability.DELTA_DIFF));
        assertFalse(KappaScalableCatalogStore.isImplemented(KappaStorageCapability.SCOPED_DEDUPE_LOOKUP));
        assertFalse(KappaScalableCatalogStore.isImplemented(KappaStorageCapability.LARGE_OBJECT_SPILL));
        assertTrue(KappaScalableCatalogStore.isImplemented(KappaStorageCapability.SCALABLE_CATALOG_PAGES));
        assertTrue(KappaScalableCatalogStore.isImplemented(KappaStorageCapability.HISTORICAL_FULL_PAYLOAD_READ));
    }

    @Test
    void malformedCatalogPageFailsClosedDuringReopen() throws IOException {
        final KappaStorageRoot root = root();
        final KappaScalableDomainSnapshot snapshot = KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(FIRST_ITEM, FIRST_ITEM_VERSION, file(FIRST_FILE, FIRST_FILE_VERSION, bytes("payload"))))
                .snapshot();
        final KappaCatalogPageDescriptor descriptor = snapshot.directoryPageDescriptors().get(0);
        final Path page = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).catalogPageFile(descriptor);
        final byte[] bytes = Files.readAllBytes(page);
        bytes[0] = (byte) (bytes[0] ^ 0x7f);
        Files.write(page, bytes);

        assertThrows(IllegalArgumentException.class, () -> KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    @Test
    void scalableCatalogRejectsPreviousDevelopmentCurrentPointerFormat() throws IOException {
        final KappaStorageRoot root = root();
        KappaCatalogStore.publishEmptyDomain(root, DOMAIN_ID, FIRST_GENERATION, POLICY_FINGERPRINT);

        assertThrows(IllegalArgumentException.class, () -> KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID));
    }

    private void corruptPayloadByte(
            final KappaStorageRoot root,
            final KappaSourceSegmentDescriptor descriptor) throws IOException {
        final Path segmentFile = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID)
                .sourceSegmentFile(descriptor.generationId(), descriptor.segmentId());
        final byte[] corrupted = Files.readAllBytes(segmentFile);
        corrupted[corrupted.length - 1] = (byte) (corrupted[corrupted.length - 1] ^ 0x01);
        Files.write(segmentFile, corrupted);
    }

    private void corruptCatalogPage(
            final KappaStorageRoot root,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        final Path pageFile = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).catalogPageFile(descriptor);
        final byte[] corrupted = Files.readAllBytes(pageFile);
        corrupted[KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET
                + KappaSha256Fingerprint.BYTE_LENGTH] =
                (byte) (corrupted[KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET
                + KappaSha256Fingerprint.BYTE_LENGTH] ^ 0x01);
        Files.write(pageFile, corrupted);
    }

    private RetainedArtifacts writeRetainedGenerationWithOverflowAndSegment(
            final KappaStorageRoot root,
            final KappaCatalogGenerationId generationId) throws IOException {
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID);
        Files.createDirectories(layout.generationsDirectory());
        Files.createDirectories(layout.catalogPagesDirectory());
        final KappaSourceSegmentDescriptor segment = KappaSourceSegmentStore.writeSealedSegment(
                root,
                DOMAIN_ID,
                generationId,
                FIRST_SEGMENT_ID,
                List.of(bytes("retained-segment")))
                .descriptor();
        final int itemBucket = 0;
        final int itemSlot = 0;
        final KappaCatalogItemEntry overflowEntry = new KappaCatalogItemEntry(
                DOMAIN_ID,
                new StoredItemId("itm-retained-overflow"),
                new StoredItemVersionId("ivn-retained-overflow"),
                KappaStoredItemKind.STORED_ITEM,
                1);
        final KappaCatalogPageDescriptor overflow = writeCatalogPage(
                root,
                generationId,
                KappaCatalogPageKind.CURRENT_ITEMS,
                itemBucket,
                itemSlot,
                KappaScalableCatalogFormat.encodeItemPage(
                        DOMAIN_ID,
                        generationId,
                        itemBucket,
                        itemSlot,
                        List.of(overflowEntry),
                        null));
        final KappaCatalogItemEntry headEntry = new KappaCatalogItemEntry(
                DOMAIN_ID,
                new StoredItemId("itm-retained-head"),
                new StoredItemVersionId("ivn-retained-head"),
                KappaStoredItemKind.STORED_ITEM,
                1);
        final KappaCatalogPageDescriptor head = writeCatalogPage(
                root,
                generationId,
                KappaCatalogPageKind.CURRENT_ITEMS,
                itemBucket,
                itemSlot,
                KappaScalableCatalogFormat.encodeItemPage(
                        DOMAIN_ID,
                        generationId,
                        itemBucket,
                        itemSlot,
                        List.of(headEntry),
                        overflow));
        final KappaCatalogPageDescriptor itemDirectory = writeCatalogPage(
                root,
                generationId,
                KappaCatalogPageKind.CURRENT_ITEMS,
                itemBucket,
                KappaCatalogPageDescriptor.DIRECTORY_SLOT,
                KappaScalableCatalogFormat.encodeDirectoryPage(
                        DOMAIN_ID,
                        generationId,
                        KappaCatalogPageKind.CURRENT_ITEMS,
                        itemBucket,
                        List.of(head)));
        final int segmentBucket = KappaScalableCatalogFormat.bucketForSegment(generationId, FIRST_SEGMENT_ID);
        final int segmentSlot = KappaScalableCatalogFormat.slotForSegment(generationId, FIRST_SEGMENT_ID);
        final KappaCatalogPageDescriptor segmentLeaf = writeCatalogPage(
                root,
                generationId,
                KappaCatalogPageKind.SEGMENTS,
                segmentBucket,
                segmentSlot,
                KappaScalableCatalogFormat.encodeSegmentPage(
                        DOMAIN_ID,
                        generationId,
                        segmentBucket,
                        segmentSlot,
                        List.of(KappaCatalogSegmentEntry.fromDescriptor(generationId, segment)),
                        null));
        final KappaCatalogPageDescriptor segmentDirectory = writeCatalogPage(
                root,
                generationId,
                KappaCatalogPageKind.SEGMENTS,
                segmentBucket,
                KappaCatalogPageDescriptor.DIRECTORY_SLOT,
                KappaScalableCatalogFormat.encodeDirectoryPage(
                        DOMAIN_ID,
                        generationId,
                        KappaCatalogPageKind.SEGMENTS,
                        segmentBucket,
                        List.of(segmentLeaf)));
        final byte[] rootBytes = KappaScalableCatalogFormat.encodeRoot(
                DOMAIN_ID,
                generationId,
                POLICY_FINGERPRINT,
                KappaCatalogAccounting.empty(),
                List.of(itemDirectory, segmentDirectory));
        Files.write(layout.generationFile(generationId), rootBytes);
        return new RetainedArtifacts(itemDirectory, head, overflow, segment);
    }

    private KappaCatalogPageDescriptor writeCatalogPage(
            final KappaStorageRoot root,
            final KappaCatalogGenerationId generationId,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot,
            final byte[] bytes) throws IOException {
        final KappaCatalogPageDescriptor descriptor = new KappaCatalogPageDescriptor(
                DOMAIN_ID,
                generationId,
                generationId,
                kind,
                bucket,
                slot,
                slot == KappaCatalogPageDescriptor.DIRECTORY_SLOT
                        ? KappaScalableCatalogFormat.DIRECTORY_PAGE_ENTRY_COUNT
                        : (bytes.length - KappaScalableCatalogFormat.PAGE_HEADER_LENGTH) / kind.entryLength(),
                slot == KappaCatalogPageDescriptor.DIRECTORY_SLOT
                        ? KappaScalableCatalogFormat.PAGE_DESCRIPTOR_ENTRY_LENGTH
                        : kind.entryLength(),
                bytes.length,
                KappaCatalogPageDescriptor.fileName(generationId, kind, bucket, slot),
                KappaSha256Fingerprint.digest(bytes));
        Files.write(KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).catalogPageFile(descriptor), bytes);
        return descriptor;
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("store"));
    }

    private static KappaStoreItemRequest request(
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final KappaStoreFileInput... files) {
        return new KappaStoreItemRequest(itemId, itemVersionId, List.of(files));
    }

    private static KappaStoreFileInput file(
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId,
            final byte[] payload) {
        return new KappaStoreFileInput(fileEntryId, fileVersionId, payload);
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] repeatedAsciiPayload(final int length) {
        final byte[] payload = new byte[length];
        final byte[] pattern = bytes("metadata alpha milestone\n");
        int copied = 0;
        while (copied < payload.length) {
            final int chunkLength = Math.min(pattern.length, payload.length - copied);
            System.arraycopy(pattern, 0, payload, copied, chunkLength);
            copied += chunkLength;
        }
        return payload;
    }

    private static StoredItemId item(final int index) {
        return new StoredItemId("itm-scale-" + index);
    }

    private static StoredItemVersionId itemVersion(final int itemIndex, final int versionIndex) {
        return new StoredItemVersionId("ivn-scale-" + itemIndex + "-v" + versionIndex);
    }

    private static StoredFileEntryId fileEntry(final int index) {
        return new StoredFileEntryId("fle-scale-" + index);
    }

    private static StoredFileVersionId fileVersion(final int itemIndex, final int versionIndex) {
        return new StoredFileVersionId("fvn-scale-" + itemIndex + "-v" + versionIndex);
    }

    private static StoredItemId itemInBucket(final int bucket) {
        for (int index = 0; index < 128; index++) {
            final StoredItemId candidate = item(index);
            if (KappaScalableCatalogFormat.bucketForItem(candidate) == bucket) {
                return candidate;
            }
        }
        throw new IllegalStateException("Test could not find an item id for the requested bucket.");
    }

    private static StoredItemId itemInDifferentBucket(final StoredItemId itemId, final int minimumBucketDelta) {
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        for (int index = 128; index < 512; index++) {
            final StoredItemId candidate = item(index);
            if (Math.abs(KappaScalableCatalogFormat.bucketForItem(candidate) - bucket) >= minimumBucketDelta) {
                return candidate;
            }
        }
        throw new IllegalStateException("Test could not find an item id in a different bucket.");
    }

    private static StoredItemId itemInDifferentSlot(final StoredItemId itemId) {
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        for (int index = 128; index < 8192; index++) {
            final StoredItemId candidate = item(index);
            if (KappaScalableCatalogFormat.bucketForItem(candidate) != bucket
                    || KappaScalableCatalogFormat.slotForItem(candidate) != slot) {
                return candidate;
            }
        }
        throw new IllegalStateException("Test could not find an item id in a different slot.");
    }

    private static List<StoredItemId> itemIdsInSameSlot(final int count) {
        final StoredItemId first = item(0);
        final int bucket = KappaScalableCatalogFormat.bucketForItem(first);
        final int slot = KappaScalableCatalogFormat.slotForItem(first);
        final ArrayList<StoredItemId> items = new ArrayList<>(count);
        for (int index = 0; index < 1_000_000 && items.size() < count; index++) {
            final StoredItemId candidate = item(index);
            if (KappaScalableCatalogFormat.bucketForItem(candidate) == bucket
                    && KappaScalableCatalogFormat.slotForItem(candidate) == slot) {
                items.add(candidate);
            }
        }
        if (items.size() != count) {
            throw new IllegalStateException("Test could not find enough item ids in one catalog slot.");
        }
        return List.copyOf(items);
    }

    private static List<KappaCatalogGenerationId> segmentOwnersInSameSlot(final int count) {
        final KappaCatalogGenerationId first = new KappaCatalogGenerationId(1L);
        final int bucket = KappaScalableCatalogFormat.bucketForSegment(first, FIRST_SEGMENT_ID);
        final int slot = KappaScalableCatalogFormat.slotForSegment(first, FIRST_SEGMENT_ID);
        final ArrayList<KappaCatalogGenerationId> generations = new ArrayList<>(count);
        for (long sequence = 1L; sequence < 1_000_000L && generations.size() < count; sequence++) {
            final KappaCatalogGenerationId candidate = catalogGeneration(sequence);
            if (KappaScalableCatalogFormat.bucketForSegment(candidate, FIRST_SEGMENT_ID) == bucket
                    && KappaScalableCatalogFormat.slotForSegment(candidate, FIRST_SEGMENT_ID) == slot) {
                generations.add(candidate);
            }
        }
        if (generations.size() != count) {
            throw new IllegalStateException("Test could not find enough segment owners in one catalog slot.");
        }
        return List.copyOf(generations);
    }

    private static KappaCatalogGenerationId catalogGeneration(final long sequence) {
        return new KappaCatalogGenerationId(sequence);
    }

    private static boolean isDirectoryForceClassification(final KappaDirectoryForceResult result) {
        return result == KappaDirectoryForceResult.FORCED
                || result == KappaDirectoryForceResult.UNSUPPORTED
                || result == KappaDirectoryForceResult.FAILED_BEST_EFFORT;
    }

    private record RetainedArtifacts(
            KappaCatalogPageDescriptor directoryPage,
            KappaCatalogPageDescriptor leafHead,
            KappaCatalogPageDescriptor leafOverflow,
            KappaSourceSegmentDescriptor segmentDescriptor) {
    }
}
