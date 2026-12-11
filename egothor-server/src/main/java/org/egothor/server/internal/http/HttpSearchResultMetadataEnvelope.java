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
import java.util.List;
import org.egothor.kernel.analysis.document.DocumentSourceFormat;
import org.egothor.kernel.analysis.document.ExtractedFieldValue;
import org.egothor.kernel.analysis.document.ExtractionResult;

final class HttpSearchResultMetadataEnvelope {

    static final String SCHEMA = "egothor.search-result.v2";

    private static final int MAX_TITLE_LENGTH = 160;
    private static final int MAX_DESCRIPTION_LENGTH = 320;
    private static final int MAX_URL_LENGTH = 2_048;
    private static final int MAX_CONTENT_TYPE_LENGTH = 80;
    private static final int MAX_SOURCE_TYPE_LENGTH = 80;
    private static final int MAX_LAST_MODIFIED_LENGTH = 64;

    private HttpSearchResultMetadataEnvelope() {
    }

    static String rawSourceMetadata(
            final HttpSourceStreamDescriptor descriptor,
            final DocumentSourceFormat format,
            final ExtractionResult extraction) {
        final String sourceUrl = boundedScalar(descriptor.sourceUrl(), MAX_URL_LENGTH);
        final String displayUrl = boundedScalar(descriptor.displayUrl(), MAX_URL_LENGTH);
        final String contentType = boundedScalar(descriptor.contentType(), MAX_CONTENT_TYPE_LENGTH);
        final String lastModified = boundedScalar(descriptor.lastModified(), MAX_LAST_MODIFIED_LENGTH);
        final String sourceType = boundedScalar(format.name(), MAX_SOURCE_TYPE_LENGTH);
        final TextCandidate extractedText = firstMeaningfulText(extraction.values());
        final TextCandidate extractedTitle = firstMeaningfulTitle(extraction.values());
        final TextCandidate fallbackTitle = fallbackTitle(sourceUrl);
        final TextCandidate title = selectedTitle(extractedTitle, fallbackTitle);
        final TextCandidate description = selectedDescription(extractedText);
        final boolean sourceTruncated = wasTruncated(descriptor.sourceUrl(), sourceUrl)
                || wasTruncated(descriptor.displayUrl(), displayUrl)
                || wasTruncated(descriptor.contentType(), contentType)
                || wasTruncated(descriptor.lastModified(), lastModified)
                || wasTruncated(format.name(), sourceType);
        final boolean titleTruncated = title.truncated;
        final boolean descriptionTruncated = description.truncated;
        final boolean extractionValueTruncated = extractionValueTruncated(extraction.values());
        final boolean metadataTruncated = sourceTruncated
                || titleTruncated
                || descriptionTruncated
                || extraction.truncated()
                || extraction.provenance().truncated()
                || extractionValueTruncated;

        final StringBuilder builder = new StringBuilder(512);
        builder.append("{\"schema\":").append(HttpTransportJson.quote(SCHEMA)).append(",\"source\":{");
        boolean sourceHasPrevious = false;
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "url", sourceUrl);
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "displayUrl", displayUrl);
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "contentType", contentType);
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "sourceType", sourceType);
        sourceHasPrevious = appendLongField(builder, sourceHasPrevious, "sourceBytes", descriptor.contentLength());
        appendStringField(builder, sourceHasPrevious, "lastModified", lastModified);
        builder.append("},\"display\":{");
        boolean displayHasPrevious = false;
        displayHasPrevious = appendStringField(builder, displayHasPrevious, "title", title.text);
        displayHasPrevious = appendStringField(builder, displayHasPrevious, "description", description.text);
        displayHasPrevious = appendStringField(builder, displayHasPrevious, "titleSource", title.source);
        appendStringField(builder, displayHasPrevious, "descriptionSource", description.source);
        builder.append("},\"metadata\":{");
        boolean metadataHasPrevious = false;
        metadataHasPrevious = appendStringField(
                builder,
                metadataHasPrevious,
                "status",
                extractedText.text == null ? "FALLBACK_ONLY" : "AVAILABLE");
        metadataHasPrevious = appendBooleanField(builder, metadataHasPrevious, "truncated", metadataTruncated);
        metadataHasPrevious = appendBooleanField(builder, metadataHasPrevious, "titleTruncated", titleTruncated);
        appendBooleanField(builder, metadataHasPrevious, "descriptionTruncated", descriptionTruncated);
        builder.append("},\"extraction\":{");
        boolean extractionHasPrevious = false;
        extractionHasPrevious = appendStringField(
                builder,
                extractionHasPrevious,
                "status",
                extraction.status().name());
        extractionHasPrevious = appendStringField(
                builder,
                extractionHasPrevious,
                "sourceFormat",
                extraction.provenance().sourceFormat().name());
        extractionHasPrevious = appendBooleanField(
                builder,
                extractionHasPrevious,
                "partial",
                extraction.partial() || extraction.provenance().partial());
        extractionHasPrevious = appendBooleanField(
                builder,
                extractionHasPrevious,
                "truncated",
                extraction.truncated() || extraction.provenance().truncated());
        appendLongField(builder, extractionHasPrevious, "diagnosticCount", extraction.provenance().diagnosticCount());
        builder.append("}}");
        return builder.toString();
    }

    static String rawSourceMetadata(
            final HttpSourceStreamDescriptor descriptor,
            final String sourceTypeText,
            final String extractionStatusText,
            final String titleText,
            final String descriptionText,
            final boolean extractionTruncated,
            final long diagnosticCount) {
        final String sourceUrl = boundedScalar(descriptor.sourceUrl(), MAX_URL_LENGTH);
        final String displayUrl = boundedScalar(descriptor.displayUrl(), MAX_URL_LENGTH);
        final String contentType = boundedScalar(descriptor.contentType(), MAX_CONTENT_TYPE_LENGTH);
        final String lastModified = boundedScalar(descriptor.lastModified(), MAX_LAST_MODIFIED_LENGTH);
        final String sourceType = boundedScalar(sourceTypeText, MAX_SOURCE_TYPE_LENGTH);
        final TextCandidate fallbackTitle = fallbackTitle(sourceUrl);
        final TextCandidate title = titleText == null ? fallbackTitle : limit(titleText, MAX_TITLE_LENGTH, "EXTRACTED_TEXT");
        final TextCandidate description = descriptionText == null
                ? TextCandidate.empty()
                : limit(descriptionText, MAX_DESCRIPTION_LENGTH, "EXTRACTED_TEXT");
        final TextCandidate label = fallbackTitle(sourceUrl);
        final boolean sourceTruncated = wasTruncated(descriptor.sourceUrl(), sourceUrl)
                || wasTruncated(descriptor.displayUrl(), displayUrl)
                || wasTruncated(descriptor.contentType(), contentType)
                || wasTruncated(descriptor.lastModified(), lastModified)
                || wasTruncated(sourceTypeText, sourceType);
        final boolean metadataTruncated = sourceTruncated
                || title.truncated
                || description.truncated
                || extractionTruncated;

        final StringBuilder builder = new StringBuilder(512);
        builder.append("{\"schema\":").append(HttpTransportJson.quote(SCHEMA)).append(",\"source\":{");
        boolean sourceHasPrevious = false;
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "url", sourceUrl);
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "displayUrl", displayUrl);
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "label", label.text);
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "contentType", contentType);
        sourceHasPrevious = appendStringField(builder, sourceHasPrevious, "sourceType", sourceType);
        sourceHasPrevious = appendLongField(builder, sourceHasPrevious, "sourceBytes", descriptor.contentLength());
        appendStringField(builder, sourceHasPrevious, "lastModified", lastModified);
        builder.append("},\"display\":{");
        boolean displayHasPrevious = false;
        displayHasPrevious = appendStringField(builder, displayHasPrevious, "title", title.text);
        displayHasPrevious = appendStringField(builder, displayHasPrevious, "description", description.text);
        displayHasPrevious = appendStringField(builder, displayHasPrevious, "titleSource", title.source);
        appendStringField(builder, displayHasPrevious, "descriptionSource", description.source);
        builder.append("},\"metadata\":{");
        boolean metadataHasPrevious = false;
        metadataHasPrevious = appendStringField(
                builder,
                metadataHasPrevious,
                "status",
                titleText == null && descriptionText == null ? "FALLBACK_ONLY" : "AVAILABLE");
        metadataHasPrevious = appendBooleanField(builder, metadataHasPrevious, "truncated", metadataTruncated);
        metadataHasPrevious = appendBooleanField(builder, metadataHasPrevious, "titleTruncated", title.truncated);
        appendBooleanField(builder, metadataHasPrevious, "descriptionTruncated", description.truncated);
        builder.append("},\"extraction\":{");
        boolean extractionHasPrevious = false;
        extractionHasPrevious = appendStringField(
                builder,
                extractionHasPrevious,
                "status",
                extractionStatusText);
        extractionHasPrevious = appendStringField(
                builder,
                extractionHasPrevious,
                "sourceFormat",
                sourceType);
        extractionHasPrevious = appendBooleanField(builder, extractionHasPrevious, "partial", extractionTruncated);
        extractionHasPrevious = appendBooleanField(builder, extractionHasPrevious, "truncated", extractionTruncated);
        appendLongField(builder, extractionHasPrevious, "diagnosticCount", diagnosticCount);
        builder.append("}}");
        return builder.toString();
    }

    private static TextCandidate selectedTitle(
            final TextCandidate extractedText,
            final TextCandidate fallbackTitle) {
        if (extractedText.text != null) {
            return limit(extractedText.text, MAX_TITLE_LENGTH, "EXTRACTED_TEXT");
        }
        return fallbackTitle;
    }

    private static TextCandidate selectedDescription(final TextCandidate extractedText) {
        if (extractedText.text == null) {
            return TextCandidate.empty();
        }
        return limit(extractedText.text, MAX_DESCRIPTION_LENGTH, "EXTRACTED_TEXT");
    }

    private static TextCandidate firstMeaningfulText(final List<ExtractedFieldValue> values) {
        for (final ExtractedFieldValue value : values) {
            final String normalized = normalizeText(value.text());
            if (normalized != null) {
                return new TextCandidate(normalized, value.truncated(), "EXTRACTED_TEXT");
            }
        }
        return TextCandidate.empty();
    }

    private static TextCandidate firstMeaningfulTitle(final List<ExtractedFieldValue> values) {
        for (final ExtractedFieldValue value : values) {
            final String title = firstMeaningfulLine(value.text());
            if (title != null) {
                return new TextCandidate(title, value.truncated(), "EXTRACTED_TEXT");
            }
        }
        return TextCandidate.empty();
    }

    private static String firstMeaningfulLine(final String value) {
        int start = 0;
        for (int index = 0; index <= value.length(); index++) {
            if (index == value.length() || value.charAt(index) == '\n' || value.charAt(index) == '\r') {
                final String normalized = normalizeText(value.substring(start, index));
                if (normalized != null) {
                    return normalized;
                }
                start = index + 1;
            }
        }
        return null;
    }

    private static TextCandidate fallbackTitle(final String sourceUrl) {
        String title = "Document";
        try {
            final URI uri = URI.create(sourceUrl);
            final String path = uri.getPath();
            if (path != null && !path.isBlank()) {
                final int lastSlash = path.lastIndexOf('/');
                final String segment = lastSlash >= 0 ? path.substring(lastSlash + 1) : path;
                if (!segment.isBlank()) {
                    title = segment;
                }
            }
        } catch (final IllegalArgumentException exception) {
            ignoreFallbackFailure(exception);
        }
        final int extensionIndex = title.lastIndexOf('.');
        if (extensionIndex > 0) {
            title = title.substring(0, extensionIndex);
        }
        title = title.replace('-', ' ').replace('_', ' ');
        final String normalized = normalizeText(title);
        if (normalized == null) {
            return new TextCandidate("Document", false, "SOURCE_URL");
        }
        return limit(normalized, MAX_TITLE_LENGTH, "SOURCE_URL");
    }

    static String sourceFallbackTitle(final String sourceUrl) {
        return fallbackTitle(sourceUrl).text;
    }

    private static TextCandidate limit(
            final String text,
            final int maxLength,
            final String source) {
        if (text.codePointCount(0, text.length()) <= maxLength) {
            return new TextCandidate(text, false, source);
        }
        return new TextCandidate(truncateToCodePoints(text, maxLength), true, source);
    }

    private static String normalizeText(final String value) {
        final StringBuilder builder = new StringBuilder(value.length());
        boolean pendingSpace = false;
        int offset = 0;
        while (offset < value.length()) {
            final int codePoint = value.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isISOControl(codePoint) || Character.isWhitespace(codePoint)) {
                pendingSpace = builder.length() > 0;
            } else {
                if (pendingSpace) {
                    builder.append(' ');
                    pendingSpace = false;
                }
                builder.appendCodePoint(codePoint);
            }
        }
        final String normalized = builder.toString().trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private static String boundedScalar(final String value, final int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        final String normalized = normalizeText(value);
        if (normalized == null) {
            return null;
        }
        if (normalized.codePointCount(0, normalized.length()) <= maxLength) {
            return normalized;
        }
        return truncateToCodePoints(normalized, maxLength);
    }

    private static boolean wasTruncated(final String original, final String bounded) {
        return original != null && bounded != null && original.length() > bounded.length();
    }

    private static String truncateToCodePoints(final String value, final int maxLength) {
        final int endIndex = value.offsetByCodePoints(0, maxLength);
        return value.substring(0, endIndex).trim();
    }

    private static boolean extractionValueTruncated(final List<ExtractedFieldValue> values) {
        for (final ExtractedFieldValue value : values) {
            if (value.truncated()) {
                return true;
            }
        }
        return false;
    }

    private static boolean appendStringField(
            final StringBuilder builder,
            final boolean hasPrevious,
            final String name,
            final String value) {
        if (value == null) {
            return hasPrevious;
        }
        if (hasPrevious) {
            builder.append(',');
        }
        builder.append(HttpTransportJson.quote(name)).append(':').append(HttpTransportJson.quote(value));
        return true;
    }

    private static boolean appendBooleanField(
            final StringBuilder builder,
            final boolean hasPrevious,
            final String name,
            final boolean value) {
        appendFieldPrefix(builder, hasPrevious, name);
        builder.append(value);
        return true;
    }

    private static boolean appendLongField(
            final StringBuilder builder,
            final boolean hasPrevious,
            final String name,
            final long value) {
        appendFieldPrefix(builder, hasPrevious, name);
        builder.append(value);
        return true;
    }

    private static void appendFieldPrefix(
            final StringBuilder builder,
            final boolean hasPrevious,
            final String name) {
        if (hasPrevious) {
            builder.append(',');
        }
        builder.append(HttpTransportJson.quote(name)).append(':');
    }

    private static void ignoreFallbackFailure(final RuntimeException exception) {
        java.util.Objects.requireNonNull(exception, "exception");
    }

    private record TextCandidate(String text, boolean truncated, String source) {

        static TextCandidate empty() {
            return new TextCandidate(null, false, null);
        }
    }
}
