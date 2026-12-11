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

package org.egothor.document.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class DocumentServerJson {

    private final String input;
    private int offset;

    private DocumentServerJson(final String input) {
        this.input = Objects.requireNonNull(input, "input");
    }

    static Map<String, Object> parseObject(final String json) {
        final DocumentServerJson parser = new DocumentServerJson(json);
        final Map<String, Object> object = parser.readObject();
        parser.skipWhitespace();
        if (!parser.atEnd()) {
            throw new IllegalArgumentException("Unexpected JSON content.");
        }
        return object;
    }

    static String requireString(final Map<String, Object> object, final String name, final int maxLength) {
        final Object value = object.get(name);
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("Required JSON string is missing.");
        }
        return boundedString(text, maxLength);
    }

    static String optionalString(final Map<String, Object> object, final String name, final int maxLength) {
        final Object value = object.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("Optional JSON string is malformed.");
        }
        return boundedString(text, maxLength);
    }

    private static String boundedString(final String text, final int maxLength) {
        if (text.isBlank() || text.length() > maxLength) {
            throw new IllegalArgumentException("JSON string is outside the supported bound.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new IllegalArgumentException("JSON string contains a control character.");
            }
        }
        return text;
    }

    static long requireLong(final Map<String, Object> object, final String name) {
        final Object value = object.get(name);
        if (value instanceof Long number) {
            return number.longValue();
        }
        throw new IllegalArgumentException("Required JSON number is missing.");
    }

    static List<String> optionalStringList(
            final Map<String, Object> object,
            final String name,
            final int maxCount,
            final int maxLength) {
        final Object value = object.get(name);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> values) || values.size() > maxCount) {
            throw new IllegalArgumentException("JSON string array is outside the supported bound.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final Object entry : values) {
            if (!(entry instanceof String text)) {
                throw new IllegalArgumentException("JSON string array contains a malformed entry.");
            }
            if (text.isBlank() || text.length() > maxLength) {
                throw new IllegalArgumentException("JSON string array entry is outside the supported bound.");
            }
            copy.add(text);
        }
        return List.copyOf(copy);
    }

    static String quote(final String value) {
        final String text = Objects.requireNonNull(value, "value");
        final StringBuilder builder = new StringBuilder(text.length() + 8);
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            switch (character) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (character < 0x20 || character > 0x7e) {
                        builder.append("\\u");
                        final String hex = Integer.toHexString(character);
                        for (int padding = hex.length(); padding < 4; padding++) {
                            builder.append('0');
                        }
                        builder.append(hex);
                    } else {
                        builder.append(character);
                    }
                }
            }
        }
        return builder.toString();
    }

    private Map<String, Object> readObject() {
        expect('{');
        final LinkedHashMap<String, Object> object = new LinkedHashMap<>();
        skipWhitespace();
        if (peek('}')) {
            offset++;
            return object;
        }
        while (true) {
            final String name = readString();
            skipWhitespace();
            expect(':');
            final Object value = readValue();
            if (object.containsKey(name)) {
                throw new IllegalArgumentException("Duplicate JSON object member.");
            }
            object.put(name, value);
            skipWhitespace();
            if (peek('}')) {
                offset++;
                return object;
            }
            expect(',');
        }
    }

    private Object readValue() {
        skipWhitespace();
        if (peek('"')) {
            return readString();
        }
        if (peek('[')) {
            return readArray();
        }
        if (peek('{')) {
            return readObject();
        }
        if (startsWith("true")) {
            offset += 4;
            return Boolean.TRUE;
        }
        if (startsWith("false")) {
            offset += 5;
            return Boolean.FALSE;
        }
        if (startsWith("null")) {
            offset += 4;
            return null;
        }
        return readNumber();
    }

    private List<Object> readArray() {
        expect('[');
        final ArrayList<Object> values = new ArrayList<>();
        skipWhitespace();
        if (peek(']')) {
            offset++;
            return List.of();
        }
        while (true) {
            values.add(readValue());
            skipWhitespace();
            if (peek(']')) {
                offset++;
                return List.copyOf(values);
            }
            expect(',');
        }
    }

    private Long readNumber() {
        final int start = offset;
        if (!atEnd() && input.charAt(offset) == '-') {
            offset++;
        }
        while (!atEnd()) {
            final char character = input.charAt(offset);
            if (character < '0' || character > '9') {
                break;
            }
            offset++;
        }
        if (start == offset || input.charAt(offset - 1) == '-') {
            throw new IllegalArgumentException("Expected JSON number.");
        }
        return Long.valueOf(input.substring(start, offset));
    }

    private String readString() {
        expect('"');
        final StringBuilder builder = new StringBuilder();
        while (!atEnd()) {
            final char character = input.charAt(offset);
            offset++;
            if (character == '"') {
                return builder.toString();
            }
            if (character == '\\') {
                builder.append(readEscape());
            } else {
                if (Character.isISOControl(character)) {
                    throw new IllegalArgumentException("JSON string contains a control character.");
                }
                builder.append(character);
            }
        }
        throw new IllegalArgumentException("Unterminated JSON string.");
    }

    private char readEscape() {
        if (atEnd()) {
            throw new IllegalArgumentException("Unterminated JSON escape.");
        }
        final char escaped = input.charAt(offset);
        offset++;
        return switch (escaped) {
            case '"' -> '"';
            case '\\' -> '\\';
            case '/' -> '/';
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> readUnicodeEscape();
            default -> throw new IllegalArgumentException("Unsupported JSON escape.");
        };
    }

    private char readUnicodeEscape() {
        if (offset + 4 > input.length()) {
            throw new IllegalArgumentException("Incomplete JSON unicode escape.");
        }
        int value = 0;
        for (int index = 0; index < 4; index++) {
            value = (value << 4) | hex(input.charAt(offset + index));
        }
        offset += 4;
        return (char) value;
    }

    private static int hex(final char character) {
        if (character >= '0' && character <= '9') {
            return character - '0';
        }
        if (character >= 'a' && character <= 'f') {
            return character - 'a' + 10;
        }
        if (character >= 'A' && character <= 'F') {
            return character - 'A' + 10;
        }
        throw new IllegalArgumentException("Malformed JSON unicode escape.");
    }

    private void expect(final char expected) {
        skipWhitespace();
        if (atEnd() || input.charAt(offset) != expected) {
            throw new IllegalArgumentException("Unexpected JSON token.");
        }
        offset++;
    }

    private boolean peek(final char expected) {
        skipWhitespace();
        return !atEnd() && input.charAt(offset) == expected;
    }

    private boolean startsWith(final String value) {
        return input.startsWith(value, offset);
    }

    private void skipWhitespace() {
        while (!atEnd()) {
            final char character = input.charAt(offset);
            if (character != ' ' && character != '\n' && character != '\r' && character != '\t') {
                return;
            }
            offset++;
        }
    }

    private boolean atEnd() {
        return offset >= input.length();
    }
}
