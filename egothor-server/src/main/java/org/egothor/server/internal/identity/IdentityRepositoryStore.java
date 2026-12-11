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

package org.egothor.server.internal.identity;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Atomic file store for {@code <serverRoot>/security/identity.json}.
 *
 * <p>The store serializes mutations within one JVM instance for each normalized identity file path.
 * T6a does not provide cross-process, cluster, or full power-loss durability coordination; it
 * requires atomic namespace replacement and checksum validation for local/development metadata
 * publication.</p>
 */
final class IdentityRepositoryStore {

    private static final String SECURITY_DIRECTORY = "security";
    private static final String IDENTITY_FILE = "identity.json";
    private static final ConcurrentMap<Path, ReentrantLock> MUTATION_LOCKS = new ConcurrentHashMap<>();

    private final Path serverRoot;
    private final Path securityDirectory;
    private final Path identityFile;
    private final IdentityRepositoryCodec codec;
    private final ReentrantLock mutationLock;
    private final long maximumRepositoryFileBytes;

    IdentityRepositoryStore(final Path serverRoot) {
        this(serverRoot, IdentityValidation.MAX_REPOSITORY_FILE_BYTES);
    }

    IdentityRepositoryStore(final Path serverRoot, final long maximumRepositoryFileBytes) {
        if (maximumRepositoryFileBytes <= 0L) {
            throw new IllegalArgumentException("maximumRepositoryFileBytes must be positive.");
        }
        this.serverRoot = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        this.securityDirectory = this.serverRoot.resolve(SECURITY_DIRECTORY).normalize();
        this.identityFile = securityDirectory.resolve(IDENTITY_FILE).normalize();
        this.codec = new IdentityRepositoryCodec();
        /*
         * The process-lifetime registry is intentionally keyed by identity file path so independent
         * repository objects in the same server process share stale-write protection. T6a does not
         * attempt cross-process locking.
         */
        this.mutationLock = MUTATION_LOCKS.computeIfAbsent(this.identityFile, ignored -> new ReentrantLock());
        this.maximumRepositoryFileBytes = maximumRepositoryFileBytes;
    }

    Path identityFile() {
        return identityFile;
    }

    IdentityRepositorySnapshot initializeIfAbsent() {
        mutationLock.lock();
        try {
            if (Files.isRegularFile(identityFile)) {
                return load();
            }
            final IdentityRepositorySnapshot snapshot = IdentityRepositorySnapshot.createEmpty();
            writeExact(snapshot);
            return snapshot;
        } finally {
            mutationLock.unlock();
        }
    }

    IdentityRepositorySnapshot load() {
        if (!Files.isRegularFile(identityFile)) {
            throw new IdentityRepositoryFormatException("Identity repository file is missing.");
        }
        final String content;
        try {
            final long size = Files.size(identityFile);
            if (size > maximumRepositoryFileBytes) {
                throw new IdentityRepositoryFormatException(
                        "Identity repository file exceeds the maximum supported size.");
            }
            content = Files.readString(identityFile, StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read identity repository file.", exception);
        }
        return codec.decode(content);
    }

    IdentityRepositorySnapshot store(final IdentityRepositorySnapshot snapshot) {
        final IdentityRepositorySnapshot proposed = Objects.requireNonNull(snapshot, "snapshot");
        mutationLock.lock();
        try {
            final IdentityRepositorySnapshot active = load();
            if (!active.repositoryId().equals(proposed.repositoryId()) || active.sequence() != proposed.sequence()) {
                throw new IdentityRepositoryFormatException(
                        "Identity repository rejected stale sequence or incompatible snapshot.");
            }
            final IdentityRepositorySnapshot next = proposed.withNextSequence();
            writeExact(next);
            return next;
        } finally {
            mutationLock.unlock();
        }
    }

    private void writeExact(final IdentityRepositorySnapshot snapshot) {
        final String encoded = codec.encode(snapshot);
        final byte[] encodedBytes = encodeUtf8Strict(encoded);
        if (encodedBytes.length > maximumRepositoryFileBytes) {
            throw new IdentityRepositoryFormatException(
                    "Identity repository encoded snapshot exceeds the maximum supported size.");
        }
        final IdentityRepositorySnapshot decoded = codec.decode(encoded);
        if (!snapshot.equals(decoded)) {
            throw new IdentityRepositoryFormatException("Identity repository serialization failed validation.");
        }
        Path tempFile = null;
        try {
            Files.createDirectories(securityDirectory);
            tempFile = securityDirectory.resolve("identity-" + UUID.randomUUID() + ".tmp");
            Files.write(tempFile, encodedBytes);
            try {
                Files.move(
                        tempFile,
                        identityFile,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (final AtomicMoveNotSupportedException exception) {
                deleteTemporaryFile(tempFile, exception);
                throw new UncheckedIOException("Atomic identity repository replacement is not supported.", exception);
            }
        } catch (final IOException exception) {
            deleteTemporaryFile(tempFile, exception);
            throw new UncheckedIOException("Failed to write identity repository file.", exception);
        }
    }

    private static byte[] encodeUtf8Strict(final String text) {
        final ByteBuffer encoded;
        try {
            encoded = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(text));
        } catch (final CharacterCodingException exception) {
            throw new IdentityRepositoryFormatException(
                    "Identity repository encoded snapshot contains invalid Unicode scalar values.",
                    exception);
        }
        final byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        return bytes;
    }

    private static void deleteTemporaryFile(final Path tempFile, final IOException publicationException) {
        if (tempFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempFile);
        } catch (final IOException exception) {
            publicationException.addSuppressed(exception);
        }
    }
}
