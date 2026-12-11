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

package org.egothor.kernel.analysis.markup;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Dependency-free Markdown baseline extractor for project documentation.
 *
 * <p>The extractor implements a deterministic, bounded, search-oriented subset selected from the
 * repository Markdown corpus. It supports ATX headings, conservative Setext headings, paragraphs,
 * unordered and ordered lists, nested-list flattening, blockquotes, fenced code blocks, Mermaid
 * fences as code text, inline code spans, inline links, Markdown image alternative text, simple
 * emphasis and strong markers, pipe tables, horizontal rules as structure, and simple safe HTML
 * {@code img} alternative text. It does not implement CommonMark compatibility, MkDocs Material
 * extension semantics, full HTML parsing, Markdown-to-HTML rendering, reference-style link
 * resolution, footnotes, definition lists, task-list state, strikethrough semantics, table of
 * contents directives, or generated-site parsing.</p>
 *
 * <p>Instances are immutable and thread-safe. Each extraction call uses local bounded scanner
 * state and local field accumulators. The extractor performs no network access, file access,
 * script execution, runtime classpath scanning, reflection, caching, or external parser dispatch.
 * Results retain only immutable field values and bounded diagnostics.</p>
 */
public final class MarkdownMarkupExtractor implements DocumentMarkupExtractor {

    private static final int FIELD_ALL_TEXT = 0;
    private static final int FIELD_HEADING = 1;
    private static final int FIELD_CODE = 2;
    private static final int FIELD_TABLE = 3;
    private static final int FIELD_LINK_TEXT = 4;
    private static final int FIELD_IMAGE_ALT = 5;
    private static final int FIELD_COUNT = 6;

    private final MarkdownMarkupExtractionConfig config;
    private final String expectedConfigFingerprint;
    private final String[] fieldNames;
    private final boolean[] enabledFields;

    /**
     * Creates a Markdown baseline extractor.
     *
     * @param config immutable Markdown extraction configuration
     * @throws NullPointerException if {@code config} is {@code null}
     */
    public MarkdownMarkupExtractor(final MarkdownMarkupExtractionConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.expectedConfigFingerprint = config.identityFingerprint();
        this.fieldNames = new String[] {
                config.allTextFieldName(),
                config.headingFieldName(),
                config.codeFieldName(),
                config.tableFieldName(),
                config.linkTextFieldName(),
                config.imageAltFieldName()
        };
        this.enabledFields = new boolean[] {
                config.emitAllText(),
                config.emitHeadingField(),
                config.emitCodeField(),
                config.emitTableField(),
                config.emitLinkTextField(),
                config.emitImageAltField()
        };
    }

    /**
     * Returns this extractor's immutable Markdown configuration.
     *
     * @return Markdown extraction configuration
     */
    public MarkdownMarkupExtractionConfig config() {
        return this.config;
    }

    /**
     * Extracts Markdown using this extractor's matching profile.
     *
     * @param input immutable Markdown source input
     * @return extracted Markdown document
     * @throws NullPointerException if {@code input} is {@code null}
     * @throws MarkdownMarkupExtractionException if extraction fails under the selected policy
     */
    public ExtractedMarkupDocument extract(final MarkupExtractionInput input) {
        return extract(input, this.config.toMarkupExtractionProfile());
    }

    /**
     * Extracts Markdown after validating that the supplied profile matches this extractor's
     * configuration.
     *
     * @param input immutable Markdown source input
     * @param profile immutable markup extraction profile
     * @return extracted Markdown document
     * @throws NullPointerException if an argument is {@code null}
     * @throws MarkdownMarkupExtractionException if extraction fails under the selected policy
     */
    @Override
    public ExtractedMarkupDocument extract(
            final MarkupExtractionInput input,
            final MarkupExtractionProfile profile) {
        final MarkupExtractionInput checkedInput = Objects.requireNonNull(input, "input");
        validateProfile(Objects.requireNonNull(profile, "profile"));
        final ExtractionWorkspace workspace = new ExtractionWorkspace(
                this.fieldNames,
                this.enabledFields,
                this.config.resourceLimits());
        final Scanner scanner = new Scanner(checkedInput.sourceText(), workspace, this.config);
        return scanner.extract();
    }

    private void validateProfile(final MarkupExtractionProfile profile) {
        if (!MarkdownMarkupExtractionConfig.EXTRACTOR_KIND.equals(profile.extractorKind())
                || !MarkdownMarkupExtractionConfig.EXTRACTOR_VERSION.equals(profile.extractorVersion())) {
            throw failure(
                    "Markup extraction profile does not match the Markdown extractor.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    MarkupDiagnosticSeverity.ERROR,
                    "Markdown extractor requires its own profile kind and version.",
                    MarkupDiagnostics.empty());
        }
        if (profile.malformedInputPolicy() != this.config.malformedInputPolicy()) {
            throw failure(
                    "Markup extraction profile malformed-input policy does not match the Markdown configuration.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    MarkupDiagnosticSeverity.ERROR,
                    "Markdown malformed-input policy differs from the extractor configuration.",
                    MarkupDiagnostics.empty());
        }
        if (!this.config.resourceLimits().equals(profile.resourceLimits())) {
            throw failure(
                    "Markup extraction profile resource limits do not match the Markdown configuration.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    MarkupDiagnosticSeverity.ERROR,
                    "Markdown profile resource limits differ from the extractor configuration.",
                    MarkupDiagnostics.empty());
        }
        final String actualFingerprint = profile.options().get("markdown.config.fingerprint");
        if (!this.expectedConfigFingerprint.equals(actualFingerprint)) {
            throw failure(
                    "Markup extraction profile fingerprint does not match the Markdown configuration.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    MarkupDiagnosticSeverity.ERROR,
                    "Markdown profile fingerprint differs from the extractor configuration.",
                    MarkupDiagnostics.empty());
        }
    }

