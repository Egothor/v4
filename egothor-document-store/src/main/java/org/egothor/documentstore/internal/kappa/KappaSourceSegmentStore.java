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
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;

/**
 * Writer and reader for sealed Kappa source payload segment artifacts.
 */
final class KappaSourceSegmentStore {

    private KappaSourceSegmentStore() {
        throw new AssertionError("No instances of KappaSourceSegmentStore are allowed.");
    }

    static KappaSourceSegmentPublicationResult writeSealedSegment(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId,
            final List<byte[]> payloads) throws IOException {
        return writeSealedSegment(
                storageRoot,
                domainId,
                generationId,
                segmentId,
                payloads,
                PayloadAlignmentPolicy.none());
    }

    static KappaSourceSegmentPublicationResult writeSealedSegment(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId,
            final List<byte[]> payloads,
            final PayloadAlignmentPolicy alignmentPolicy) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(segmentId, "segmentId");
        Objects.requireNonNull(payloads, "payloads");
        Objects.requireNonNull(alignmentPolicy, "alignmentPolicy");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        Files.createDirectories(layout.segmentsDirectory());
        Files.createDirectories(layout.stagingDirectory());
        final KappaDirectoryForceResult domainDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.domainRoot());
        final KappaDirectoryForceResult segmentsDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.segmentsDirectory());
        final KappaDirectoryForceResult stagingDirectoryBeforePublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.stagingDirectory());

        final byte[] segmentBytes = KappaSourceSegmentFormat.encode(
                domainId,
                generationId,
                segmentId,
                payloads,
                alignmentPolicy);
        final Path stagingFile = layout.sourceSegmentStagingFile(generationId, segmentId);
        writeForcedFile(stagingFile, segmentBytes);
        readDescriptor(stagingFile, domainId, generationId, segmentId);
        final Path segmentFile = layout.sourceSegmentFile(generationId, segmentId);
        moveImmutableIntoPlace(stagingFile, segmentFile);
        final KappaDirectoryForceResult segmentDirectoryAfterPublicationForce =
                KappaDirectoryForce.forceBestEffort(layout.segmentsDirectory());
        return new KappaSourceSegmentPublicationResult(
                openSegment(storageRoot, domainId, generationId, segmentId),
                domainDirectoryBeforePublicationForce,
                segmentsDirectoryBeforePublicationForce,
                stagingDirectoryBeforePublicationForce,
                segmentDirectoryAfterPublicationForce);
    }

    static KappaSourceSegmentDescriptor openSegment(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(segmentId, "segmentId");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        return readDescriptor(layout.sourceSegmentFile(generationId, segmentId), domainId, generationId, segmentId);
    }

    static KappaSourceSegmentDescriptor openSegmentShallow(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(segmentId, "segmentId");
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(storageRoot, domainId);
        return readShallowDescriptor(layout.sourceSegmentFile(generationId, segmentId), domainId, generationId, segmentId);
    }

    static byte[] readPayloadRecord(
            final KappaStorageRoot storageRoot,
            final KappaSourceSegmentDescriptor descriptor,
            final int recordOrdinal) throws IOException {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(descriptor, "descriptor");
        final KappaSourcePayloadRecord record = descriptor.record(recordOrdinal);
        final KappaDomainCatalogLayout layout = KappaDomainCatalogLayout.forDefaultRoot(
                storageRoot,
                descriptor.domainId());
        final Path segmentFile = layout.sourceSegmentFile(descriptor.generationId(), descriptor.segmentId());
        final long absoluteOffset = Math.addExact(descriptor.payloadRegionOffset(), record.payloadOffset());
        final byte[] payload = new byte[Math.toIntExact(record.storedLength())];
        final ByteBuffer buffer = ByteBuffer.wrap(payload);
        try (FileChannel channel = FileChannel.open(segmentFile, StandardOpenOption.READ)) {
            channel.position(absoluteOffset);
            while (buffer.hasRemaining()) {
                final int read = channel.read(buffer);
                if (read < 0) {
                    throw new IllegalArgumentException("Source segment payload ended before the record length.");
                }
            }
        }
        final KappaSha256Fingerprint fingerprint = KappaSha256Fingerprint.digest(payload);
        if (!fingerprint.equals(record.storedPayloadFingerprint())) {
            throw new IllegalArgumentException("Source segment payload read fingerprint mismatch.");
        }
        return payload;
    }

    private static KappaSourceSegmentDescriptor readDescriptor(
            final Path segmentFile,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId) throws IOException {
        final byte[] bytes = readWholeFile(segmentFile, KappaSourceSegmentFormat.MAX_SEGMENT_LENGTH);
        return KappaSourceSegmentFormat.decode(bytes, domainId, generationId, segmentId);
    }

    private static KappaSourceSegmentDescriptor readShallowDescriptor(
            final Path segmentFile,
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSourceSegmentId segmentId) throws IOException {
        final long size = Files.size(segmentFile);
        if (size <= 0L || size > KappaSourceSegmentFormat.MAX_SEGMENT_LENGTH) {
            throw new IllegalArgumentException("Source segment file size is outside the supported bound.");
        }
        final byte[] headerBytes = new byte[KappaSourceSegmentFormat.HEADER_LENGTH];
        final ByteBuffer headerBuffer = ByteBuffer.wrap(headerBytes);
        try (FileChannel channel = FileChannel.open(segmentFile, StandardOpenOption.READ)) {
            readFully(channel, headerBuffer, "Source segment header");
            final int structuralLength = KappaSourceSegmentFormat.structuralLength(
                    headerBytes,
                    size,
                    domainId,
                    generationId,
                    segmentId);
            final byte[] structuralBytes = new byte[structuralLength];
            final ByteBuffer structuralBuffer = ByteBuffer.wrap(structuralBytes);
            channel.position(0L);
            readFully(channel, structuralBuffer, "Source segment structural metadata");
            return KappaSourceSegmentFormat.decodeShallow(
                    structuralBytes,
                    size,
                    domainId,
                    generationId,
                    segmentId);
        }
    }

    private static byte[] readWholeFile(final Path path, final int maximumLength) throws IOException {
        Objects.requireNonNull(path, "path");
        final long size = Files.size(path);
        if (size <= 0L || size > maximumLength) {
            throw new IllegalArgumentException("Source segment file size is outside the supported bound.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(Math.toIntExact(size));
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            while (buffer.hasRemaining()) {
                final int read = channel.read(buffer);
                if (read < 0) {
                    throw new IllegalArgumentException("Source segment file ended before the declared size.");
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

    private static void moveImmutableIntoPlace(final Path source, final Path target) throws IOException {
        try {
            Files.move(source, target);
        } catch (final FileAlreadyExistsException exception) {
            final FileAlreadyExistsException duplicate =
                    new FileAlreadyExistsException("Kappa source segment final artifact already exists.");
            duplicate.initCause(exception);
            throw duplicate;
        }
    }

    private static void readFully(final FileChannel channel, final ByteBuffer buffer, final String label)
            throws IOException {
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer);
            if (read < 0) {
                throw new IllegalArgumentException(label + " ended before the required length.");
            }
        }
    }
}
