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

package org.egothor.server.internal.pipeline;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Shared validation helpers for the T9 pipeline registry model and codec.
 */
final class PipelineValidation {

    static final int MAX_REGISTRY_FILE_BYTES = 1_048_576;
    static final int MAX_TEMPLATE_COUNT = 256;
    static final int MAX_VERSION_COUNT_PER_TEMPLATE = 128;
    static final int MAX_DESCRIPTOR_JSON_BYTES = 65_536;
    static final int MAX_COMPONENT_COUNT = 32;
    static final int MAX_OPTION_COUNT = 64;
    static final int MAX_STRING_UTF8_BYTES = 1_024;
    static final int MAX_DESCRIPTION_UTF8_BYTES = 4_096;
    static final int MAX_REFERENCE_UTF8_BYTES = 256;
    private static final String SHA_256_PREFIX = "sha256:";

    private PipelineValidation() {
        throw new AssertionError("No instances of PipelineValidation are allowed.");
    }

    static String newRegistryId() {
        return "preg-" + UUID.randomUUID();
    }

    static String validateRegistryId(final String value) {
        final String text = validateText(value, "registryId", MAX_REFERENCE_UTF8_BYTES, false);
        if (!text.startsWith("preg-")) {
            throw new PipelineRegistryFormatException("registryId must use the preg- UUID prefix.");
        }
        try {
            UUID.fromString(text.substring(5));
        } catch (final IllegalArgumentException exception) {
            throw new PipelineRegistryFormatException("registryId must contain a canonical UUID.", exception);
        }
        return text;
    }

