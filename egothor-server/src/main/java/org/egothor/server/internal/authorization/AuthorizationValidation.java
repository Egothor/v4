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

package org.egothor.server.internal.authorization;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;

/**
 * Validation helpers for internal T7 authorization metadata and requests.
 */
final class AuthorizationValidation {

    static final int MAX_LIST_VALUES = 256;
    private static final int MAX_IDENTIFIER_LENGTH = 128;

    private AuthorizationValidation() {
        throw new AssertionError("No instances of AuthorizationValidation are allowed.");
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
                throw new ServerCatalogFormatException(
                        fieldName + " may contain only lowercase letters, digits, and hyphen.");
            }
        }
        return text;
    }

    static String validateReference(final String value, final String fieldName) {
        return requireBoundedText(value, fieldName, MAX_IDENTIFIER_LENGTH);
    }

    static String validateOptionalReference(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        return validateReference(value, fieldName);
    }

    static String validateRequestId(final String value) {
        if (value == null) {
            return null;
        }
        return requireBoundedText(value, "requestId", 128);
    }

    static int validateNonNegativeInt(final int value, final String fieldName) {
        if (value < 0) {
            throw new ServerCatalogFormatException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static List<String> validateSortedReferences(
            final List<String> values,
            final String fieldName,
            final boolean allowEmpty) {
        Objects.requireNonNull(values, fieldName);
        if (!allowEmpty && values.isEmpty()) {
            throw new ServerCatalogFormatException(fieldName + " must not be empty.");
        }
        if (values.size() > MAX_LIST_VALUES) {
            throw new ServerCatalogFormatException(fieldName + " exceeds the maximum supported count.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateReference(value, fieldName));
        }
        Collections.sort(copy);
        rejectSortedDuplicate(copy, fieldName);
        return List.copyOf(copy);
    }

    static List<String> validateOrderedReferences(
            final List<String> values,
            final String fieldName,
            final boolean allowEmpty) {
        Objects.requireNonNull(values, fieldName);
        if (!allowEmpty && values.isEmpty()) {
            throw new ServerCatalogFormatException(fieldName + " must not be empty.");
        }
        if (values.size() > MAX_LIST_VALUES) {
            throw new ServerCatalogFormatException(fieldName + " exceeds the maximum supported count.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateReference(value, fieldName));
        }
        return List.copyOf(copy);
    }

    static <E extends Enum<E>> List<E> validateSortedEnums(
            final List<E> values,
            final String fieldName,
            final boolean allowEmpty) {
        Objects.requireNonNull(values, fieldName);
        if (!allowEmpty && values.isEmpty()) {
            throw new ServerCatalogFormatException(fieldName + " must not be empty.");
        }
        if (values.size() > MAX_LIST_VALUES) {
            throw new ServerCatalogFormatException(fieldName + " exceeds the maximum supported count.");
        }
        final ArrayList<E> copy = new ArrayList<>(values);
        copy.sort((left, right) -> left.name().compareTo(right.name()));
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1) == copy.get(index)) {
                throw new ServerCatalogFormatException(fieldName + " contains a duplicate value.");
            }
        }
        return List.copyOf(copy);
    }

    static Map<String, String> validateConflictAssignments(final Map<String, String> values) {
        Objects.requireNonNull(values, "activeAssignments");
        if (values.size() > MAX_LIST_VALUES) {
            throw new ServerCatalogFormatException("activeAssignments exceeds the maximum supported count.");
        }
        final TreeMap<String, String> copy = new TreeMap<>();
        for (final Map.Entry<String, String> entry : values.entrySet()) {
            final String conflictClass = validateReference(entry.getKey(), "conflictClass");
            final String conflictGroup = validateReference(entry.getValue(), "conflictGroup");
            copy.put(conflictClass, conflictGroup);
        }
        return Map.copyOf(copy);
    }

    static Instant validateInstant(final Instant value, final String fieldName) {
        return Objects.requireNonNull(value, fieldName);
    }

    private static String requireBoundedText(final String value, final String fieldName, final int maxLength) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new ServerCatalogFormatException(fieldName + " must not be blank.");
        }
        if (text.length() > maxLength) {
            throw new ServerCatalogFormatException(fieldName + " exceeds the maximum length.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new ServerCatalogFormatException(fieldName + " must not contain control characters.");
            }
        }
        return text;
    }

    private static void rejectSortedDuplicate(final List<String> values, final String fieldName) {
        for (int index = 1; index < values.size(); index++) {
            if (values.get(index - 1).equals(values.get(index))) {
                throw new ServerCatalogFormatException(fieldName + " contains a duplicate value.");
            }
        }
    }
}
