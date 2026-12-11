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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.egothor.kernel.analysis.document.BaselineDocumentExtractors;
import org.egothor.kernel.analysis.document.DocumentByteSource;
import org.egothor.kernel.analysis.document.DocumentFormatExtractor;
import org.egothor.kernel.analysis.document.DocumentSourceClassifier;
import org.egothor.kernel.analysis.document.DocumentSourceDescriptor;
import org.egothor.kernel.analysis.document.DocumentSourceFormat;
import org.egothor.kernel.analysis.document.DocumentSourceKind;
import org.egothor.kernel.analysis.document.ExtractedFieldValue;
import org.egothor.kernel.analysis.document.ExtractedValueKind;
import org.egothor.kernel.analysis.document.ExtractionCancellation;
import org.egothor.kernel.analysis.document.ExtractionRequest;
import org.egothor.kernel.analysis.document.ExtractionResourceLimits;
import org.egothor.kernel.analysis.document.ExtractionResult;
import org.egothor.kernel.analysis.document.ExtractionStatus;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationDocument;
import org.egothor.server.internal.document.DocumentMutationDocumentKey;
import org.egothor.server.internal.document.DocumentMutationField;
import org.egothor.server.internal.document.DocumentMutationFieldType;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.DocumentMutationStatus;
import org.egothor.server.internal.document.PutDocumentRequest;

final class DocumentSourceStreamingWriter implements HttpSourceDocumentWriter {

    private static final String EXTRACTION_POLICY_ID = "i19-default-source-extraction";
    private static final String DOCUMENT_KEY_POLICY_ID = "default-document-key";

    private final DocumentMutationService service;
    private final ExtractionResourceLimits extractionLimits;

    DocumentSourceStreamingWriter(final DocumentMutationService service) {
        this(service, ExtractionResourceLimits.defaults());
    }

    DocumentSourceStreamingWriter(
            final DocumentMutationService service,
            final ExtractionResourceLimits extractionLimits) {
        this.service = Objects.requireNonNull(service, "service");
        this.extractionLimits = Objects.requireNonNull(extractionLimits, "extractionLimits");
    }

    @Override
    public HttpSourceWriteResult write(
            final String indexId,
            final HttpSourceStreamDocument document,
            final DocumentMutationContext context) {
        final HttpSourceStreamDescriptor descriptor = document.descriptor();
        final DocumentByteSource byteSource = DocumentByteSource.copyOf(document.payload());
        final SourceKind kind = classify(descriptor, byteSource);
        if (kind == SourceKind.UNKNOWN || kind == SourceKind.INVALID) {
            return HttpSourceWriteResult.rejected(
                    "UNSUPPORTED_SOURCE_FORMAT",
                    ExtractionStatus.REJECTED_UNSUPPORTED_FORMAT.name(),
                    descriptor.contentLength());
        }
        if (kind.lightweight()) {
            if (document.payload().length > this.extractionLimits.maxInputBytes()) {
                return HttpSourceWriteResult.rejected(
                        "EXTRACTION_REJECTED_RESOURCE_LIMIT",
                        ExtractionStatus.REJECTED_RESOURCE_LIMIT.name(),
                        descriptor.contentLength());
            }
            return writeLightweight(indexId, descriptor, document.payload(), kind, context);
        }
        final DocumentSourceFormat format = kind.documentFormat();
        final DocumentFormatExtractor extractor = extractor(format);
        final ExtractionRequest request = new ExtractionRequest(
                new DocumentSourceDescriptor(
                        DocumentSourceKind.SUPPLIED_BYTES,
                        format,
                        descriptor.clientRecordId(),
                        descriptor.contentLength(),
                        EXTRACTION_POLICY_ID),
                byteSource,
                extractionLimits,
                ExtractionCancellation.none());
        final ExtractionResult extraction = extractor.extract(request);
        if (!extractionAccepted(extraction.status())) {
            return HttpSourceWriteResult.rejected(
                    "EXTRACTION_" + extraction.status().name(),
                    extraction.status().name(),
                    descriptor.contentLength());
        }
        final List<DocumentMutationField> fields = fields(extraction.values());
        if (fields.isEmpty()) {
            return HttpSourceWriteResult.rejected("EXTRACTION_EMPTY", extraction.status().name(), descriptor.contentLength());
        }
        final DocumentMutationDocument mutationDocument = new DocumentMutationDocument(
                descriptor.clientRecordId(),
                new DocumentMutationDocumentKey(
                        DOCUMENT_KEY_POLICY_ID,
                        descriptor.documentKey().getBytes(StandardCharsets.UTF_8)),
                fields,
                DocumentMetadata.utf8(heavyMetadataJson(descriptor, format, extraction).getBytes(StandardCharsets.UTF_8)));
        final DocumentMutationResult result = service.putDocument(
                new PutDocumentRequest(indexId, mutationDocument),
                context);
        if (mutationAccepted(result.status())) {
            return HttpSourceWriteResult.accepted(extraction.status().name(), descriptor.contentLength());
        }
        final String reason = result.failureReason() == null ? "MUTATION_FAILED" : result.failureReason().name();
        return HttpSourceWriteResult.rejected(reason, extraction.status().name(), descriptor.contentLength());
    }

