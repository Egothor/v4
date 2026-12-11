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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Scalable Kappa catalog publication, lookup, and read helper.
 */
final class KappaScalableCatalogStore {

    private static final int MAX_OVERFLOW_CHAIN_PAGES = 1_000_000;

    private KappaScalableCatalogStore() {
        throw new AssertionError("No instances of KappaScalableCatalogStore are allowed.");
    }

    static KappaScalableDomainSnapshot openCurrentDomain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        final KappaScalableCatalogFormat.CurrentPointer currentPointer = readCurrentPointer(
                layout.currentPointerFile(),
                domainId);
        final KappaScalableDomainSnapshot snapshot = readRoot(
                layout.generationFile(currentPointer.generationFileName()),
                domainId);
        if (!snapshot.generationId().equals(currentPointer.generationId())
                || !snapshot.rootFingerprint().equals(currentPointer.rootFingerprint())) {
            throw new IllegalArgumentException("Kappa scalable current pointer and root catalog are inconsistent.");
        }
        validateDirectoryPages(storageRoot, snapshot);
        return snapshot;
    }

    static KappaScalableDomainSnapshot openGeneration(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        final KappaScalableDomainSnapshot snapshot = readRoot(layout.generationFile(generationId), domainId);
        if (!snapshot.generationId().equals(generationId)) {
            throw new IllegalArgumentException("Kappa scalable generation root sequence is inconsistent.");
        }
        validateDirectoryPages(storageRoot, snapshot);
        return snapshot;
    }

    static KappaScalableCatalogPublicationResult publishStoreOperation(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaStoreItemRequest request,
            final KappaSourceSegmentDescriptor sourceSegment) throws IOException {
        return publishStoreOperation(
                storageRoot,
                domainId,
                policyFingerprint,
                request,
                sourceSegment,
                null,
                KappaStoreSecurityLabelContext.ordinary());
    }

    static KappaScalableCatalogPublicationResult publishStoreOperation(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaStoreItemRequest request,
            final KappaSourceSegmentDescriptor sourceSegment,
            final KappaSourceKeyCatalogEntry sourceKeyEntry) throws IOException {
        return publishStoreOperation(
                storageRoot,
                domainId,
                policyFingerprint,
                request,
                sourceSegment,
                sourceKeyEntry,
                KappaStoreSecurityLabelContext.ordinary());
    }

    static KappaScalableCatalogPublicationResult publishStoreOperation(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaStoreItemRequest request,
            final KappaSourceSegmentDescriptor sourceSegment,
            final KappaSourceKeyCatalogEntry sourceKeyEntry,
            final KappaStoreSecurityLabelContext labelContext) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(sourceSegment, "sourceSegment");
        Objects.requireNonNull(labelContext, "labelContext");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        Files.createDirectories(layout.generationsDirectory());
        Files.createDirectories(layout.catalogPagesDirectory());
        Files.createDirectories(layout.segmentsDirectory());
        Files.createDirectories(layout.stagingDirectory());
        final KappaDirectoryForceResult domainDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.domainRoot());
        final KappaDirectoryForceResult generationsDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.generationsDirectory());
        final KappaDirectoryForceResult catalogPagesDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.catalogPagesDirectory());
        final KappaDirectoryForceResult segmentsDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.segmentsDirectory());
        final KappaDirectoryForceResult stagingDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.stagingDirectory());

        final KappaScalableDomainSnapshot previousSnapshot;
        final KappaCatalogGenerationId generationId;
        if (Files.exists(layout.currentPointerFile())) {
            previousSnapshot = openCurrentDomain(storageRoot, domainId);
            generationId = previousSnapshot.generationId().next();
        } else {
            previousSnapshot = null;
            generationId = new KappaCatalogGenerationId(1L);
        }
        final PublicationState state = new PublicationState(previousSnapshot, generationId);
        if (sourceKeyEntry != null) {
            publishSourceKeyPage(storageRoot, domainId, generationId, sourceKeyEntry, state);
        }
        if (labelContext.requiresStoredLabels()) {
            publishStoredSecurityLabelPage(
                    storageRoot,
                    domainId,
                    generationId,
                    request.itemId(),
                    labelContext.entriesFor(domainId, request),
                    state);
        }
        publishLogicalPages(storageRoot, domainId, generationId, request, sourceSegment, state);
        publishSegmentPage(storageRoot, domainId, generationId, sourceSegment, state);
        final KappaCatalogAccounting accounting = accounting(
                storageRoot,
                previousSnapshot,
                request,
                sourceSegment,
                state);
        final byte[] rootBytes = KappaScalableCatalogFormat.encodeRoot(
                domainId,
                generationId,
                policyFingerprint,
                accounting,
                state.directoryDescriptors());
        final Path rootStagingFile = layout.generationStagingFile(generationId);
        writeForcedFile(rootStagingFile, rootBytes);
        final KappaScalableDomainSnapshot stagedRoot = readRoot(rootStagingFile, domainId);
        validateDirectoryPages(storageRoot, stagedRoot);
        final Path rootFile = layout.generationFile(generationId);
        moveImmutableIntoPlace(rootStagingFile, rootFile, "Kappa scalable generation root");
        final KappaDirectoryForceResult generationDirectoryAfterPublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.generationsDirectory());

        final byte[] currentBytes = KappaScalableCatalogFormat.encodeCurrentPointer(
                domainId,
                generationId,
                stagedRoot.rootFingerprint());
        final Path currentStagingFile = layout.currentStagingFile();
        writeForcedFile(currentStagingFile, currentBytes);
        readCurrentPointer(currentStagingFile, domainId);
        moveReplacingIntoPlace(currentStagingFile, layout.currentPointerFile());
        final KappaDirectoryForceResult currentPointerDirectoryAfterPublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.domainRoot());
        final KappaDirectoryForceResult catalogPagesDirectoryAfterPublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.catalogPagesDirectory());

        return new KappaScalableCatalogPublicationResult(
                openCurrentDomain(storageRoot, domainId),
                domainDirectoryBeforePublicationForce,
                generationsDirectoryBeforePublicationForce,
                catalogPagesDirectoryBeforePublicationForce,
                segmentsDirectoryBeforePublicationForce,
                stagingDirectoryBeforePublicationForce,
                catalogPagesDirectoryAfterPublicationForce,
                generationDirectoryAfterPublicationForce,
                currentPointerDirectoryAfterPublicationForce);
    }

    static KappaCurrentFilePayload readCurrentFilePayload(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredFileEntryId fileEntryId) throws IOException {
        final KappaCatalogItemEntry item = currentItem(storageRoot, snapshot, itemId);
        final KappaCatalogFileVersionEntry file = fileVersionEntry(
                storageRoot,
                snapshot,
                itemId,
                item.currentItemVersionId(),
                fileEntryId);
        final byte[] payload = readPayload(storageRoot, snapshot, file);
        return new KappaCurrentFilePayload(
                itemId,
                item.currentItemVersionId(),
                fileEntryId,
                file.fileVersionId(),
                payload);
    }

    static KappaCurrentFilePayload readHistoricalFilePayload(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId) throws IOException {
        itemVersion(storageRoot, snapshot, itemId, itemVersionId);
        final KappaCatalogFileVersionEntry file = fileVersionEntry(
                storageRoot,
                snapshot,
                itemId,
                itemVersionId,
                fileEntryId);
        final byte[] payload = readPayload(storageRoot, snapshot, file);
        return new KappaCurrentFilePayload(itemId, itemVersionId, fileEntryId, file.fileVersionId(), payload);
    }

    static KappaCatalogFileVersionEntry currentFileVersionEntry(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredFileEntryId fileEntryId) throws IOException {
        final KappaCatalogItemEntry item = currentItem(storageRoot, snapshot, itemId);
        return fileVersionEntry(storageRoot, snapshot, itemId, item.currentItemVersionId(), fileEntryId);
    }

    static KappaCatalogFileVersionEntry historicalFileVersionEntry(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId) throws IOException {
        itemVersion(storageRoot, snapshot, itemId, itemVersionId);
        return fileVersionEntry(storageRoot, snapshot, itemId, itemVersionId, fileEntryId);
    }

    static List<KappaCatalogFileVersionEntry> currentFileVersions(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        final KappaCatalogItemEntry item = currentItem(storageRoot, snapshot, itemId);
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final List<KappaCatalogFileVersionEntry> files = readFileVersionEntries(storageRoot, snapshot, bucket, slot);
        final KappaCatalogFileVersionEntry[] ordered = new KappaCatalogFileVersionEntry[item.currentFileCount()];
        for (final KappaCatalogFileVersionEntry file : files) {
            if (file.itemId().equals(itemId) && file.itemVersionId().equals(item.currentItemVersionId())) {
                if (file.fileOrdinal() < 0 || file.fileOrdinal() >= ordered.length) {
                    throw new IllegalArgumentException("Kappa current file ordinal is outside the item bounds.");
                }
                ordered[file.fileOrdinal()] = file;
            }
        }
        final ArrayList<KappaCatalogFileVersionEntry> result = new ArrayList<>(ordered.length);
        for (final KappaCatalogFileVersionEntry file : ordered) {
            if (file == null) {
                throw new IllegalArgumentException("Kappa current file directory is incomplete.");
            }
            result.add(file);
        }
        return List.copyOf(result);
    }

    static List<StoredItemVersionId> itemVersions(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        final KappaCatalogItemEntry item = currentItem(storageRoot, snapshot, itemId);
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final List<KappaCatalogItemVersionEntry> versions = readItemVersionEntries(storageRoot, snapshot, bucket, slot);
        final ArrayList<StoredItemVersionId> result = new ArrayList<>();
        result.add(item.currentItemVersionId());
        for (final KappaCatalogItemVersionEntry version : versions) {
            if (version.itemId().equals(itemId) && !result.contains(version.itemVersionId())) {
                result.add(version.itemVersionId());
            }
        }
        return List.copyOf(result);
    }

    static boolean retainedItemVersionExists(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId) throws IOException {
        if (snapshot == null) {
            return false;
        }
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final List<KappaCatalogItemVersionEntry> versions = readItemVersionEntries(storageRoot, snapshot, bucket, slot);
        for (final KappaCatalogItemVersionEntry version : versions) {
            if (version.itemId().equals(itemId) && version.itemVersionId().equals(itemVersionId)) {
                return true;
            }
        }
        return false;
    }

    static boolean retainedFileVersionExists(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredFileVersionId fileVersionId) throws IOException {
        if (snapshot == null) {
            return false;
        }
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final List<KappaCatalogFileVersionEntry> files = readFileVersionEntries(storageRoot, snapshot, bucket, slot);
        for (final KappaCatalogFileVersionEntry file : files) {
            if (file.itemId().equals(itemId) && file.fileVersionId().equals(fileVersionId)) {
                return true;
            }
        }
        return false;
    }

    static boolean currentItemExists(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        return currentItemIfPresent(storageRoot, snapshot, itemId) != null;
    }

    static DocumentSourceKeyResolution resolveSourceKey(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final DocumentSourceKey sourceKey,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(sourceKey, "sourceKey");
        Objects.requireNonNull(hashStrategy, "hashStrategy");
        final DocumentSourceKeyHash sourceKeyHash = hashStrategy.hash(snapshot.domainId(), sourceKey);
        final List<KappaSourceKeyCatalogEntry> entries = sourceKeyEntries(
                storageRoot,
                snapshot,
                sourceKeyHash);
        for (final KappaSourceKeyCatalogEntry entry : entries) {
            if (entry.matches(sourceKeyHash, sourceKey)) {
                return new DocumentSourceKeyResolution(sourceKey, sourceKeyHash, entry.itemId(), false);
            }
        }
        throw new IllegalArgumentException("Kappa source-key catalog does not contain the requested source key.");
    }

    static List<KappaSourceKeyCatalogEntry> sourceKeyEntries(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final DocumentSourceKeyHash sourceKeyHash) throws IOException {
        if (snapshot == null) {
            return List.of();
        }
        final int bucket = KappaScalableCatalogFormat.bucketForSourceKeyHash(sourceKeyHash);
        final int slot = KappaScalableCatalogFormat.slotForSourceKeyHash(sourceKeyHash);
        final KappaCatalogPageDescriptor descriptor = findLeafDescriptor(
                storageRoot,
                snapshot,
                KappaCatalogPageKind.SOURCE_KEYS,
                bucket,
                slot);
        if (descriptor == null) {
            return List.of();
        }
        return readSourceKeyEntriesChain(storageRoot, snapshot.domainId(), descriptor);
    }

    static List<KappaStoredSecurityLabelEntry> storedSecurityLabelEntries(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        if (snapshot == null) {
            return List.of();
        }
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final KappaCatalogPageDescriptor descriptor = findLeafDescriptor(
                storageRoot,
                snapshot,
                KappaCatalogPageKind.STORED_LABELS,
                bucket,
                slot);
        if (descriptor == null) {
            return List.of();
        }
        return readStoredSecurityLabelEntriesChain(storageRoot, snapshot.domainId(), descriptor);
    }

    static KappaCleanupClassification classifyCandidate(
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(fileName, "fileName");
        if (fileName.endsWith(".staging")) {
            return KappaCleanupClassification.STAGED;
        }
        if (fileName.startsWith("catalog-page-")) {
            for (final KappaCatalogPageDescriptor descriptor : snapshot.directoryPageDescriptors()) {
                if (descriptor.fileName().equals(fileName)) {
                    return KappaCleanupClassification.ACTIVE;
                }
            }
            return KappaCleanupClassification.ORPHAN;
        }
        if (fileName.endsWith(".kpsg")) {
            return KappaCleanupClassification.UNKNOWN_PRESERVED;
        }
        if (fileName.endsWith(".kdcg") || "current".equals(fileName)) {
            return KappaCleanupClassification.RETAINED;
        }
        return KappaCleanupClassification.UNKNOWN_PRESERVED;
    }

    static KappaCleanupClassification classifyCandidate(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(fileName, "fileName");
        if (fileName.endsWith(".staging")) {
            return KappaCleanupClassification.STAGED;
        }
        if ("current".equals(fileName) || snapshot.generationId().fileName().equals(fileName)) {
            return KappaCleanupClassification.ACTIVE;
        }
        if (fileName.endsWith(".kdcg")) {
            return retainedRootClassification(storageRoot, snapshot, fileName);
        }
        if (fileName.startsWith("catalog-page-")) {
            try {
                if (isSelectedCatalogPage(storageRoot, snapshot, fileName)) {
                    return KappaCleanupClassification.ACTIVE;
                }
                final MetadataSelection retained = isSelectedRetainedCatalogPage(storageRoot, snapshot, fileName);
                if (retained == MetadataSelection.SELECTED) {
                    return KappaCleanupClassification.RETAINED;
                }
            } catch (final IOException | IllegalArgumentException exception) {
                return KappaCleanupClassification.SUSPICIOUS_PRESERVED;
            }
            return KappaCleanupClassification.ORPHAN;
        }
        if (fileName.endsWith(".kpsg")) {
            try {
                if (isSelectedSourceSegment(storageRoot, snapshot, fileName)) {
                    return KappaCleanupClassification.ACTIVE;
                }
                final MetadataSelection retained = isSelectedRetainedSourceSegment(storageRoot, snapshot, fileName);
                if (retained == MetadataSelection.SELECTED) {
                    return KappaCleanupClassification.RETAINED;
                }
            } catch (final IOException | IllegalArgumentException exception) {
                return KappaCleanupClassification.SUSPICIOUS_PRESERVED;
            }
            return KappaCleanupClassification.ORPHAN;
        }
        return KappaCleanupClassification.UNKNOWN_PRESERVED;
    }

    static boolean isImplemented(final KappaStorageCapability capability) {
        Objects.requireNonNull(capability, "capability");
        return capability.implemented();
    }

    static List<KappaCatalogPageDescriptor> catalogPageChainDescriptors(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(kind, "kind");
        final KappaCatalogPageDescriptor head = findLeafDescriptor(storageRoot, snapshot, kind, bucket, slot);
        final ArrayList<KappaCatalogPageDescriptor> descriptors = new ArrayList<>();
        KappaCatalogPageDescriptor descriptor = head;
        int visited = 0;
        while (descriptor != null) {
            if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
            }
            descriptors.add(descriptor);
            descriptor = nextPageDescriptor(storageRoot, snapshot.domainId(), descriptor);
            visited++;
        }
        return List.copyOf(descriptors);
    }

    private static void publishLogicalPages(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaStoreItemRequest request,
            final KappaSourceSegmentDescriptor sourceSegment,
            final PublicationState state) throws IOException {
        final int bucket = KappaScalableCatalogFormat.bucketForItem(request.itemId());
        final int slot = KappaScalableCatalogFormat.slotForItem(request.itemId());
        final KappaCatalogPageDescriptor currentItemHead = findLeafDescriptor(
                storageRoot,
                state.snapshot(),
                KappaCatalogPageKind.CURRENT_ITEMS,
                bucket,
                slot);
        final ArrayList<KappaCatalogItemEntry> currentItems = new ArrayList<>(readItemEntriesPageOrEmpty(
                storageRoot,
                domainId,
                currentItemHead));
        removeCurrentItem(currentItems, request.itemId());
        final KappaCatalogItemEntry currentItem = new KappaCatalogItemEntry(
                domainId,
                request.itemId(),
                request.itemVersionId(),
                KappaStoredItemKind.STORED_ITEM,
                request.files().size());
        final KappaCatalogPageDescriptor currentItemNext;
        if (currentItems.size() < KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            currentItems.add(currentItem);
            currentItemNext = nextPageDescriptor(storageRoot, domainId, currentItemHead);
        } else {
            currentItems.clear();
            currentItems.add(currentItem);
            currentItemNext = reselected(currentItemHead, generationId);
        }
        final KappaCatalogPageDescriptor currentItemLeaf = writeItemPage(
                storageRoot,
                domainId,
                generationId,
                bucket,
                slot,
                currentItems,
                currentItemNext);
        state.recordCreatedPage(currentItemLeaf);
        state.updateLeafDescriptor(storageRoot, domainId, KappaCatalogPageKind.CURRENT_ITEMS, bucket, slot,
                currentItemLeaf);

        final KappaCatalogPageDescriptor versionHead = findLeafDescriptor(
                storageRoot,
                state.snapshot(),
                KappaCatalogPageKind.ITEM_VERSIONS,
                bucket,
                slot);
        final ArrayList<KappaCatalogItemVersionEntry> versions = new ArrayList<>(readItemVersionEntriesPageOrEmpty(
                storageRoot,
                domainId,
                versionHead));
        final KappaCatalogItemVersionEntry version = new KappaCatalogItemVersionEntry(
                domainId,
                request.itemId(),
                request.itemVersionId(),
                generationId,
                0,
                request.files().size(),
                KappaVersionStorageKind.FULL_PAYLOAD);
        final KappaCatalogPageDescriptor versionNext;
        if (versions.size() < KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            versions.add(version);
            versionNext = nextPageDescriptor(storageRoot, domainId, versionHead);
        } else {
            versions.clear();
            versions.add(version);
            versionNext = reselected(versionHead, generationId);
        }
        final KappaCatalogPageDescriptor versionLeaf = writeItemVersionPage(
                storageRoot,
                domainId,
                generationId,
                bucket,
                slot,
                versions,
                versionNext);
        state.recordCreatedPage(versionLeaf);
        state.updateLeafDescriptor(storageRoot, domainId, KappaCatalogPageKind.ITEM_VERSIONS, bucket, slot, versionLeaf);

        final KappaCatalogPageDescriptor fileHead = findLeafDescriptor(
                storageRoot,
                state.snapshot(),
                KappaCatalogPageKind.FILE_VERSIONS,
                bucket,
                slot);
        final ArrayList<KappaCatalogFileVersionEntry> files = new ArrayList<>(readFileVersionEntriesPageOrEmpty(
                storageRoot,
                domainId,
                fileHead));
        final ArrayList<KappaCatalogFileVersionEntry> newFiles = new ArrayList<>(request.files().size());
        for (int index = 0; index < request.files().size(); index++) {
            final KappaStoreFileInput input = request.files().get(index);
            newFiles.add(new KappaCatalogFileVersionEntry(
                    domainId,
                    request.itemId(),
                    request.itemVersionId(),
                    input.fileEntryId(),
                    input.fileVersionId(),
                    index,
                    KappaCatalogPayloadReference.fromRecord(sourceSegment.record(index))));
        }
        final KappaCatalogPageDescriptor fileNext;
        if (files.size() + newFiles.size() <= KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            files.addAll(newFiles);
            fileNext = nextPageDescriptor(storageRoot, domainId, fileHead);
        } else {
            files.clear();
            files.addAll(newFiles);
            fileNext = reselected(fileHead, generationId);
        }
        final KappaCatalogPageDescriptor fileLeaf = writeFileVersionPage(
                storageRoot,
                domainId,
                generationId,
                bucket,
                slot,
                files,
                fileNext);
        state.recordCreatedPage(fileLeaf);
        state.updateLeafDescriptor(storageRoot, domainId, KappaCatalogPageKind.FILE_VERSIONS, bucket, slot, fileLeaf);
    }

    private static void publishSegmentPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentDescriptor sourceSegment,
            final PublicationState state) throws IOException {
        final int bucket = KappaScalableCatalogFormat.bucketForSegment(
                sourceSegment.generationId(),
                sourceSegment.segmentId());
        final int slot = KappaScalableCatalogFormat.slotForSegment(
                sourceSegment.generationId(),
                sourceSegment.segmentId());
        final KappaCatalogPageDescriptor segmentHead = findLeafDescriptor(
                storageRoot,
                state.snapshot(),
                KappaCatalogPageKind.SEGMENTS,
                bucket,
                slot);
        final ArrayList<KappaCatalogSegmentEntry> segments = new ArrayList<>(readSegmentEntriesPageOrEmpty(
                storageRoot,
                domainId,
                segmentHead));
        final KappaCatalogSegmentEntry newEntry = KappaCatalogSegmentEntry.fromDescriptor(generationId, sourceSegment);
        final KappaCatalogPageDescriptor segmentNext;
        if (segments.size() < KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            segments.add(newEntry);
            segmentNext = nextPageDescriptor(storageRoot, domainId, segmentHead);
        } else {
            segments.clear();
            segments.add(newEntry);
            segmentNext = reselected(segmentHead, generationId);
        }
        final KappaCatalogPageDescriptor segmentLeaf = writeSegmentPage(
                storageRoot,
                domainId,
                generationId,
                bucket,
                slot,
                segments,
                segmentNext);
        state.recordCreatedPage(segmentLeaf);
        state.updateLeafDescriptor(storageRoot, domainId, KappaCatalogPageKind.SEGMENTS, bucket, slot, segmentLeaf);
    }

    private static void publishSourceKeyPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceKeyCatalogEntry sourceKeyEntry,
            final PublicationState state) throws IOException {
        final int bucket = KappaScalableCatalogFormat.bucketForSourceKeyHash(sourceKeyEntry.sourceKeyHash());
        final int slot = KappaScalableCatalogFormat.slotForSourceKeyHash(sourceKeyEntry.sourceKeyHash());
        final KappaCatalogPageDescriptor sourceKeyHead = findLeafDescriptor(
                storageRoot,
                state.snapshot(),
                KappaCatalogPageKind.SOURCE_KEYS,
                bucket,
                slot);
        final ArrayList<KappaSourceKeyCatalogEntry> sourceKeys = new ArrayList<>(readSourceKeyEntriesPageOrEmpty(
                storageRoot,
                domainId,
                sourceKeyHead));
        for (final KappaSourceKeyCatalogEntry entry : sourceKeys) {
            if (entry.matches(sourceKeyEntry.sourceKeyHash(), sourceKeyEntry.sourceKey())) {
                throw new IllegalArgumentException("Kappa source-key catalog entry already exists.");
            }
        }
        final KappaCatalogPageDescriptor sourceKeyNext;
        if (sourceKeys.size() < KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            sourceKeys.add(sourceKeyEntry);
            sourceKeyNext = nextPageDescriptor(storageRoot, domainId, sourceKeyHead);
        } else {
            sourceKeys.clear();
            sourceKeys.add(sourceKeyEntry);
            sourceKeyNext = reselected(sourceKeyHead, generationId);
        }
        final KappaCatalogPageDescriptor sourceKeyLeaf = writeSourceKeyPage(
                storageRoot,
                domainId,
                generationId,
                bucket,
                slot,
                sourceKeys,
                sourceKeyNext);
        state.recordCreatedPage(sourceKeyLeaf);
        state.updateLeafDescriptor(storageRoot, domainId, KappaCatalogPageKind.SOURCE_KEYS, bucket, slot, sourceKeyLeaf);
    }

    private static void publishStoredSecurityLabelPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final StoredItemId itemId,
            final List<KappaStoredSecurityLabelEntry> newEntries,
            final PublicationState state) throws IOException {
        if (newEntries.isEmpty()) {
            return;
        }
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final KappaCatalogPageDescriptor storedLabelHead = findLeafDescriptor(
                storageRoot,
                state.snapshot(),
                KappaCatalogPageKind.STORED_LABELS,
                bucket,
                slot);
        final ArrayList<KappaStoredSecurityLabelEntry> labels = new ArrayList<>(
                readStoredSecurityLabelEntriesPageOrEmpty(storageRoot, domainId, storedLabelHead));
        final List<KappaStoredSecurityLabelEntry> existingLabels = storedLabelHead == null
                ? List.of()
                : readStoredSecurityLabelEntriesChain(storageRoot, domainId, storedLabelHead);
        final ArrayList<KappaStoredSecurityLabelEntry> entriesToAdd = selectedNewStoredLabels(
                existingLabels,
                newEntries);
        final KappaCatalogPageDescriptor storedLabelNext;
        if (labels.size() + entriesToAdd.size() <= KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            labels.addAll(entriesToAdd);
            storedLabelNext = nextPageDescriptor(storageRoot, domainId, storedLabelHead);
        } else {
            labels.clear();
            labels.addAll(entriesToAdd);
            storedLabelNext = reselected(storedLabelHead, generationId);
        }
        final KappaCatalogPageDescriptor storedLabelLeaf = writeStoredSecurityLabelPage(
                storageRoot,
                domainId,
                generationId,
                bucket,
                slot,
                labels,
                storedLabelNext);
        state.recordCreatedPage(storedLabelLeaf);
        state.updateLeafDescriptor(storageRoot, domainId, KappaCatalogPageKind.STORED_LABELS, bucket, slot,
                storedLabelLeaf);
    }

    private static ArrayList<KappaStoredSecurityLabelEntry> selectedNewStoredLabels(
            final List<KappaStoredSecurityLabelEntry> existing,
            final List<KappaStoredSecurityLabelEntry> candidates) {
        final ArrayList<KappaStoredSecurityLabelEntry> selected = new ArrayList<>(candidates.size());
        for (final KappaStoredSecurityLabelEntry candidate : candidates) {
            boolean duplicate = false;
            for (final KappaStoredSecurityLabelEntry entry : existing) {
                if (candidate.sameBinding(entry)) {
                    if (candidate.scope() == KappaStoredSecurityLabelScope.ITEM && candidate.label().equals(entry.label())) {
                        duplicate = true;
                        break;
                    }
                    throw new IllegalArgumentException("Kappa stored security label binding already exists.");
                }
            }
            if (!duplicate) {
                selected.add(candidate);
            }
        }
        return selected;
    }

    private static byte[] readPayload(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final KappaCatalogFileVersionEntry file) throws IOException {
        final KappaCatalogPayloadReference reference = file.payloadReference();
        final KappaCatalogSegmentEntry selectedSegment = segmentEntry(
                storageRoot,
                snapshot,
                reference.segmentOwnerGenerationId(),
                reference.segmentId());
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.openSegmentShallow(
                storageRoot,
                snapshot.domainId(),
                reference.segmentOwnerGenerationId(),
                reference.segmentId());
        final KappaCatalogSegmentEntry actual = KappaCatalogSegmentEntry.fromDescriptor(
                selectedSegment.catalogGenerationId(),
                descriptor);
        if (!actual.equals(selectedSegment)) {
            throw new IllegalArgumentException("Kappa scalable payload reference segment binding is inconsistent.");
        }
        final KappaSourcePayloadRecord record = descriptor.record(reference.recordOrdinal());
        if (record.storedLength() != reference.storedLength()
                || record.originalLength() != reference.originalLength()
                || !record.sourceContentFingerprint().equals(reference.sourceContentFingerprint())
                || !record.storedPayloadFingerprint().equals(reference.storedPayloadFingerprint())) {
            throw new IllegalArgumentException("Kappa scalable payload reference record binding is inconsistent.");
        }
        return KappaSourceSegmentStore.readPayloadRecord(storageRoot, descriptor, reference.recordOrdinal());
    }

    private static KappaCatalogItemEntry currentItem(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final List<KappaCatalogItemEntry> entries = readItemEntries(
                storageRoot,
                snapshot,
                KappaCatalogPageKind.CURRENT_ITEMS,
                bucket,
                slot);
        for (final KappaCatalogItemEntry entry : entries) {
            if (entry.itemId().equals(itemId)) {
                return entry;
            }
        }
        throw new IllegalArgumentException("Kappa scalable catalog does not contain the requested current item.");
    }

    private static KappaCatalogItemVersionEntry itemVersion(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId versionId) throws IOException {
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final List<KappaCatalogItemVersionEntry> versions = readItemVersionEntries(storageRoot, snapshot, bucket, slot);
        for (final KappaCatalogItemVersionEntry version : versions) {
            if (version.itemId().equals(itemId) && version.itemVersionId().equals(versionId)) {
                return version;
            }
        }
        throw new IllegalArgumentException("Kappa scalable catalog does not contain the requested item version.");
    }

    private static KappaCatalogFileVersionEntry fileVersionEntry(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId versionId,
            final StoredFileEntryId fileEntryId) throws IOException {
        final int bucket = KappaScalableCatalogFormat.bucketForItem(itemId);
        final int slot = KappaScalableCatalogFormat.slotForItem(itemId);
        final List<KappaCatalogFileVersionEntry> files = readFileVersionEntries(storageRoot, snapshot, bucket, slot);
        for (final KappaCatalogFileVersionEntry file : files) {
            if (file.itemId().equals(itemId)
                    && file.itemVersionId().equals(versionId)
                    && file.fileEntryId().equals(fileEntryId)) {
                return file;
            }
        }
        throw new IllegalArgumentException("Kappa scalable catalog does not contain the requested file version.");
    }

    private static KappaCatalogSegmentEntry segmentEntry(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaSourceSegmentId segmentId) throws IOException {
        final int bucket = KappaScalableCatalogFormat.bucketForSegment(ownerGenerationId, segmentId);
        final int slot = KappaScalableCatalogFormat.slotForSegment(ownerGenerationId, segmentId);
        final List<KappaCatalogSegmentEntry> segments = readSegmentEntries(storageRoot, snapshot, bucket, slot);
        for (final KappaCatalogSegmentEntry segment : segments) {
            if (segment.segmentOwnerGenerationId().equals(ownerGenerationId) && segment.segmentId().equals(segmentId)) {
                return segment;
            }
        }
        throw new IllegalArgumentException("Kappa scalable catalog does not contain the requested segment.");
    }

    private static KappaCatalogAccounting accounting(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot previousSnapshot,
            final KappaStoreItemRequest request,
            final KappaSourceSegmentDescriptor sourceSegment,
            final PublicationState state) throws IOException {
        final KappaCatalogAccounting previous = previousSnapshot == null
                ? KappaCatalogAccounting.empty()
                : previousSnapshot.accounting();
        final KappaCatalogItemEntry previousCurrent = currentItemIfPresent(
                storageRoot,
                previousSnapshot,
                request.itemId());
        long previousCurrentPayloadBytes = 0L;
        long previousCurrentFileCount = 0L;
        if (previousCurrent != null) {
            final List<KappaCatalogFileVersionEntry> previousFiles = currentFileVersions(
                    storageRoot,
                    previousSnapshot,
                    request.itemId());
            previousCurrentFileCount = previousFiles.size();
            for (final KappaCatalogFileVersionEntry previousFile : previousFiles) {
                previousCurrentPayloadBytes = Math.addExact(
                        previousCurrentPayloadBytes,
                        previousFile.payloadReference().storedLength());
            }
        }
        long newPayloadBytes = 0L;
        for (final KappaSourcePayloadRecord record : sourceSegment.records()) {
            newPayloadBytes = Math.addExact(newPayloadBytes, record.storedLength());
        }
        final long currentItemDelta = previousCurrent == null ? 1L : 0L;
        final long currentFileDelta = Math.subtractExact(request.files().size(), previousCurrentFileCount);
        final long currentPayloadDelta = Math.subtractExact(newPayloadBytes, previousCurrentPayloadBytes);
        final long rootLength = KappaScalableCatalogFormat.rootLength(state.directoryDescriptors().size());
        return new KappaCatalogAccounting(
                Math.addExact(previous.currentItemCount(), currentItemDelta),
                Math.addExact(previous.retainedItemVersionCount(), 1L),
                Math.addExact(previous.retainedFileVersionCount(), request.files().size()),
                Math.addExact(previous.sourceSegmentArtifactCount(), 1L),
                Math.addExact(previous.currentPayloadBytes(), currentPayloadDelta),
                Math.addExact(previous.retainedPayloadBytes(), newPayloadBytes),
                Math.addExact(Math.addExact(previous.catalogArtifactBytes(), state.createdCatalogBytes()), rootLength),
                Math.addExact(previous.currentFileCount(), currentFileDelta),
                Math.addExact(previous.sourcePayloadRecordCount(), sourceSegment.records().size()));
    }

    private static KappaCatalogItemEntry currentItemIfPresent(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        if (snapshot == null) {
            return null;
        }
        try {
            return currentItem(storageRoot, snapshot, itemId);
        } catch (final IllegalArgumentException exception) {
            return null;
        }
    }

    private static void removeCurrentItem(
            final ArrayList<KappaCatalogItemEntry> items,
            final StoredItemId itemId) {
        for (int index = 0; index < items.size(); index++) {
            if (items.get(index).itemId().equals(itemId)) {
                items.remove(index);
                return;
            }
        }
    }

    private static KappaCatalogPageDescriptor reselected(
            final KappaCatalogPageDescriptor descriptor,
            final KappaCatalogGenerationId generationId) {
        if (descriptor == null) {
            return null;
        }
        return descriptor.reselectedBy(generationId);
    }

    private static KappaCatalogPageDescriptor nextPageDescriptor(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        if (descriptor == null) {
            return null;
        }
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog page");
        return KappaScalableCatalogFormat.decodeNextPageDescriptor(bytes, domainId, descriptor);
    }

    private static boolean isSelectedCatalogPage(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) throws IOException {
        for (final KappaCatalogPageDescriptor descriptor : snapshot.directoryPageDescriptors()) {
            if (descriptor.fileName().equals(fileName)) {
                return true;
            }
            final List<KappaCatalogPageDescriptor> leaves = readDirectoryDescriptors(
                    storageRoot,
                    snapshot.domainId(),
                    descriptor);
            for (final KappaCatalogPageDescriptor leaf : leaves) {
                KappaCatalogPageDescriptor chain = leaf;
                int visited = 0;
                while (chain != null) {
                    if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                        throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
                    }
                    if (chain.fileName().equals(fileName)) {
                        return true;
                    }
                    chain = nextPageDescriptor(storageRoot, snapshot.domainId(), chain);
                    visited++;
                }
            }
        }
        return false;
    }

    private static boolean isSelectedSourceSegment(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) throws IOException {
        for (int bucket = 0; bucket < KappaScalableCatalogFormat.BUCKET_COUNT; bucket++) {
            final List<KappaCatalogPageDescriptor> leaves = readDirectoryDescriptors(
                    storageRoot,
                    snapshot,
                    KappaCatalogPageKind.SEGMENTS,
                    bucket);
            for (final KappaCatalogPageDescriptor leaf : leaves) {
                KappaCatalogPageDescriptor chain = leaf;
                int visited = 0;
                while (chain != null) {
                    if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                        throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
                    }
                    final List<KappaCatalogSegmentEntry> segments = readSegmentEntries(
                            storageRoot,
                            snapshot.domainId(),
                            chain);
                    for (final KappaCatalogSegmentEntry segment : segments) {
                        if (segment.fileName().equals(fileName)) {
                            return true;
                        }
                    }
                    chain = nextPageDescriptor(storageRoot, snapshot.domainId(), chain);
                    visited++;
                }
            }
        }
        return false;
    }

    private static KappaCleanupClassification retainedRootClassification(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) {
        try {
            final KappaScalableDomainSnapshot retained = readRoot(
                    KappaDomainCatalogLayout.forDefaultRoot(storageRoot, snapshot.domainId()).generationFile(fileName),
                    snapshot.domainId());
            if (retained.generationId().equals(snapshot.generationId())) {
                return KappaCleanupClassification.ACTIVE;
            }
            return KappaCleanupClassification.RETAINED;
        } catch (final IOException | IllegalArgumentException exception) {
            return KappaCleanupClassification.SUSPICIOUS_PRESERVED;
        }
    }

    private static MetadataSelection isSelectedRetainedCatalogPage(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) throws IOException {
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, snapshot.domainId());
        if (!Files.isDirectory(layout.generationsDirectory())) {
            return MetadataSelection.NOT_SELECTED;
        }
        try (DirectoryStream<Path> candidates = Files.newDirectoryStream(layout.generationsDirectory())) {
            for (final Path candidate : candidates) {
                final KappaScalableDomainSnapshot retained = retainedRootCandidate(layout, snapshot, candidate);
                if (retained != null && isSelectedCatalogPageIfValid(storageRoot, retained, fileName)) {
                    return MetadataSelection.SELECTED;
                }
            }
        }
        return MetadataSelection.NOT_SELECTED;
    }

    private static MetadataSelection isSelectedRetainedSourceSegment(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) throws IOException {
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, snapshot.domainId());
        if (!Files.isDirectory(layout.generationsDirectory())) {
            return MetadataSelection.NOT_SELECTED;
        }
        try (DirectoryStream<Path> candidates = Files.newDirectoryStream(layout.generationsDirectory())) {
            for (final Path candidate : candidates) {
                final KappaScalableDomainSnapshot retained = retainedRootCandidate(layout, snapshot, candidate);
                if (retained != null && isSelectedSourceSegmentIfValid(storageRoot, retained, fileName)) {
                    return MetadataSelection.SELECTED;
                }
            }
        }
        return MetadataSelection.NOT_SELECTED;
    }

    private static KappaScalableDomainSnapshot retainedRootCandidate(
            final KappaDomainCatalogLayout layout,
            final KappaScalableDomainSnapshot activeSnapshot,
            final Path candidate) {
        final Path fileNamePath = candidate.getFileName();
        if (fileNamePath == null) {
            return null;
        }
        final String fileName = fileNamePath.toString();
        if (fileName.equals(activeSnapshot.generationId().fileName())) {
            return null;
        }
        try {
            return readRoot(
                    layout.generationFile(fileName),
                    activeSnapshot.domainId());
        } catch (final IOException | IllegalArgumentException exception) {
            return null;
        }
    }

    private static boolean isSelectedCatalogPageIfValid(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) {
        try {
            return isSelectedCatalogPage(storageRoot, snapshot, fileName);
        } catch (final IOException | IllegalArgumentException exception) {
            return false;
        }
    }

    private static boolean isSelectedSourceSegmentIfValid(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final String fileName) {
        try {
            return isSelectedSourceSegment(storageRoot, snapshot, fileName);
        } catch (final IOException | IllegalArgumentException exception) {
            return false;
        }
    }

    private static void validateDirectoryPages(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot) throws IOException {
        for (final KappaCatalogPageDescriptor descriptor : snapshot.directoryPageDescriptors()) {
            readDirectoryDescriptors(storageRoot, snapshot.domainId(), descriptor);
        }
    }

    private static List<KappaCatalogPageDescriptor> readDirectoryDescriptors(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog directory page");
        return KappaScalableCatalogFormat.decodeDirectoryPage(bytes, domainId, descriptor);
    }

    private static List<KappaCatalogPageDescriptor> readDirectoryDescriptors(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final KappaCatalogPageKind kind,
            final int bucket) throws IOException {
        if (snapshot == null) {
            return List.of();
        }
        final KappaCatalogPageDescriptor descriptor = snapshot.directoryPageDescriptor(kind, bucket);
        if (descriptor == null) {
            return List.of();
        }
        return readDirectoryDescriptors(storageRoot, snapshot.domainId(), descriptor);
    }

    private static KappaCatalogPageDescriptor findLeafDescriptor(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot) throws IOException {
        final List<KappaCatalogPageDescriptor> descriptors = readDirectoryDescriptors(storageRoot, snapshot, kind, bucket);
        for (final KappaCatalogPageDescriptor descriptor : descriptors) {
            if (descriptor.slot() == slot) {
                return descriptor;
            }
        }
        return null;
    }

    private static List<KappaCatalogItemEntry> readItemEntries(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot) throws IOException {
        if (snapshot == null) {
            return List.of();
        }
        final KappaCatalogPageDescriptor descriptor = findLeafDescriptor(storageRoot, snapshot, kind, bucket, slot);
        if (descriptor == null) {
            return List.of();
        }
        return readItemEntriesChain(storageRoot, snapshot.domainId(), descriptor);
    }

    private static List<KappaCatalogItemEntry> readItemEntries(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog item page");
        return KappaScalableCatalogFormat.decodeItemPage(bytes, domainId, descriptor);
    }

    private static List<KappaCatalogItemEntry> readItemEntriesPageOrEmpty(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        if (descriptor == null) {
            return List.of();
        }
        return readItemEntries(storageRoot, domainId, descriptor);
    }

    private static List<KappaCatalogItemEntry> readItemEntriesChain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor headDescriptor) throws IOException {
        final ArrayList<KappaCatalogItemEntry> entries = new ArrayList<>();
        KappaCatalogPageDescriptor descriptor = headDescriptor;
        int visited = 0;
        while (descriptor != null) {
            if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
            }
            entries.addAll(readItemEntries(storageRoot, domainId, descriptor));
            descriptor = nextPageDescriptor(storageRoot, domainId, descriptor);
            visited++;
        }
        return List.copyOf(entries);
    }

    private static List<KappaCatalogItemVersionEntry> readItemVersionEntries(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final int bucket,
            final int slot) throws IOException {
        if (snapshot == null) {
            return List.of();
        }
        final KappaCatalogPageDescriptor descriptor = findLeafDescriptor(
                storageRoot,
                snapshot,
                KappaCatalogPageKind.ITEM_VERSIONS,
                bucket,
                slot);
        if (descriptor == null) {
            return List.of();
        }
        return readItemVersionEntriesChain(storageRoot, snapshot.domainId(), descriptor);
    }

    private static List<KappaCatalogItemVersionEntry> readItemVersionEntriesPageOrEmpty(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        if (descriptor == null) {
            return List.of();
        }
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog item-version page");
        return KappaScalableCatalogFormat.decodeItemVersionPage(bytes, domainId, descriptor);
    }

    private static List<KappaCatalogItemVersionEntry> readItemVersionEntriesChain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor headDescriptor) throws IOException {
        final ArrayList<KappaCatalogItemVersionEntry> entries = new ArrayList<>();
        KappaCatalogPageDescriptor descriptor = headDescriptor;
        int visited = 0;
        while (descriptor != null) {
            if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
            }
            entries.addAll(readItemVersionEntriesPageOrEmpty(storageRoot, domainId, descriptor));
            descriptor = nextPageDescriptor(storageRoot, domainId, descriptor);
            visited++;
        }
        return List.copyOf(entries);
    }

    private static List<KappaCatalogFileVersionEntry> readFileVersionEntries(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final int bucket,
            final int slot) throws IOException {
        if (snapshot == null) {
            return List.of();
        }
        final KappaCatalogPageDescriptor descriptor = findLeafDescriptor(
                storageRoot,
                snapshot,
                KappaCatalogPageKind.FILE_VERSIONS,
                bucket,
                slot);
        if (descriptor == null) {
            return List.of();
        }
        return readFileVersionEntriesChain(storageRoot, snapshot.domainId(), descriptor);
    }

    private static List<KappaCatalogFileVersionEntry> readFileVersionEntries(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog file-version page");
        return KappaScalableCatalogFormat.decodeFileVersionPage(bytes, domainId, descriptor);
    }

    private static List<KappaCatalogFileVersionEntry> readFileVersionEntriesPageOrEmpty(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        if (descriptor == null) {
            return List.of();
        }
        return readFileVersionEntries(storageRoot, domainId, descriptor);
    }

    private static List<KappaCatalogFileVersionEntry> readFileVersionEntriesChain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor headDescriptor) throws IOException {
        final ArrayList<KappaCatalogFileVersionEntry> entries = new ArrayList<>();
        KappaCatalogPageDescriptor descriptor = headDescriptor;
        int visited = 0;
        while (descriptor != null) {
            if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
            }
            entries.addAll(readFileVersionEntries(storageRoot, domainId, descriptor));
            descriptor = nextPageDescriptor(storageRoot, domainId, descriptor);
            visited++;
        }
        return List.copyOf(entries);
    }

    private static List<KappaSourceKeyCatalogEntry> readSourceKeyEntries(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog source-key page");
        return KappaScalableCatalogFormat.decodeSourceKeyPage(bytes, domainId, descriptor);
    }

    private static List<KappaSourceKeyCatalogEntry> readSourceKeyEntriesPageOrEmpty(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        if (descriptor == null) {
            return List.of();
        }
        return readSourceKeyEntries(storageRoot, domainId, descriptor);
    }

    private static List<KappaSourceKeyCatalogEntry> readSourceKeyEntriesChain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor headDescriptor) throws IOException {
        final ArrayList<KappaSourceKeyCatalogEntry> entries = new ArrayList<>();
        KappaCatalogPageDescriptor descriptor = headDescriptor;
        int visited = 0;
        while (descriptor != null) {
            if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
            }
            entries.addAll(readSourceKeyEntries(storageRoot, domainId, descriptor));
            descriptor = nextPageDescriptor(storageRoot, domainId, descriptor);
            visited++;
        }
        return List.copyOf(entries);
    }

    private static List<KappaStoredSecurityLabelEntry> readStoredSecurityLabelEntries(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog stored-label page");
        return KappaScalableCatalogFormat.decodeStoredSecurityLabelPage(bytes, domainId, descriptor);
    }

    private static List<KappaStoredSecurityLabelEntry> readStoredSecurityLabelEntriesPageOrEmpty(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        if (descriptor == null) {
            return List.of();
        }
        return readStoredSecurityLabelEntries(storageRoot, domainId, descriptor);
    }

    private static List<KappaStoredSecurityLabelEntry> readStoredSecurityLabelEntriesChain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor headDescriptor) throws IOException {
        final ArrayList<KappaStoredSecurityLabelEntry> entries = new ArrayList<>();
        KappaCatalogPageDescriptor descriptor = headDescriptor;
        int visited = 0;
        while (descriptor != null) {
            if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
            }
            entries.addAll(readStoredSecurityLabelEntries(storageRoot, domainId, descriptor));
            descriptor = nextPageDescriptor(storageRoot, domainId, descriptor);
            visited++;
        }
        return List.copyOf(entries);
    }

    private static List<KappaCatalogSegmentEntry> readSegmentEntries(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final int bucket,
            final int slot) throws IOException {
        if (snapshot == null) {
            return List.of();
        }
        final KappaCatalogPageDescriptor descriptor = findLeafDescriptor(
                storageRoot,
                snapshot,
                KappaCatalogPageKind.SEGMENTS,
                bucket,
                slot);
        if (descriptor == null) {
            return List.of();
        }
        return readSegmentEntriesChain(storageRoot, snapshot.domainId(), descriptor);
    }

    private static List<KappaCatalogSegmentEntry> readSegmentEntries(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        final byte[] bytes = readWholeFile(
                KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId).catalogPageFile(descriptor),
                KappaScalableCatalogFormat.CATALOG_PAGE_MAX_LENGTH,
                "Kappa catalog segment page");
        return KappaScalableCatalogFormat.decodeSegmentPage(bytes, domainId, descriptor);
    }

    private static List<KappaCatalogSegmentEntry> readSegmentEntriesPageOrEmpty(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor descriptor) throws IOException {
        if (descriptor == null) {
            return List.of();
        }
        return readSegmentEntries(storageRoot, domainId, descriptor);
    }

    private static List<KappaCatalogSegmentEntry> readSegmentEntriesChain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogPageDescriptor headDescriptor) throws IOException {
        final ArrayList<KappaCatalogSegmentEntry> entries = new ArrayList<>();
        KappaCatalogPageDescriptor descriptor = headDescriptor;
        int visited = 0;
        while (descriptor != null) {
            if (visited >= MAX_OVERFLOW_CHAIN_PAGES) {
                throw new IllegalArgumentException("Kappa catalog overflow chain is outside the supported traversal bound.");
            }
            entries.addAll(readSegmentEntries(storageRoot, domainId, descriptor));
            descriptor = nextPageDescriptor(storageRoot, domainId, descriptor);
            visited++;
        }
        return List.copyOf(entries);
    }

    private static KappaCatalogPageDescriptor writeItemPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogItemEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) throws IOException {
        if (entries.size() > KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            throw new IllegalArgumentException("Kappa current item page is outside the supported bound.");
        }
        return writePage(storageRoot, domainId, generationId, KappaCatalogPageKind.CURRENT_ITEMS, bucket, slot,
                KappaScalableCatalogFormat.encodeItemPage(
                        domainId,
                        generationId,
                        bucket,
                        slot,
                        entries,
                        nextPageDescriptor));
    }

    private static KappaCatalogPageDescriptor writeItemVersionPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogItemVersionEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) throws IOException {
        if (entries.size() > KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            throw new IllegalArgumentException("Kappa item-version page is outside the supported bound.");
        }
        return writePage(storageRoot, domainId, generationId, KappaCatalogPageKind.ITEM_VERSIONS, bucket, slot,
                KappaScalableCatalogFormat.encodeItemVersionPage(
                        domainId,
                        generationId,
                        bucket,
                        slot,
                        entries,
                        nextPageDescriptor));
    }

    private static KappaCatalogPageDescriptor writeFileVersionPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogFileVersionEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) throws IOException {
        if (entries.size() > KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            throw new IllegalArgumentException("Kappa file-version page is outside the supported bound.");
        }
        return writePage(storageRoot, domainId, generationId, KappaCatalogPageKind.FILE_VERSIONS, bucket, slot,
                KappaScalableCatalogFormat.encodeFileVersionPage(
                        domainId,
                        generationId,
                        bucket,
                        slot,
                        entries,
                        nextPageDescriptor));
    }

    private static KappaCatalogPageDescriptor writeSegmentPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final int bucket,
            final int slot,
            final List<KappaCatalogSegmentEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) throws IOException {
        if (entries.size() > KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            throw new IllegalArgumentException("Kappa segment registry page is outside the supported bound.");
        }
        return writePage(storageRoot, domainId, generationId, KappaCatalogPageKind.SEGMENTS, bucket, slot,
                KappaScalableCatalogFormat.encodeSegmentPage(
                        domainId,
                        generationId,
                        bucket,
                        slot,
                        entries,
                        nextPageDescriptor));
    }

    private static KappaCatalogPageDescriptor writeSourceKeyPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final int bucket,
            final int slot,
            final List<KappaSourceKeyCatalogEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) throws IOException {
        if (entries.size() > KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            throw new IllegalArgumentException("Kappa source-key page is outside the supported bound.");
        }
        return writePage(storageRoot, domainId, generationId, KappaCatalogPageKind.SOURCE_KEYS, bucket, slot,
                KappaScalableCatalogFormat.encodeSourceKeyPage(
                        domainId,
                        generationId,
                        bucket,
                        slot,
                        entries,
                        nextPageDescriptor));
    }

    private static KappaCatalogPageDescriptor writeStoredSecurityLabelPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final int bucket,
            final int slot,
            final List<KappaStoredSecurityLabelEntry> entries,
            final KappaCatalogPageDescriptor nextPageDescriptor) throws IOException {
        if (entries.size() > KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES) {
            throw new IllegalArgumentException("Kappa stored-label page is outside the supported bound.");
        }
        return writePage(storageRoot, domainId, generationId, KappaCatalogPageKind.STORED_LABELS, bucket, slot,
                KappaScalableCatalogFormat.encodeStoredSecurityLabelPage(
                        domainId,
                        generationId,
                        bucket,
                        slot,
                        entries,
                        nextPageDescriptor));
    }

    private static KappaCatalogPageDescriptor writeDirectoryPage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaCatalogPageKind kind,
            final int bucket,
            final List<KappaCatalogPageDescriptor> leafDescriptors) throws IOException {
        return writePage(storageRoot, domainId, generationId, kind, bucket, KappaCatalogPageDescriptor.DIRECTORY_SLOT,
                KappaScalableCatalogFormat.encodeDirectoryPage(domainId, generationId, kind, bucket, leafDescriptors));
    }

    private static KappaCatalogPageDescriptor writePage(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot,
            final byte[] bytes) throws IOException {
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        final Path stagingFile = layout.catalogPageStagingFile(generationId, kind, bucket, slot);
        writeForcedFile(stagingFile, bytes);
        final KappaCatalogPageDescriptor descriptor = new KappaCatalogPageDescriptor(
                domainId,
                generationId,
                generationId,
                kind,
                bucket,
                slot,
                KappaScalableCatalogFormat.encodedPageEntryCount(bytes),
                KappaScalableCatalogFormat.encodedPageEntryLength(bytes),
                bytes.length,
                KappaCatalogPageDescriptor.fileName(generationId, kind, bucket, slot),
                KappaSha256Fingerprint.digest(bytes));
        moveImmutableIntoPlace(stagingFile, layout.catalogPageFile(descriptor), "Kappa catalog page");
        return descriptor;
    }

    private static KappaScalableDomainSnapshot readRoot(
            final Path generationFile,
            final DocumentStoreDomainId domainId) throws IOException {
        final byte[] bytes = readWholeFile(
                generationFile,
                KappaScalableCatalogFormat.ROOT_MAX_LENGTH,
                "Kappa scalable generation root");
        return KappaScalableCatalogFormat.decodeRoot(bytes, domainId);
    }

    private static KappaScalableCatalogFormat.CurrentPointer readCurrentPointer(
            final Path currentPointerFile,
            final DocumentStoreDomainId domainId) throws IOException {
        final byte[] bytes = readWholeFile(
                currentPointerFile,
                KappaScalableCatalogFormat.CURRENT_MAX_LENGTH,
                "Kappa scalable current pointer");
        return KappaScalableCatalogFormat.decodeCurrentPointer(bytes, domainId);
    }

    private static byte[] readWholeFile(final Path path, final int maximumLength, final String label)
            throws IOException {
        final long size = Files.size(path);
        if (size <= 0L || size > maximumLength) {
            throw new IllegalArgumentException(label + " file size is outside the supported bound.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(Math.toIntExact(size));
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            while (buffer.hasRemaining()) {
                final int read = channel.read(buffer);
                if (read < 0) {
                    throw new IllegalArgumentException(label + " file ended before the declared size.");
                }
            }
        }
        return buffer.array();
    }

    private static void writeForcedFile(final Path path, final byte[] bytes) throws IOException {
        final ByteBuffer buffer = ByteBuffer.wrap(bytes);
        try (FileChannel channel = FileChannel.open(
                path,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE)) {
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
    }

    private static void moveImmutableIntoPlace(final Path source, final Path target, final String label)
            throws IOException {
        try {
            Files.move(source, target);
        } catch (final FileAlreadyExistsException exception) {
            final FileAlreadyExistsException duplicate =
                    new FileAlreadyExistsException(label + " final artifact already exists.");
            duplicate.initCause(exception);
            throw duplicate;
        }
    }

    private static void moveReplacingIntoPlace(final Path source, final Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (final AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static final class PublicationState {
        private final KappaScalableDomainSnapshot snapshot;
        private final KappaCatalogGenerationId generationId;
        private final ArrayList<KappaCatalogPageDescriptor> directoryDescriptors;
        private long createdCatalogBytes;

        PublicationState(
                final KappaScalableDomainSnapshot snapshot,
                final KappaCatalogGenerationId generationId) {
            this.snapshot = snapshot;
            this.generationId = generationId;
            this.directoryDescriptors = new ArrayList<>();
            this.createdCatalogBytes = 0L;
            if (snapshot != null) {
                for (final KappaCatalogPageDescriptor descriptor : snapshot.directoryPageDescriptors()) {
                    directoryDescriptors.add(descriptor.reselectedBy(generationId));
                }
            }
        }

        KappaScalableDomainSnapshot snapshot() {
            return snapshot;
        }

        List<KappaCatalogPageDescriptor> directoryDescriptors() {
            return List.copyOf(directoryDescriptors);
        }

        long createdCatalogBytes() {
            return createdCatalogBytes;
        }

        void recordCreatedPage(final KappaCatalogPageDescriptor descriptor) {
            createdCatalogBytes = Math.addExact(createdCatalogBytes, descriptor.artifactLength());
        }

        void updateLeafDescriptor(
                final KappaStorageRoot storageRoot,
                final DocumentStoreDomainId domainId,
                final KappaCatalogPageKind kind,
                final int bucket,
                final int slot,
                final KappaCatalogPageDescriptor leafDescriptor) throws IOException {
            final ArrayList<KappaCatalogPageDescriptor> leaves = new ArrayList<>();
            boolean replaced = false;
            for (final KappaCatalogPageDescriptor existing : readDirectoryDescriptors(storageRoot, snapshot, kind, bucket)) {
                if (existing.slot() == slot) {
                    leaves.add(leafDescriptor);
                    replaced = true;
                } else {
                    leaves.add(existing.reselectedBy(generationId));
                }
            }
            if (!replaced) {
                leaves.add(leafDescriptor);
            }
            final KappaCatalogPageDescriptor directory = writeDirectoryPage(
                    storageRoot,
                    domainId,
                    generationId,
                    kind,
                    bucket,
                    leaves);
            recordCreatedPage(directory);
            for (int index = 0; index < directoryDescriptors.size(); index++) {
                final KappaCatalogPageDescriptor existing = directoryDescriptors.get(index);
                if (existing.kind() == kind && existing.bucket() == bucket) {
                    directoryDescriptors.set(index, directory);
                    return;
                }
            }
            directoryDescriptors.add(directory);
        }
    }

    private enum MetadataSelection {
        SELECTED,
        NOT_SELECTED
    }
}
