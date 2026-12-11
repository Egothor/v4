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

package org.egothor.server.internal.audit;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Narrow canonical JSON writer and parser for T8 audit records.
 */
final class AuditJsonCodec {

    String encodeLine(final AuditEventRecord record) {
        final StringBuilder builder = new StringBuilder(1024);
        builder.append('{');
        appendBodyFields(builder, record);
        builder.append(',');
        appendStringField(builder, "previousEventHash", record.previousEventHash());
        builder.append(',');
        appendStringField(builder, "eventHash", record.eventHash());
        builder.append('}');
        return builder.toString();
    }

    String encodeBody(final AuditEventRecord record) {
        final StringBuilder builder = new StringBuilder(1024);
        builder.append('{');
        appendBodyFields(builder, record);
        builder.append('}');
        return builder.toString();
    }

    AuditEventRecord decodeLine(final String line) {
        final JsonObject object = new JsonParser(line).parseObjectDocument();
        rejectUnknownFields(object, Map.ofEntries(
                Map.entry("eventVersion", Boolean.TRUE),
                Map.entry("eventSequence", Boolean.TRUE),
                Map.entry("segmentId", Boolean.TRUE),
                Map.entry("segmentSequence", Boolean.TRUE),
                Map.entry("eventTime", Boolean.TRUE),
                Map.entry("eventType", Boolean.TRUE),
                Map.entry("requestId", Boolean.TRUE),
                Map.entry("correlationId", Boolean.TRUE),
                Map.entry("actor", Boolean.TRUE),
                Map.entry("resource", Boolean.TRUE),
                Map.entry("action", Boolean.TRUE),
                Map.entry("outcome", Boolean.TRUE),
                Map.entry("reasonCode", Boolean.TRUE),
                Map.entry("redactionProfile", Boolean.TRUE),
                Map.entry("payload", Boolean.TRUE),
                Map.entry("previousEventHash", Boolean.TRUE),
                Map.entry("eventHash", Boolean.TRUE)));
        return new AuditEventRecord(
                requireInt(object, "eventVersion"),
                requireLong(object, "eventSequence"),
                requireString(object, "segmentId"),
                requireLong(object, "segmentSequence"),
                Instant.parse(requireString(object, "eventTime")),
                enumValue(AuditEventType.class, requireString(object, "eventType"), "eventType"),
                requireString(object, "requestId"),
                requireString(object, "correlationId"),
                requireString(object, "actor"),
                requireString(object, "resource"),
                requireString(object, "action"),
                enumValue(AuditOutcome.class, requireString(object, "outcome"), "outcome"),
                requireString(object, "reasonCode"),
                enumValue(AuditRedactionProfile.class, requireString(object, "redactionProfile"), "redactionProfile"),
                decodePayload(requireObject(object, "payload")),
                requireString(object, "previousEventHash"),
                requireString(object, "eventHash"));
    }

    String encodeState(final AuditChainState state) {
        final StringBuilder builder = new StringBuilder(256);
        builder.append('{');
        appendNumberField(builder, "version", AuditValidation.EVENT_VERSION);
        builder.append(',');
        appendNumberField(builder, "lastEventSequence", state.lastEventSequence());
        builder.append(',');
        appendStringField(builder, "lastEventHash", state.lastEventHash());
        builder.append(',');
        appendNumberField(builder, "activeSegmentIndex", state.activeSegmentIndex());
        builder.append(',');
        appendNumberField(builder, "activeSegmentSequence", state.activeSegmentSequence());
        builder.append(',');
        appendStringField(builder, "activeSegmentStartedAt", state.activeSegmentStartedAt().toString());
        builder.append("}\n");
        return builder.toString();
    }

    AuditChainState decodeState(final String text) {
        final JsonObject object = new JsonParser(text).parseObjectDocument();
        rejectUnknownFields(object, Map.of(
                "version", Boolean.TRUE,
                "lastEventSequence", Boolean.TRUE,
                "lastEventHash", Boolean.TRUE,
                "activeSegmentIndex", Boolean.TRUE,
                "activeSegmentSequence", Boolean.TRUE,
                "activeSegmentStartedAt", Boolean.TRUE));
        final int version = requireInt(object, "version");
        if (version != AuditValidation.EVENT_VERSION) {
            throw new AuditException("Audit chain-state version is unsupported.");
        }
        return new AuditChainState(
                requireLong(object, "lastEventSequence"),
                requireString(object, "lastEventHash"),
                requireLong(object, "activeSegmentIndex"),
                requireLong(object, "activeSegmentSequence"),
                Instant.parse(requireString(object, "activeSegmentStartedAt")));
    }

