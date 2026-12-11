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

package org.egothor.server.internal.secrets;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;

/**
 * T14 monitored-directory key import service.
 *
 * <p>The service accepts a filename-only request, validates it against the configured monitored
 * directory, reads the source file into caller-owned wipeable memory, removes the source file from
 * the monitored directory, and only then invokes the target provider import operation. The service
 * uses {@link SecureDirectoryStream} when the active file-system provider exposes it. Providers that
 * do not expose a secure directory handle receive a controlled unsupported result rather than a
 * path-based import attempt.</p>
 *
 * <p>Raw key material is never returned, logged, or included in diagnostics by this class. The
 * temporary byte array used between channel reads and {@link WipeableSecret} ownership transfer is
 * overwritten on every path.</p>
 */
public final class MonitoredKeyImportService {

    private static final Set<PosixFilePermission> REQUIRED_FILE_PERMISSIONS = Set.of(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE);
    private static final Set<PosixFilePermission> FORBIDDEN_FILE_PERMISSIONS = Set.of(
            PosixFilePermission.GROUP_READ,
            PosixFilePermission.GROUP_WRITE,
            PosixFilePermission.GROUP_EXECUTE,
            PosixFilePermission.OTHERS_READ,
            PosixFilePermission.OTHERS_WRITE,
            PosixFilePermission.OTHERS_EXECUTE);
    private static final Set<PosixFilePermission> FORBIDDEN_DIRECTORY_PERMISSIONS = Set.of(
            PosixFilePermission.GROUP_WRITE,
            PosixFilePermission.OTHERS_WRITE);

    private final Path importDirectory;
    private final long maxImportBytes;

    /**
     * Creates a monitored import service.
     *
     * @param importDirectory monitored import directory
     * @param maxImportBytes maximum accepted file size in bytes
     */
    public MonitoredKeyImportService(final Path importDirectory, final long maxImportBytes) {
        this.importDirectory = Objects.requireNonNull(importDirectory, "importDirectory")
                .toAbsolutePath()
                .normalize();
        if (maxImportBytes <= 0L || maxImportBytes > Integer.MAX_VALUE) {
            throw new SecretProviderException("maxImportBytes must be positive and fit in a Java byte array.");
        }
        this.maxImportBytes = maxImportBytes;
    }

    /**
     * Imports one filename-only key file into provider ownership.
     *
     * @param filename filename-only request value
     * @param provider target provider
     * @param keyReferenceId non-secret key-reference id
     * @param algorithmId non-secret algorithm id
     * @return safe import result
     */
    public MonitoredKeyImportResult importFile(
            final String filename,
            final SecretProvider provider,
            final String keyReferenceId,
            final String algorithmId) {
        final String safeFilename = validateFilename(filename);
        final SecretProvider targetProvider = Objects.requireNonNull(provider, "provider");
        final String safeKeyReferenceId = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        final String safeAlgorithmId = SecretValidation.requireBoundedText(algorithmId, "algorithmId", 64);
        final Path relativeFile = Path.of(safeFilename);
        final MonitoredKeyImportDiagnostic directoryDiagnostic = validateImportDirectory();
        if (directoryDiagnostic != MonitoredKeyImportDiagnostic.SUCCESS) {
            return rejected(safeFilename, directoryDiagnostic);
        }
        final Path resolved = importDirectory.resolve(relativeFile).normalize();
        if (!resolved.startsWith(importDirectory)) {
            return rejected(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_OUTSIDE_IMPORT_DIRECTORY);
        }
        try (DirectoryStream<Path> directoryStream = Files.newDirectoryStream(importDirectory)) {
            if (!(directoryStream instanceof SecureDirectoryStream<?>)) {
                return unsupported(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED);
            }
            final SecureDirectoryStream<Path> secureDirectoryStream = secureDirectoryStream(directoryStream);
            return importFromSecureDirectory(
                    secureDirectoryStream,
                    relativeFile,
                    safeFilename,
                    targetProvider,
                    safeKeyReferenceId,
                    safeAlgorithmId);
        } catch (final IOException | SecurityException exception) {
            return rejected(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED);
        }
    }

    @SuppressWarnings("unchecked")
    private static SecureDirectoryStream<Path> secureDirectoryStream(final DirectoryStream<Path> directoryStream) {
        return (SecureDirectoryStream<Path>) directoryStream;
    }

