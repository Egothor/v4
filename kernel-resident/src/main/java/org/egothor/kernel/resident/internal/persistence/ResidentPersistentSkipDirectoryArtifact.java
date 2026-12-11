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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentPostingSkipDirectory;

/**
 * Writer and validator for optional G5 hierarchical skip-directory sidecars.
 */
final class ResidentPersistentSkipDirectoryArtifact {

    static final int HEADER_BYTES = 128;
    static final int TERM_RECORD_BYTES = 16;
    static final int ENTRY_RECORD_BYTES = 8;
    static final int FOOTER_MAGIC = 0x47534B54;
    private static final int FLAGS = 0;

    private ResidentPersistentSkipDirectoryArtifact() {
    }

    static WriteResult notRequired() {
        return new WriteResult(new Path[0], new Path[0], new ResidentPersistentSkipDirectoryFileReference[0]);
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    static WriteResult writeStandalone(
            final Path stagingDirectory,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentPersistentG5PrimaryLayout g5Layout,
            final ResidentSkipDirectoryProfile profile,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        if (!profile.enabled()) {
            return notRequired();
        }
        final LevelData[] levels = buildLevels(g5Layout, profile);
        int emittedCount = 0;
        for (final LevelData level : levels) {
            if (level.entryCount > 0) {
                emittedCount++;
            }
        }
        if (emittedCount == 0) {
            return notRequired();
        }
        final Path[] stagedFiles = new Path[emittedCount];
        final Path[] targetFiles = new Path[emittedCount];
        final ResidentPersistentSkipDirectoryFileReference[] references =
                new ResidentPersistentSkipDirectoryFileReference[emittedCount];
        int outputIndex = 0;
        for (final LevelData level : levels) {
            if (level.entryCount == 0) {
                continue;
            }
            final String fileName = ResidentPersistentFormat.skipDirectoryFileName(
                    owner.barrelId(),
                    owner.barrelGeneration(),
                    level.levelIndex);
            final Path path = stagingDirectory.resolve(fileName);
            writeLevel(path, owner, level, policy);
            final long fileLength = Files.size(path);
            final long checksum = ResidentPersistentIo.crc32c(path);
            final ResidentPersistentSkipDirectoryFileReference reference =
                    new ResidentPersistentSkipDirectoryFileReference(
                            fileName,
                            owner.barrelId(),
                            owner.barrelGeneration(),
                            level.levelIndex,
                            level.relativeStride,
                            fileLength,
                            checksum,
                            ResidentPersistentFormat.G5_SKIP_DIRECTORY_FORMAT_ID,
                            ResidentPersistentFormat.G5_HIERARCHICAL_SKIP_DIRECTORY_LAYOUT_ID,
                            ResidentPersistentFormat.G5_SKIP_DIRECTORY_VERSION,
                            owner.fileLength(),
                            owner.checksumCrc32c());
            read(path, reference, owner, g5Layout.firstPageIndexes.length, ResidentPersistentResourceBounds.unboundedInternal());
            stagedFiles[outputIndex] = path;
            targetFiles[outputIndex] = stagingDirectory.getParent().resolve(fileName);
            references[outputIndex] = reference;
            outputIndex++;
        }
        return new WriteResult(stagedFiles, targetFiles, references);
    }

    static ResidentPostingSkipDirectory readTrustedSet(
            final Path storageRoot,
            final ResidentPersistentSkipDirectoryFileReference[] references,
            final ResidentPersistentBarrelFileReference owner,
            final int termCount) {
        return readTrustedSet(storageRoot, references, owner, termCount, ResidentPersistentResourceBounds.unboundedInternal())
                .directory();
    }

    static TrustedReadResult readTrustedSet(
            final Path storageRoot,
            final ResidentPersistentSkipDirectoryFileReference[] references,
            final ResidentPersistentBarrelFileReference owner,
            final int termCount,
            final ResidentPersistentResourceBounds bounds) {
        final ResidentPersistentResourceBounds effectiveBounds =
                Objects.requireNonNull(bounds, "bounds");
        if (references == null || references.length == 0) {
            return new TrustedReadResult(
                    ResidentPostingSkipDirectory.DISABLED,
                    new ResidentPersistentSkipDirectoryFileReference[0]);
        }
        final ResidentPostingSkipDirectory.Level[] levels =
                new ResidentPostingSkipDirectory.Level[references.length];
        int trustedCount = 0;
        for (int index = 0; index < references.length; index++) {
            final ResidentPersistentSkipDirectoryFileReference reference = references[index];
            if (reference == null) {
                break;
            }
            try {
                effectiveBounds.validateBarrelFileBytes(reference.fileLength());
                levels[index] = read(
                        storageRoot.resolve(reference.fileName()),
                        reference,
                        owner,
                        termCount,
                        effectiveBounds);
                trustedCount++;
            } catch (final IOException | IllegalArgumentException | ArithmeticException exception) {
                break;
            }
        }
        if (trustedCount == 0) {
            return new TrustedReadResult(
                    ResidentPostingSkipDirectory.DISABLED,
                    new ResidentPersistentSkipDirectoryFileReference[0]);
        }
        return new TrustedReadResult(
                new ResidentPostingSkipDirectory(Arrays.copyOf(levels, trustedCount)),
                Arrays.copyOf(references, trustedCount));
    }

    static ResidentPostingSkipDirectory readStrictSet(
            final Path storageRoot,
            final ResidentPersistentSkipDirectoryFileReference[] references,
            final ResidentPersistentBarrelFileReference owner,
            final int termCount) throws IOException {
        return readStrictSet(storageRoot, references, owner, termCount, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPostingSkipDirectory readStrictSet(
            final Path storageRoot,
            final ResidentPersistentSkipDirectoryFileReference[] references,
            final ResidentPersistentBarrelFileReference owner,
            final int termCount,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final ResidentPersistentResourceBounds effectiveBounds =
                Objects.requireNonNull(bounds, "bounds");
        if (references == null || references.length == 0) {
            return ResidentPostingSkipDirectory.DISABLED;
        }
        final ResidentPostingSkipDirectory.Level[] levels =
                new ResidentPostingSkipDirectory.Level[references.length];
        for (int index = 0; index < references.length; index++) {
            final ResidentPersistentSkipDirectoryFileReference reference = references[index];
            if (reference == null) {
                throw new IllegalArgumentException("Skip-directory manifest references must be contiguous.");
            }
            effectiveBounds.validateBarrelFileBytes(reference.fileLength());
            levels[index] = read(
                    storageRoot.resolve(reference.fileName()),
                    reference,
                    owner,
                    termCount,
                    effectiveBounds);
        }
        return new ResidentPostingSkipDirectory(levels);
    }

    private static ResidentPostingSkipDirectory.Level read(
            final Path path,
            final ResidentPersistentSkipDirectoryFileReference reference,
            final ResidentPersistentBarrelFileReference owner,
            final int termCount,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        if (!reference.hasSupportedFormatMetadata()) {
            throw new IllegalArgumentException("Skip-directory manifest format metadata is not supported.");
        }
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Manifest-referenced skip-directory file is missing.");
        }
        final long actualLength = Files.size(path);
        bounds.validateBarrelFileBytes(actualLength);
        if (actualLength != reference.fileLength()) {
            throw new IllegalArgumentException("Skip-directory file length does not match its manifest reference.");
        }
        if (ResidentPersistentIo.crc32c(path) != reference.checksumCrc32c()) {
            throw new IllegalArgumentException("Skip-directory checksum does not match its manifest reference.");
        }
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            final ByteBuffer header = ResidentPersistentIo.littleEndianBuffer(HEADER_BYTES);
            ResidentPersistentIo.readFully(channel, header, 0L);
            if (header.getInt(0) != ResidentPersistentFormat.SKIP_DIRECTORY_MAGIC
                    || header.getInt(4) != ResidentPersistentFormat.MAJOR_VERSION
                    || header.getInt(8) != ResidentPersistentFormat.G5_SKIP_DIRECTORY_VERSION
                    || header.getInt(12) != ResidentPersistentFormat.LITTLE_ENDIAN_MARKER
                    || header.getInt(16) != HEADER_BYTES
                    || header.getInt(20) != FLAGS
                    || header.getInt(24) != ResidentPersistentChecksumKind.CRC32C.code()
                    || header.getInt(28) != ResidentPersistentFormat.G5_SKIP_DIRECTORY_FORMAT_ID
                    || header.getInt(32) != ResidentPersistentFormat.G5_HIERARCHICAL_SKIP_DIRECTORY_LAYOUT_ID) {
                throw new IllegalArgumentException("Skip-directory header is not supported.");
            }
            final long fileLength = header.getLong(40);
            final long barrelId = header.getLong(48);
            final long barrelGeneration = header.getLong(56);
            final int levelIndex = header.getInt(64);
            final int relativeStride = header.getInt(68);
            final int encodedTermCount = header.getInt(72);
            final int entryCount = header.getInt(76);
            final long directoryOffset = header.getLong(80);
            final long directoryLength = header.getLong(88);
            final long entryOffset = header.getLong(96);
            final long entryLength = header.getLong(104);
            final long ownerLength = header.getLong(112);
            final long ownerChecksum = header.getLong(120);
            if (fileLength != actualLength
                    || barrelId != owner.barrelId()
                    || barrelGeneration != owner.barrelGeneration()
                    || levelIndex != reference.levelIndex()
                    || relativeStride != reference.relativeStride()
                    || encodedTermCount != termCount
                    || entryCount < 0
                    || directoryOffset != HEADER_BYTES
                    || directoryLength != (long) termCount * TERM_RECORD_BYTES
                    || entryOffset != directoryOffset + directoryLength
                    || entryLength != (long) entryCount * ENTRY_RECORD_BYTES
                    || ownerLength != owner.fileLength()
                    || ownerChecksum != owner.checksumCrc32c()) {
                throw new IllegalArgumentException("Skip-directory owner or layout metadata is invalid.");
            }
            if (directoryLength > Integer.MAX_VALUE || entryLength > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Skip-directory sections exceed in-memory validation limits.");
            }
            validateFooter(channel, actualLength, entryOffset + entryLength);
            final ByteBuffer directory = ResidentPersistentIo.littleEndianBuffer((int) directoryLength);
            ResidentPersistentIo.readFully(channel, directory, directoryOffset);
            final int[] starts = new int[termCount + 1];
            final int[] counts = new int[termCount];
            int nextStart = 0;
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                final int start = directory.getInt();
                final int count = directory.getInt();
                final long reserved = directory.getLong();
                if (reserved != 0L || start != nextStart || count < 0) {
                    throw new IllegalArgumentException("Skip-directory term range is invalid.");
                }
                starts[termIndex] = start;
                counts[termIndex] = count;
                nextStart = Math.addExact(nextStart, count);
            }
            starts[termCount] = nextStart;
            if (nextStart != entryCount) {
                throw new IllegalArgumentException("Skip-directory term ranges do not cover all entries.");
            }
            final ByteBuffer entries = ResidentPersistentIo.littleEndianBuffer((int) entryLength);
            ResidentPersistentIo.readFully(channel, entries, entryOffset);
            final int[] firstLocalDocIds = new int[entryCount];
            final int[] targets = new int[entryCount];
            for (int entryIndex = 0; entryIndex < entryCount; entryIndex++) {
                final int first = entries.getInt();
                final int target = entries.getInt();
                if (first < 0 || target < 0) {
                    throw new IllegalArgumentException("Skip-directory entry values must be non-negative.");
                }
                firstLocalDocIds[entryIndex] = first;
                targets[entryIndex] = target;
            }
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                validateTermEntryMonotonicity(
                        starts[termIndex],
                        counts[termIndex],
                        firstLocalDocIds);
            }
            return new ResidentPostingSkipDirectory.Level(
                    levelIndex,
                    relativeStride,
                    starts,
                    counts,
                    firstLocalDocIds,
                    targets);
        }
    }

    private static void validateTermEntryMonotonicity(
            final int start,
            final int count,
            final int[] firstLocalDocIds) {
        int previousFirst = -1;
        for (int localIndex = 0; localIndex < count; localIndex++) {
            final int first = firstLocalDocIds[start + localIndex];
            if (first <= previousFirst) {
                throw new IllegalArgumentException("Skip-directory entries are not monotonic within a term.");
            }
            previousFirst = first;
        }
    }

    private static void writeLevel(
            final Path path,
            final ResidentPersistentBarrelFileReference owner,
            final LevelData level,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        final byte[] directory = directoryBytes(level);
        final byte[] entries = entryBytes(level);
        final long footerOffset = Math.addExact(HEADER_BYTES, Math.addExact(directory.length, entries.length));
        final long fileLength = Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        final byte[] header = headerBytes(owner, level, fileLength, directory.length, entries.length);
        final long checksum = ResidentPersistentIo.crc32c(header, directory, entries);
        final byte[] footer = footerBytes(footerOffset, checksum);
        try (FileChannel channel = FileChannel.open(
                path,
                StandardOpenOption.WRITE,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ResidentPersistentIo.writeFully(channel, header);
            ResidentPersistentIo.writeFully(channel, directory);
            ResidentPersistentIo.writeFully(channel, entries);
            ResidentPersistentIo.writeFully(channel, footer);
            ResidentPersistentIo.forceFile(channel, policy);
        }
    }

    private static LevelData[] buildLevels(
            final ResidentPersistentG5PrimaryLayout layout,
            final ResidentSkipDirectoryProfile profile) {
        final LevelData[] levels = new LevelData[profile.levelCount()];
        for (int levelIndex = 0; levelIndex < profile.levelCount(); levelIndex++) {
            levels[levelIndex] = levelIndex == 0
                    ? buildLevelZero(layout, profile.relativeSkipStride(0))
                    : buildHigherLevel(levelIndex, profile.relativeSkipStride(levelIndex), levels[levelIndex - 1]);
        }
        return levels;
    }

    @SuppressWarnings("PMD.AvoidArrayLoops")
    private static LevelData buildLevelZero(final ResidentPersistentG5PrimaryLayout layout, final int stride) {
        final int termCount = layout.firstPageIndexes.length;
        final int[] starts = new int[termCount + 1];
        final int[] counts = new int[termCount];
        int entryCount = 0;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int pageCount = layout.pageCounts[termIndex];
            final int count = pageCount / stride;
            starts[termIndex] = entryCount;
            counts[termIndex] = count;
            entryCount = Math.addExact(entryCount, count);
        }
        starts[termCount] = entryCount;
        final int[] firstLocalDocIds = new int[entryCount];
        final int[] targets = new int[entryCount];
        int output = 0;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int firstPage = layout.firstPageIndexes[termIndex];
            for (int entry = 1; entry <= counts[termIndex]; entry++) {
                final int pageIndex = firstPage + entry * stride - 1;
                firstLocalDocIds[output] = layout.pageFirstLocalDocIds[pageIndex];
                targets[output] = pageIndex;
                output++;
            }
        }
        return new LevelData(0, stride, starts, counts, firstLocalDocIds, targets, entryCount);
    }

    @SuppressWarnings("PMD.AvoidArrayLoops")
    private static LevelData buildHigherLevel(
            final int levelIndex,
            final int stride,
            final LevelData lower) {
        final int termCount = lower.counts.length;
        final int[] starts = new int[termCount + 1];
        final int[] counts = new int[termCount];
        int entryCount = 0;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int count = lower.counts[termIndex] / stride;
            starts[termIndex] = entryCount;
            counts[termIndex] = count;
            entryCount = Math.addExact(entryCount, count);
        }
        starts[termCount] = entryCount;
        final int[] firstLocalDocIds = new int[entryCount];
        final int[] targets = new int[entryCount];
        int output = 0;
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            final int lowerStart = lower.starts[termIndex];
            for (int entry = 1; entry <= counts[termIndex]; entry++) {
                final int lowerEntry = lowerStart + entry * stride - 1;
                firstLocalDocIds[output] = lower.firstLocalDocIds[lowerEntry];
                targets[output] = stride;
                output++;
            }
        }
        return new LevelData(levelIndex, stride, starts, counts, firstLocalDocIds, targets, entryCount);
    }

    private static byte[] headerBytes(
            final ResidentPersistentBarrelFileReference owner,
            final LevelData level,
            final long fileLength,
            final int directoryLength,
            final int entryLength) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(HEADER_BYTES);
        buffer.putInt(ResidentPersistentFormat.SKIP_DIRECTORY_MAGIC);
        buffer.putInt(ResidentPersistentFormat.MAJOR_VERSION);
        buffer.putInt(ResidentPersistentFormat.G5_SKIP_DIRECTORY_VERSION);
        buffer.putInt(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        buffer.putInt(HEADER_BYTES);
        buffer.putInt(FLAGS);
        buffer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putInt(ResidentPersistentFormat.G5_SKIP_DIRECTORY_FORMAT_ID);
        buffer.putInt(ResidentPersistentFormat.G5_HIERARCHICAL_SKIP_DIRECTORY_LAYOUT_ID);
        buffer.putInt(0);
        buffer.putLong(fileLength);
        buffer.putLong(owner.barrelId());
        buffer.putLong(owner.barrelGeneration());
        buffer.putInt(level.levelIndex);
        buffer.putInt(level.relativeStride);
        buffer.putInt(level.counts.length);
        buffer.putInt(level.entryCount);
        buffer.putLong(HEADER_BYTES);
        buffer.putLong(directoryLength);
        buffer.putLong(HEADER_BYTES + (long) directoryLength);
        buffer.putLong(entryLength);
        buffer.putLong(owner.fileLength());
        buffer.putLong(owner.checksumCrc32c());
        return buffer.array();
    }

    private static byte[] directoryBytes(final LevelData level) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(level.counts.length * TERM_RECORD_BYTES);
        for (int termIndex = 0; termIndex < level.counts.length; termIndex++) {
            buffer.putInt(level.starts[termIndex]);
            buffer.putInt(level.counts[termIndex]);
            buffer.putLong(0L);
        }
        return buffer.array();
    }

    private static byte[] entryBytes(final LevelData level) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(level.entryCount * ENTRY_RECORD_BYTES);
        for (int index = 0; index < level.entryCount; index++) {
            buffer.putInt(level.firstLocalDocIds[index]);
            buffer.putInt(level.targets[index]);
        }
        return buffer.array();
    }

    private static byte[] footerBytes(final long footerOffset, final long checksum) {
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        buffer.putInt(FOOTER_MAGIC);
        buffer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
        buffer.putLong(0L);
        buffer.putLong(footerOffset);
        buffer.putLong(checksum);
        return buffer.array();
    }

    private static void validateFooter(
            final FileChannel channel,
            final long fileLength,
            final long expectedFooterOffset) throws IOException {
        final ByteBuffer footer = ResidentPersistentIo.littleEndianBuffer(ResidentPersistentFormat.FOOTER_LENGTH_BYTES);
        ResidentPersistentIo.readFully(channel, footer, expectedFooterOffset);
        if (footer.getInt() != FOOTER_MAGIC
                || footer.getInt() != ResidentPersistentChecksumKind.CRC32C.code()
                || footer.getLong() != 0L
                || footer.getLong() != expectedFooterOffset
                || expectedFooterOffset + ResidentPersistentFormat.FOOTER_LENGTH_BYTES != fileLength) {
            throw new IllegalArgumentException("Skip-directory footer is invalid.");
        }
        final long expectedChecksum = footer.getLong();
        final long actualChecksum = ResidentPersistentIo.crc32c(channel, 0L, expectedFooterOffset);
        if (actualChecksum != expectedChecksum) {
            throw new IllegalArgumentException("Skip-directory content checksum is invalid.");
        }
    }

    record WriteResult(
            Path[] stagedFiles,
            Path[] targetFiles,
            ResidentPersistentSkipDirectoryFileReference[] references) {
    }

    record TrustedReadResult(
            ResidentPostingSkipDirectory directory,
            ResidentPersistentSkipDirectoryFileReference[] references) {
    }

    private record LevelData(
            int levelIndex,
            int relativeStride,
            int[] starts,
            int[] counts,
            int[] firstLocalDocIds,
            int[] targets,
            int entryCount) {
    }
}