    private static MarkdownMarkupExtractionException failure(
            final String message,
            final MarkupDiagnosticCode code,
            final MarkupDiagnosticSeverity severity,
            final String diagnosticMessage,
            final MarkupDiagnostics existingDiagnostics) {
        final ArrayList<MarkupDiagnostic> diagnostics = new ArrayList<>(existingDiagnostics.size() + 1);
        diagnostics.addAll(existingDiagnostics.all());
        diagnostics.add(new MarkupDiagnostic(
                code,
                severity,
                diagnosticMessage,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET));
        return new MarkdownMarkupExtractionException(
                message,
                MarkupDiagnostics.retained(diagnostics, existingDiagnostics.discardedDiagnosticCount()));
    }

    private static final class Scanner {

        private final String source;
        private final ExtractionWorkspace workspace;
        private final MarkdownMarkupExtractionConfig config;
        private final BoundedDiagnosticSink diagnostics;
        private long inputBytes;
        private boolean previousLineWasListItem;

        Scanner(
                final String source,
                final ExtractionWorkspace workspace,
                final MarkdownMarkupExtractionConfig config) {
            this.source = source;
            this.workspace = workspace;
            this.config = config;
            this.diagnostics = new BoundedDiagnosticSink(config.resourceLimits());
        }

        ExtractedMarkupDocument extract() {
            int lineStart = 0;
            while (lineStart < this.source.length()) {
                final int lineEnd = lineEnd(lineStart);
                final int nextLineStart = nextLineStart(lineEnd);
                accountLine(lineStart, nextLineStart);
                if (lineEnd - lineStart > this.config.maxLineChars()) {
                    throw resourceFailure("Markdown source line exceeds maxLineChars.",
                            "Markdown source line exceeded the configured length limit.");
                }

                final int first = skipSpaces(lineStart, lineEnd);
                if (first >= lineEnd) {
                    this.previousLineWasListItem = false;
                    lineStart = nextLineStart;
                } else {
                    final Fence fence = openingFence(lineStart, lineEnd);
                    if (fence != null) {
                        lineStart = readFence(fence, nextLineStart);
                    } else if (isHorizontalRule(first, lineEnd)) {
                        this.previousLineWasListItem = false;
                        lineStart = nextLineStart;
                    } else if (isTableStart(lineStart, lineEnd, nextLineStart)) {
                        lineStart = readTable(lineStart, nextLineStart);
                    } else {
                        lineStart = readNonTableLine(lineStart, lineEnd, nextLineStart);
                    }
                }
            }
            return this.workspace.toDocument(this.diagnostics.toDiagnostics());
        }

        private int readNonTableLine(
                final int lineStart,
                final int lineEnd,
                final int nextLineStart) {
            final Heading atxHeading = atxHeading(lineStart, lineEnd);
            if (atxHeading != null) {
                emitInline(atxHeading.textStart, atxHeading.textEnd, MarkupZoneKind.HEADING);
                this.previousLineWasListItem = false;
                return nextLineStart;
            }
            final int nextLineEnd = nextLineStart < this.source.length() ? lineEnd(nextLineStart) : nextLineStart;
            if (isSetextUnderline(nextLineStart, nextLineEnd) && !looksSpecialBlock(lineStart, lineEnd)) {
                final int afterUnderline = nextLineStart(nextLineEnd);
                accountLine(nextLineStart, afterUnderline);
                if (nextLineEnd - nextLineStart > this.config.maxLineChars()) {
                    throw resourceFailure("Markdown Setext underline exceeds maxLineChars.",
                            "Markdown Setext underline exceeded the configured length limit.");
                }
                emitInline(trimStart(lineStart, lineEnd), trimEnd(lineStart, lineEnd), MarkupZoneKind.HEADING);
                this.previousLineWasListItem = false;
                return afterUnderline;
            }
            final int strippedQuote = stripBlockquote(lineStart, lineEnd);
            if (strippedQuote >= 0) {
                emitInline(trimStart(strippedQuote, lineEnd), trimEnd(strippedQuote, lineEnd), MarkupZoneKind.BLOCKQUOTE);
                this.previousLineWasListItem = false;
                return nextLineStart;
            }
            final ListItem listItem = listItem(lineStart, lineEnd);
            if (listItem != null) {
                emitInline(listItem.textStart, trimEnd(listItem.textStart, lineEnd), MarkupZoneKind.LIST_ITEM);
                this.previousLineWasListItem = true;
                return nextLineStart;
            }
            if (this.previousLineWasListItem && countLeadingSpaces(lineStart, lineEnd) >= 2) {
                emitInline(trimStart(lineStart, lineEnd), trimEnd(lineStart, lineEnd), MarkupZoneKind.LIST_ITEM);
                return nextLineStart;
            }
            emitInline(trimStart(lineStart, lineEnd), trimEnd(lineStart, lineEnd), MarkupZoneKind.BODY);
            this.previousLineWasListItem = false;
            return nextLineStart;
        }

