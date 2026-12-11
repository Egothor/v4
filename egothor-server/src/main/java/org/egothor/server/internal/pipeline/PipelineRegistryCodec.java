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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic JSON codec for {@code pipeline-registry.json}.
 *
 * <p>The codec is intentionally scoped to the T9 registry schema. It is not a general JSON
 * framework, performs no reflection or object binding, and rejects unknown fields.</p>
 */
final class PipelineRegistryCodec {

    private static final String CHECKSUM_FIELD = "checksum";

    String encode(final PipelineRegistrySnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        final String content = encodeRootWithoutChecksum(snapshot);
        final String checksum = PipelineHashes.sha256Hex(content, "pipeline registry checksum content");
        final StringBuilder builder = new StringBuilder(content.length() + 96);
        builder.append(content, 0, content.length() - 1).append(',');
        appendStringField(builder, CHECKSUM_FIELD, checksum);
        builder.append("}\n");
        return builder.toString();
    }

    PipelineRegistrySnapshot decode(final String text) {
        final JsonObject root = new JsonParser(text).parseObjectDocument();
        rejectUnknown(root, Set.of("format", "version", "registryId", "sequence", "payload", CHECKSUM_FIELD));
        final String format = requireString(root, "format");
        if (!PipelineRegistrySnapshot.FORMAT.equals(format)) {
            throw new PipelineRegistryFormatException("Pipeline registry format is unsupported.");
        }
        final int version = requireInt(root, "version");
        if (version != PipelineRegistrySnapshot.VERSION) {
            throw new PipelineRegistryFormatException("Pipeline registry version is unsupported.");
        }
        final String registryId = requireString(root, "registryId");
        final long sequence = requireLong(root, "sequence");
        final JsonObject payload = requireObject(root, "payload");
        final String checksum = requireString(root, CHECKSUM_FIELD);
        final PipelineRegistrySnapshot snapshot = decodePayload(registryId, sequence, payload);
        final String expected = PipelineHashes.sha256Hex(
                encodeRootWithoutChecksum(snapshot),
                "pipeline registry checksum content");
        if (!expected.equals(checksum)) {
            throw new PipelineRegistryFormatException("Pipeline registry checksum does not match content.");
        }
        return snapshot;
    }

    static String canonicalDescriptor(final PipelineDescriptor descriptor) {
        final StringBuilder builder = new StringBuilder(512);
        appendDescriptor(builder, descriptor);
        final String canonicalDescriptor = builder.toString();
        PipelineValidation.validateDescriptorCanonicalSize(canonicalDescriptor);
        return canonicalDescriptor;
    }

    private static String encodeRootWithoutChecksum(final PipelineRegistrySnapshot snapshot) {
        final StringBuilder builder = new StringBuilder(1024);
        builder.append('{');
        appendStringField(builder, "format", PipelineRegistrySnapshot.FORMAT);
        builder.append(',');
        appendNumberField(builder, "version", PipelineRegistrySnapshot.VERSION);
        builder.append(',');
        appendStringField(builder, "registryId", snapshot.registryId());
        builder.append(',');
        appendNumberField(builder, "sequence", snapshot.sequence());
        builder.append(',');
        appendFieldName(builder, "payload");
        appendPayload(builder, snapshot);
        builder.append('}');
        return builder.toString();
    }

    private static void appendPayload(final StringBuilder builder, final PipelineRegistrySnapshot snapshot) {
        builder.append('{');
        appendFieldName(builder, "templates");
        appendTemplates(builder, snapshot.templates());
        builder.append('}');
    }

    private static void appendTemplates(final StringBuilder builder, final List<PipelineTemplateRecord> templates) {
        builder.append('[');
        for (int index = 0; index < templates.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendTemplate(builder, templates.get(index));
        }
        builder.append(']');
    }

    private static void appendTemplate(final StringBuilder builder, final PipelineTemplateRecord template) {
        builder.append('{');
        appendStringField(builder, "pipelineId", template.pipelineId());
        builder.append(',');
        appendStringField(builder, "displayName", template.displayName());
        builder.append(',');
        appendStringField(builder, "description", template.description());
        builder.append(',');
        appendFieldName(builder, "versions");
        builder.append('[');
        for (int index = 0; index < template.versions().size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendVersion(builder, template.versions().get(index));
        }
        builder.append("]}");
    }

