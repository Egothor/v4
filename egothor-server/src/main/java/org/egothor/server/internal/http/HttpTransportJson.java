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

package org.egothor.server.internal.http;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class HttpTransportJson {

    private HttpTransportJson() {
    }

    static String quote(final String value) {
        final StringBuilder builder = new StringBuilder(value.length() + 2);
        builder.append('"');
        for (int index = 0; index < value.length(); index++) {
            final char ch = value.charAt(index);
            if (ch == '"' || ch == '\\') {
                builder.append('\\').append(ch);
            } else if (ch == '\n') {
                builder.append("\\n");
            } else if (ch == '\r') {
                builder.append("\\r");
            } else if (ch == '\t') {
                builder.append("\\t");
            } else if (ch < 0x20) {
                throw new IllegalArgumentException("JSON string contains an unsupported control character.");
            } else {
                builder.append(ch);
            }
        }
        builder.append('"');
        return builder.toString();
    }

    static String stringArray(final List<String> values) {
        final StringBuilder builder = new StringBuilder(values.size() * 16 + 2);
        builder.append('[');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append(quote(values.get(index)));
        }
        builder.append(']');
        return builder.toString();
    }

    static Map<String, Object> parseObject(final String text) {
        final Object value = new Parser(text).parseDocument();
        if (value instanceof Map<?, ?> map) {
            final LinkedHashMap<String, Object> result = new LinkedHashMap<>();
            for (final Map.Entry<?, ?> entry : map.entrySet()) {
                result.put((String) entry.getKey(), entry.getValue());
            }
            return result;
        }
        throw new IllegalArgumentException("JSON document must be an object.");
    }

    static String requireString(final Map<String, Object> object, final String name, final int maxLength) {
        final Object value = object.get(name);
        if (value instanceof String text && !text.isBlank() && text.length() <= maxLength) {
            return text;
        }
        throw new IllegalArgumentException("JSON field is missing or invalid.");
    }

    static String optionalString(final Map<String, Object> object, final String name, final int maxLength) {
        final Object value = object.get(name);
        if (value == null) {
            return null;
        }
        if (value instanceof String text && text.length() <= maxLength) {
            return text;
        }
        throw new IllegalArgumentException("JSON field is invalid.");
    }

    static long optionalLong(final Map<String, Object> object, final String name, final long defaultValue) {
        final Object value = object.get(name);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Long number) {
            return number.longValue();
        }
        throw new IllegalArgumentException("JSON numeric field is invalid.");
    }

    @SuppressWarnings("unchecked")
    static List<Object> requireArray(final Map<String, Object> object, final String name) {
        final Object value = object.get(name);
        if (value instanceof List<?> list) {
            return (List<Object>) list;
        }
        throw new IllegalArgumentException("JSON array field is missing.");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> requireObject(final Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        throw new IllegalArgumentException("JSON array item must be an object.");
    }

    private static final class Parser {

        private final String text;
        private int index;

        Parser(final String text) {
            this.text = text;
        }

        Object parseDocument() {
            final Object value = parseValue();
            skipWhitespace();
            if (index != text.length()) {
                throw new IllegalArgumentException("JSON document has trailing content.");
            }
            return value;
        }

        private Object parseValue() {
            skipWhitespace();
            if (index >= text.length()) {
                throw new IllegalArgumentException("JSON value is missing.");
            }
            final char ch = text.charAt(index);
            return switch (ch) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true", Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null", null);
                default -> parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            index++;
            final LinkedHashMap<String, Object> values = new LinkedHashMap<>();
            skipWhitespace();
            if (consume('}')) {
                return values;
            }
            do {
                skipWhitespace();
                final String name = parseString();
                skipWhitespace();
                require(':');
                if (values.containsKey(name)) {
                    throw new IllegalArgumentException("JSON object contains a duplicate field.");
                }
                values.put(name, parseValue());
                skipWhitespace();
            } while (consume(','));
            require('}');
            return values;
        }

        private List<Object> parseArray() {
            index++;
            final ArrayList<Object> values = new ArrayList<>();
            skipWhitespace();
            if (consume(']')) {
                return values;
            }
            do {
                values.add(parseValue());
                skipWhitespace();
            } while (consume(','));
            require(']');
            return values;
        }

        private String parseString() {
            require('"');
            final StringBuilder builder = new StringBuilder();
            while (index < text.length()) {
                final char ch = text.charAt(index);
                index++;
                if (ch == '"') {
                    return builder.toString();
                }
                if (ch == '\\') {
                    builder.append(parseEscaped());
                } else {
                    if (ch < 0x20) {
                        throw new IllegalArgumentException("JSON string contains a control character.");
                    }
                    builder.append(ch);
                }
            }
            throw new IllegalArgumentException("JSON string is not terminated.");
        }

        private char parseEscaped() {
            if (index >= text.length()) {
                throw new IllegalArgumentException("JSON escape is incomplete.");
            }
            final char ch = text.charAt(index);
            index++;
            return switch (ch) {
                case '"', '\\', '/' -> ch;
                case 'b' -> '\b';
                case 'f' -> '\f';
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                default -> throw new IllegalArgumentException("JSON escape is unsupported.");
            };
        }

        private Object parseNumber() {
            final int start = index;
            while (index < text.length()) {
                final char ch = text.charAt(index);
                if ((ch >= '0' && ch <= '9') || ch == '-') {
                    index++;
                } else {
                    break;
                }
            }
            if (start == index) {
                throw new IllegalArgumentException("JSON value is invalid.");
            }
            return Long.valueOf(text.substring(start, index));
        }

        private Object parseLiteral(final String literal, final Object value) {
            if (!text.startsWith(literal, index)) {
                throw new IllegalArgumentException("JSON literal is invalid.");
            }
            index += literal.length();
            return value;
        }

        private void skipWhitespace() {
            while (index < text.length()) {
                final char ch = text.charAt(index);
                if (ch == ' ' || ch == '\n' || ch == '\r' || ch == '\t') {
                    index++;
                } else {
                    break;
                }
            }
        }

        private boolean consume(final char expected) {
            if (index < text.length() && text.charAt(index) == expected) {
                index++;
                return true;
            }
            return false;
        }

        private void require(final char expected) {
            if (!consume(expected)) {
                throw new IllegalArgumentException("JSON punctuation is missing.");
            }
        }
    }
}