        private int readFence(final Fence fence, final int contentStart) {
            int lineStart = contentStart;
            boolean closed = false;
            while (lineStart < this.source.length()) {
                final int lineEnd = lineEnd(lineStart);
                final int nextLineStart = nextLineStart(lineEnd);
                accountLine(lineStart, nextLineStart);
                if (lineEnd - lineStart > this.config.maxLineChars()) {
                    throw resourceFailure("Markdown fenced code line exceeds maxLineChars.",
                            "Markdown fenced code line exceeded the configured length limit.");
                }
                if (closingFence(lineStart, lineEnd, fence)) {
                    closed = true;
                    lineStart = nextLineStart;
                    break;
                }
                this.workspace.startTextEvent();
                this.workspace.appendVisible(MarkupZoneKind.CODE_BLOCK, this.source, lineStart, lineEnd);
                lineStart = nextLineStart;
            }
            this.previousLineWasListItem = false;
            if (!closed) {
                final MarkupDiagnostics currentDiagnostics;
                this.diagnostics.warning(
                        MarkupDiagnosticCode.MALFORMED_INPUT,
                        "Markdown fenced code block was not closed before input ended.");
                currentDiagnostics = this.diagnostics.toDiagnostics();
                if (this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
                    throw failure(
                            "Markdown fenced code block is unterminated.",
                            MarkupDiagnosticCode.MALFORMED_INPUT,
                            MarkupDiagnosticSeverity.ERROR,
                            "Markdown fenced code block was not closed before input ended.",
                            currentDiagnostics);
                }
            }
            return lineStart;
        }

        private int readTable(final int headerStart, final int separatorStart) {
            emitTableRow(headerStart, lineEnd(headerStart));
            final int separatorEnd = lineEnd(separatorStart);
            final int afterSeparator = nextLineStart(separatorEnd);
            accountLine(separatorStart, afterSeparator);
            if (separatorEnd - separatorStart > this.config.maxLineChars()) {
                throw resourceFailure("Markdown table separator exceeds maxLineChars.",
                        "Markdown table separator exceeded the configured length limit.");
            }
            int lineStart = afterSeparator;
            while (lineStart < this.source.length()) {
                final int lineEnd = lineEnd(lineStart);
                final int nextLineStart = nextLineStart(lineEnd);
                if (!isTableRow(lineStart, lineEnd)) {
                    break;
                }
                accountLine(lineStart, nextLineStart);
                if (lineEnd - lineStart > this.config.maxLineChars()) {
                    throw resourceFailure("Markdown table line exceeds maxLineChars.",
                            "Markdown table line exceeded the configured length limit.");
                }
                emitTableRow(lineStart, lineEnd);
                lineStart = nextLineStart;
            }
            this.previousLineWasListItem = false;
            return lineStart;
        }

        private void emitTableRow(final int start, final int end) {
            int columnCount = 0;
            int cellStart = start;
            int cellEnd = end;
            if (cellStart < cellEnd && this.source.charAt(cellStart) == '|') {
                cellStart++;
            }
            if (cellEnd > cellStart && this.source.charAt(cellEnd - 1) == '|') {
                cellEnd--;
            }
            int currentStart = cellStart;
            for (int index = cellStart; index <= cellEnd; index++) {
                if (index == cellEnd || this.source.charAt(index) == '|') {
                    columnCount++;
                    if (columnCount > this.config.maxTableColumns()) {
                        throw resourceFailure("Markdown table exceeds maxTableColumns.",
                                "Markdown table exceeded the configured column limit.");
                    }
                    emitInline(trimStart(currentStart, index), trimEnd(currentStart, index), MarkupZoneKind.TABLE_TEXT);
                    currentStart = index + 1;
                }
            }
        }

