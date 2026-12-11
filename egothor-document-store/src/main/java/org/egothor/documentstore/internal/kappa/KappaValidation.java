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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Validation helpers for the internal Kappa document-store model.
 */
final class KappaValidation {

    static final int MAX_IDENTIFIER_LENGTH = 96;
    static final int MAX_REFERENCE_LENGTH = 128;

    private KappaValidation() {
        throw new AssertionError("No instances of KappaValidation are allowed.");
    }

    static String validateIdentifier(final String value, final String fieldName, final String requiredPrefix) {
        final String text = requireBoundedText(value, fieldName, MAX_IDENTIFIER_LENGTH);
        if (!text.startsWith(requiredPrefix)) {
            throw new IllegalArgumentException(fieldName + " must use the required Kappa identifier prefix.");
        }
        if (text.length() == requiredPrefix.length()) {
            throw new IllegalArgumentException(fieldName + " must include an identifier body.");
        }
        validateMachineToken(text, fieldName, requiredPrefix.length());
        return text;
    }

    static String validateReference(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, MAX_REFERENCE_LENGTH);
        validateMachineToken(text, fieldName, 0);
        return text;
    }

    static List<String> validateSortedReferenceSet(
            final List<String> values,
            final String fieldName,
            final boolean allowEmpty) {
        Objects.requireNonNull(values, fieldName);
        if (!allowEmpty && values.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be empty.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateReference(value, fieldName));
        }
        Collections.sort(copy);
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).equals(copy.get(index))) {
                throw new IllegalArgumentException(fieldName + " contains a duplicate value.");
            }
        }
        return List.copyOf(copy);
    }

    static int validateNonNegativeInt(final int value, final String fieldName) {
        if (value < 0) {
            throw new IllegalArgumentException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static long validateNonNegativeLong(final long value, final String fieldName) {
        if (value < 0L) {
            throw new IllegalArgumentException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static void validateExtent(final long offset, final long length, final String fieldName) {
        if (length > Long.MAX_VALUE - offset) {
            throw new IllegalArgumentException(fieldName + " must not overflow signed 64-bit byte bounds.");
        }
    }

    static Path validateOperatorRoot(final Path root) {
        Objects.requireNonNull(root, "root");
        if (!root.isAbsolute()) {
            throw new IllegalArgumentException("root must be an absolute operator-configured path.");
        }
        final Path normalized = root.normalize();
        if (normalized.getNameCount() == 0) {
            throw new IllegalArgumentException("root must not resolve to the filesystem root.");
        }
        return normalized;
    }

    static Path validateOwnedRelativePath(final Path relativePath, final String fieldName) {
        Objects.requireNonNull(relativePath, fieldName);
        if (relativePath.isAbsolute() || relativePath.getNameCount() == 0) {
            throw new IllegalArgumentException(fieldName + " must be a non-empty relative path.");
        }
        validateRelativeSegments(relativePath, fieldName);
        final Path normalized;
        try {
            normalized = relativePath.normalize();
        } catch (final InvalidPathException exception) {
            throw new IllegalArgumentException(fieldName + " must be a valid lexical path.", exception);
        }
        if (normalized.isAbsolute() || normalized.getNameCount() == 0) {
            throw new IllegalArgumentException(fieldName + " must be a non-empty relative path.");
        }
        validateRelativeSegments(normalized, fieldName);
        return normalized;
    }

    private static String requireBoundedText(final String value, final String fieldName, final int maxLength) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
        if (text.length() > maxLength) {
            throw new IllegalArgumentException(fieldName + " exceeds the maximum length.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new IllegalArgumentException(fieldName + " must not contain control characters.");
            }
        }
        return text;
    }

    private static void validateMachineToken(final String value, final String fieldName, final int startIndex) {
        char previous = 0;
        for (int index = startIndex; index < value.length(); index++) {
            final char character = value.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new IllegalArgumentException(
                        fieldName + " may contain only lowercase letters, digits, and hyphen.");
            }
            if (character == '-' && previous == '-') {
                throw new IllegalArgumentException(fieldName + " must not contain consecutive hyphens.");
            }
            previous = character;
        }
        final char last = value.charAt(value.length() - 1);
        if (last == '-') {
            throw new IllegalArgumentException(fieldName + " must not end with a hyphen.");
        }
    }

    private static void validateRelativeSegments(final Path path, final String fieldName) {
        for (int index = 0; index < path.getNameCount(); index++) {
            final String segment = path.getName(index).toString();
            if (".".equals(segment) || "..".equals(segment) || segment.isBlank()) {
                throw new IllegalArgumentException(fieldName + " must not contain traversal segments.");
            }
        }
    }
}
