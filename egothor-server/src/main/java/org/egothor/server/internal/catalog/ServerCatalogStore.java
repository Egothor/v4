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

package org.egothor.server.internal.catalog;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Atomic file-backed store for the T4 product catalog.
 *
 * <p>The store uses {@code <serverRoot>/catalog/catalog.json}. Writes are serialized completely and
 * validated before publication, written to a same-directory temporary file, and published only by
 * {@link StandardCopyOption#ATOMIC_MOVE}. If atomic replacement is not supported, the store fails
 * closed instead of accepting a non-atomic replacement.</p>
 */
final class ServerCatalogStore {

    private static final String CATALOG_DIRECTORY = "catalog";
    private static final String CATALOG_FILE = "catalog.json";
    private static final String CATALOG_LOCK_FILE = ".catalog.lock";
    private static final long MAX_CATALOG_BYTES = 32L * 1_024L * 1_024L;
    private static final ReentrantLock JVM_TRANSACTION_LOCK = new ReentrantLock(true);
    private static final ThreadLocal<Path> ACTIVE_TRANSACTION_ROOT = new ThreadLocal<>();

    private final Path serverRoot;
    private final Path catalogDirectory;
    private final Path catalogFile;
    private final ServerCatalogCodec codec;
    private final DirectorySync directorySync;

    ServerCatalogStore(final Path serverRoot) {
        this(serverRoot, ServerCatalogStore::forceDirectory);
    }

    ServerCatalogStore(final Path serverRoot, final DirectorySync directorySync) {
        this.serverRoot = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        this.catalogDirectory = this.serverRoot.resolve(CATALOG_DIRECTORY).normalize();
        this.catalogFile = catalogDirectory.resolve(CATALOG_FILE).normalize();
        this.codec = new ServerCatalogCodec();
        this.directorySync = Objects.requireNonNull(directorySync, "directorySync");
    }

    Path catalogFile() {
        return catalogFile;
    }

    ServerCatalog initializeIfAbsent() {
        return withTransaction(() -> {
            if (Files.isRegularFile(catalogFile)) {
                return load();
            }
            if (Files.exists(catalogFile)) {
                throw new ServerCatalogFormatException("Catalog path is not a regular file.");
            }
            final ServerCatalog catalog = ServerCatalog.createEmpty();
            writeExact(catalog);
            return catalog;
        });
    }

    ServerCatalog load() {
        if (!Files.isRegularFile(catalogFile)) {
            throw new ServerCatalogFormatException("Catalog file is missing.");
        }
        final String content;
        try {
            final long size = Files.size(catalogFile);
            if (size <= 0L || size > MAX_CATALOG_BYTES) {
                throw new ServerCatalogFormatException("Catalog file size is outside the accepted range.");
            }
            content = Files.readString(catalogFile, StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read catalog file.", exception);
        }
        final ServerCatalog catalog = codec.decode(content);
        validateServerRootPaths(catalog);
        return catalog;
    }

    ServerCatalog store(final ServerCatalog catalog) {
        return withTransaction(() -> {
            final ServerCatalog proposed = Objects.requireNonNull(catalog, "catalog");
            final ServerCatalog active = load();
            if (!active.serverId().equals(proposed.serverId()) || active.sequence() != proposed.sequence()) {
                throw new ServerCatalogFormatException(
                        "Catalog store rejected stale catalog sequence or incompatible catalog snapshot.");
            }
            final ServerCatalog next = proposed.withNextSequence();
            writeExact(next);
            return next;
        });
    }

    /**
     * Serializes a complete catalog transaction across all store instances and processes for the
     * same server root. The JVM monitor prevents overlapping file locks in one process. The
     * thread-local marker supports nested registry calls while retaining no state after the outer
     * transaction ends; it does not cache catalog data or own a background thread.
     */
    <T> T withTransaction(final Supplier<T> operation) {
        final Supplier<T> action = Objects.requireNonNull(operation, "operation");
        final Path activeRoot = ACTIVE_TRANSACTION_ROOT.get();
        if (activeRoot != null) {
            if (!activeRoot.equals(catalogDirectory)) {
                throw new IllegalStateException("Nested catalog transactions must use the same server root.");
            }
            return action.get();
        }
        JVM_TRANSACTION_LOCK.lock();
        try {
            try {
                Files.createDirectories(catalogDirectory);
                try (FileChannel channel = FileChannel.open(
                        catalogDirectory.resolve(CATALOG_LOCK_FILE),
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                        FileLock lock = channel.lock()) {
                    if (!lock.isValid()) {
                        throw new ServerCatalogFormatException("Catalog transaction lock is invalid.");
                    }
                    ACTIVE_TRANSACTION_ROOT.set(catalogDirectory);
                    try {
                        return action.get();
                    } finally {
                        ACTIVE_TRANSACTION_ROOT.remove();
                    }
                }
            } catch (final IOException exception) {
                throw new UncheckedIOException("Failed to lock catalog transaction.", exception);
            }
        } finally {
            JVM_TRANSACTION_LOCK.unlock();
        }
    }

    private void writeExact(final ServerCatalog catalog) {
        validateServerRootPaths(catalog);
        final String encoded = codec.encode(catalog);
        final byte[] bytes = encoded.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_CATALOG_BYTES) {
            throw new ServerCatalogFormatException("Catalog output exceeds the maximum size.");
        }
        final ServerCatalog decoded = codec.decode(encoded);
        if (!catalog.equals(decoded)) {
            throw new ServerCatalogFormatException("Catalog serialization failed validation.");
        }
        try {
            Files.createDirectories(catalogDirectory);
            final Path tempFile = catalogDirectory.resolve("catalog-" + UUID.randomUUID() + ".tmp");
            writeAndForce(tempFile, bytes);
            try {
                Files.move(
                        tempFile,
                        catalogFile,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                try {
                    directorySync.force(catalogDirectory);
                } catch (final IOException exception) {
                    final ServerCatalog observed = load();
                    if (!catalog.equals(observed)) {
                        throw new ServerCatalogFormatException(
                                "Catalog publication could not be reconciled after directory sync failure.",
                                exception);
                    }
                    throw new UncheckedIOException(
                            "Catalog publication is visible but directory sync failed; reload before retry.",
                            exception);
                }
            } catch (final AtomicMoveNotSupportedException exception) {
                Files.deleteIfExists(tempFile);
                throw new UncheckedIOException("Atomic catalog replacement is not supported.", exception);
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to write catalog file.", exception);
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
                throw new IOException("Catalog short write.");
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
                throw new IOException("Catalog write made no progress.");
            }
        }
    }

    private static void forceDirectory(final Path directory) throws IOException {
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        }
    }

    @FunctionalInterface
    interface DirectorySync {
        void force(Path directory) throws IOException;
    }

    private void validateServerRootPaths(final ServerCatalog catalog) {
        for (final CatalogIndexRecord indexRecord : catalog.indexes()) {
            CatalogValidation.validateRelativeStoragePath(indexRecord.relativeStoragePath(), serverRoot);
        }
    }
}
