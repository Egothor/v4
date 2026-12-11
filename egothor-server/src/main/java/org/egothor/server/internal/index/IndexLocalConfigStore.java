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

package org.egothor.server.internal.index;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/**
 * Atomic index-local configuration store.
 */
final class IndexLocalConfigStore {

    private static final String INDEXES_DIRECTORY = "indexes";
    private static final String INDEX_LOCKS_DIRECTORY = "locks/index-config";
    private static final String CONFIG_FILE = "index-config.json";
    private static final Duration SEARCH_LOCK_WAIT = Duration.ofSeconds(5L);

    private final Path serverRoot;
    private final IndexLocalConfigCodec codec;

    IndexLocalConfigStore(final Path serverRoot) {
        this.serverRoot = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        this.codec = new IndexLocalConfigCodec();
    }

    Path indexDirectory(final String indexId) {
        return serverRoot.resolve(INDEXES_DIRECTORY).resolve(IndexValidation.validateIndexId(indexId)).normalize();
    }

    Path configFile(final String indexId) {
        return indexDirectory(indexId).resolve(CONFIG_FILE).normalize();
    }

    IndexConfigLock acquireLock(final String indexId) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final Path lockFile = serverRoot.resolve(INDEX_LOCKS_DIRECTORY).resolve(validated + ".lock").normalize();
        return IndexConfigLock.acquire(lockFile);
    }

    IndexConfigLock acquireSearchLock(final String indexId) {
        final String validated = IndexValidation.validateIndexId(indexId);
        final Path lockFile = serverRoot.resolve(INDEX_LOCKS_DIRECTORY).resolve(validated + ".lock").normalize();
        return IndexConfigLock.acquireShared(lockFile, SEARCH_LOCK_WAIT);
    }

    boolean exists(final String indexId) {
        return Files.isRegularFile(configFile(indexId));
    }

    IndexLocalConfig load(final String indexId) {
        final Path file = configFile(indexId);
        if (!Files.isRegularFile(file)) {
            throw new IndexLifecycleException("Index-local configuration is missing.");
        }
        final long size;
        try {
            size = Files.size(file);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to inspect index-local configuration.", exception);
        }
        if (size <= 0L || size > IndexValidation.MAX_INDEX_CONFIG_BYTES) {
            throw new IndexLifecycleException("Index-local configuration size is invalid.");
        }
        try {
            final String content = Files.readString(file, StandardCharsets.UTF_8);
            final IndexLocalConfig config = codec.decode(content);
            if (!config.indexId().equals(IndexValidation.validateIndexId(indexId))) {
                throw new IndexLifecycleException("Index-local configuration id mismatch.");
            }
            return config;
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read index-local configuration.", exception);
        }
    }

    IndexLocalConfig withFingerprint(final IndexLocalConfig config) {
        Objects.requireNonNull(config, "config");
        final IndexLocalConfigPayload payload = config.payload();
        final String fingerprint = codec.payloadFingerprint(payload);
        return new IndexLocalConfig(config.indexId(), config.sequence(), payload.withConfigFingerprint(fingerprint));
    }

    IndexLocalConfig create(final IndexLocalConfig config) {
        Objects.requireNonNull(config, "config");
        if (exists(config.indexId())) {
            throw new IndexLifecycleException("Index-local configuration already exists.");
        }
        final IndexLocalConfig fingerprinted = withFingerprint(config);
        writeExact(fingerprinted);
        return fingerprinted;
    }

    IndexLocalConfig store(final IndexLocalConfig proposed) {
        Objects.requireNonNull(proposed, "proposed");
        final IndexLocalConfig active = load(proposed.indexId());
        if (active.sequence() != proposed.sequence()) {
            throw new IndexLifecycleException("Index-local configuration rejected stale sequence.");
        }
        final IndexLocalConfig next = withFingerprint(proposed.withNextSequence(proposed.payload()));
        writeExact(next);
        return next;
    }

    void deleteIndexDirectory(final String indexId) {
        final Path directory = indexDirectory(indexId);
        if (!directory.startsWith(serverRoot)) {
            throw new IndexLifecycleException("Index-local directory path escaped server root.");
        }
        if (!Files.exists(directory)) {
            return;
        }
        try {
            Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                @Override
                public java.nio.file.FileVisitResult visitFile(
                        final Path file,
                        final BasicFileAttributes attributes) throws IOException {
                    Files.delete(file);
                    return java.nio.file.FileVisitResult.CONTINUE;
                }

                @Override
                public java.nio.file.FileVisitResult postVisitDirectory(
                        final Path visitedDirectory,
                        final IOException exception) throws IOException {
                    if (exception != null) {
                        throw exception;
                    }
                    Files.delete(visitedDirectory);
                    return java.nio.file.FileVisitResult.CONTINUE;
                }
            });
            forceDirectory(serverRoot.resolve(INDEXES_DIRECTORY).normalize());
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to remove index-local directory.", exception);
        }
    }

    private void writeExact(final IndexLocalConfig config) {
        final Path directory = indexDirectory(config.indexId());
        final Path file = configFile(config.indexId());
        if (!file.startsWith(serverRoot)) {
            throw new IndexLifecycleException("Index-local configuration path escaped server root.");
        }
        final IndexLocalConfig fingerprinted = withFingerprint(config);
        final String encoded = codec.encode(fingerprinted);
        final IndexLocalConfig decoded = codec.decode(encoded);
        if (!fingerprinted.equals(decoded)) {
            throw new IndexLifecycleException("Index-local configuration serialization failed validation.");
        }
        try {
            Files.createDirectories(directory);
            final Path tempFile = directory.resolve("index-config-" + UUID.randomUUID() + ".tmp");
            writeAndForce(tempFile, encoded.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tempFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                forceDirectory(directory);
            } catch (final AtomicMoveNotSupportedException exception) {
                Files.deleteIfExists(tempFile);
                throw new UncheckedIOException("Atomic index-local configuration replacement is not supported.", exception);
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to write index-local configuration.", exception);
        }
    }

    private static void writeAndForce(final Path tempFile, final byte[] bytes) throws IOException {
        try (FileChannel channel = FileChannel.open(
                tempFile,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            final ByteBuffer buffer = ByteBuffer.wrap(bytes);
            writeFully(channel, buffer);
            if (channel.size() != bytes.length) {
                throw new IOException("Index-local configuration short write.");
            }
            channel.force(true);
        }
    }

    static void writeFully(final WritableByteChannel channel, final ByteBuffer buffer) throws IOException {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(buffer, "buffer");
        while (buffer.hasRemaining()) {
            final int written = channel.write(buffer);
            if (written == 0) {
                throw new IOException("Index-local configuration write made no progress.");
            }
        }
    }

    private static void forceDirectory(final Path directory) throws IOException {
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (final IOException exception) {
            // Some platforms/filesystems do not support opening directories as channels. The
            // atomic move has succeeded; report only if regular file publication failed elsewhere.
            if (!Files.isDirectory(directory)) {
                throw exception;
            }
        }
    }
}
