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
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.kernel.api.identity.DocumentKey;

/**
 * Durable, bounded adapter-owned mapping from trusted {@code ds:} tokens to source evidence.
 *
 * <p>Version 2 records live under the domain's {@code materialization-mappings-v2} directory.
 * Each record binds one source key and file-entry id to its token and is published before its
 * corresponding target-index write. Earlier source-only token records are not read from this
 * namespace. The source and target stores do not share a transaction. The registry serializes
 * its own requests; deployments must arrange a single writer per domain root.</p>
 */
final class KappaDocumentServerBackedSourceRegistry {

    private static final long MAGIC = 0x45475448444d4150L;
    private static final int VERSION = 2;
    private static final int HEADER_BYTES = Long.BYTES + Integer.BYTES * 5 + KappaSha256Fingerprint.BYTE_LENGTH;
    private static final int CHECKSUM_BYTES = KappaSha256Fingerprint.BYTE_LENGTH;
    private static final int MAX_FILE_ENTRY_BYTES = 96;
    private static final int MAX_RECORD_BYTES = HEADER_BYTES + DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES
            + MAX_FILE_ENTRY_BYTES + CHECKSUM_BYTES;
    private static final String FILE_SUFFIX = ".dsm";

    private final int maximumEntries;
    private final DocumentStoreDomainId domainId;
    private final Path mappingRoot;
    private final ReentrantLock lock = new ReentrantLock();
    private int publishedCount;
    private boolean writeUnavailable;

    KappaDocumentServerBackedSourceRegistry(
            final int maximumEntries,
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId) {
        if (maximumEntries <= 0) {
            throw new IllegalArgumentException("maximumEntries must be positive.");
        }
        this.maximumEntries = maximumEntries;
        this.domainId = Objects.requireNonNull(domainId, "domainId");
        this.mappingRoot = Objects.requireNonNull(storageRoot, "storageRoot")
                .defaultDomainRoot(domainId).resolve("materialization-mappings-v2");
        this.publishedCount = countPublishedMappings();
        if (publishedCount > maximumEntries) {
            throw new KappaMaterializationMappingUnavailableException("Materialization mapping capacity exceeded.");
        }
    }

    void register(final KappaDocumentServerBackedIndexEntry entry) {
        Objects.requireNonNull(entry, "entry");
        lock.lock();
        try {
            if (writeUnavailable) {
                throw unavailable("Materialization mapping publication requires recovery.", null);
            }
            final String token = entry.materializationToken();
            if (!token.equals(KappaDocumentServerBackedIndexingAdapter.materializationToken(
                    domainId, entry.sourceKey(), entry.fileEntryId()))) {
                throw unavailable("Materialization mapping source identity mismatch.", null);
            }
            final MaterializationEvidence previous = readPublished(token);
            if (previous == null && publishedCount >= maximumEntries) {
                throw new KappaMaterializationMappingUnavailableException("Materialization mapping capacity exhausted.");
            }
            if (previous != null && !previous.sourceKey().canonicalBytesEqual(entry.sourceKey())) {
                throw new KappaMaterializationMappingUnavailableException("Materialization mapping identity conflict.");
            }
            if (previous != null) {
                if (!previous.fileEntryId().equals(entry.fileEntryId())) {
                    throw new KappaMaterializationMappingConflictException(
                            "A materialization token cannot identify a different file entry.");
                }
                try {
                    discardAbandonedStaging(token);
                } catch (final KappaMaterializationMappingUnavailableException exception) {
                    writeUnavailable = true;
                    throw exception;
                }
                return;
            }
            try {
                publish(token, new MaterializationEvidence(entry.sourceKey(), entry.fileEntryId()));
                publishedCount++;
            } catch (final KappaMaterializationMappingUnavailableException exception) {
                writeUnavailable = true;
                throw exception;
            }
        } finally {
            lock.unlock();
        }
    }

    DocumentSourceKey resolve(final DocumentKey key) {
        final MaterializationEvidence evidence = resolveMaterialization(key);
        return evidence == null ? null : evidence.sourceKey();
    }

    MaterializationEvidence resolveMaterialization(final DocumentKey key) {
        Objects.requireNonNull(key, "key");
        final byte[] keyBytes = key.copyNormalizedKeyBytes();
        final byte[] prefixBytes = DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_PREFIX.getBytes(StandardCharsets.US_ASCII);
        if (!DocumentKey.hasDocumentServerBackedIndexingPrefix(keyBytes)
                || keyBytes.length != prefixBytes.length
                        + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH) {
            return null;
        }
        final String token = new String(
                keyBytes,
                prefixBytes.length,
                DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH,
                StandardCharsets.US_ASCII);
        lock.lock();
        try {
            return KappaDocumentServerBackedIndexingAdapter.isMaterializationToken(token)
                    ? readPublished(token) : null;
        } finally {
            lock.unlock();
        }
    }

