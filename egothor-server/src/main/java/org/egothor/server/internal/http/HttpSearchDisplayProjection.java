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

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.doc.DocumentMetadata;

final class HttpSearchDisplayProjection {

    static final String PROFILE_V1 = "egothor.search-result.v1";
    static final String PROFILE_V2 = "egothor.search-result.v2";

    private static final int MAX_URL_LENGTH = 2_048;
    private static final int MAX_TITLE_LENGTH = 160;
    private static final int MAX_DESCRIPTION_LENGTH = 320;
    private static final int MAX_SOURCE_LENGTH = 120;
    private static final int MAX_MODIFIED_AT_LENGTH = 64;
    private static final int MAX_CONTENT_TYPE_LENGTH = 80;

    private HttpSearchDisplayProjection() {
    }

    static DisplayMetadata project(final DocumentMetadata metadata) {
        if (metadata == null) {
            return DisplayMetadata.stateOnly(DisplayMetadataState.ABSENT);
        }
        if (metadata.formatId() != DocumentMetadata.FORMAT_UTF8) {
            return DisplayMetadata.stateOnly(DisplayMetadataState.UNSUPPORTED_FORMAT);
        }
        final Map<String, Object> object;
        try {
            object = HttpTransportJson.parseObject(metadata.utf8Text());
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            ignoreProjectionFailure(exception);
            return DisplayMetadata.stateOnly(DisplayMetadataState.MALFORMED);
        }
        try {
            final String schema = metadataSchema(object);
            if (PROFILE_V1.equals(schema)) {
                return projectV1(object);
            }
            if (PROFILE_V2.equals(schema)) {
                return projectV2(object);
            }
            return DisplayMetadata.stateOnly(DisplayMetadataState.UNSUPPORTED_SCHEMA);
        } catch (final IllegalArgumentException exception) {
            ignoreProjectionFailure(exception);
            return DisplayMetadata.stateOnly(DisplayMetadataState.MALFORMED);
        }
    }

    private static DisplayMetadata projectV1(final Map<String, Object> object) {
        final String title = optionalString(object, "title", MAX_TITLE_LENGTH);
        final String description = optionalString(object, "description", MAX_DESCRIPTION_LENGTH);
        final String source = optionalString(object, "source", MAX_SOURCE_LENGTH);
        final String modifiedAt = optionalString(object, "modifiedAt", MAX_MODIFIED_AT_LENGTH);
        final String contentType = optionalString(object, "contentType", MAX_CONTENT_TYPE_LENGTH);
        final UrlProjection url = safeUrl(optionalString(object, "url", MAX_URL_LENGTH));
        return availableOrMalformed(PROFILE_V1, title, description, source, modifiedAt, contentType, url);
    }

    private static DisplayMetadata projectV2(final Map<String, Object> object) {
        final Map<String, Object> sourceObject = optionalObject(object, "source");
        final Map<String, Object> displayObject = optionalObject(object, "display");
        final String title = firstOptionalString(displayObject, object, "title", MAX_TITLE_LENGTH);
        final String description = firstOptionalString(displayObject, object, "description", MAX_DESCRIPTION_LENGTH);
        final String source = firstOptionalString(sourceObject, object, "label", "sourceType", MAX_SOURCE_LENGTH);
        final String modifiedAt = firstOptionalString(sourceObject, object, "lastModified", "modifiedAt", MAX_MODIFIED_AT_LENGTH);
        final String contentType = firstOptionalString(sourceObject, object, "contentType", MAX_CONTENT_TYPE_LENGTH);
        final UrlProjection url = safeUrl(firstOptionalString(sourceObject, object, "url", MAX_URL_LENGTH));
        return availableOrMalformed(PROFILE_V2, title, description, source, modifiedAt, contentType, url);
    }

    private static String firstOptionalString(
            final Map<String, Object> primary,
            final Map<String, Object> secondary,
            final String name,
            final int maxLength) {
        final String primaryValue = optionalString(primary, name, maxLength);
        if (primaryValue != null) {
            return primaryValue;
        }
        return optionalString(secondary, name, maxLength);
    }

    private static String firstOptionalString(
            final Map<String, Object> primary,
            final Map<String, Object> secondary,
            final String primaryName,
            final String secondaryName,
            final int maxLength) {
        final String primaryValue = optionalString(primary, primaryName, maxLength);
        if (primaryValue != null) {
            return primaryValue;
        }
        final String alternatePrimaryValue = optionalString(primary, secondaryName, maxLength);
        if (alternatePrimaryValue != null) {
            return alternatePrimaryValue;
        }
        final String secondaryValue = optionalString(secondary, primaryName, maxLength);
        if (secondaryValue != null) {
            return secondaryValue;
        }
        return optionalString(secondary, secondaryName, maxLength);
    }