        private void emitInline(
                final int start,
                final int end,
                final MarkupZoneKind baseZone) {
            int index = start;
            while (index < end) {
                final char ch = this.source.charAt(index);
                if (ch == '`') {
                    final int closing = indexOf('`', index + 1, end);
                    if (closing > index + 1) {
                        this.workspace.startTextEvent();
                        this.workspace.appendVisible(baseZone, this.source, index + 1, closing);
                        this.workspace.appendSpecial(MarkupZoneKind.INLINE_CODE, this.source, index + 1, closing);
                        index = closing + 1;
                    } else {
                        this.workspace.startTextEvent();
                        this.workspace.appendVisible(baseZone, this.source, index, index + 1);
                        index++;
                    }
                } else if (ch == '!' && index + 1 < end && this.source.charAt(index + 1) == '[') {
                    final InlineSpan span = linkOrImage(index, end, true);
                    if (span != null) {
                        emitSpanText(span.labelStart, span.labelEnd, baseZone, MarkupZoneKind.IMAGE_ALT_TEXT);
                        index = span.end;
                    } else {
                        this.workspace.startTextEvent();
                        this.workspace.appendVisible(baseZone, this.source, index, index + 1);
                        index++;
                    }
                } else if (ch == '[') {
                    final InlineSpan span = linkOrImage(index, end, false);
                    if (span != null) {
                        emitSpanText(span.labelStart, span.labelEnd, baseZone, MarkupZoneKind.LINK_TEXT);
                        index = span.end;
                    } else {
                        this.workspace.startTextEvent();
                        this.workspace.appendVisible(baseZone, this.source, index, index + 1);
                        index++;
                    }
                } else if (ch == '<' && isHtmlImageTagStart(index, end)) {
                    final HtmlImage image = htmlImage(index, end);
                    if (image != null) {
                        emitSpanText(image.altStart, image.altEnd, baseZone, MarkupZoneKind.IMAGE_ALT_TEXT);
                        index = image.end;
                    } else {
                        this.workspace.startTextEvent();
                        this.workspace.appendVisible(baseZone, this.source, index, index + 1);
                        index++;
                    }
                } else if (ch == '\\' && index + 1 < end && isEscapable(this.source.charAt(index + 1))) {
                    this.workspace.startTextEvent();
                    this.workspace.appendVisible(baseZone, this.source, index + 1, index + 2);
                    index += 2;
                } else if (ch == '*' || ch == '_') {
                    final int markerLength = index + 1 < end && this.source.charAt(index + 1) == ch ? 2 : 1;
                    final int closing = closingEmphasis(index + markerLength, end, ch, markerLength);
                    if (closing > index + markerLength) {
                        emitInline(index + markerLength, closing, baseZone);
                        index = closing + markerLength;
                    } else {
                        this.workspace.startTextEvent();
                        this.workspace.appendVisible(baseZone, this.source, index, index + markerLength);
                        index += markerLength;
                    }
                } else {
                    final int plainStart = index;
                    index++;
                    while (index < end && !isInlineControl(this.source.charAt(index))) {
                        index++;
                    }
                    this.workspace.startTextEvent();
                    this.workspace.appendVisible(baseZone, this.source, plainStart, index);
                }
            }
        }

        private void emitSpanText(
                final int start,
                final int end,
                final MarkupZoneKind baseZone,
                final MarkupZoneKind specialZone) {
            this.workspace.startTextEvent();
            this.workspace.appendVisible(baseZone, this.source, start, end);
            this.workspace.appendSpecial(specialZone, this.source, start, end);
        }

        private InlineSpan linkOrImage(
                final int start,
                final int end,
                final boolean image) {
            final int labelStart = image ? start + 2 : start + 1;
            final int closeBracket = indexOf(']', labelStart, end);
            if (closeBracket < 0) {
                return null;
            }
            if (closeBracket - labelStart > this.config.maxLinkLabelChars()) {
                throw resourceFailure("Markdown link or image label exceeds maxLinkLabelChars.",
                        "Markdown link or image label exceeded the configured length limit.");
            }
            if (closeBracket + 1 >= end || this.source.charAt(closeBracket + 1) != '(') {
                return null;
            }
            final int targetStart = closeBracket + 2;
            final int closeParen = indexOf(')', targetStart, end);
            if (closeParen < 0) {
                return null;
            }
            if (closeParen - targetStart > this.config.maxLinkTargetChars()) {
                throw resourceFailure("Markdown link or image target exceeds maxLinkTargetChars.",
                        "Markdown link or image target exceeded the configured length limit.");
            }
            return new InlineSpan(labelStart, closeBracket, closeParen + 1);
        }

        private HtmlImage htmlImage(final int start, final int end) {
            final int maxEnd = Math.min(end, start + this.config.maxHtmlTagChars() + 1);
            final int close = indexOf('>', start + 1, maxEnd);
            if (close < 0) {
                throw resourceFailure("Markdown HTML img tag exceeds maxHtmlTagChars.",
                        "Markdown HTML img tag exceeded the configured scan length limit.");
            }
            int index = start + 4;
            while (index < close) {
                index = skipSpaces(index, close);
                if (isStandaloneHtmlAttribute(index, close, "alt")) {
                    int cursor = index + 3;
                    cursor = skipSpaces(cursor, close);
                    if (cursor < close && this.source.charAt(cursor) == '=') {
                        cursor++;
                        cursor = skipSpaces(cursor, close);
                        if (cursor < close && (this.source.charAt(cursor) == '"' || this.source.charAt(cursor) == '\'')) {
                            final char quote = this.source.charAt(cursor);
                            final int altStart = cursor + 1;
                            final int altEnd = indexOf(quote, altStart, close);
                            if (altEnd >= 0) {
                                if (altEnd - altStart > this.config.maxLinkLabelChars()) {
                                    throw resourceFailure("Markdown HTML img alt text exceeds maxLinkLabelChars.",
                                            "Markdown HTML img alt text exceeded the configured length limit.");
                                }
                                return new HtmlImage(altStart, altEnd, close + 1);
                            }
                        }
                    }
                }
                index++;
            }
            return null;
        }