    Path mappingFile(final String token) {
        if (!KappaDocumentServerBackedIndexingAdapter.isMaterializationToken(token)) {
            throw new IllegalArgumentException("Invalid materialization token.");
        }
        return mappingRoot.resolve(token.substring(0, 2)).resolve(token + FILE_SUFFIX);
    }

    private int countPublishedMappings() {
        if (!Files.exists(mappingRoot, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        requireDirectory(mappingRoot);
        int count = 0;
        try (DirectoryStream<Path> shards = Files.newDirectoryStream(mappingRoot)) {
            for (final Path shard : shards) {
                requireDirectory(shard);
                final String shardName = shard.getFileName().toString();
                if (shardName.length() != 2 || !isLowerHex(shardName)) {
                    throw unavailable("Unexpected materialization mapping shard.", null);
                }
                try (DirectoryStream<Path> records = Files.newDirectoryStream(shard)) {
                    for (final Path record : records) {
                        final String name = record.getFileName().toString();
                        if (name.endsWith(".staging")) {
                            continue;
                        }
                        if (name.length() != 64 + FILE_SUFFIX.length() || !name.endsWith(FILE_SUFFIX)
                                || !isLowerHex(name.substring(0, 64))
                                || !name.startsWith(shardName)
                                || !Files.isRegularFile(record, LinkOption.NOFOLLOW_LINKS)) {
                            throw unavailable("Invalid materialization mapping file.", null);
                        }
                        count++;
                        if (count > maximumEntries) {
                            return count;
                        }
                    }
                }
            }
        } catch (final IOException exception) {
            throw unavailable("Cannot enumerate materialization mappings.", exception);
        }
        return count;
    }

    private MaterializationEvidence readPublished(final String token) {
        final Path file = mappingFile(token);
        requireExistingParentDirectories(file.getParent());
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw unavailable("Invalid materialization mapping file.", null);
        }
        try (FileChannel channel = FileChannel.open(file, Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
            final long size = channel.size();
            if (size < HEADER_BYTES + CHECKSUM_BYTES + 2L || size > MAX_RECORD_BYTES) {
                throw unavailable("Invalid materialization mapping length.", null);
            }
            final ByteBuffer buffer = ByteBuffer.allocate((int) size).order(ByteOrder.BIG_ENDIAN);
            while (buffer.hasRemaining()) {
                if (channel.read(buffer) < 0) {
                    throw unavailable("Truncated materialization mapping.", null);
                }
            }
            return decode(token, buffer.array());
        } catch (final IOException | UnsupportedOperationException exception) {
            throw unavailable("Cannot read materialization mapping.", exception);
        }
    }

    private MaterializationEvidence decode(final String token, final byte[] bytes) {
        final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        if (buffer.getLong() != MAGIC || buffer.getInt() != VERSION) {
            throw unavailable("Unsupported materialization mapping header.", null);
        }
        final byte[] recordedToken = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        buffer.get(recordedToken);
        if (!Arrays.equals(recordedToken, KappaSha256Fingerprint.parse(token).bytes())) {
            throw unavailable("Materialization mapping token mismatch.", null);
        }
        final int kindCode = buffer.getInt();
        final int canonicalizationCode = buffer.getInt();
        final int sourceLength = buffer.getInt();
        final int entryLength = buffer.getInt();
        if (sourceLength <= 0 || sourceLength > DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES
                || entryLength <= 0 || entryLength > MAX_FILE_ENTRY_BYTES
                || buffer.remaining() != sourceLength + entryLength + CHECKSUM_BYTES) {
            throw unavailable("Invalid materialization mapping lengths.", null);
        }
        final byte[] sourceBytes = new byte[sourceLength];
        final byte[] entryBytes = new byte[entryLength];
        buffer.get(sourceBytes);
        buffer.get(entryBytes);
        final byte[] checksum = new byte[CHECKSUM_BYTES];
        buffer.get(checksum);
        final byte[] payload = Arrays.copyOf(bytes, bytes.length - CHECKSUM_BYTES);
        if (!Arrays.equals(checksum, KappaSha256Fingerprint.digest(payload).bytes())) {
            throw unavailable("Materialization mapping checksum mismatch.", null);
        }
        try {
            final DocumentSourceKey sourceKey = DocumentSourceKey.fromCanonicalBytes(
                    DocumentSourceKeyKind.fromCode(kindCode),
                    DocumentSourceKeyCanonicalizationVersion.fromCode(canonicalizationCode),
                    sourceBytes);
            final StoredFileEntryId fileEntryId = new StoredFileEntryId(new String(entryBytes, StandardCharsets.US_ASCII));
            if (!Arrays.equals(entryBytes, fileEntryId.value().getBytes(StandardCharsets.US_ASCII))) {
                throw unavailable("Invalid materialization mapping file-entry id.", null);
            }
            if (!token.equals(KappaDocumentServerBackedIndexingAdapter.materializationToken(
                    domainId, sourceKey, fileEntryId))) {
                throw unavailable("Materialization mapping source identity mismatch.", null);
            }
            return new MaterializationEvidence(sourceKey, fileEntryId);
        } catch (final IllegalArgumentException exception) {
            throw unavailable("Invalid materialization mapping identity.", exception);
        }
    }

    private void publish(final String token, final MaterializationEvidence evidence) {
        final Path file = mappingFile(token);
        final Path shard = file.getParent();
        ensureDirectories(shard);
        final Path staging = shard.resolve(token + ".staging");
        final byte[] bytes = encode(token, evidence);
        try {
            if (Files.exists(staging, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(staging, LinkOption.NOFOLLOW_LINKS)) {
                    throw unavailable("Invalid materialization mapping staging file.", null);
                }
                Files.delete(staging);
            }
            try (FileChannel channel = FileChannel.open(
                    staging,
                    Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS),
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))) {
                final ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            try {
                Files.move(staging, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (final AtomicMoveNotSupportedException exception) {
                throw unavailable("Atomic materialization mapping publication is unavailable.", exception);
            }
            forceDirectory(shard);
        } catch (final IOException | UnsupportedOperationException exception) {
            throw unavailable("Cannot publish materialization mapping.", exception);
        }
    }

    private byte[] encode(final String token, final MaterializationEvidence evidence) {
        final byte[] sourceBytes = evidence.sourceKey().canonicalBytes();
        final byte[] entryBytes = evidence.fileEntryId().value().getBytes(StandardCharsets.US_ASCII);
        if (entryBytes.length > MAX_FILE_ENTRY_BYTES) {
            throw unavailable("Materialization mapping file-entry id exceeds its bound.", null);
        }
        final ByteBuffer buffer = ByteBuffer.allocate(HEADER_BYTES + sourceBytes.length + entryBytes.length
                + CHECKSUM_BYTES).order(ByteOrder.BIG_ENDIAN);
        buffer.putLong(MAGIC);
        buffer.putInt(VERSION);
        buffer.put(KappaSha256Fingerprint.parse(token).bytes());
        buffer.putInt(evidence.sourceKey().kind().code());
        buffer.putInt(evidence.sourceKey().canonicalizationVersion().code());
        buffer.putInt(sourceBytes.length);
        buffer.putInt(entryBytes.length);
        buffer.put(sourceBytes);
        buffer.put(entryBytes);
        final byte[] payload = Arrays.copyOf(buffer.array(), buffer.position());
        buffer.put(KappaSha256Fingerprint.digest(payload).bytes());
        return buffer.array();
    }

    private void discardAbandonedStaging(final String token) {
        final Path shard = mappingFile(token).getParent();
        final Path staging = shard.resolve(token + ".staging");
        if (!Files.exists(staging, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isRegularFile(staging, LinkOption.NOFOLLOW_LINKS)) {
            throw unavailable("Invalid materialization mapping staging file.", null);
        }
        try {
            Files.delete(staging);
            forceDirectory(shard);
        } catch (final IOException exception) {
            throw unavailable("Cannot discard abandoned materialization mapping staging file.", exception);
        }
    }

    private void ensureDirectories(final Path shard) {
        final Path domainRoot = mappingRoot.getParent();
        requireDirectory(domainRoot);
        try {
            if (!Files.exists(mappingRoot, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectory(mappingRoot);
                forceDirectory(domainRoot);
            }
            requireDirectory(mappingRoot);
            if (!Files.exists(shard, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectory(shard);
                forceDirectory(mappingRoot);
            }
            requireDirectory(shard);
        } catch (final IOException exception) {
            throw unavailable("Cannot create materialization mapping directories.", exception);
        }
    }

    private void requireExistingParentDirectories(final Path shard) {
        if (Files.exists(mappingRoot, LinkOption.NOFOLLOW_LINKS)) {
            requireDirectory(mappingRoot);
        }
        if (Files.exists(shard, LinkOption.NOFOLLOW_LINKS)) {
            requireDirectory(shard);
        }
    }

    private static void requireDirectory(final Path directory) {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw unavailable("Invalid materialization mapping directory.", null);
        }
    }

    private static void forceDirectory(final Path directory) {
        if (KappaDirectoryForce.forceBestEffort(directory) != KappaDirectoryForceResult.FORCED) {
            throw unavailable("Cannot force materialization mapping directory.", null);
        }
    }

    private static boolean isLowerHex(final String value) {
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f'))) {
                return false;
            }
        }
        return true;
    }

    private static KappaMaterializationMappingUnavailableException unavailable(
            final String message, final Throwable cause) {
        return new KappaMaterializationMappingUnavailableException(message, cause);
    }

    record MaterializationEvidence(DocumentSourceKey sourceKey, StoredFileEntryId fileEntryId) {

        MaterializationEvidence {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
            fileEntryId = Objects.requireNonNull(fileEntryId, "fileEntryId");
        }
    }
}