    private static void appendVersion(final StringBuilder builder, final PipelineTemplateVersion version) {
        builder.append('{');
        appendNumberField(builder, "version", version.version());
        builder.append(',');
        appendStringField(builder, "state", version.state().name());
        builder.append(',');
        appendFieldName(builder, "descriptor");
        appendDescriptor(builder, version.descriptor());
        builder.append(',');
        appendStringField(builder, "descriptorFingerprint", version.descriptorFingerprint().value());
        builder.append(',');
        appendStringField(builder, "createdAt", version.createdAt().toString());
        builder.append(',');
        appendStringField(builder, "updatedAt", version.updatedAt().toString());
        builder.append('}');
    }

    private static void appendDescriptor(final StringBuilder builder, final PipelineDescriptor descriptor) {
        builder.append('{');
        appendStringField(builder, "analyzerName", descriptor.analyzerName());
        builder.append(',');
        appendStringField(builder, "tokenizerComponentId", descriptor.tokenizerComponentId());
        builder.append(',');
        appendFieldName(builder, "charFilterComponentIds");
        appendStringArray(builder, descriptor.charFilterComponentIds());
        builder.append(',');
        appendFieldName(builder, "tokenFilterComponentIds");
        appendStringArray(builder, descriptor.tokenFilterComponentIds());
        builder.append(',');
        appendFieldName(builder, "normalizerComponentIds");
        appendStringArray(builder, descriptor.normalizerComponentIds());
        builder.append(',');
        appendStringField(builder, "languageTag", descriptor.languageTag());
        builder.append(',');
        appendStringField(builder, "caseFolding", descriptor.caseFolding());
        builder.append(',');
        appendStringField(builder, "stemming", descriptor.stemming());
        builder.append(',');
        appendStringField(builder, "stopwordsRef", descriptor.stopwordsRef());
        builder.append(',');
        appendStringField(builder, "synonymsRef", descriptor.synonymsRef());
        builder.append(',');
        appendStringField(builder, "charMapRef", descriptor.charMapRef());
        builder.append(',');
        appendFieldName(builder, "componentOptions");
        appendStringMap(builder, descriptor.componentOptions());
        builder.append(',');
        appendStringField(builder, "analyzerId", descriptor.analyzerId());
        builder.append('}');
    }

    private static PipelineRegistrySnapshot decodePayload(
            final String registryId,
            final long sequence,
            final JsonObject payload) {
        rejectUnknown(payload, Set.of("templates"));
        final List<JsonValue> values = requireArray(payload, "templates");
        if (values.size() > PipelineValidation.MAX_TEMPLATE_COUNT) {
            throw new PipelineRegistryFormatException("Pipeline registry contains too many templates.");
        }
        final ArrayList<PipelineTemplateRecord> templates = new ArrayList<>(values.size());
        for (final JsonValue value : values) {
            templates.add(decodeTemplate(asObject(value, "template")));
        }
        return new PipelineRegistrySnapshot(registryId, sequence, templates);
    }

    private static PipelineTemplateRecord decodeTemplate(final JsonObject object) {
        rejectUnknown(object, Set.of("pipelineId", "displayName", "description", "versions"));
        final List<JsonValue> values = requireArray(object, "versions");
        final ArrayList<PipelineTemplateVersion> versions = new ArrayList<>(values.size());
        for (final JsonValue value : values) {
            versions.add(decodeVersion(asObject(value, "version")));
        }
        return new PipelineTemplateRecord(
                requireString(object, "pipelineId"),
                requireString(object, "displayName"),
                requireString(object, "description"),
                versions);
    }

    private static PipelineTemplateVersion decodeVersion(final JsonObject object) {
        rejectUnknown(object, Set.of(
                "version",
                "state",
                "descriptor",
                "descriptorFingerprint",
                "createdAt",
                "updatedAt"));
        return new PipelineTemplateVersion(
                requireInt(object, "version"),
                enumValue(PipelineTemplateState.class, requireString(object, "state"), "state"),
                decodeDescriptor(requireObject(object, "descriptor")),
                new PipelineDescriptorFingerprint(requireString(object, "descriptorFingerprint")),
                Instant.parse(requireString(object, "createdAt")),
                Instant.parse(requireString(object, "updatedAt")));
    }