    private HttpSourceWriteResult writeLightweight(
            final String indexId,
            final HttpSourceStreamDescriptor descriptor,
            final byte[] payload,
            final SourceKind kind,
            final DocumentMutationContext context) {
        final LightweightExtraction extraction;
        try {
            extraction = lightweightExtraction(descriptor, payload, kind);
        } catch (final CharacterCodingException exception) {
            ignoreMalformedInput(exception);
            return HttpSourceWriteResult.rejected(
                    "EXTRACTION_REJECTED_MALFORMED_INPUT",
                    ExtractionStatus.REJECTED_MALFORMED_INPUT.name(),
                    descriptor.contentLength());
        }
        if (extraction.fields().isEmpty()) {
            return HttpSourceWriteResult.rejected(
                    "EXTRACTION_EMPTY",
                    ExtractionStatus.EXTRACTED.name(),
                    descriptor.contentLength());
        }
        final DocumentMutationDocument mutationDocument = new DocumentMutationDocument(
                descriptor.clientRecordId(),
                new DocumentMutationDocumentKey(
                        DOCUMENT_KEY_POLICY_ID,
                        descriptor.documentKey().getBytes(StandardCharsets.UTF_8)),
                extraction.fields(),
                DocumentMetadata.utf8(lightweightMetadataJson(descriptor, kind, extraction).getBytes(StandardCharsets.UTF_8)));
        final DocumentMutationResult result = service.putDocument(
                new PutDocumentRequest(indexId, mutationDocument),
                context);
        if (mutationAccepted(result.status())) {
            return HttpSourceWriteResult.accepted(ExtractionStatus.EXTRACTED.name(), descriptor.contentLength());
        }
        final String reason = result.failureReason() == null ? "MUTATION_FAILED" : result.failureReason().name();
        return HttpSourceWriteResult.rejected(reason, ExtractionStatus.EXTRACTED.name(), descriptor.contentLength());
    }

    private SourceKind classify(
            final HttpSourceStreamDescriptor descriptor,
            final DocumentByteSource byteSource) {
        final SourceKind declared = declaredFormat(descriptor.contentType());
        if (declared != SourceKind.UNKNOWN) {
            return declared;
        }
        return SourceKind.from(DocumentSourceClassifier.detectFormat(byteSource, extractionLimits));
    }