    private static void appendBodyFields(final StringBuilder builder, final AuditEventRecord record) {
        appendNumberField(builder, "eventVersion", record.eventVersion());
        builder.append(',');
        appendNumberField(builder, "eventSequence", record.eventSequence());
        builder.append(',');
        appendStringField(builder, "segmentId", record.segmentId());
        builder.append(',');
        appendNumberField(builder, "segmentSequence", record.segmentSequence());
        builder.append(',');
        appendStringField(builder, "eventTime", record.eventTime().toString());
        builder.append(',');
        appendStringField(builder, "eventType", record.eventType().name());
        builder.append(',');
        appendStringField(builder, "requestId", record.requestId());
        builder.append(',');
        appendStringField(builder, "correlationId", record.correlationId());
        builder.append(',');
        appendStringField(builder, "actor", record.actor());
        builder.append(',');
        appendStringField(builder, "resource", record.resource());
        builder.append(',');
        appendStringField(builder, "action", record.action());
        builder.append(',');
        appendStringField(builder, "outcome", record.outcome().name());
        builder.append(',');
        appendStringField(builder, "reasonCode", record.reasonCode());
        builder.append(',');
        appendStringField(builder, "redactionProfile", record.redactionProfile().name());
        builder.append(',');
        appendFieldName(builder, "payload");
        appendPayload(builder, record.payload());
    }

    private static void appendPayload(final StringBuilder builder, final Map<String, String> payload) {
        builder.append('{');
        final TreeMap<String, String> sorted = new TreeMap<>(payload);
        boolean first = true;
        for (final Map.Entry<String, String> entry : sorted.entrySet()) {
            if (!first) {
                builder.append(',');
            }
            appendStringField(builder, entry.getKey(), entry.getValue());
            first = false;
        }
        builder.append('}');
    }

    private static Map<String, String> decodePayload(final JsonObject object) {
        final LinkedHashMap<String, String> payload = new LinkedHashMap<>();
        for (final Map.Entry<String, JsonValue> entry : object.values().entrySet()) {
            if (entry.getValue() instanceof JsonString jsonString) {
                payload.put(entry.getKey(), jsonString.value());
            } else {
                throw new AuditException("Audit payload values must be strings.");
            }
        }
        return AuditValidation.validatePayload(payload);
    }

    private static void appendFieldName(final StringBuilder builder, final String name) {
        appendJsonString(builder, name);
        builder.append(':');
    }

    private static void appendStringField(final StringBuilder builder, final String name, final String value) {
        appendFieldName(builder, name);
        appendJsonString(builder, value);
    }

    private static void appendNumberField(final StringBuilder builder, final String name, final long value) {
        appendFieldName(builder, name);
        builder.append(value);
    }