        private boolean isHtmlImageTagStart(final int start, final int end) {
            if (!startsWithIgnoreCase(start, end, "<img")) {
                return false;
            }
            final int afterName = start + 4;
            if (afterName >= end) {
                return false;
            }
            final char ch = this.source.charAt(afterName);
            return Character.isWhitespace(ch) || ch == '/' || ch == '>';
        }

        private boolean isStandaloneHtmlAttribute(
                final int start,
                final int end,
                final String attributeName) {
            if (!startsWithIgnoreCase(start, end, attributeName)) {
                return false;
            }
            if (start <= 0 || !Character.isWhitespace(this.source.charAt(start - 1))) {
                return false;
            }
            final int afterName = start + attributeName.length();
            return afterName < end && (Character.isWhitespace(this.source.charAt(afterName))
                    || this.source.charAt(afterName) == '=');
        }

        private Heading atxHeading(final int start, final int end) {
            int index = skipUpToThreeSpaces(start, end);
            int level = 0;
            while (index < end && this.source.charAt(index) == '#' && level < 6) {
                level++;
                index++;
            }
            if (level == 0 || (index < end && this.source.charAt(index) == '#')) {
                return null;
            }
            if (index < end && !Character.isWhitespace(this.source.charAt(index))) {
                return null;
            }
            index = skipSpaces(index, end);
            int textEnd = trimEnd(index, end);
            int closing = textEnd;
            while (closing > index && this.source.charAt(closing - 1) == '#') {
                closing--;
            }
            if (closing < textEnd && (closing == index || Character.isWhitespace(this.source.charAt(closing - 1)))) {
                textEnd = trimEnd(index, closing);
            }
            return new Heading(index, textEnd);
        }

        private ListItem listItem(final int start, final int end) {
            final int indent = countLeadingSpaces(start, end);
            if (indent > this.config.resourceLimits().maxNestingDepth()) {
                throw resourceFailure("Markdown list indentation exceeds maxNestingDepth.",
                        "Markdown list indentation exceeded the configured nesting limit.");
            }
            int index = start + indent;
            if (index >= end) {
                return null;
            }
            final char marker = this.source.charAt(index);
            if ((marker == '-' || marker == '*' || marker == '+')
                    && index + 1 < end
                    && Character.isWhitespace(this.source.charAt(index + 1))) {
                return new ListItem(skipSpaces(index + 2, end));
            }
            if (!Character.isDigit(marker)) {
                return null;
            }
            while (index < end && Character.isDigit(this.source.charAt(index))) {
                index++;
            }
            if (index < end && (this.source.charAt(index) == '.' || this.source.charAt(index) == ')')
                    && index + 1 < end
                    && Character.isWhitespace(this.source.charAt(index + 1))) {
                return new ListItem(skipSpaces(index + 2, end));
            }
            return null;
        }

        private Fence openingFence(final int start, final int end) {
            int index = skipUpToThreeSpaces(start, end);
            if (index >= end) {
                return null;
            }
            final char marker = this.source.charAt(index);
            if (marker != '`' && marker != '~') {
                return null;
            }
            int count = 0;
            while (index + count < end && this.source.charAt(index + count) == marker) {
                count++;
            }
            if (count < 3) {
                return null;
            }
            final int infoStart = skipSpaces(index + count, end);
            final int infoEnd = trimEnd(infoStart, end);
            if (infoEnd - infoStart > this.config.maxFenceInfoChars()) {
                throw resourceFailure("Markdown fence info exceeds maxFenceInfoChars.",
                        "Markdown fence info string exceeded the configured length limit.");
            }
            return new Fence(marker, count);
        }

        private boolean closingFence(
                final int start,
                final int end,
                final Fence fence) {
            int index = skipUpToThreeSpaces(start, end);
            int count = 0;
            while (index + count < end && this.source.charAt(index + count) == fence.marker) {
                count++;
            }
            if (count < fence.length) {
                return false;
            }
            index += count;
            while (index < end) {
                if (!Character.isWhitespace(this.source.charAt(index))) {
                    return false;
                }
                index++;
            }
            return true;
        }

        private boolean isTableStart(
                final int start,
                final int end,
                final int nextStart) {
            if (!isTableRow(start, end) || nextStart >= this.source.length()) {
                return false;
            }
            return isTableSeparator(nextStart, lineEnd(nextStart));
        }

        private boolean isTableRow(final int start, final int end) {
            for (int index = start; index < end; index++) {
                if (this.source.charAt(index) == '|') {
                    return true;
                }
            }
            return false;
        }