    private static SourceKind declaredFormat(final String contentType) {
        final int parameterIndex = contentType.indexOf(';');
        final String mediaType = normalizedMediaType(contentType, parameterIndex);
        if ("text/plain".equals(mediaType)) {
            return lightweightParametersAccepted(contentType, parameterIndex) ? SourceKind.TEXT_PLAIN : SourceKind.INVALID;
        }
        if ("text/markdown".equals(mediaType) || "text/x-markdown".equals(mediaType)) {
            return lightweightParametersAccepted(contentType, parameterIndex) ? SourceKind.MARKDOWN : SourceKind.INVALID;
        }
        if ("text/html".equals(mediaType)) {
            return lightweightParametersAccepted(contentType, parameterIndex) ? SourceKind.HTML : SourceKind.INVALID;
        }
        if (mediaType.contains("pdf")) {
            return SourceKind.PDF;
        }
        if (mediaType.contains("wordprocessingml") || mediaType.contains("officedocument.wordprocessingml")) {
            return SourceKind.DOCX;
        }
        if (mediaType.contains("msword")) {
            return SourceKind.DOC;
        }
        if (mediaType.contains("opendocument.text")) {
            return SourceKind.ODT;
        }
        return SourceKind.UNKNOWN;
    }

    private static String normalizedMediaType(final String contentType, final int parameterIndex) {
        final String mediaType = parameterIndex >= 0 ? contentType.substring(0, parameterIndex) : contentType;
        return mediaType.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean lightweightParametersAccepted(final String contentType, final int parameterIndex) {
        if (parameterIndex < 0) {
            return true;
        }
        boolean charsetSeen = false;
        int position = parameterIndex + 1;
        while (position < contentType.length()) {
            final int nextParameterIndex = contentType.indexOf(';', position);
            final int end = nextParameterIndex >= 0 ? nextParameterIndex : contentType.length();
            final String parameter = contentType.substring(position, end).trim();
            if (parameter.isEmpty()) {
                return false;
            }
            final int equalsIndex = parameter.indexOf('=');
            if (equalsIndex <= 0 || equalsIndex == parameter.length() - 1) {
                return false;
            }
            final String name = parameter.substring(0, equalsIndex).trim().toLowerCase(Locale.ROOT);
            String value = parameter.substring(equalsIndex + 1).trim();
            if (name.isEmpty() || value.isEmpty()) {
                return false;
            }
            if (!"charset".equals(name) || charsetSeen) {
                return false;
            }
            charsetSeen = true;
            if (value.length() >= 2 && value.charAt(0) == '"' && value.charAt(value.length() - 1) == '"') {
                value = value.substring(1, value.length() - 1);
            } else if (value.indexOf('"') >= 0) {
                return false;
            }
            if (!"utf-8".equalsIgnoreCase(value)) {
                return false;
            }
            if (nextParameterIndex >= 0 && nextParameterIndex == contentType.length() - 1) {
                return false;
            }
            position = end + 1;
        }
        return charsetSeen;
    }

    private static DocumentFormatExtractor extractor(final DocumentSourceFormat format) {
        return switch (format) {
            case PDF -> BaselineDocumentExtractors.pdf();
            case DOC -> BaselineDocumentExtractors.doc();
            case DOCX -> BaselineDocumentExtractors.docx();
            case ODT -> BaselineDocumentExtractors.odt();
            case UNKNOWN -> throw new IllegalArgumentException("Unknown source format has no extractor.");
        };
    }

    private static boolean extractionAccepted(final ExtractionStatus status) {
        return status == ExtractionStatus.EXTRACTED || status == ExtractionStatus.PARTIAL_WITH_DIAGNOSTICS;
    }

    private static boolean mutationAccepted(final DocumentMutationStatus status) {
        return switch (status) {
            case ACCEPTED, ADDED, UPDATED, MUTATED -> true;
            case DELETED, NOT_FOUND, REJECTED, FAILED -> false;
        };
    }

    private static List<DocumentMutationField> fields(final List<ExtractedFieldValue> values) {
        final ArrayList<DocumentMutationField> fields = new ArrayList<>(values.size());
        for (final ExtractedFieldValue value : values) {
            if (!value.text().isBlank()) {
                fields.add(new DocumentMutationField(
                        value.fieldName(),
                        DocumentMutationFieldType.TEXT,
                        value.text().getBytes(StandardCharsets.UTF_8)));
            }
        }
        return List.copyOf(fields);
    }

    private LightweightExtraction lightweightExtraction(
            final HttpSourceStreamDescriptor descriptor,
            final byte[] payload,
            final SourceKind kind) throws CharacterCodingException {
        final String decoded = decodeUtf8(payload);
        final String body = switch (kind) {
            case TEXT_PLAIN -> decoded;
            case MARKDOWN -> decoded;
            case HTML -> htmlVisibleText(decoded);
            case PDF, DOC, DOCX, ODT, UNKNOWN, INVALID -> throw new IllegalArgumentException("Source kind is not lightweight.");
        };
        final String title = switch (kind) {
            case TEXT_PLAIN -> firstUsableLine(decoded);
            case MARKDOWN -> firstMarkdownHeading(decoded);
            case HTML -> firstHtmlTitle(decoded);
            case PDF, DOC, DOCX, ODT, UNKNOWN, INVALID -> throw new IllegalArgumentException("Source kind is not lightweight.");
        };
        final String description = switch (kind) {
            case TEXT_PLAIN -> firstDescription(decoded, false);
            case MARKDOWN -> firstDescription(decoded, true);
            case HTML -> firstDescription(body, false);
            case PDF, DOC, DOCX, ODT, UNKNOWN, INVALID -> throw new IllegalArgumentException("Source kind is not lightweight.");
        };
        final ArrayList<DocumentMutationField> fields = new ArrayList<>(1);
        final String normalizedBody = normalizeBody(body);
        boolean truncated = false;
        if (normalizedBody != null) {
            final TextLimit bodyLimit = limit(normalizedBody, extractionLimits.maxFieldValueCharacters());
            truncated = bodyLimit.truncated();
            fields.add(new DocumentMutationField(
                    "body",
                    DocumentMutationFieldType.TEXT,
                    bodyLimit.text().getBytes(StandardCharsets.UTF_8)));
        }
        final String fallbackTitle = title == null ? sourceFallbackTitle(descriptor.sourceUrl()) : title;
        return new LightweightExtraction(
                List.copyOf(fields),
                fallbackTitle,
                description,
                truncated);
    }

    private static String decodeUtf8(final byte[] payload) throws CharacterCodingException {
        final CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return decoder.decode(ByteBuffer.wrap(payload)).toString();
    }

    private static String normalizeBody(final String value) {
        final String normalized = normalizeText(value);
        return normalized == null ? null : normalized;
    }

    private static String firstMarkdownHeading(final String source) {
        int lineStart = 0;
        while (lineStart <= source.length()) {
            final int lineEnd = lineEnd(source, lineStart);
            final String line = source.substring(lineStart, lineEnd).trim();
            if (line.startsWith("# ") && line.length() > 2) {
                return normalizeText(line.substring(2));
            }
            lineStart = nextLineStart(source, lineEnd);
            if (lineStart < 0) {
                return null;
            }
        }
        return null;
    }

    private static String firstDescription(final String source, final boolean markdown) {
        final StringBuilder builder = new StringBuilder(256);
        int lineStart = 0;
        while (lineStart <= source.length()) {
            final int lineEnd = lineEnd(source, lineStart);
            final String line = source.substring(lineStart, lineEnd).trim();
            if (descriptionLine(line, markdown)) {
                final String normalized = normalizeText(markdown ? markdownDescriptionLine(line) : line);
                if (normalized != null) {
                    if (builder.length() > 0) {
                        builder.append(' ');
                    }
                    builder.append(normalized);
                    if (builder.length() >= 320) {
                        return truncateToCodePoints(builder.toString(), 320);
                    }
                }
            }
            lineStart = nextLineStart(source, lineEnd);
            if (lineStart < 0) {
                break;
            }
        }
        return builder.length() == 0 ? null : builder.toString();
    }

    private static boolean descriptionLine(final String line, final boolean markdown) {
        if (line.isEmpty()) {
            return false;
        }
        if (!markdown) {
            return true;
        }
        return !line.startsWith("#")
                && !line.startsWith("```")
                && !line.startsWith("---")
                && !line.startsWith("|");
    }

    private static String markdownDescriptionLine(final String line) {
        final StringBuilder builder = new StringBuilder(line.length());
        for (int index = 0; index < line.length(); index++) {
            final char current = line.charAt(index);
            if (current == '`'
                    || current == '*'
                    || current == '_'
                    || current == '#'
                    || current == '['
                    || current == ']'
                    || current == '('
                    || current == ')') {
                builder.append(' ');
            } else {
                builder.append(current);
            }
        }
        return builder.toString();
    }

    private static String firstUsableLine(final String source) {
        int lineStart = 0;
        while (lineStart <= source.length()) {
            final int lineEnd = lineEnd(source, lineStart);
            final String normalized = normalizeText(source.substring(lineStart, lineEnd));
            if (normalized != null) {
                return normalized;
            }
            lineStart = nextLineStart(source, lineEnd);
            if (lineStart < 0) {
                return null;
            }
        }
        return null;
    }

    private static int lineEnd(final String source, final int lineStart) {
        int lineEnd = lineStart;
        while (lineEnd < source.length()) {
            final char current = source.charAt(lineEnd);
            if (current == '\n' || current == '\r') {
                return lineEnd;
            }
            lineEnd++;
        }
        return lineEnd;
    }

    private static int nextLineStart(final String source, final int lineEnd) {
        if (lineEnd >= source.length()) {
            return -1;
        }
        int next = lineEnd + 1;
        if (source.charAt(lineEnd) == '\r' && next < source.length() && source.charAt(next) == '\n') {
            next++;
        }
        return next;
    }

    private static String firstHtmlTitle(final String html) {
        final int openStart = indexOfIgnoreCase(html, "<title", 0);
        if (openStart < 0) {
            return null;
        }
        final int openEnd = html.indexOf('>', openStart);
        if (openEnd < 0) {
            return null;
        }
        final int closeStart = indexOfIgnoreCase(html, "</title>", openEnd + 1);
        if (closeStart < 0) {
            return null;
        }
        return normalizeText(html.substring(openEnd + 1, closeStart));
    }

    private static String htmlVisibleText(final String html) {
        final StringBuilder builder = new StringBuilder(html.length());
        int index = 0;
        while (index < html.length()) {
            if (startsWithTag(html, index, "script")) {
                index = skipElement(html, index, "script");
            } else if (startsWithTag(html, index, "style")) {
                index = skipElement(html, index, "style");
            } else {
                final char current = html.charAt(index);
                if (current == '<') {
                    final int tagEnd = html.indexOf('>', index + 1);
                    if (tagEnd < 0) {
                        builder.append(' ');
                        index = html.length();
                    } else {
                        builder.append(' ');
                        index = tagEnd + 1;
                    }
                } else if (current == '&') {
                    index = appendHtmlEntity(html, index, builder);
                } else {
                    builder.append(current);
                    index++;
                }
            }
        }
        return builder.toString();
    }

    private static boolean startsWithTag(final String html, final int offset, final String tagName) {
        if (offset >= html.length() || html.charAt(offset) != '<') {
            return false;
        }
        int index = offset + 1;
        if (index < html.length() && html.charAt(index) == '/') {
            return false;
        }
        while (index < html.length() && Character.isWhitespace(html.charAt(index))) {
            index++;
        }
        final int remaining = html.length() - index;
        if (remaining < tagName.length()) {
            return false;
        }
        for (int tagIndex = 0; tagIndex < tagName.length(); tagIndex++) {
            final char left = Character.toLowerCase(html.charAt(index + tagIndex));
            if (left != tagName.charAt(tagIndex)) {
                return false;
            }
        }
        final int afterName = index + tagName.length();
        return afterName == html.length()
                || Character.isWhitespace(html.charAt(afterName))
                || html.charAt(afterName) == '>'
                || html.charAt(afterName) == '/';
    }

    private static int skipElement(final String html, final int openStart, final String tagName) {
        final String closeTag = "</" + tagName + ">";
        final int closeStart = indexOfIgnoreCase(html, closeTag, openStart + 1);
        if (closeStart < 0) {
            return html.length();
        }
        return closeStart + closeTag.length();
    }

    private static int appendHtmlEntity(
            final String html,
            final int offset,
            final StringBuilder builder) {
        final int semicolon = html.indexOf(';', offset + 1);
        if (semicolon < 0 || semicolon - offset > 16) {
            builder.append('&');
            return offset + 1;
        }
        final String entity = html.substring(offset + 1, semicolon).toLowerCase(Locale.ROOT);
        switch (entity) {
            case "amp" -> builder.append('&');
            case "lt" -> builder.append('<');
            case "gt" -> builder.append('>');
            case "quot" -> builder.append('"');
            case "apos" -> builder.append('\'');
            case "nbsp" -> builder.append(' ');
            default -> builder.append(' ');
        }
        return semicolon + 1;
    }

    private static int indexOfIgnoreCase(final String source, final String needle, final int fromIndex) {
        final int max = source.length() - needle.length();
        for (int index = Math.max(0, fromIndex); index <= max; index++) {
            if (source.regionMatches(true, index, needle, 0, needle.length())) {
                return index;
            }
        }
        return -1;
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

    private static String sourceFallbackTitle(final String sourceUrl) {
        return HttpSearchResultMetadataEnvelope.sourceFallbackTitle(sourceUrl);
    }

    private static TextLimit limit(final String value, final int maxCodePoints) {
        if (value.codePointCount(0, value.length()) <= maxCodePoints) {
            return new TextLimit(value, false);
        }
        return new TextLimit(truncateToCodePoints(value, maxCodePoints), true);
    }

    private static String truncateToCodePoints(final String value, final int maxCodePoints) {
        final int endIndex = value.offsetByCodePoints(0, maxCodePoints);
        return value.substring(0, endIndex).trim();
    }

    private static String heavyMetadataJson(
            final HttpSourceStreamDescriptor descriptor,
            final DocumentSourceFormat format,
            final ExtractionResult extraction) {
        return HttpSearchResultMetadataEnvelope.rawSourceMetadata(descriptor, format, extraction);
    }

    private static String lightweightMetadataJson(
            final HttpSourceStreamDescriptor descriptor,
            final SourceKind kind,
            final LightweightExtraction extraction) {
        return HttpSearchResultMetadataEnvelope.rawSourceMetadata(
                descriptor,
                kind.sourceType(),
                ExtractionStatus.EXTRACTED.name(),
                extraction.title(),
                extraction.description(),
                extraction.truncated(),
                0L);
    }

    private static void ignoreMalformedInput(final CharacterCodingException exception) {
        Objects.requireNonNull(exception, "exception");
    }

    private enum SourceKind {
        PDF(DocumentSourceFormat.PDF, false),
        DOC(DocumentSourceFormat.DOC, false),
        DOCX(DocumentSourceFormat.DOCX, false),
        ODT(DocumentSourceFormat.ODT, false),
        TEXT_PLAIN(null, true),
        MARKDOWN(null, true),
        HTML(null, true),
        INVALID(DocumentSourceFormat.UNKNOWN, false),
        UNKNOWN(DocumentSourceFormat.UNKNOWN, false);

        private final DocumentSourceFormat documentFormat;
        private final boolean lightweight;

        SourceKind(final DocumentSourceFormat documentFormat, final boolean lightweight) {
            this.documentFormat = documentFormat;
            this.lightweight = lightweight;
        }

        static SourceKind from(final DocumentSourceFormat format) {
            return switch (format) {
                case PDF -> PDF;
                case DOC -> DOC;
                case DOCX -> DOCX;
                case ODT -> ODT;
                case UNKNOWN -> UNKNOWN;
            };
        }

        DocumentSourceFormat documentFormat() {
            return this.documentFormat;
        }

        boolean lightweight() {
            return this.lightweight;
        }

        String sourceType() {
            return name();
        }
    }

    private record LightweightExtraction(
            List<DocumentMutationField> fields,
            String title,
            String description,
            boolean truncated) {
    }

    private record TextLimit(String text, boolean truncated) {
    }
}
