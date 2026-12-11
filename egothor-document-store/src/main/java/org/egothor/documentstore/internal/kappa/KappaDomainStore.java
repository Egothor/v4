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
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Internal Kappa domain-level store and current-read operations.
 */
final class KappaDomainStore {

    static final int MAX_FILES_PER_STORE_OPERATION = KappaCatalogFormat.MAX_FILES_PER_ITEM_VERSION;
    static final int MAX_PAYLOAD_BYTES_PER_FILE = 1024 * 1024;
    static final int MAX_TOTAL_PAYLOAD_BYTES_PER_ITEM = 4 * 1024 * 1024;

    private KappaDomainStore() {
        throw new AssertionError("No instances of KappaDomainStore are allowed.");
    }

    static KappaStoreItemResult storeCurrentItem(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaStoreItemRequest request) throws IOException {
        return storeCurrentItem(
                storageRoot,
                domainId,
                policyFingerprint,
                request,
                KappaStoreSecurityLabelContext.ordinary());
    }

    static KappaStoreItemResult storeCurrentItem(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaStoreItemRequest request,
            final KappaStoreSecurityLabelContext labelContext) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(labelContext, "labelContext");
        validateStoreRequest(request);

        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        final KappaScalableDomainSnapshot previousSnapshot;
        final KappaCatalogGenerationId generationId;
        if (Files.exists(layout.currentPointerFile())) {
            previousSnapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            generationId = previousSnapshot.generationId().next();
        } else {
            previousSnapshot = null;
            generationId = new KappaCatalogGenerationId(1L);
        }
        validateAgainstPreviousSnapshot(storageRoot, request, previousSnapshot);
        validateStoredSecurityLabelsForWrite(domainId, storageRoot, previousSnapshot, request, labelContext);

        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(1L);
        final KappaSourceSegmentPublicationResult segmentPublication = KappaSourceSegmentStore.writeSealedSegment(
                storageRoot,
                domainId,
                generationId,
                segmentId,
                payloads(request.files()));
        final KappaSourceSegmentDescriptor descriptor = segmentPublication.descriptor();
        final KappaScalableCatalogPublicationResult catalogPublication = KappaScalableCatalogStore.publishStoreOperation(
                storageRoot,
                domainId,
                policyFingerprint,
                request,
                descriptor,
                null,
                labelContext);
        return new KappaStoreItemResult(segmentPublication, catalogPublication);
    }

    static KappaStoreItemResult storeCurrentItemBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final List<KappaStoreFileInput> files) throws IOException {
        return storeCurrentItemBySourceKey(
                storageRoot,
                domainId,
                policyFingerprint,
                sourceKey,
                itemVersionId,
                files,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaStoreItemResult storeCurrentItemBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final List<KappaStoreFileInput> files,
            final KappaStoreSecurityLabelContext labelContext) throws IOException {
        return storeCurrentItemBySourceKey(
                storageRoot,
                domainId,
                policyFingerprint,
                sourceKey,
                itemVersionId,
                files,
                DocumentSourceKeyHashStrategy.sha256(),
                labelContext);
    }

    static KappaStoreItemResult storeCurrentItemBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final List<KappaStoreFileInput> files,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        return storeCurrentItemBySourceKey(
                storageRoot,
                domainId,
                policyFingerprint,
                sourceKey,
                itemVersionId,
                files,
                hashStrategy,
                KappaStoreSecurityLabelContext.ordinary());
    }

    static KappaStoreItemResult storeCurrentItemBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final List<KappaStoreFileInput> files,
            final DocumentSourceKeyHashStrategy hashStrategy,
            final KappaStoreSecurityLabelContext labelContext) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        Objects.requireNonNull(sourceKey, "sourceKey");
        Objects.requireNonNull(itemVersionId, "itemVersionId");
        Objects.requireNonNull(hashStrategy, "hashStrategy");
        Objects.requireNonNull(labelContext, "labelContext");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        final KappaScalableDomainSnapshot previousSnapshot;
        final KappaCatalogGenerationId generationId;
        if (Files.exists(layout.currentPointerFile())) {
            previousSnapshot = KappaScalableCatalogStore.openCurrentDomain(
                    storageRoot,
                    domainId);
            generationId = previousSnapshot.generationId().next();
        } else {
            previousSnapshot = null;
            generationId = new KappaCatalogGenerationId(1L);
        }
        final SourceKeyAssignment sourceKeyAssignment = resolveOrAssignSourceKeyForWrite(
                storageRoot,
                domainId,
                previousSnapshot,
                sourceKey,
                hashStrategy);
        final KappaStoreItemRequest request = new KappaStoreItemRequest(
                sourceKeyAssignment.resolution().itemId(),
                itemVersionId,
                files);
        validateStoreRequest(request);
        validateAgainstPreviousSnapshot(storageRoot, request, previousSnapshot);
        validateStoredSecurityLabelsForWrite(domainId, storageRoot, previousSnapshot, request, labelContext);

        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(1L);
        final KappaSourceSegmentPublicationResult segmentPublication = KappaSourceSegmentStore.writeSealedSegment(
                storageRoot,
                domainId,
                generationId,
                segmentId,
                payloads(request.files()));
        final KappaSourceSegmentDescriptor descriptor = segmentPublication.descriptor();
        final KappaScalableCatalogPublicationResult catalogPublication = KappaScalableCatalogStore.publishStoreOperation(
                storageRoot,
                domainId,
                policyFingerprint,
                request,
                descriptor,
                sourceKeyAssignment.catalogEntry(),
                labelContext);
        return new KappaStoreItemResult(segmentPublication, catalogPublication);
    }

    static DocumentSourceKeyResolution resolveSourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey) throws IOException {
        return resolveSourceKey(storageRoot, domainId, sourceKey, DocumentSourceKeyHashStrategy.sha256());
    }

    static DocumentSourceKeyResolution resolveSourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        Objects.requireNonNull(domainId, "domainId");
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        return KappaScalableCatalogStore.resolveSourceKey(storageRoot, snapshot, sourceKey, hashStrategy);
    }

    static DocumentSourceKeyResolution resolveOrAssignSourceKeyForWritePreview(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(sourceKey, "sourceKey");
        Objects.requireNonNull(hashStrategy, "hashStrategy");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        final KappaScalableDomainSnapshot previousSnapshot;
        if (Files.exists(layout.currentPointerFile())) {
            previousSnapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        } else {
            previousSnapshot = null;
        }
        return resolveOrAssignSourceKeyForWrite(
                storageRoot,
                domainId,
                previousSnapshot,
                sourceKey,
                hashStrategy).resolution();
    }

    static KappaCurrentFilePayload readCurrentFilePayload(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredFileEntryId fileEntryId) throws IOException {
        Objects.requireNonNull(domainId, "domainId");
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        return readCurrentFilePayload(storageRoot, snapshot, itemId, fileEntryId);
    }

    static KappaCurrentFilePayload readCurrentFilePayload(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredFileEntryId fileEntryId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(fileEntryId, "fileEntryId");
        return KappaScalableCatalogStore.readCurrentFilePayload(storageRoot, snapshot, itemId, fileEntryId);
    }

    static KappaCurrentFilePayload readCurrentFilePayloadBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId) throws IOException {
        return readCurrentFilePayloadBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                fileEntryId,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaCurrentFilePayload readCurrentFilePayloadBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(sourceKey, "sourceKey");
        Objects.requireNonNull(fileEntryId, "fileEntryId");
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                storageRoot,
                snapshot,
                sourceKey,
                hashStrategy);
        return KappaScalableCatalogStore.readCurrentFilePayload(
                storageRoot,
                snapshot,
                resolution.itemId(),
                fileEntryId);
    }

    static KappaCurrentFilePayload readHistoricalFilePayload(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(itemVersionId, "itemVersionId");
        Objects.requireNonNull(fileEntryId, "fileEntryId");
        return KappaScalableCatalogStore.readHistoricalFilePayload(
                storageRoot,
                snapshot,
                itemId,
                itemVersionId,
                fileEntryId);
    }

    static KappaCurrentFilePayload readHistoricalFilePayloadBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId) throws IOException {
        return readHistoricalFilePayloadBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                itemVersionId,
                fileEntryId,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaCurrentFilePayload readHistoricalFilePayloadBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(sourceKey, "sourceKey");
        Objects.requireNonNull(itemVersionId, "itemVersionId");
        Objects.requireNonNull(fileEntryId, "fileEntryId");
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                storageRoot,
                snapshot,
                sourceKey,
                hashStrategy);
        return KappaScalableCatalogStore.readHistoricalFilePayload(
                storageRoot,
                snapshot,
                resolution.itemId(),
                itemVersionId,
                fileEntryId);
    }

    static List<StoredItemVersionId> listItemVersions(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(itemId, "itemId");
        return KappaScalableCatalogStore.itemVersions(storageRoot, snapshot, itemId);
    }

    static List<StoredItemVersionId> listItemVersionsBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey) throws IOException {
        return listItemVersionsBySourceKey(storageRoot, domainId, sourceKey, DocumentSourceKeyHashStrategy.sha256());
    }

    static List<StoredItemVersionId> listItemVersionsBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(sourceKey, "sourceKey");
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                storageRoot,
                snapshot,
                sourceKey,
                hashStrategy);
        return KappaScalableCatalogStore.itemVersions(storageRoot, snapshot, resolution.itemId());
    }

    static SecurityDomainLabel readStoredItemSecurityLabel(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(itemId, "itemId");
        for (final KappaStoredSecurityLabelEntry entry : KappaScalableCatalogStore.storedSecurityLabelEntries(
                storageRoot,
                snapshot,
                itemId)) {
            if (entry.matchesItem(itemId)) {
                return entry.label();
            }
        }
        throw new IllegalArgumentException("Kappa stored item security label is missing.");
    }

    static SecurityDomainLabel readStoredItemVersionSecurityLabel(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(itemVersionId, "itemVersionId");
        for (final KappaStoredSecurityLabelEntry entry : KappaScalableCatalogStore.storedSecurityLabelEntries(
                storageRoot,
                snapshot,
                itemId)) {
            if (entry.matchesItemVersion(itemId, itemVersionId)) {
                return entry.label();
            }
        }
        throw new IllegalArgumentException("Kappa stored item-version security label is missing.");
    }

    static SecurityDomainLabel readStoredFileVersionSecurityLabel(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot snapshot,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(itemVersionId, "itemVersionId");
        Objects.requireNonNull(fileEntryId, "fileEntryId");
        for (final KappaStoredSecurityLabelEntry entry : KappaScalableCatalogStore.storedSecurityLabelEntries(
                storageRoot,
                snapshot,
                itemId)) {
            if (entry.matchesFileVersion(itemId, itemVersionId, fileEntryId)) {
                return entry.label();
            }
        }
        throw new IllegalArgumentException("Kappa stored file-version security label is missing.");
    }

    static SecurityDomainLabel readStoredItemSecurityLabelBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                storageRoot,
                snapshot,
                sourceKey,
                hashStrategy);
        return readStoredItemSecurityLabel(storageRoot, snapshot, resolution.itemId());
    }

    static SecurityDomainLabel readStoredItemVersionSecurityLabelBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                storageRoot,
                snapshot,
                sourceKey,
                hashStrategy);
        return readStoredItemVersionSecurityLabel(storageRoot, snapshot, resolution.itemId(), itemVersionId);
    }

    static SecurityDomainLabel readStoredFileVersionSecurityLabelBySourceKey(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        final KappaScalableDomainSnapshot snapshot = KappaScalableCatalogStore.openCurrentDomain(storageRoot, domainId);
        final DocumentSourceKeyResolution resolution = KappaScalableCatalogStore.resolveSourceKey(
                storageRoot,
                snapshot,
                sourceKey,
                hashStrategy);
        return readStoredFileVersionSecurityLabel(storageRoot, snapshot, resolution.itemId(), itemVersionId, fileEntryId);
    }

    private static void validateStoreRequest(final KappaStoreItemRequest request) {
        final List<KappaStoreFileInput> files = request.files();
        if (files.size() > MAX_FILES_PER_STORE_OPERATION) {
            throw new IllegalArgumentException("Kappa store item file count is outside the supported bound.");
        }
        long totalPayloadBytes = 0L;
        for (int index = 0; index < files.size(); index++) {
            final KappaStoreFileInput file = files.get(index);
            final int payloadLength = file.payload().length;
            if (payloadLength > MAX_PAYLOAD_BYTES_PER_FILE) {
                throw new IllegalArgumentException("Kappa store file payload length is outside the supported bound.");
            }
            totalPayloadBytes = Math.addExact(totalPayloadBytes, payloadLength);
            if (totalPayloadBytes > MAX_TOTAL_PAYLOAD_BYTES_PER_ITEM) {
                throw new IllegalArgumentException("Kappa store item payload length is outside the supported bound.");
            }
            for (int previousIndex = 0; previousIndex < index; previousIndex++) {
                final KappaStoreFileInput previous = files.get(previousIndex);
                if (previous.fileEntryId().equals(file.fileEntryId())) {
                    throw new IllegalArgumentException("Kappa store item request contains a duplicate file entry id.");
                }
                if (previous.fileVersionId().equals(file.fileVersionId())) {
                    throw new IllegalArgumentException("Kappa store item request contains a duplicate file version id.");
                }
            }
        }
    }

    private static void validateAgainstPreviousSnapshot(
            final KappaStorageRoot storageRoot,
            final KappaStoreItemRequest request,
            final KappaScalableDomainSnapshot previousSnapshot) throws IOException {
        if (KappaScalableCatalogStore.retainedItemVersionExists(
                storageRoot,
                previousSnapshot,
                request.itemId(),
                request.itemVersionId())) {
            throw new IllegalArgumentException("Kappa store item version id is already retained.");
        }
        for (final KappaStoreFileInput file : request.files()) {
            if (KappaScalableCatalogStore.retainedFileVersionExists(
                    storageRoot,
                    previousSnapshot,
                    request.itemId(),
                    file.fileVersionId())) {
                throw new IllegalArgumentException("Kappa store file version id is already retained.");
            }
        }
    }

    private static void validateStoredSecurityLabelsForWrite(
            final DocumentStoreDomainId domainId,
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot previousSnapshot,
            final KappaStoreItemRequest request,
            final KappaStoreSecurityLabelContext labelContext) throws IOException {
        if (!labelContext.requiresStoredLabels()) {
            return;
        }
        final List<KappaStoredSecurityLabelEntry> newEntries = labelContext.entriesFor(domainId, request);
        if (newEntries.size() != Math.addExact(2, request.files().size())) {
            throw new IllegalArgumentException("Regulated Kappa stores require item, version, and file labels.");
        }
        if (previousSnapshot == null) {
            return;
        }
        if (!KappaScalableCatalogStore.currentItemExists(storageRoot, previousSnapshot, request.itemId())) {
            return;
        }
        final SecurityDomainLabel existingItemLabel = readStoredItemSecurityLabel(
                storageRoot,
                previousSnapshot,
                request.itemId());
        if (!existingItemLabel.equals(labelContext.itemLabel())) {
            throw new IllegalArgumentException("Kappa K11b does not mutate stored item security labels during version creation.");
        }
    }

    private static List<byte[]> payloads(final List<KappaStoreFileInput> files) {
        final ArrayList<byte[]> payloads = new ArrayList<>(files.size());
        for (final KappaStoreFileInput file : files) {
            payloads.add(file.payload());
        }
        return List.copyOf(payloads);
    }

    private static SourceKeyAssignment resolveOrAssignSourceKeyForWrite(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaScalableDomainSnapshot previousSnapshot,
            final DocumentSourceKey sourceKey,
            final DocumentSourceKeyHashStrategy hashStrategy) throws IOException {
        final DocumentSourceKeyHash sourceKeyHash = hashStrategy.hash(domainId, sourceKey);
        final List<KappaSourceKeyCatalogEntry> entries = KappaScalableCatalogStore.sourceKeyEntries(
                storageRoot,
                previousSnapshot,
                sourceKeyHash);
        for (final KappaSourceKeyCatalogEntry entry : entries) {
            if (entry.matches(sourceKeyHash, sourceKey)) {
                return existingSourceKeyAssignment(sourceKey, sourceKeyHash, entry);
            }
        }
        final StoredItemId itemId = assignSourceKeyItemId(storageRoot, previousSnapshot, sourceKeyHash, entries);
        final KappaSourceKeyCatalogEntry catalogEntry = new KappaSourceKeyCatalogEntry(
                domainId,
                sourceKeyHash,
                sourceKey,
                itemId);
        return new SourceKeyAssignment(
                new DocumentSourceKeyResolution(sourceKey, sourceKeyHash, itemId, true),
                catalogEntry);
    }

    private static SourceKeyAssignment existingSourceKeyAssignment(
            final DocumentSourceKey sourceKey,
            final DocumentSourceKeyHash sourceKeyHash,
            final KappaSourceKeyCatalogEntry entry) {
        return new SourceKeyAssignment(
                new DocumentSourceKeyResolution(sourceKey, sourceKeyHash, entry.itemId(), false),
                null);
    }

    private static StoredItemId assignSourceKeyItemId(
            final KappaStorageRoot storageRoot,
            final KappaScalableDomainSnapshot previousSnapshot,
            final DocumentSourceKeyHash sourceKeyHash,
            final List<KappaSourceKeyCatalogEntry> entries) throws IOException {
        final int maximumSuffix = Math.addExact(entries.size(), KappaScalableCatalogFormat.MAX_LEAF_PAGE_ENTRIES);
        for (int suffix = 0; suffix <= maximumSuffix; suffix++) {
            final StoredItemId candidate = generatedItemId(sourceKeyHash, suffix);
            if (!sourceKeyCatalogContainsItemId(entries, candidate)
                    && !KappaScalableCatalogStore.currentItemExists(storageRoot, previousSnapshot, candidate)) {
                return candidate;
            }
        }
        throw new IllegalArgumentException("Kappa source-key collision suffix space is exhausted.");
    }

    private static boolean sourceKeyCatalogContainsItemId(
            final List<KappaSourceKeyCatalogEntry> entries,
            final StoredItemId itemId) {
        for (final KappaSourceKeyCatalogEntry entry : entries) {
            if (entry.itemId().equals(itemId)) {
                return true;
            }
        }
        return false;
    }

    private static StoredItemId generatedItemId(final DocumentSourceKeyHash sourceKeyHash, final int suffix) {
        final String suffixText = suffix == 0 ? "" : "-" + suffix;
        final String value = "itm-" + sourceKeyHash.toHex() + suffixText;
        if (value.length() > KappaValidation.MAX_IDENTIFIER_LENGTH) {
            throw new IllegalArgumentException("Kappa source-key derived item id length is outside the supported bound.");
        }
        return new StoredItemId(value);
    }

    private record SourceKeyAssignment(
            DocumentSourceKeyResolution resolution,
            KappaSourceKeyCatalogEntry catalogEntry) {

        private SourceKeyAssignment {
            resolution = Objects.requireNonNull(resolution, "resolution");
        }
    }

}
