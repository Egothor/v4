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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Validation helpers for T10 index-local configuration.
 */
final class IndexValidation {

    static final int MAX_INDEX_CONFIG_BYTES = 1_048_576;
    static final int MAX_FIELD_COUNT = 128;
    static final int MAX_FIELD_NAME_LENGTH = 96;
    static final int MAX_PIPELINE_SNAPSHOT_COUNT = 64;
    static final int MAX_REFERENCE_LENGTH = 128;

    private IndexValidation() {
        throw new AssertionError("No instances of IndexValidation are allowed.");
    }

    static String validateIndexId(final String value) {
        final String text = validateMachineId(value, "indexId");
        if (!text.startsWith("idx-")) {
            throw new IndexLifecycleException("indexId must use the idx- prefix.");
        }
        return text;
    }

    static String validateMachineId(final String value, final String fieldName) {
        final String text = validateText(value, fieldName, 64, false);
        if (text.length() < 3) {
            throw new IndexLifecycleException(fieldName + " must contain at least three characters.");
        }
        final char first = text.charAt(0);
        if (first < 'a' || first > 'z') {
            throw new IndexLifecycleException(fieldName + " must start with a lowercase letter.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new IndexLifecycleException(fieldName + " contains unsupported identifier characters.");
            }
        }
        return text;
    }

    static String validateReference(final String value, final String fieldName) {
        return validateText(value, fieldName, MAX_REFERENCE_LENGTH, false);
    }

    static String validateOptionalReference(final String value, final String fieldName) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return validateReference(value, fieldName);
    }

    static String validateFieldName(final String value) {
        final String text = validateText(value, "fieldName", MAX_FIELD_NAME_LENGTH, false);
        if (text.contains("/") || text.contains("\\") || text.contains(":")) {
            throw new IndexLifecycleException("fieldName must not contain path separator characters.");
        }
        return text;
    }

    static String validateText(
            final String value,
            final String fieldName,
            final int maxLength,
            final boolean allowEmpty) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (!allowEmpty && text.isEmpty()) {
            throw new IndexLifecycleException(fieldName + " must not be blank.");
        }
        if (text.length() > maxLength) {
            throw new IndexLifecycleException(fieldName + " exceeds the maximum length.");
        }
        int index = 0;
        while (index < text.length()) {
            final char current = text.charAt(index);
            if (Character.isHighSurrogate(current)) {
                if (index + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) {
                    throw new IndexLifecycleException(fieldName + " contains invalid Unicode scalar value.");
                }
                index += 2;
            } else if (Character.isLowSurrogate(current)) {
                throw new IndexLifecycleException(fieldName + " contains invalid Unicode scalar value.");
            } else {
                if (Character.isISOControl(current)) {
                    throw new IndexLifecycleException(fieldName + " must not contain control characters.");
                }
                index++;
            }
        }
        return text;
    }

    static String validateRelativeStoragePath(final String value, final Path serverRoot) {
        final String text = validateText(value, "relativeStoragePath", 256, false);
        if (text.startsWith("/") || text.startsWith("\\") || text.contains("\\") || text.contains(":")) {
            throw new IndexLifecycleException("relativeStoragePath must be server-root-relative.");
        }
        final Path relative;
        try {
            relative = Path.of(text);
        } catch (final InvalidPathException exception) {
            throw new IndexLifecycleException("relativeStoragePath is invalid.", exception);
        }
        if (relative.isAbsolute() || relative.getNameCount() == 0) {
            throw new IndexLifecycleException("relativeStoragePath must be a non-empty relative path.");
        }
        for (int index = 0; index < relative.getNameCount(); index++) {
            final String segment = relative.getName(index).toString();
            if (".".equals(segment) || "..".equals(segment) || segment.isBlank()) {
                throw new IndexLifecycleException("relativeStoragePath must not contain traversal segments.");
            }
        }
        final Path root = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        if (!root.resolve(relative).normalize().startsWith(root)) {
            throw new IndexLifecycleException("relativeStoragePath must not escape server root.");
        }
        return text;
    }

    static int validatePositiveInt(final int value, final String fieldName) {
        if (value <= 0) {
            throw new IndexLifecycleException(fieldName + " must be positive.");
        }
        return value;
    }

    static long validateNonNegativeLong(final long value, final String fieldName) {
        if (value < 0L) {
            throw new IndexLifecycleException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static Instant validateInstant(final Instant value, final String fieldName) {
        return Objects.requireNonNull(value, fieldName);
    }

    static Set<IndexCapability> validateCapabilities(final Set<IndexCapability> values) {
        Objects.requireNonNull(values, "capabilities");
        return Set.copyOf(EnumSet.copyOf(values.isEmpty() ? EnumSet.noneOf(IndexCapability.class) : values));
    }

    static List<String> validateSortedReferences(final List<String> values, final String fieldName) {
        Objects.requireNonNull(values, fieldName);
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateReference(value, fieldName));
        }
        Collections.sort(copy);
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).equals(copy.get(index))) {
                throw new IndexLifecycleException(fieldName + " contains duplicate values.");
            }
        }
        return List.copyOf(copy);
    }

    static void rejectDuplicateFieldNames(final List<IndexFieldDescriptor> fields) {
        final TreeSet<String> names = new TreeSet<>();
        for (final IndexFieldDescriptor field : fields) {
            if (!names.add(field.fieldName())) {
                throw new IndexLifecycleException("Duplicate fieldName values are not allowed.");
            }
        }
    }
}