    static String validatePipelineId(final String value) {
        final String text = validateText(value, "pipelineId", 64, false);
        if (text.length() < 3) {
            throw new PipelineRegistryFormatException("pipelineId must contain at least three characters.");
        }
        final char first = text.charAt(0);
        if (first < 'a' || first > 'z') {
            throw new PipelineRegistryFormatException("pipelineId must start with a lowercase letter.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new PipelineRegistryFormatException(
                        "pipelineId may contain only lowercase letters, digits, and hyphen.");
            }
        }
        return text;
    }

    static String validateComponentId(final String value, final String fieldName) {
        return validatePipelineId(validateText(value, fieldName, 64, false));
    }

    static String validateDisplayName(final String value, final String fieldName) {
        return validateText(value, fieldName, 256, false);
    }

    static String validateDescription(final String value, final String fieldName) {
        return validateText(value == null ? "" : value, fieldName, MAX_DESCRIPTION_UTF8_BYTES, true);
    }

    static String validateReference(final String value, final String fieldName) {
        final String text = validateText(value == null ? "" : value, fieldName, MAX_REFERENCE_UTF8_BYTES, true);
        if (!text.isEmpty()) {
            rejectUnsafeReference(text, fieldName);
        }
        return text;
    }

    static String validateText(
            final String value,
            final String fieldName,
            final int maxUtf8Bytes,
            final boolean allowEmpty) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (!allowEmpty && text.isEmpty()) {
            throw new PipelineRegistryFormatException(fieldName + " must not be blank.");
        }
        final int utf8Length = utf8Length(text, fieldName);
        if (utf8Length > maxUtf8Bytes) {
            throw new PipelineRegistryFormatException(fieldName + " exceeds the maximum UTF-8 length.");
        }
        validateUnicodeScalars(text, fieldName);
        return text;
    }

    static int validatePositiveVersion(final int value, final String fieldName) {
        if (value <= 0) {
            throw new PipelineRegistryFormatException(fieldName + " must be positive.");
        }
        return value;
    }

    static long validateNonNegativeLong(final long value, final String fieldName) {
        if (value < 0L) {
            throw new PipelineRegistryFormatException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static int validateNonNegativeInt(final int value, final String fieldName) {
        if (value < 0) {
            throw new PipelineRegistryFormatException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static List<String> validateSortedComponentList(final List<String> values, final String fieldName) {
        Objects.requireNonNull(values, fieldName);
        if (values.size() > MAX_COMPONENT_COUNT) {
            throw new PipelineRegistryFormatException(fieldName + " contains too many components.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateComponentId(value, fieldName));
        }
        Collections.sort(copy);
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).equals(copy.get(index))) {
                throw new PipelineRegistryFormatException(fieldName + " contains duplicate components.");
            }
        }
        return List.copyOf(copy);
    }

    static List<String> validateOrderedComponentList(final List<String> values, final String fieldName) {
        Objects.requireNonNull(values, fieldName);
        if (values.size() > MAX_COMPONENT_COUNT) {
            throw new PipelineRegistryFormatException(fieldName + " contains too many components.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateComponentId(value, fieldName));
        }
        return List.copyOf(copy);
    }

    static String validateSha256(final String value, final String fieldName) {
        final String text = validateText(value, fieldName, 80, false).toLowerCase(Locale.ROOT);
        if (!text.startsWith(SHA_256_PREFIX) || text.length() != SHA_256_PREFIX.length() + 64) {
            throw new PipelineRegistryFormatException(fieldName + " must be a sha256 hexadecimal fingerprint.");
        }
        for (int index = SHA_256_PREFIX.length(); index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean digit = character >= '0' && character <= '9';
            final boolean hex = character >= 'a' && character <= 'f';
            if (!digit && !hex) {
                throw new PipelineRegistryFormatException(fieldName + " must be a sha256 hexadecimal fingerprint.");
            }
        }
        return text;
    }

    static Map<String, String> validateOptions(final Map<String, String> options) {
        Objects.requireNonNull(options, "componentOptions");
        if (options.size() > MAX_OPTION_COUNT) {
            throw new PipelineRegistryFormatException("componentOptions contains too many entries.");
        }
        for (final Map.Entry<String, String> entry : options.entrySet()) {
            validateOptionKey(entry.getKey());
            final String value = validateText(entry.getValue(), "component option value", MAX_STRING_UTF8_BYTES, false);
            rejectSecretMaterial(value, "component option value");
        }
        return Map.copyOf(options);
    }

    static void validateDescriptorCanonicalSize(final String canonicalDescriptor) {
        final int utf8Length = encodeUtf8Strict(canonicalDescriptor, "canonical pipeline descriptor").length;
        if (utf8Length > MAX_DESCRIPTOR_JSON_BYTES) {
            throw new PipelineRegistryFormatException("Pipeline descriptor exceeds the maximum canonical size.");
        }
    }

    static String validateOptionKey(final String key) {
        final String text = validateText(key, "component option key", 128, false);
        final int dot = text.indexOf('.');
        if (dot <= 0 || dot == text.length() - 1) {
            throw new PipelineRegistryFormatException(
                    "component option key must use componentId.optionId syntax.");
        }
        validateComponentId(text.substring(0, dot), "component option componentId");
        validateComponentId(text.substring(dot + 1), "component option optionId");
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
                || lower.contains("token")
                || lower.contains("private key")
                || lower.contains("-----begin")) {
            throw new PipelineRegistryFormatException(fieldName + " must not contain secret material.");
        }
    }

    static void rejectUnsafeReference(final String value, final String fieldName) {
        final String lower = value.toLowerCase(Locale.ROOT);
        rejectSecretMaterial(value, fieldName);
        if (value.startsWith("/")
                || value.startsWith("\\")
                || value.contains("\\")
                || value.contains("..")
                || value.contains("://")
                || lower.startsWith("file:")
                || lower.startsWith("http:")
                || lower.startsWith("https:")) {
            throw new PipelineRegistryFormatException(fieldName + " must be a bounded logical reference.");
        }
    }

    static void validateUnicodeScalars(final String value, final String fieldName) {
        int index = 0;
        while (index < value.length()) {
            final char character = value.charAt(index);
            if (Character.isISOControl(character)) {
                throw new PipelineRegistryFormatException(fieldName + " must not contain control characters.");
            }
            if (Character.isHighSurrogate(character)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    throw new PipelineRegistryFormatException(fieldName + " must contain valid Unicode scalars.");
                }
                index += 2;
            } else if (Character.isLowSurrogate(character)) {
                throw new PipelineRegistryFormatException(fieldName + " must contain valid Unicode scalars.");
            } else {
                index++;
            }
        }
    }

    static byte[] encodeUtf8Strict(final String value, final String fieldName) {
        validateUnicodeScalars(value, fieldName);
        return encodeUtf8AfterScalarValidation(value, fieldName);
    }

    static byte[] encodeUtf8DocumentStrict(final String value, final String fieldName) {
        validateUnicodeSurrogates(value, fieldName);
        return encodeUtf8AfterScalarValidation(value, fieldName);
    }

    private static byte[] encodeUtf8AfterScalarValidation(final String value, final String fieldName) {
        try {
            final ByteBuffer buffer = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(java.nio.CharBuffer.wrap(value));
            final byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            return bytes;
        } catch (final CharacterCodingException exception) {
            throw new PipelineRegistryFormatException(fieldName + " cannot be encoded as UTF-8.", exception);
        }
    }

    private static void validateUnicodeSurrogates(final String value, final String fieldName) {
        int index = 0;
        while (index < value.length()) {
            final char character = value.charAt(index);
            if (Character.isHighSurrogate(character)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    throw new PipelineRegistryFormatException(fieldName + " must contain valid Unicode scalars.");
                }
                index += 2;
            } else if (Character.isLowSurrogate(character)) {
                throw new PipelineRegistryFormatException(fieldName + " must contain valid Unicode scalars.");
            } else {
                index++;
            }
        }
    }

    private static int utf8Length(final String value, final String fieldName) {
        return encodeUtf8Strict(value, fieldName).length;
    }
}