        private boolean isTableSeparator(final int start, final int end) {
            int pipes = 0;
            int hyphens = 0;
            for (int index = start; index < end; index++) {
                final char ch = this.source.charAt(index);
                if (ch == '|') {
                    pipes++;
                } else if (ch == '-') {
                    hyphens++;
                } else if (ch != ':' && !Character.isWhitespace(ch)) {
                    return false;
                }
            }
            return pipes > 0 && hyphens >= 3;
        }

        private boolean isHorizontalRule(final int first, final int end) {
            final char marker = this.source.charAt(first);
            if (marker != '-' && marker != '*' && marker != '_') {
                return false;
            }
            int count = 0;
            for (int index = first; index < end; index++) {
                final char ch = this.source.charAt(index);
                if (ch == marker) {
                    count++;
                } else if (!Character.isWhitespace(ch)) {
                    return false;
                }
            }
            return count >= 3;
        }

        private boolean isSetextUnderline(final int start, final int end) {
            if (start >= this.source.length()) {
                return false;
            }
            final int first = skipSpaces(start, end);
            if (first >= end) {
                return false;
            }
            final char marker = this.source.charAt(first);
            if (marker != '=' && marker != '-') {
                return false;
            }
            int count = 0;
            for (int index = first; index < end; index++) {
                final char ch = this.source.charAt(index);
                if (ch == marker) {
                    count++;
                } else if (!Character.isWhitespace(ch)) {
                    return false;
                }
            }
            return count >= 3;
        }

        private boolean looksSpecialBlock(final int start, final int end) {
            final int first = skipSpaces(start, end);
            return first >= end || this.source.charAt(first) == '#'
                    || this.source.charAt(first) == '>'
                    || this.source.charAt(first) == '|'
                    || openingFence(start, end) != null
                    || listItem(start, end) != null;
        }

        private int stripBlockquote(final int start, final int end) {
            int index = skipSpaces(start, end);
            if (index < end && this.source.charAt(index) == '>') {
                index++;
                if (index < end && this.source.charAt(index) == ' ') {
                    index++;
                }
                return index;
            }
            return -1;
        }

        private int lineEnd(final int start) {
            int index = start;
            while (index < this.source.length()
                    && this.source.charAt(index) != '\n'
                    && this.source.charAt(index) != '\r') {
                index++;
            }
            return index;
        }

        private int nextLineStart(final int lineEnd) {
            int index = lineEnd;
            if (index < this.source.length() && this.source.charAt(index) == '\r') {
                index++;
                if (index < this.source.length() && this.source.charAt(index) == '\n') {
                    index++;
                }
            } else if (index < this.source.length() && this.source.charAt(index) == '\n') {
                index++;
            }
            return index;
        }

        private void accountLine(final int start, final int end) {
            this.inputBytes += utf8Length(this.source, start, end);
            if (this.inputBytes > this.config.resourceLimits().maxInputBytes()) {
                throw resourceFailure("Markdown source input exceeds maxInputBytes.",
                        "Markdown input exceeded the configured input byte limit.");
            }
        }

        private MarkdownMarkupExtractionException resourceFailure(
                final String message,
                final String diagnosticMessage) {
            return failure(
                    message,
                    MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                    MarkupDiagnosticSeverity.ERROR,
                    diagnosticMessage,
                    this.diagnostics.toDiagnostics());
        }

        private int indexOf(final char needle, final int start, final int end) {
            for (int index = start; index < end; index++) {
                if (this.source.charAt(index) == needle) {
                    return index;
                }
            }
            return -1;
        }

        private int closingEmphasis(
                final int start,
                final int end,
                final char marker,
                final int markerLength) {
            for (int index = start; index + markerLength <= end; index++) {
                if (this.source.charAt(index) == marker
                        && (markerLength == 1 || this.source.charAt(index + 1) == marker)) {
                    return index;
                }
            }
            return -1;
        }

        private boolean startsWithIgnoreCase(
                final int start,
                final int end,
                final String prefix) {
            if (start + prefix.length() > end) {
                return false;
            }
            for (int index = 0; index < prefix.length(); index++) {
                final char actual = this.source.charAt(start + index);
                final char expected = prefix.charAt(index);
                if (Character.toLowerCase(actual) != Character.toLowerCase(expected)) {
                    return false;
                }
            }
            return true;
        }

        private int skipSpaces(final int start, final int end) {
            return MarkdownMarkupExtractor.skipSpaces(start, end, this.source);
        }

        private int trimStart(final int start, final int end) {
            return MarkdownMarkupExtractor.trimStart(start, end, this.source);
        }

        private int trimEnd(final int start, final int end) {
            return MarkdownMarkupExtractor.trimEnd(start, end, this.source);
        }

        private int skipUpToThreeSpaces(final int start, final int end) {
            int index = start;
            int count = 0;
            while (index < end && count < 3 && this.source.charAt(index) == ' ') {
                index++;
                count++;
            }
            return index;
        }

        private int countLeadingSpaces(final int start, final int end) {
            int index = start;
            int count = 0;
            while (index < end) {
                final char ch = this.source.charAt(index);
                if (ch == ' ') {
                    count++;
                } else if (ch == '\t') {
                    count += 4;
                } else {
                    break;
                }
                index++;
            }
            return count;
        }
    }