    private static void appendJsonString(final StringBuilder builder, final String value) {
        AuditValidation.validateUnicodeScalars(value, "Audit JSON string");
        builder.append('"');
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character == '"' || character == '\\') {
                builder.append('\\').append(character);
            } else if (character < 0x20) {
                throw new AuditException("Audit JSON string contains an unsupported control character.");
            } else {
                builder.append(character);
            }
        }
        builder.append('"');
    }

    private static void rejectUnknownFields(final JsonObject object, final Map<String, Boolean> allowed) {
        for (final String fieldName : object.values().keySet()) {
            if (!allowed.containsKey(fieldName)) {
                throw new AuditException("Audit JSON contains an unknown field.");
            }
        }
        for (final String fieldName : allowed.keySet()) {
            if (!object.values().containsKey(fieldName)) {
                throw new AuditException("Audit JSON is missing a required field.");
            }
        }
    }

    private static JsonObject requireObject(final JsonObject object, final String fieldName) {
        final JsonValue value = object.values().get(fieldName);
        if (value instanceof JsonObject jsonObject) {
            return jsonObject;
        }
        throw new AuditException("Audit JSON field has the wrong type.");
    }

    private static String requireString(final JsonObject object, final String fieldName) {
        final JsonValue value = object.values().get(fieldName);
        if (value instanceof JsonString jsonString) {
            return jsonString.value();
        }
        throw new AuditException("Audit JSON field has the wrong type.");
    }

    private static int requireInt(final JsonObject object, final String fieldName) {
        final long value = requireLong(object, fieldName);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new AuditException("Audit JSON integer is outside the supported range.");
        }
        return (int) value;
    }

    private static long requireLong(final JsonObject object, final String fieldName) {
        final JsonValue value = object.values().get(fieldName);
        if (value instanceof JsonNumber jsonNumber) {
            return jsonNumber.value();
        }
        throw new AuditException("Audit JSON field has the wrong type.");
    }

    private static <E extends Enum<E>> E enumValue(
            final Class<E> enumType,
            final String value,
            final String fieldName) {
        try {
            return Enum.valueOf(enumType, value);
        } catch (final IllegalArgumentException exception) {
            throw new AuditException(fieldName + " contains an unsupported value.", exception);
        }
    }

    private sealed interface JsonValue permits JsonObject, JsonString, JsonNumber {
    }

    private record JsonObject(Map<String, JsonValue> values) implements JsonValue {
    }

    private record JsonString(String value) implements JsonValue {
    }

    private record JsonNumber(long value) implements JsonValue {
    }

    private static final class JsonParser {
        private final String text;
        private int index;

        JsonParser(final String text) {
            if (text == null || text.length() > AuditValidation.MAX_LINE_BYTES) {
                throw new AuditException("Audit JSON line is missing or oversized.");
            }
            this.text = text.stripTrailing();
        }

        JsonObject parseObjectDocument() {
            final JsonObject object = parseObject();
            if (index != text.length()) {
                throw new AuditException("Audit JSON contains trailing content.");
            }
            return object;
        }

        private JsonObject parseObject() {
            expect('{');
            final LinkedHashMap<String, JsonValue> values = new LinkedHashMap<>();
            if (peek('}')) {
                index++;
                return new JsonObject(Map.copyOf(values));
            }
            while (true) {
                final String name = parseString().value();
                if (values.containsKey(name)) {
                    throw new AuditException("Audit JSON contains a duplicate field.");
                }
                expect(':');
                values.put(name, parseValue());
                if (peek('}')) {
                    index++;
                    return new JsonObject(Map.copyOf(values));
                }
                expect(',');
            }
        }

        private JsonValue parseValue() {
            if (peek('"')) {
                return parseString();
            }
            if (peek('{')) {
                return parseObject();
            }
            return parseNumber();
        }

        private JsonString parseString() {
            expect('"');
            final StringBuilder builder = new StringBuilder();
            while (index < text.length()) {
                final char character = text.charAt(index);
                index++;
                if (character == '"') {
                    final String value = builder.toString();
                    AuditValidation.validateUnicodeScalars(value, "Audit JSON string");
                    return new JsonString(value);
                }
                if (character == '\\') {
                    if (index >= text.length()) {
                        throw new AuditException("Audit JSON has an invalid escape.");
                    }
                    final char escaped = text.charAt(index);
                    index++;
                    if (escaped != '"' && escaped != '\\') {
                        throw new AuditException("Audit JSON has an unsupported escape.");
                    }
                    builder.append(escaped);
                } else if (character < 0x20) {
                    throw new AuditException("Audit JSON contains a control character.");
                } else {
                    builder.append(character);
                }
            }
            throw new AuditException("Audit JSON string is unterminated.");
        }

        private JsonNumber parseNumber() {
            final int start = index;
            if (peek('-')) {
                index++;
            }
            if (index >= text.length() || !Character.isDigit(text.charAt(index))) {
                throw new AuditException("Audit JSON has an invalid number.");
            }
            while (index < text.length() && Character.isDigit(text.charAt(index))) {
                index++;
            }
            try {
                return new JsonNumber(Long.parseLong(text.substring(start, index)));
            } catch (final NumberFormatException exception) {
                throw new AuditException("Audit JSON number is outside the supported range.", exception);
            }
        }

        private boolean peek(final char character) {
            return index < text.length() && text.charAt(index) == character;
        }

        private void expect(final char character) {
            if (!peek(character)) {
                throw new AuditException("Audit JSON has unexpected syntax.");
            }
            index++;
        }
    }
}