    private static PipelineDescriptor decodeDescriptor(final JsonObject object) {
        rejectUnknown(object, Set.of(
                "analyzerName",
                "tokenizerComponentId",
                "charFilterComponentIds",
                "tokenFilterComponentIds",
                "normalizerComponentIds",
                "languageTag",
                "caseFolding",
                "stemming",
                "stopwordsRef",
                "synonymsRef",
                "charMapRef",
                "componentOptions",
                "analyzerId"));
        return new PipelineDescriptor(
                requireString(object, "analyzerName"),
                requireString(object, "tokenizerComponentId"),
                stringArray(requireArray(object, "charFilterComponentIds")),
                stringArray(requireArray(object, "tokenFilterComponentIds")),
                stringArray(requireArray(object, "normalizerComponentIds")),
                requireString(object, "languageTag"),
                requireString(object, "caseFolding"),
                requireString(object, "stemming"),
                requireString(object, "stopwordsRef"),
                requireString(object, "synonymsRef"),
                requireString(object, "charMapRef"),
                stringMap(requireObject(object, "componentOptions")),
                requireString(object, "analyzerId"));
    }

    private static void appendStringArray(final StringBuilder builder, final List<String> values) {
        builder.append('[');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendString(builder, values.get(index));
        }
        builder.append(']');
    }

    private static void appendStringMap(final StringBuilder builder, final Map<String, String> values) {
        final ArrayList<String> keys = new ArrayList<>(values.keySet());
        Collections.sort(keys);
        builder.append('{');
        for (int index = 0; index < keys.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final String key = keys.get(index);
            appendStringField(builder, key, values.get(key));
        }
        builder.append('}');
    }

    private static void appendStringField(
            final StringBuilder builder,
            final String fieldName,
            final String value) {
        appendFieldName(builder, fieldName);
        appendString(builder, value);
    }

    private static void appendNumberField(
            final StringBuilder builder,
            final String fieldName,
            final long value) {
        appendFieldName(builder, fieldName);
        builder.append(value);
    }

    private static void appendFieldName(final StringBuilder builder, final String fieldName) {
        appendString(builder, fieldName);
        builder.append(':');
    }

    private static void appendString(final StringBuilder builder, final String value) {
        PipelineValidation.validateUnicodeScalars(value, "JSON string");
        builder.append('"');
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            switch (character) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                default -> builder.append(character);
            }
        }
        builder.append('"');
    }

    private static JsonObject requireObject(final JsonObject object, final String fieldName) {
        final JsonValue value = requireValue(object, fieldName);
        return asObject(value, fieldName);
    }

    private static JsonObject asObject(final JsonValue value, final String fieldName) {
        if (value instanceof JsonObject object) {
            return object;
        }
        throw new PipelineRegistryFormatException(fieldName + " must be an object.");
    }

    private static List<JsonValue> requireArray(final JsonObject object, final String fieldName) {
        final JsonValue value = requireValue(object, fieldName);
        if (value instanceof JsonArray array) {
            return array.values();
        }
        throw new PipelineRegistryFormatException(fieldName + " must be an array.");
    }

    private static String requireString(final JsonObject object, final String fieldName) {
        final JsonValue value = requireValue(object, fieldName);
        if (value instanceof JsonString string) {
            return string.value();
        }
        throw new PipelineRegistryFormatException(fieldName + " must be a string.");
    }

    private static long requireLong(final JsonObject object, final String fieldName) {
        final JsonValue value = requireValue(object, fieldName);
        if (value instanceof JsonNumber number) {
            return number.value();
        }
        throw new PipelineRegistryFormatException(fieldName + " must be a number.");
    }

    private static int requireInt(final JsonObject object, final String fieldName) {
        final long value = requireLong(object, fieldName);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new PipelineRegistryFormatException(fieldName + " is outside the supported integer range.");
        }
        return (int) value;
    }

    private static JsonValue requireValue(final JsonObject object, final String fieldName) {
        final JsonValue value = object.fields().get(fieldName);
        if (value == null) {
            throw new PipelineRegistryFormatException(fieldName + " is required.");
        }
        return value;
    }

    private static void rejectUnknown(final JsonObject object, final Set<String> allowedFields) {
        for (final String fieldName : object.fields().keySet()) {
            if (!allowedFields.contains(fieldName)) {
                throw new PipelineRegistryFormatException("Pipeline registry contains an unknown field.");
            }
        }
    }

    private static List<String> stringArray(final List<JsonValue> values) {
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final JsonValue value : values) {
            if (value instanceof JsonString string) {
                copy.add(string.value());
            } else {
                throw new PipelineRegistryFormatException("Pipeline registry array must contain strings.");
            }
        }
        return List.copyOf(copy);
    }

    private static Map<String, String> stringMap(final JsonObject object) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        for (final Map.Entry<String, JsonValue> entry : object.fields().entrySet()) {
            if (entry.getValue() instanceof JsonString string) {
                result.put(entry.getKey(), string.value());
            } else {
                throw new PipelineRegistryFormatException("Pipeline registry map values must be strings.");
            }
        }
        return Map.copyOf(result);
    }

    private static <T extends Enum<T>> T enumValue(
            final Class<T> enumType,
            final String value,
            final String fieldName) {
        try {
            return Enum.valueOf(enumType, value);
        } catch (final IllegalArgumentException exception) {
            throw new PipelineRegistryFormatException(fieldName + " contains an unsupported value.", exception);
        }
    }

    private sealed interface JsonValue permits JsonObject, JsonArray, JsonString, JsonNumber {
    }

    private record JsonObject(Map<String, JsonValue> fields) implements JsonValue {
    }

    private record JsonArray(List<JsonValue> values) implements JsonValue {
    }

    private record JsonString(String value) implements JsonValue {
    }

    private record JsonNumber(long value) implements JsonValue {
    }

    private static final class JsonParser {

        private final String text;
        private int offset;

        JsonParser(final String text) {
            this.text = Objects.requireNonNull(text, "text");
            if (PipelineValidation.encodeUtf8DocumentStrict(text, "pipeline registry JSON").length
                    > PipelineValidation.MAX_REGISTRY_FILE_BYTES) {
                throw new PipelineRegistryFormatException("Pipeline registry file exceeds the maximum size.");
            }
        }

        JsonObject parseObjectDocument() {
            skipWhitespace();
            final JsonObject object = parseObject();
            skipWhitespace();
            if (offset != text.length()) {
                throw new PipelineRegistryFormatException("Trailing content is not allowed in pipeline registry JSON.");
            }
            return object;
        }

        private JsonValue parseValue() {
            skipWhitespace();
            if (offset >= text.length()) {
                throw new PipelineRegistryFormatException("Unexpected end of pipeline registry JSON.");
            }
            final char character = text.charAt(offset);
            if (character == '{') {
                return parseObject();
            }
            if (character == '[') {
                return parseArray();
            }
            if (character == '"') {
                return new JsonString(parseString());
            }
            if (character == '-' || character >= '0' && character <= '9') {
                return parseNumber();
            }
            throw new PipelineRegistryFormatException("Unsupported JSON value in pipeline registry.");
        }

        private JsonObject parseObject() {
            expect('{');
            final LinkedHashMap<String, JsonValue> fields = new LinkedHashMap<>();
            skipWhitespace();
            if (consume('}')) {
                return new JsonObject(Map.copyOf(fields));
            }
            while (true) {
                skipWhitespace();
                final String fieldName = parseString();
                if (fields.containsKey(fieldName)) {
                    throw new PipelineRegistryFormatException("Duplicate JSON field is not allowed.");
                }
                skipWhitespace();
                expect(':');
                fields.put(fieldName, parseValue());
                skipWhitespace();
                if (consume('}')) {
                    return new JsonObject(Map.copyOf(fields));
                }
                expect(',');
            }
        }

        private JsonArray parseArray() {
            expect('[');
            final ArrayList<JsonValue> values = new ArrayList<>();
            skipWhitespace();
            if (consume(']')) {
                return new JsonArray(List.copyOf(values));
            }
            while (true) {
                values.add(parseValue());
                if (values.size() > PipelineValidation.MAX_TEMPLATE_COUNT
                        + PipelineValidation.MAX_VERSION_COUNT_PER_TEMPLATE
                        + PipelineValidation.MAX_COMPONENT_COUNT
                        + PipelineValidation.MAX_OPTION_COUNT) {
                    throw new PipelineRegistryFormatException("Pipeline registry JSON array is too large.");
                }
                skipWhitespace();
                if (consume(']')) {
                    return new JsonArray(List.copyOf(values));
                }
                expect(',');
            }
        }

        private JsonNumber parseNumber() {
            final int start = offset;
            if (text.charAt(offset) == '-') {
                offset++;
            }
            if (offset >= text.length() || text.charAt(offset) < '0' || text.charAt(offset) > '9') {
                throw new PipelineRegistryFormatException("Invalid JSON number in pipeline registry.");
            }
            while (offset < text.length()) {
                final char character = text.charAt(offset);
                if (character < '0' || character > '9') {
                    break;
                }
                offset++;
            }
            try {
                return new JsonNumber(Long.parseLong(text.substring(start, offset)));
            } catch (final NumberFormatException exception) {
                throw new PipelineRegistryFormatException("JSON number is outside the supported range.", exception);
            }
        }

        private String parseString() {
            expect('"');
            final StringBuilder builder = new StringBuilder();
            while (offset < text.length()) {
                final char character = text.charAt(offset);
                offset++;
                if (character == '"') {
                    final String value = builder.toString();
                    PipelineValidation.validateUnicodeScalars(value, "pipeline registry JSON string");
                    return value;
                }
                if (character == '\\') {
                    parseEscape(builder);
                } else {
                    if (Character.isISOControl(character)) {
                        throw new PipelineRegistryFormatException("JSON strings must not contain control characters.");
                    }
                    builder.append(character);
                }
            }
            throw new PipelineRegistryFormatException("Unterminated JSON string in pipeline registry.");
        }

        private void parseEscape(final StringBuilder builder) {
            if (offset >= text.length()) {
                throw new PipelineRegistryFormatException("Invalid JSON escape in pipeline registry.");
            }
            final char escaped = text.charAt(offset);
            offset++;
            switch (escaped) {
                case '"', '\\', '/' -> builder.append(escaped);
                case 'b' -> builder.append('\b');
                case 'f' -> builder.append('\f');
                case 'n' -> builder.append('\n');
                case 'r' -> builder.append('\r');
                case 't' -> builder.append('\t');
                case 'u' -> appendUnicodeEscape(builder);
                default -> throw new PipelineRegistryFormatException("Unsupported JSON escape in pipeline registry.");
            }
        }

        private void appendUnicodeEscape(final StringBuilder builder) {
            if (offset + 4 > text.length()) {
                throw new PipelineRegistryFormatException("Incomplete Unicode escape in pipeline registry.");
            }
            final int value = parseHexEscape();
            offset += 4;
            final char character = (char) value;
            if (Character.isHighSurrogate(character)) {
                if (offset + 6 > text.length() || text.charAt(offset) != '\\' || text.charAt(offset + 1) != 'u') {
                    throw new PipelineRegistryFormatException("Escaped JSON string contains a lone surrogate.");
                }
                offset += 2;
                final int lowValue = parseHexEscape();
                offset += 4;
                final char low = (char) lowValue;
                if (!Character.isLowSurrogate(low)) {
                    throw new PipelineRegistryFormatException("Escaped JSON string contains an invalid surrogate pair.");
                }
                builder.append(character).append(low);
            } else if (Character.isLowSurrogate(character)) {
                throw new PipelineRegistryFormatException("Escaped JSON string contains a lone surrogate.");
            } else {
                builder.append(character);
            }
        }

        private int parseHexEscape() {
            try {
                return Integer.parseInt(text.substring(offset, offset + 4), 16);
            } catch (final NumberFormatException exception) {
                throw new PipelineRegistryFormatException("Invalid Unicode escape in pipeline registry.", exception);
            }
        }

        private void skipWhitespace() {
            while (offset < text.length()) {
                final char character = text.charAt(offset);
                if (character == ' ' || character == '\n' || character == '\r' || character == '\t') {
                    offset++;
                } else {
                    return;
                }
            }
        }

        private void expect(final char expected) {
            if (offset >= text.length() || text.charAt(offset) != expected) {
                throw new PipelineRegistryFormatException("Unexpected JSON token in pipeline registry.");
            }
            offset++;
        }

        private boolean consume(final char expected) {
            if (offset < text.length() && text.charAt(offset) == expected) {
                offset++;
                return true;
            }
            return false;
        }
    }
}