    private static int skipSpaces(final int start, final int end, final String source) {
        int index = start;
        while (index < end && (source.charAt(index) == ' ' || source.charAt(index) == '\t')) {
            index++;
        }
        return index;
    }

    private static int trimStart(final int start, final int end, final String source) {
        return skipSpaces(start, end, source);
    }

    private static int trimEnd(final int start, final int end, final String source) {
        int index = end;
        while (index > start && Character.isWhitespace(source.charAt(index - 1))) {
            index--;
        }
        return index;
    }

    private static boolean isInlineControl(final char ch) {
        return ch == '`' || ch == '[' || ch == '!' || ch == '<' || ch == '\\' || ch == '*' || ch == '_';
    }

    private static boolean isEscapable(final char ch) {
        return ch == '\\' || ch == '`' || ch == '*' || ch == '{' || ch == '}' || ch == '['
                || ch == ']' || ch == '(' || ch == ')' || ch == '#' || ch == '+'
                || ch == '-' || ch == '.' || ch == '!' || ch == '_' || ch == ':' || ch == '|'
                || ch == '>';
    }

    private static long utf8Length(
            final String source,
            final int start,
            final int end) {
        long byteLength = 0L;
        int index = start;
        while (index < end) {
            final char current = source.charAt(index);
            if (current <= 0x7f) {
                byteLength++;
            } else if (current <= 0x7ff) {
                byteLength += 2L;
            } else if (Character.isHighSurrogate(current)
                    && index + 1 < end
                    && Character.isLowSurrogate(source.charAt(index + 1))) {
                byteLength += 4L;
                index++;
            } else if (Character.isSurrogate(current)) {
                byteLength++;
            } else {
                byteLength += 3L;
            }
            index++;
        }
        return byteLength;
    }

    private static final class ExtractionWorkspace {

        private final String[] fieldNames;
        private final boolean[] enabledFields;
        private final int[] canonicalOrdinalByOrdinal;
        private final MarkupResourceLimits limits;
        private final FieldAccumulator[] fields;
        private final int[] emittedStampByOrdinal;
        private int textEventStamp;
        private int totalExtractedChars;

        ExtractionWorkspace(
                final String[] fieldNames,
                final boolean[] enabledFields,
                final MarkupResourceLimits limits) {
            this.fieldNames = fieldNames.clone();
            this.enabledFields = enabledFields.clone();
            this.canonicalOrdinalByOrdinal = canonicalOrdinals(this.fieldNames, this.enabledFields);
            this.limits = limits;
            this.fields = new FieldAccumulator[FIELD_COUNT];
            this.emittedStampByOrdinal = new int[FIELD_COUNT];
        }

        void startTextEvent() {
            this.textEventStamp++;
            if (this.textEventStamp == 0) {
                for (int index = 0; index < this.emittedStampByOrdinal.length; index++) {
                    this.emittedStampByOrdinal[index] = 0;
                }
                this.textEventStamp = 1;
            }
        }

        void appendVisible(
                final MarkupZoneKind zone,
                final String source,
                final int start,
                final int end) {
            append(FIELD_ALL_TEXT, zone, source, start, end);
            if (zone == MarkupZoneKind.HEADING) {
                append(FIELD_HEADING, zone, source, start, end);
            } else if (zone == MarkupZoneKind.CODE_BLOCK) {
                append(FIELD_CODE, zone, source, start, end);
            } else if (zone == MarkupZoneKind.TABLE_TEXT) {
                append(FIELD_TABLE, zone, source, start, end);
            }
        }

        void appendSpecial(
                final MarkupZoneKind zone,
                final String source,
                final int start,
                final int end) {
            if (zone == MarkupZoneKind.INLINE_CODE) {
                append(FIELD_CODE, zone, source, start, end);
            } else if (zone == MarkupZoneKind.LINK_TEXT) {
                append(FIELD_LINK_TEXT, zone, source, start, end);
            } else if (zone == MarkupZoneKind.IMAGE_ALT_TEXT) {
                append(FIELD_IMAGE_ALT, zone, source, start, end);
            }
        }

        private void append(
                final int ordinal,
                final MarkupZoneKind zone,
                final String source,
                final int start,
                final int end) {
            if (!this.enabledFields[ordinal] || start >= end) {
                return;
            }
            final int canonicalOrdinal = this.canonicalOrdinalByOrdinal[ordinal];
            if (this.emittedStampByOrdinal[canonicalOrdinal] == this.textEventStamp) {
                return;
            }
            this.emittedStampByOrdinal[canonicalOrdinal] = this.textEventStamp;
            FieldAccumulator field = this.fields[canonicalOrdinal];
            if (field == null) {
                field = new FieldAccumulator(this.fieldNames[canonicalOrdinal], this.limits);
                this.fields[canonicalOrdinal] = field;
            }
            final int addedChars = field.append(source, start, end, zone);
            this.totalExtractedChars += addedChars;
            if (this.totalExtractedChars > this.limits.maxExtractedChars()) {
                throw new MarkdownMarkupExtractionException(
                        "Markdown extracted text exceeds maxExtractedChars.",
                        MarkupDiagnostics.bounded(List.of(new MarkupDiagnostic(
                                MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                                MarkupDiagnosticSeverity.ERROR,
                                "Markdown extracted text exceeded the configured character limit.",
                                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET)), this.limits));
            }
        }