    private MonitoredKeyImportResult importFromSecureDirectory(
            final SecureDirectoryStream<Path> directoryStream,
            final Path relativeFile,
            final String safeFilename,
            final SecretProvider provider,
            final String keyReferenceId,
            final String algorithmId) {
        final PosixFileAttributes directoryAttributes = readDirectoryPosixAttributes();
        if (directoryAttributes == null) {
            return rejected(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED);
        }
        final PosixFileAttributeView fileView = directoryStream.getFileAttributeView(
                relativeFile,
                PosixFileAttributeView.class,
                LinkOption.NOFOLLOW_LINKS);
        if (fileView == null) {
            return rejected(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED);
        }
        final PosixFileAttributes fileAttributes;
        try {
            fileAttributes = fileView.readAttributes();
        } catch (final IOException | SecurityException exception) {
            return rejected(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_NOT_REGULAR);
        }
        final MonitoredKeyImportDiagnostic fileDiagnostic =
                validateFileAttributes(directoryAttributes, fileAttributes);
        if (fileDiagnostic != MonitoredKeyImportDiagnostic.SUCCESS) {
            return rejected(safeFilename, fileDiagnostic);
        }
        final LoadedImportFile loadedFile = readFile(directoryStream, relativeFile, fileAttributes.size());
        if (loadedFile.diagnostic() != MonitoredKeyImportDiagnostic.SUCCESS) {
            return rejected(safeFilename, loadedFile.diagnostic());
        }
        final byte[] loaded = loadedFile.bytes();
        try (WipeableSecret secret = WipeableSecret.copyOf(loaded)) {
            Arrays.fill(loaded, (byte) 0);
            try {
                directoryStream.deleteFile(relativeFile);
            } catch (final IOException | SecurityException exception) {
                return failed(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_DELETE_FAILED, null);
            }
            return importAfterDelete(provider, keyReferenceId, algorithmId, secret, safeFilename);
        } catch (final SecretProviderException exception) {
            Arrays.fill(loaded, (byte) 0);
            return rejected(safeFilename, MonitoredKeyImportDiagnostic.IMPORT_FILE_EMPTY);
        } finally {
            Arrays.fill(loaded, (byte) 0);
        }
    }

    private MonitoredKeyImportResult importAfterDelete(
            final SecretProvider provider,
            final String keyReferenceId,
            final String algorithmId,
            final WipeableSecret secret,
            final String safeFilename) {
        try {
            final SecretLifecycleResult result = provider.importSecret(keyReferenceId, algorithmId, secret);
            if (result.status() == SecretLifecycleStatus.SUCCESS) {
                return new MonitoredKeyImportResult(
                        MonitoredKeyImportStatus.SUCCESS,
                        MonitoredKeyImportDiagnostic.SUCCESS,
                        safeFilename,
                        result);
            }
            if (result.status() == SecretLifecycleStatus.UNSUPPORTED) {
                return new MonitoredKeyImportResult(
                        MonitoredKeyImportStatus.UNSUPPORTED,
                        MonitoredKeyImportDiagnostic.PROVIDER_IMPORT_UNSUPPORTED,
                        safeFilename,
                        result);
            }
            return failed(safeFilename, MonitoredKeyImportDiagnostic.PROVIDER_IMPORT_FAILED, result);
        } catch (final SecretProviderException | IllegalArgumentException exception) {
            return failed(safeFilename, MonitoredKeyImportDiagnostic.PROVIDER_IMPORT_FAILED, null);
        }
    }

    private LoadedImportFile readFile(
            final SecureDirectoryStream<Path> directoryStream,
            final Path relativeFile,
            final long expectedSize) {
        final byte[] bytes = new byte[(int) expectedSize];
        try (SeekableByteChannel channel = directoryStream.newByteChannel(
                relativeFile,
                Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
            final ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                final int read = channel.read(buffer);
                if (read < 0) {
                    break;
                }
            }
            if (buffer.hasRemaining()) {
                return new LoadedImportFile(
                        MonitoredKeyImportDiagnostic.SUCCESS,
                        Arrays.copyOf(bytes, buffer.position()));
            }
            final ByteBuffer probe = ByteBuffer.allocate(1);
            if (channel.read(probe) > 0) {
                Arrays.fill(bytes, (byte) 0);
                return new LoadedImportFile(
                        MonitoredKeyImportDiagnostic.IMPORT_FILE_TOO_LARGE,
                        new byte[0]);
            }
            return new LoadedImportFile(MonitoredKeyImportDiagnostic.SUCCESS, bytes);
        } catch (final IOException | SecurityException exception) {
            Arrays.fill(bytes, (byte) 0);
            return new LoadedImportFile(
                    MonitoredKeyImportDiagnostic.IMPORT_FILE_NOT_REGULAR,
                    new byte[0]);
        }
    }

