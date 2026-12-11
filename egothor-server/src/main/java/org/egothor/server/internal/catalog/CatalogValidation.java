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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Validation helpers for the T4 catalog model.
 */
final class CatalogValidation {

    private static final int MAX_IDENTIFIER_LENGTH = 128;
    private static final int MAX_DISPLAY_NAME_LENGTH = 256;
    private static final int MAX_PATH_LENGTH = 256;

    private CatalogValidation() {
        throw new AssertionError("No instances of CatalogValidation are allowed.");
    }

    static String validateServerId(final String serverId) {
        final String value = requireBoundedText(serverId, "serverId", MAX_IDENTIFIER_LENGTH);
        if (!value.startsWith("srv-")) {
            throw new ServerCatalogFormatException("Catalog serverId must use the srv- UUID prefix.");
        }
        try {
            UUID.fromString(value.substring(4));
        } catch (final IllegalArgumentException exception) {
            throw new ServerCatalogFormatException("Catalog serverId must contain a canonical UUID.", exception);
        }
        return value;
    }

    static String newServerId() {
        return "srv-" + UUID.randomUUID();
    }

    static String validateMachineId(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, 64);
        if (text.length() < 3) {
            throw new ServerCatalogFormatException(fieldName + " must contain at least three characters.");
        }
        final char first = text.charAt(0);
        if (first < 'a' || first > 'z') {
            throw new ServerCatalogFormatException(fieldName + " must start with a lowercase letter.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new ServerCatalogFormatException(fieldName
                        + " may contain only lowercase letters, digits, and hyphen.");
            }
        }
        return text;
    }

    static String validateDisplayName(final String value, final String fieldName) {
        return requireBoundedText(value, fieldName, MAX_DISPLAY_NAME_LENGTH);
    }

    static String validateReference(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, MAX_IDENTIFIER_LENGTH);
        rejectSecretMaterial(text, fieldName);
        return text;
    }

    static String validateLevel(final String value, final String fieldName) {
        return requireBoundedText(value, fieldName, MAX_IDENTIFIER_LENGTH);
    }

    static int validateNonNegativeInt(final int value, final String fieldName) {
        if (value < 0) {
            throw new ServerCatalogFormatException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static long validateNonNegativeLong(final long value, final String fieldName) {
        if (value < 0L) {
            throw new ServerCatalogFormatException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static String validateRelativeStoragePath(final String value, final Path serverRoot) {
        final String text = requireBoundedText(value, "relativeStoragePath", MAX_PATH_LENGTH);
        if (text.startsWith("/") || text.startsWith("\\") || text.contains("\\") || text.contains(":")) {
            throw new ServerCatalogFormatException("relativeStoragePath must be a server-root-relative path.");
        }
        final Path relativePath;
        try {
            relativePath = Path.of(text);
        } catch (final InvalidPathException exception) {
            throw new ServerCatalogFormatException("relativeStoragePath is not a valid lexical path.", exception);
        }
        if (relativePath.isAbsolute() || relativePath.getNameCount() == 0) {
            throw new ServerCatalogFormatException("relativeStoragePath must be a non-empty relative path.");
        }
        for (int index = 0; index < relativePath.getNameCount(); index++) {
            final String segment = relativePath.getName(index).toString();
            if ("..".equals(segment) || ".".equals(segment) || segment.isBlank()) {
                throw new ServerCatalogFormatException("relativeStoragePath must not contain traversal segments.");
            }
        }
        if (serverRoot != null) {
            final Path normalizedRoot = serverRoot.toAbsolutePath().normalize();
            final Path normalizedTarget = normalizedRoot.resolve(relativePath).normalize();
            if (!normalizedTarget.startsWith(normalizedRoot)) {
                throw new ServerCatalogFormatException("relativeStoragePath must not escape server.root.");
            }
        }
        return text;
    }

    static List<String> validateSortedReferenceSet(
            final List<String> values,
            final String fieldName,
            final boolean allowEmpty) {
        Objects.requireNonNull(values, fieldName);
        if (!allowEmpty && values.isEmpty()) {
            throw new ServerCatalogFormatException(fieldName + " must not be empty.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateReference(value, fieldName));
        }
        Collections.sort(copy);
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).equals(copy.get(index))) {
                throw new ServerCatalogFormatException(fieldName + " contains a duplicate value.");
            }
        }
        return List.copyOf(copy);
    }

    static String requireBoundedText(final String value, final String fieldName, final int maxLength) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new ServerCatalogFormatException(fieldName + " must not be blank.");
        }
        if (text.length() > maxLength) {
            throw new ServerCatalogFormatException(fieldName + " exceeds the maximum length.");
        }
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            if (Character.isISOControl(character)) {
                throw new ServerCatalogFormatException(fieldName + " must not contain control characters.");
            }
        }
        return text;
    }

    static void rejectSecretMaterial(final String value, final String fieldName) {
        final String lower = value.toLowerCase(Locale.ROOT);
        if (lower.startsWith("secret:")
                || lower.startsWith("literal:")
                || lower.startsWith("raw:")
                || lower.startsWith("base64:")
                || lower.startsWith("hex:")
                || lower.contains("password")
                || lower.contains("private key")
                || lower.contains("-----begin")) {
            throw new ServerCatalogFormatException(fieldName + " must not contain raw secret material.");
        }
    }
}