        ExtractedMarkupDocument toDocument(final MarkupDiagnostics diagnostics) {
            final ArrayList<ExtractedMarkupValue> values = new ArrayList<>(FIELD_COUNT);
            for (FieldAccumulator field : this.fields) {
                if (field != null && !field.isEmpty()) {
                    values.add(field.toValue());
                }
            }
            return ExtractedMarkupDocument.bounded(values, diagnostics, this.limits);
        }

        private static int[] canonicalOrdinals(
                final String[] fieldNames,
                final boolean[] enabledFields) {
            final int[] canonical = new int[FIELD_COUNT];
            for (int ordinal = 0; ordinal < FIELD_COUNT; ordinal++) {
                canonical[ordinal] = ordinal;
                if (enabledFields[ordinal]) {
                    for (int previous = 0; previous < ordinal; previous++) {
                        if (enabledFields[previous] && fieldNames[previous].equals(fieldNames[ordinal])) {
                            canonical[ordinal] = canonical[previous];
                            break;
                        }
                    }
                }
            }
            return canonical;
        }
    }

    @SuppressWarnings("PMD.AvoidStringBufferField")
    private static final class FieldAccumulator {

        private final String fieldName;
        private final MarkupResourceLimits limits;
        private final StringBuilder builder;
        private MarkupZoneKind zoneKind;
        private boolean pendingBoundary;

        FieldAccumulator(
                final String fieldName,
                final MarkupResourceLimits limits) {
            this.fieldName = fieldName;
            this.limits = limits;
            this.builder = new StringBuilder(128);
            this.zoneKind = MarkupZoneKind.UNKNOWN;
        }

        int append(
                final String source,
                final int start,
                final int end,
                final MarkupZoneKind zone) {
            if (this.zoneKind == MarkupZoneKind.UNKNOWN) {
                this.zoneKind = zone;
            } else if (this.zoneKind != zone) {
                this.zoneKind = MarkupZoneKind.UNKNOWN;
            }
            final int before = this.builder.length();
            if (before > 0) {
                this.pendingBoundary = true;
            }
            for (int index = start; index < end; index++) {
                final char ch = source.charAt(index);
                if (Character.isWhitespace(ch)) {
                    if (this.builder.length() > 0) {
                        this.pendingBoundary = true;
                    }
                } else {
                    if (this.pendingBoundary && this.builder.length() > 0
                            && this.builder.charAt(this.builder.length() - 1) != ' ') {
                        appendOne(' ');
                    }
                    appendOne(ch);
                    this.pendingBoundary = false;
                }
            }
            return this.builder.length() - before;
        }

        boolean isEmpty() {
            return this.builder.length() == 0;
        }

        ExtractedMarkupValue toValue() {
            return new ExtractedMarkupValue(
                    this.fieldName,
                    this.builder.toString(),
                    this.zoneKind,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }

        private void appendOne(final char ch) {
            if (this.builder.length() + 1 > this.limits.maxFieldValueChars()) {
                throw new MarkdownMarkupExtractionException(
                        "Markdown extracted field value exceeds maxFieldValueChars.",
                        MarkupDiagnostics.bounded(List.of(new MarkupDiagnostic(
                                MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                                MarkupDiagnosticSeverity.ERROR,
                                "Markdown extracted field value exceeded the configured character limit.",
                                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET)), this.limits));
            }
            this.builder.append(ch);
        }
    }

    private static final class BoundedDiagnosticSink {

        private final MarkupResourceLimits limits;
        private final ArrayList<MarkupDiagnostic> diagnostics;
        private int discardedDiagnosticCount;

        BoundedDiagnosticSink(final MarkupResourceLimits limits) {
            this.limits = limits;
            this.diagnostics = new ArrayList<>(Math.min(limits.maxDiagnostics(), 8));
        }

        void warning(
                final MarkupDiagnosticCode code,
                final String message) {
            if (this.diagnostics.size() < this.limits.maxDiagnostics()) {
                this.diagnostics.add(new MarkupDiagnostic(
                        code,
                        MarkupDiagnosticSeverity.WARNING,
                        message,
                        ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                        ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET));
            } else {
                this.discardedDiagnosticCount++;
            }
        }

        MarkupDiagnostics toDiagnostics() {
            return MarkupDiagnostics.retained(this.diagnostics, this.discardedDiagnosticCount);
        }
    }

    private record Heading(int textStart, int textEnd) {
    }

    private record ListItem(int textStart) {
    }

    private record Fence(char marker, int length) {
    }

    private record InlineSpan(int labelStart, int labelEnd, int end) {
    }

    private record HtmlImage(int altStart, int altEnd, int end) {
    }
}