    private static DisplayMetadata availableOrMalformed(
            final String profile,
            final String title,
            final String description,
            final String source,
            final String modifiedAt,
            final String contentType,
            final UrlProjection url) {
        if (title == null
                && description == null
                && source == null
                && modifiedAt == null
                && contentType == null
                && url.value == null) {
            return DisplayMetadata.stateOnly(DisplayMetadataState.MALFORMED);
        }
        return new DisplayMetadata(
                DisplayMetadataState.AVAILABLE,
                profile,
                url.value,
                title,
                description,
                source,
                modifiedAt,
                contentType,
                url.warning ? List.of(DisplayMetadataWarning.UNSAFE_URL_REJECTED) : List.of());
    }

    private static String metadataSchema(final Map<String, Object> object) {
        final int maxLength = Math.max(PROFILE_V1.length(), PROFILE_V2.length());
        final String schema = optionalString(object, "schema", maxLength);
        if (schema != null) {
            return schema;
        }
        return optionalString(object, "profile", maxLength);
    }

    private static Map<String, Object> optionalObject(
            final Map<String, Object> object,
            final String name) {
        final Object value = object.get(name);
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Display metadata field is not an object.");
        }
        for (final Object key : map.keySet()) {
            if (!(key instanceof String)) {
                throw new IllegalArgumentException("Display metadata object contains a non-string key.");
            }
        }
        @SuppressWarnings("unchecked")
        final Map<String, Object> stringMap = (Map<String, Object>) map;
        return stringMap;
    }

    private static String optionalString(
            final Map<String, Object> object,
            final String name,
            final int maxLength) {
        final Object value = object.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("Display metadata field is not a string.");
        }
        final String trimmed = text.trim();
        if (trimmed.isEmpty() || trimmed.length() > maxLength) {
            throw new IllegalArgumentException("Display metadata field is blank or too long.");
        }
        for (int position = 0; position < trimmed.length(); position++) {
            final char character = trimmed.charAt(position);
            if (character < 0x20 && character != '\n' && character != '\r' && character != '\t') {
                throw new IllegalArgumentException("Display metadata contains an unsupported control character.");
            }
        }
        return trimmed;
    }

    private static UrlProjection safeUrl(final String value) {
        if (value == null) {
            return new UrlProjection(null, false);
        }
        if (value.startsWith("/") && !value.startsWith("//") && !value.contains("\\")) {
            return new UrlProjection(value, false);
        }
        try {
            final URI uri = new URI(value);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null) {
                return new UrlProjection(uri.toASCIIString(), false);
            }
        } catch (final URISyntaxException exception) {
            ignoreProjectionFailure(exception);
        }
        return new UrlProjection(null, true);
    }

    private static void ignoreProjectionFailure(final Exception exception) {
        java.util.Objects.requireNonNull(exception, "exception");
    }

    enum DisplayMetadataState {
        ABSENT,
        AVAILABLE,
        NOT_RETURNED,
        UNSUPPORTED_FORMAT,
        MALFORMED,
        UNSUPPORTED_SCHEMA
    }

    enum DisplayMetadataWarning {
        UNSAFE_URL_REJECTED
    }

    record DisplayMetadata(
            DisplayMetadataState state,
            String profile,
            String url,
            String title,
            String description,
            String source,
            String modifiedAt,
            String contentType,
            List<DisplayMetadataWarning> warnings) {

        DisplayMetadata {
            state = java.util.Objects.requireNonNull(state, "state");
            warnings = List.copyOf(java.util.Objects.requireNonNull(warnings, "warnings"));
        }

        static DisplayMetadata stateOnly(final DisplayMetadataState state) {
            return new DisplayMetadata(state, null, null, null, null, null, null, null, List.of());
        }

        String toJson() {
            final StringBuilder builder = new StringBuilder(160);
            builder.append("{\"state\":").append(HttpTransportJson.quote(state.name()));
            appendOptional(builder, "profile", profile);
            appendOptional(builder, "url", url);
            appendOptional(builder, "title", title);
            appendOptional(builder, "description", description);
            appendOptional(builder, "source", source);
            appendOptional(builder, "modifiedAt", modifiedAt);
            appendOptional(builder, "contentType", contentType);
            if (!warnings.isEmpty()) {
                final ArrayList<String> names = new ArrayList<>(warnings.size());
                for (final DisplayMetadataWarning warning : warnings) {
                    names.add(warning.name());
                }
                builder.append(",\"warnings\":").append(HttpTransportJson.stringArray(names));
            }
            builder.append('}');
            return builder.toString();
        }

        private static void appendOptional(
                final StringBuilder builder,
                final String name,
                final String value) {
            if (value != null) {
                builder.append(',').append(HttpTransportJson.quote(name)).append(':')
                        .append(HttpTransportJson.quote(value));
            }
        }
    }

    private record UrlProjection(String value, boolean warning) {
    }
}
