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
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Plain local-file secret provider.
 *
 * <p>T5 supports plain local secret files with bounded size and redacted diagnostics. It does not
 * implement encrypted files, wrapped files, ZeroEcho files, path logging, or platform-specific
 * secrecy guarantees for filesystem caches and backups.</p>
 */
public final class LocalFileSecretProvider implements SecretProvider {

    /**
     * Maximum accepted local secret file size in bytes.
     */
    public static final long MAX_SECRET_FILE_BYTES = 8192L;

    /**
     * Creates a local file provider.
     */
    public LocalFileSecretProvider() {
    }

    @Override
    public KeyReferenceKind kind() {
        return KeyReferenceKind.LOCAL_FILE;
    }

    @Override
    public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
        if (reference.kind() != kind()) {
            return KeyAvailability.unavailable(
                    keyReferenceId,
                    reference,
                    KeyAvailabilityStatus.INVALID_REFERENCE,
                    KeyAvailabilityDiagnostic.PROVIDER_KIND_MISMATCH);
        }
        final Path path;
        try {
            path = Path.of(reference.payload());
        } catch (final IllegalArgumentException exception) {
            return KeyAvailability.unavailable(
                    keyReferenceId,
                    reference,
                    KeyAvailabilityStatus.INVALID_REFERENCE,
                    KeyAvailabilityDiagnostic.INVALID_REFERENCE);
        }
        try {
            if (!Files.isRegularFile(path)) {
                return KeyAvailability.unavailable(
                        keyReferenceId,
                        reference,
                        KeyAvailabilityStatus.UNAVAILABLE,
                        KeyAvailabilityDiagnostic.SECRET_UNAVAILABLE);
            }
            final byte[] bytes = readBounded(path);
            if (bytes.length > MAX_SECRET_FILE_BYTES) {
                return KeyAvailability.unavailable(
                        keyReferenceId,
                        reference,
                        KeyAvailabilityStatus.INVALID_REFERENCE,
                        KeyAvailabilityDiagnostic.LOCAL_FILE_OVERSIZED);
            }
            try {
                if (bytes.length == 0) {
                    return KeyAvailability.unavailable(
                            keyReferenceId,
                            reference,
                            KeyAvailabilityStatus.UNAVAILABLE,
                            KeyAvailabilityDiagnostic.LOCAL_FILE_EMPTY);
                }
                final byte[] trimmed = trimmedCopy(bytes);
                if (trimmed.length == 0) {
                    return KeyAvailability.unavailable(
                            keyReferenceId,
                            reference,
                            KeyAvailabilityStatus.UNAVAILABLE,
                            KeyAvailabilityDiagnostic.LOCAL_FILE_EMPTY);
                }
                try {
                    return KeyAvailability.available(keyReferenceId, reference, WipeableSecret.copyOf(trimmed));
                } finally {
                    Arrays.fill(trimmed, (byte) 0);
                }
            } finally {
                Arrays.fill(bytes, (byte) 0);
            }
        } catch (final IOException exception) {
            return KeyAvailability.unavailable(
                    keyReferenceId,
                    reference,
                    KeyAvailabilityStatus.UNAVAILABLE,
                    KeyAvailabilityDiagnostic.LOCAL_FILE_UNREADABLE);
        }
    }

    private static byte[] readBounded(final Path path) throws IOException {
        final byte[] buffer = new byte[Math.toIntExact(MAX_SECRET_FILE_BYTES) + 1];
        int total = 0;
        try (InputStream input = Files.newInputStream(path)) {
            while (total < buffer.length) {
                final int count = input.read(buffer, total, buffer.length - total);
                if (count < 0) {
                    break;
                }
                total += count;
            }
            return Arrays.copyOf(buffer, total);
        } finally {
            Arrays.fill(buffer, (byte) 0);
        }
    }

    private static byte[] trimmedCopy(final byte[] bytes) {
        int start = 0;
        int end = bytes.length;
        while (start < end && isAsciiWhitespace(bytes[start])) {
            start++;
        }
        while (end > start && isAsciiWhitespace(bytes[end - 1])) {
            end--;
        }
        if (end == start) {
            return new byte[0];
        }
        return Arrays.copyOfRange(bytes, start, end);
    }

    private static boolean isAsciiWhitespace(final byte value) {
        return value == ' ' || value == '\n' || value == '\r' || value == '\t';
    }
}