    private record LoadedImportFile(MonitoredKeyImportDiagnostic diagnostic, byte[] bytes) {

        private LoadedImportFile {
            diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
            bytes = Objects.requireNonNull(bytes, "bytes");
        }
    }

    private MonitoredKeyImportDiagnostic validateFileAttributes(
            final PosixFileAttributes directoryAttributes,
            final PosixFileAttributes fileAttributes) {
        if (fileAttributes.isSymbolicLink()) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_SYMLINK_REJECTED;
        }
        if (!fileAttributes.isRegularFile()) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_NOT_REGULAR;
        }
        if (fileAttributes.size() <= 0L) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_EMPTY;
        }
        if (fileAttributes.size() > maxImportBytes || fileAttributes.size() > Integer.MAX_VALUE) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_TOO_LARGE;
        }
        if (!fileAttributes.owner().equals(directoryAttributes.owner())
                || !fileAttributes.group().equals(directoryAttributes.group())) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_OWNER_REJECTED;
        }
        if (!fileAttributes.permissions().containsAll(REQUIRED_FILE_PERMISSIONS)
                || containsAny(fileAttributes.permissions(), FORBIDDEN_FILE_PERMISSIONS)
                || containsAny(directoryAttributes.permissions(), FORBIDDEN_DIRECTORY_PERMISSIONS)) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_PERMISSION_REJECTED;
        }
        return MonitoredKeyImportDiagnostic.SUCCESS;
    }

    private MonitoredKeyImportDiagnostic validateImportDirectory() {
        final BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(importDirectory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (final IOException | SecurityException exception) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED;
        }
        if (attributes.isSymbolicLink()) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_SYMLINK_REJECTED;
        }
        if (!attributes.isDirectory()) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_NOT_REGULAR;
        }
        if (readDirectoryPosixAttributes() == null) {
            return MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED;
        }
        return MonitoredKeyImportDiagnostic.SUCCESS;
    }

    private PosixFileAttributes readDirectoryPosixAttributes() {
        final PosixFileAttributeView view =
                Files.getFileAttributeView(importDirectory, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            return null;
        }
        try {
            return view.readAttributes();
        } catch (final IOException | SecurityException exception) {
            return null;
        }
    }

    private static MonitoredKeyImportResult rejected(
            final String safeFilename,
            final MonitoredKeyImportDiagnostic diagnostic) {
        return new MonitoredKeyImportResult(MonitoredKeyImportStatus.REJECTED, diagnostic, safeFilename, null);
    }

    private static MonitoredKeyImportResult unsupported(
            final String safeFilename,
            final MonitoredKeyImportDiagnostic diagnostic) {
        return new MonitoredKeyImportResult(MonitoredKeyImportStatus.UNSUPPORTED, diagnostic, safeFilename, null);
    }

    private static MonitoredKeyImportResult failed(
            final String safeFilename,
            final MonitoredKeyImportDiagnostic diagnostic,
            final SecretLifecycleResult lifecycleResult) {
        return new MonitoredKeyImportResult(MonitoredKeyImportStatus.FAILED, diagnostic, safeFilename, lifecycleResult);
    }

    private static boolean containsAny(
            final Set<PosixFilePermission> actual,
            final Set<PosixFilePermission> forbidden) {
        for (final PosixFilePermission permission : forbidden) {
            if (actual.contains(permission)) {
                return true;
            }
        }
        return false;
    }

    private static String validateFilename(final String filename) {
        final String value = SecretValidation.requireBoundedText(filename, "filename", 128);
        final Path path = Path.of(value);
        if (path.isAbsolute()
                || path.getNameCount() != 1
                || ".".equals(value)
                || "..".equals(value)
                || value.contains("..")
                || value.indexOf('/') >= 0
                || value.indexOf('\\') >= 0) {
            throw new SecretProviderException("Import request must contain a safe filename only.");
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean upper = character >= 'A' && character <= 'Z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !upper && !digit && character != '-' && character != '_' && character != '.') {
                throw new SecretProviderException("Import filename contains unsupported characters.");
            }
        }
        return value;
    }
}
