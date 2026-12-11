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
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;

/**
 * Publication and reopen helper for Kappa-owned domain catalog generations.
 */
final class KappaCatalogStore {

    private KappaCatalogStore() {
        throw new AssertionError("No instances of KappaCatalogStore are allowed.");
    }

    static KappaCatalogPublicationResult publishNextEmptyDomain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaSha256Fingerprint policyFingerprint) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        final KappaCatalogGenerationId nextGenerationId;
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        if (Files.exists(layout.currentPointerFile())) {
            nextGenerationId = openCurrentDomain(storageRoot, domainId).generationId().next();
        } else {
            nextGenerationId = new KappaCatalogGenerationId(1L);
        }
        return publishDomain(storageRoot, domainId, nextGenerationId, policyFingerprint, List.of());
    }

    static KappaCatalogPublicationResult publishEmptyDomain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint) throws IOException {
        return publishDomain(storageRoot, domainId, generationId, policyFingerprint, List.of());
    }

    static KappaCatalogPublicationResult publishDomain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint,
            final List<KappaCatalogSegmentEntry> segmentEntries) throws IOException {
        return publishDomain(
                storageRoot,
                domainId,
                generationId,
                policyFingerprint,
                segmentEntries,
                List.of(),
                List.of(),
                List.of());
    }

    static KappaCatalogPublicationResult publishDomain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint,
            final List<KappaCatalogSegmentEntry> segmentEntries,
            final List<KappaCatalogItemEntry> itemEntries,
            final List<KappaCatalogItemVersionEntry> itemVersionEntries,
            final List<KappaCatalogFileVersionEntry> fileVersionEntries) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        final List<KappaCatalogSegmentEntry> entries = List.copyOf(Objects.requireNonNull(
                segmentEntries,
                "segmentEntries"));
        final KappaCatalogFormat.LogicalEntries logicalEntries = KappaCatalogFormat.validateLogicalEntries(
                domainId,
                generationId,
                itemEntries,
                itemVersionEntries,
                fileVersionEntries);
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        Files.createDirectories(layout.generationsDirectory());
        Files.createDirectories(layout.stagingDirectory());
        Files.createDirectories(layout.segmentsDirectory());
        final KappaDirectoryForceResult domainDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.domainRoot());
        final KappaDirectoryForceResult generationsDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.generationsDirectory());
        final KappaDirectoryForceResult segmentsDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.segmentsDirectory());
        final KappaDirectoryForceResult stagingDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.stagingDirectory());
        final List<KappaSourceSegmentDescriptor> descriptors =
                validateReferencedSegments(storageRoot, domainId, generationId, entries);
        validateLogicalReferences(entries, descriptors, logicalEntries.fileVersionEntries());

        final byte[] generationBytes = KappaCatalogFormat.encodeGeneration(
                domainId,
                generationId,
                policyFingerprint,
                entries,
                logicalEntries.itemEntries(),
                logicalEntries.itemVersionEntries(),
                logicalEntries.fileVersionEntries());
        final Path generationStagingFile = layout.generationStagingFile(generationId);
        writeForcedFile(generationStagingFile, generationBytes);
        final KappaDomainCatalogSnapshot stagedGeneration = readGeneration(generationStagingFile, domainId);
        final List<KappaSourceSegmentDescriptor> stagedDescriptors = validateReferencedSegments(
                storageRoot,
                domainId,
                generationId,
                stagedGeneration.segmentEntries());
        validateLogicalReferences(
                stagedGeneration.segmentEntries(),
                stagedDescriptors,
                stagedGeneration.fileVersionEntries());
        final Path generationFile = layout.generationFile(generationId);
        moveImmutableIntoPlace(generationStagingFile, generationFile, "Kappa domain generation");
        final KappaDirectoryForceResult generationDirectoryAfterPublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.generationsDirectory());

        final byte[] currentBytes = KappaCatalogFormat.encodeCurrentPointer(
                domainId,
                generationId,
                stagedGeneration.generationFingerprint());
        final Path currentStagingFile = layout.currentStagingFile();
        writeForcedFile(currentStagingFile, currentBytes);
        readCurrentPointer(currentStagingFile, domainId);
        moveReplacingIntoPlace(currentStagingFile, layout.currentPointerFile());
        final KappaDirectoryForceResult currentPointerDirectoryAfterPublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.domainRoot());

        return new KappaCatalogPublicationResult(
                openCurrentDomain(storageRoot, domainId),
                domainDirectoryBeforePublicationForce,
                generationsDirectoryBeforePublicationForce,
                segmentsDirectoryBeforePublicationForce,
                stagingDirectoryBeforePublicationForce,
                generationDirectoryAfterPublicationForce,
                currentPointerDirectoryAfterPublicationForce);
    }

    static KappaDomainCatalogSnapshot openCurrentDomain(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        final KappaCatalogFormat.CurrentPointer currentPointer = readCurrentPointer(layout.currentPointerFile(), domainId);
        final Path generationFile = layout.generationFile(currentPointer.generationFileName());
        final KappaDomainCatalogSnapshot snapshot = readGeneration(generationFile, domainId);
        if (!snapshot.generationId().equals(currentPointer.generationId())) {
            throw new IllegalArgumentException("Kappa current pointer and generation sequence are inconsistent.");
        }
        if (!snapshot.generationFingerprint().equals(currentPointer.generationFingerprint())) {
            throw new IllegalArgumentException("Kappa current pointer and generation fingerprint are inconsistent.");
        }
        final List<KappaSourceSegmentDescriptor> descriptors = validateReferencedSegments(
                storageRoot,
                domainId,
                snapshot.generationId(),
                snapshot.segmentEntries());
        validateLogicalReferences(snapshot.segmentEntries(), descriptors, snapshot.fileVersionEntries());
        return snapshot;
    }

    static byte[] readCurrentFilePayload(
            final KappaStorageRoot storageRoot,
            final KappaDomainCatalogSnapshot snapshot,
            final StoredItemId itemId,
            final StoredFileEntryId fileEntryId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        final KappaCatalogFileVersionEntry fileVersion = snapshot.currentFileVersion(itemId, fileEntryId);
        final KappaCatalogPayloadReference reference = fileVersion.payloadReference();
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.openSegmentShallow(
                storageRoot,
                snapshot.domainId(),
                reference.segmentOwnerGenerationId(),
                reference.segmentId());
        validatePayloadReference(snapshot.segmentEntries(), descriptor, fileVersion);
        return KappaSourceSegmentStore.readPayloadRecord(storageRoot, descriptor, reference.recordOrdinal());
    }

    private static KappaCatalogFormat.CurrentPointer readCurrentPointer(
            final Path currentPointerFile,
            final DocumentStoreDomainId domainId) throws IOException {
        final byte[] bytes = readWholeFile(
                currentPointerFile,
                KappaCatalogFormat.CURRENT_MAX_LENGTH,
                "Kappa current pointer");
        return KappaCatalogFormat.decodeCurrentPointer(bytes, domainId);
    }

    private static KappaDomainCatalogSnapshot readGeneration(
            final Path generationFile,
            final DocumentStoreDomainId domainId) throws IOException {
        final byte[] bytes = readWholeFile(
                generationFile,
                KappaCatalogFormat.GENERATION_MAX_LENGTH,
                "Kappa domain generation");
        return KappaCatalogFormat.decodeGeneration(bytes, domainId);
    }

    private static List<KappaSourceSegmentDescriptor> validateReferencedSegments(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final List<KappaCatalogSegmentEntry> segmentEntries) throws IOException {
        final java.util.ArrayList<KappaSourceSegmentDescriptor> descriptors =
                new java.util.ArrayList<>(segmentEntries.size());
        for (final KappaCatalogSegmentEntry entry : segmentEntries) {
            if (!entry.domainId().equals(domainId) || !entry.catalogGenerationId().equals(generationId)) {
                throw new IllegalArgumentException("Catalog segment entry binding is inconsistent.");
            }
            final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentStore.openSegmentShallow(
                    storageRoot,
                    domainId,
                    entry.segmentOwnerGenerationId(),
                    entry.segmentId());
            final KappaCatalogSegmentEntry actual = KappaCatalogSegmentEntry.fromDescriptor(generationId, descriptor);
            if (!actual.equals(entry)) {
                throw new IllegalArgumentException("Catalog segment entry does not match the referenced segment.");
            }
            descriptors.add(descriptor);
        }
        return List.copyOf(descriptors);
    }

    private static void validateLogicalReferences(
            final List<KappaCatalogSegmentEntry> segmentEntries,
            final List<KappaSourceSegmentDescriptor> descriptors,
            final List<KappaCatalogFileVersionEntry> fileVersionEntries) {
        for (final KappaCatalogFileVersionEntry fileVersion : fileVersionEntries) {
            final KappaSourceSegmentDescriptor descriptor = findDescriptor(
                    segmentEntries,
                    descriptors,
                    fileVersion.payloadReference());
            validatePayloadReference(segmentEntries, descriptor, fileVersion);
        }
    }

    private static KappaSourceSegmentDescriptor findDescriptor(
            final List<KappaCatalogSegmentEntry> segmentEntries,
            final List<KappaSourceSegmentDescriptor> descriptors,
            final KappaCatalogPayloadReference reference) {
        for (int index = 0; index < segmentEntries.size(); index++) {
            final KappaCatalogSegmentEntry segmentEntry = segmentEntries.get(index);
            if (segmentEntry.segmentOwnerGenerationId().equals(reference.segmentOwnerGenerationId())
                    && segmentEntry.segmentId().equals(reference.segmentId())) {
                return descriptors.get(index);
            }
        }
        throw new IllegalArgumentException("Catalog file payload reference targets a missing active segment.");
    }

    private static void validatePayloadReference(
            final List<KappaCatalogSegmentEntry> segmentEntries,
            final KappaSourceSegmentDescriptor descriptor,
            final KappaCatalogFileVersionEntry fileVersion) {
        final KappaCatalogPayloadReference reference = fileVersion.payloadReference();
        KappaCatalogSegmentEntry selectedSegmentEntry = null;
        for (final KappaCatalogSegmentEntry segmentEntry : segmentEntries) {
            if (segmentEntry.segmentOwnerGenerationId().equals(reference.segmentOwnerGenerationId())
                    && segmentEntry.segmentId().equals(reference.segmentId())) {
                selectedSegmentEntry = segmentEntry;
                break;
            }
        }
        if (selectedSegmentEntry == null) {
            throw new IllegalArgumentException("Catalog file payload reference targets a missing active segment.");
        }
        final KappaCatalogSegmentEntry actualSegmentEntry = KappaCatalogSegmentEntry.fromDescriptor(
                selectedSegmentEntry.catalogGenerationId(),
                descriptor);
        if (!actualSegmentEntry.equals(selectedSegmentEntry)) {
            throw new IllegalArgumentException("Catalog file payload reference segment binding is inconsistent.");
        }
        final KappaSourcePayloadRecord record = descriptor.record(reference.recordOrdinal());
        if (!record.domainId().equals(reference.domainId())
                || !record.generationId().equals(reference.segmentOwnerGenerationId())
                || !record.segmentId().equals(reference.segmentId())
                || record.payloadOffset() != reference.payloadOffset()
                || record.storedLength() != reference.storedLength()
                || record.originalLength() != reference.originalLength()
                || record.versionStorageKind() != reference.versionStorageKind()
                || record.compressionKind() != reference.compressionKind()
                || !record.sourceContentFingerprint().equals(reference.sourceContentFingerprint())
                || !record.storedPayloadFingerprint().equals(reference.storedPayloadFingerprint())) {
            throw new IllegalArgumentException("Catalog file payload reference does not match the segment record.");
        }
    }

    private static byte[] readWholeFile(final Path path, final int maximumLength, final String label) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(label, "label");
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
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(bytes, "bytes");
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
}
