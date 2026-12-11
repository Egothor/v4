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

import java.io.IOException;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.egothor.kernel.analysis.markup.internal.html.HtmlBaselineLexer;
import org.egothor.kernel.analysis.markup.internal.html.HtmlBaselineParser;
import org.egothor.kernel.analysis.text.TextCharsetCandidate;
import org.egothor.kernel.analysis.text.TextCharsetCandidateTracker;
import org.egothor.kernel.analysis.text.TextCharsetDetectionSnapshot;

/**
 * Bounded baseline HTML extractor for search-oriented text extraction.
 *
 * <p>The extractor uses an ANTLR-generated parser for the E2h baseline grammar. The ANTLR tool is
 * build-time only; the ANTLR runtime is present only because generated parser classes require it.
 * The generated parser recognizes practical HTML text constructs needed by the baseline extractor:
 * title, headings, body containers, lists, tables, links, image alternative text, metadata,
 * code/pre text, {@code noscript} text, comments, doctype, and raw skipped {@code script},
 * {@code style}, and {@code template} sections. It does not implement DOM APIs, browser-grade
 * HTML5 tree construction, rendering, CSS interpretation, JavaScript execution, external resource
 * loading, form semantics, generated content, or arbitrary attribute indexing.</p>
 *
 * <p>Instances are immutable and thread-safe. Each extraction call owns local parser, byte-source,
 * charset-attempt, and field-accumulation state. The extractor performs no network access, file
 * access through links/images/scripts/styles, process execution, macro execution, unsafe
 * deserialization, reflection, runtime classpath scanning, or global mutable caching. Diagnostics
 * are bounded and safe; they do not include raw source snippets or URLs.</p>
 *
 * <p>Decoded-text extraction processes caller-supplied characters and performs no charset
 * detection. Byte-input extraction observes the raw bytes with
 * {@link TextCharsetCandidateTracker}, decodes with an initial charset, discovers HTML-declared
 * charsets, and performs bounded caller-visible restarts according to
 * {@link HtmlMarkupExtractionConfig}. The HTML extractor owns attempted-charset state and restart
 * policy; the text charset tracker remains a byte-evidence component only.</p>
 */
public final class HtmlMarkupExtractor implements DocumentMarkupExtractor {

    private static final String EXTRACTOR_KIND = "html";
    private static final String EXTRACTOR_VERSION = "2";
    private static final int UTF8_BOM_LENGTH = 3;
    private static final int BYTE_READ_BUFFER_SIZE = 8_192;
    private static final String PARSER_GENERATOR = "ANTLR";
    private static final String PARSER_GENERATOR_VERSION = "4.9.3";
    private static final String PARSER_GRAMMAR_PATHS =
            "src/main/antlr/HtmlBaselineLexer.g4,src/main/antlr/HtmlBaselineParser.g4";

    private final HtmlMarkupExtractionConfig config;
    private final String expectedConfigFingerprint;

    /**
     * Creates an HTML baseline extractor.
     *
     * @param config immutable HTML extraction configuration
     * @throws NullPointerException if {@code config} is {@code null}
     */
    public HtmlMarkupExtractor(final HtmlMarkupExtractionConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.expectedConfigFingerprint = config.profile().identityFingerprint();
    }

    /**
     * Returns this extractor's immutable configuration.
     *
     * @return HTML extraction configuration
     */
    public HtmlMarkupExtractionConfig config() {
        return this.config;
    }

    static String parserTechnology() {
        return PARSER_GENERATOR + " " + PARSER_GENERATOR_VERSION
                + "; grammar=" + PARSER_GRAMMAR_PATHS
                + "; runtime=org.antlr:antlr4-runtime";
    }

    /**
     * Extracts already decoded HTML text.
     *
     * <p>This path performs no charset detection and no restart. The caller owns the decoded text
     * and any charset decision that produced it.</p>
     *
     * @param input decoded HTML source
     * @return extracted document
     * @throws NullPointerException if {@code input} is {@code null}
     * @throws HtmlMarkupExtractionException if strict extraction or resource validation fails
     */
    public ExtractedMarkupDocument extract(final MarkupExtractionInput input) {
        return extract(input, this.config.profile());
    }

    /**
     * Extracts already decoded HTML text after validating the supplied profile.
     *
     * @param input decoded HTML source
     * @param profile expected HTML extraction profile
     * @return extracted document
     * @throws NullPointerException if an argument is {@code null}
     * @throws HtmlMarkupExtractionException if strict extraction or resource validation fails
     */
    @Override
    public ExtractedMarkupDocument extract(
            final MarkupExtractionInput input,
            final MarkupExtractionProfile profile) {
        final MarkupExtractionInput checkedInput = Objects.requireNonNull(input, "input");
        validateProfile(Objects.requireNonNull(profile, "profile"));
        if (checkedInput.sourceUtf8ByteLength() > this.config.resourceLimits().maxInputBytes()) {
            throw failure("HTML input exceeds maxInputBytes.");
        }
        final ParseResult result = parseDecoded(checkedInput.sourceText(), new ArrayList<>());
        return document(result.values(), result.diagnostics());
    }

    /**
     * Extracts restartable or single-pass byte input with HTML-owned charset policy.
     *
     * <p>The byte path enforces raw input-byte limits before decoding, observes bytes with the E2g
     * charset tracker, honors UTF-8 BOM and external hints, detects HTML {@code meta charset} and
     * {@code http-equiv} declarations, and performs bounded restarts when allowed. Non-restartable
     * input is decoded once and returns bounded diagnostics if a declaration would otherwise cause
     * a restart.</p>
     *
     * @param input byte input
     * @return extracted document
     * @throws NullPointerException if {@code input} is {@code null}
     * @throws HtmlMarkupExtractionException if strict extraction, decoding, or resource validation
     *         fails
     */
    public ExtractedMarkupDocument extract(final HtmlMarkupByteInput input) {
        return extract(HtmlMarkupByteSource.fromByteInput(input));
    }

    /**
     * Extracts restartable byte-array or path input with HTML-owned charset policy.
     *
     * <p>Path sources are read through NIO channels. The extractor enforces the configured byte
     * limit before and during reads, closes each opened channel, and reopens the path for each
     * bounded restart instead of retaining the whole raw source solely for replay.</p>
     *
     * @param input byte source
     * @return extracted document
     * @throws NullPointerException if {@code input} is {@code null}
     * @throws HtmlMarkupExtractionException if strict extraction, decoding, or resource validation
     *         fails
     */
    public ExtractedMarkupDocument extract(final HtmlMarkupByteSource input) {
        final HtmlMarkupByteSource checkedInput = Objects.requireNonNull(input, "input");
        final long byteLength = sourceByteLength(checkedInput);
        if (byteLength > this.config.resourceLimits().maxInputBytes()) {
            throw failure("HTML byte input exceeds maxInputBytes.");
        }
        final byte[] prefixBytes = sourcePrefixBytes(checkedInput);
        final boolean utf8Bom = hasUtf8Bom(prefixBytes);
        final Optional<Charset> rawDeclaredCharset = rawDeclaredCharset(prefixBytes);
        final TextCharsetDetectionSnapshot charsetSnapshot = trackSource(checkedInput, byteLength);
        final ArrayList<MarkupDiagnostic> diagnostics = charsetDiagnostics(charsetSnapshot);
        Charset currentCharset = initialCharset(checkedInput.externalCharsetHint(), utf8Bom, rawDeclaredCharset);
        final ArrayList<String> attempted = new ArrayList<>(this.config.maxCharsetRestarts() + 1);
        int restartCount = 0;
        while (true) {
            final String currentName = currentCharset.name();
            if (!attempted.contains(currentName)) {
                attempted.add(currentName);
            }
            final DecodeResult decoded = decode(checkedInput, currentCharset, diagnostics);
            final ParseResult latestResult = parseDecoded(decoded.text(), diagnostics);
            final Optional<Charset> declared = charsetFromName(latestResult.declaredCharsetName());
            if (utf8Bom) {
                handleBomConflict(latestResult, declared, charsetSnapshot);
                return document(latestResult.values(), latestResult.diagnostics());
            }
            final Optional<Charset> desired = desiredCharset(currentCharset, declared, charsetSnapshot);
            if (desired.isEmpty() || sameCharset(currentCharset, desired.orElseThrow())) {
                return document(latestResult.values(), latestResult.diagnostics());
            }
            final Charset desiredCharset = desired.orElseThrow();
            if (!checkedInput.restartable()) {
                latestResult.addDiagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, "HTML byte input is not restartable.");
                return document(latestResult.values(), latestResult.diagnostics());
            }
            if (restartCount >= this.config.maxCharsetRestarts()) {
                latestResult.addDiagnostic(MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED, "HTML charset restart limit reached.");
                return document(latestResult.values(), latestResult.diagnostics());
            }
            if (attempted.contains(desiredCharset.name())) {
                latestResult.addDiagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, "HTML charset restart cycle stopped.");
                return document(latestResult.values(), latestResult.diagnostics());
            }
            latestResult.addDiagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, "HTML charset restart applied.");
            currentCharset = desiredCharset;
            restartCount++;
        }
    }

    private void validateProfile(final MarkupExtractionProfile profile) {
        if (!EXTRACTOR_KIND.equals(profile.extractorKind())
                || !EXTRACTOR_VERSION.equals(profile.extractorVersion())
                || !this.expectedConfigFingerprint.equals(profile.identityFingerprint())) {
            throw failure("Markup extraction profile does not match the HTML extractor.");
        }
    }

    private ParseResult parseDecoded(
            final String source,
            final List<MarkupDiagnostic> initialDiagnostics) {
        final FieldAccumulator fields = new FieldAccumulator(this.config);
        final ArrayList<MarkupDiagnostic> diagnostics = new ArrayList<>(initialDiagnostics);
        final HtmlBaselineLexer lexer = new HtmlBaselineLexer(CharStreams.fromString(source));
        final HtmlBaselineSyntaxErrorListener errorListener = new HtmlBaselineSyntaxErrorListener(this.config, diagnostics);
        lexer.removeErrorListeners();
        lexer.addErrorListener(errorListener);
        final CommonTokenStream tokens = new CommonTokenStream(lexer);
        final HtmlBaselineParser parser = new HtmlBaselineParser(tokens);
        parser.removeErrorListeners();
        parser.addErrorListener(errorListener);
        final HtmlBaselineParser.DocumentContext document = parser.document();
        final HtmlBaselineAntlrAdapter adapter = new HtmlBaselineAntlrAdapter(
                this.config,
                fields,
                diagnostics,
                document);
        return adapter.parse();
    }

    private ExtractedMarkupDocument document(
            final List<ExtractedMarkupValue> values,
            final List<MarkupDiagnostic> diagnostics) {
        final MarkupDiagnostics boundedDiagnostics = MarkupDiagnostics.bounded(diagnostics, this.config.resourceLimits());
        return ExtractedMarkupDocument.bounded(values, boundedDiagnostics, this.config.resourceLimits());
    }

    private Charset initialCharset(
            final Optional<Charset> externalCharsetHint,
            final boolean utf8Bom,
            final Optional<Charset> rawDeclaredCharset) {
        if (utf8Bom) {
            return StandardCharsets.UTF_8;
        }
        if (externalCharsetHint.isPresent()) {
            return externalCharsetHint.orElseThrow();
        }
        if (rawDeclaredCharset.isPresent()) {
            return rawDeclaredCharset.orElseThrow();
        }
        return charsetFromName(this.config.defaultCharsetName()).orElse(StandardCharsets.UTF_8);
    }

    private void handleBomConflict(
            final ParseResult result,
            final Optional<Charset> declaredCharset,
            final TextCharsetDetectionSnapshot charsetSnapshot) {
        boolean conflict = declaredCharset.isPresent()
                && !sameCharset(StandardCharsets.UTF_8, declaredCharset.orElseThrow());
        if (this.config.charsetConflictPolicy() == HtmlCharsetConflictPolicy.PREFER_BEST_SCORE
                && charsetSnapshot.bestCandidate().isPresent()) {
            final Charset bestCharset = charsetSnapshot.bestCandidate().orElseThrow().charset();
            conflict = conflict || !sameCharset(StandardCharsets.UTF_8, bestCharset);
        }
        if (conflict && this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
            throw failure("HTML byte input has UTF-8 BOM with conflicting charset evidence.");
        }
        if (conflict) {
            result.addDiagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, "HTML UTF-8 BOM overrides conflicting charset evidence.");
        }
    }

    private Optional<Charset> desiredCharset(
            final Charset currentCharset,
            final Optional<Charset> declaredCharset,
            final TextCharsetDetectionSnapshot charsetSnapshot) {
        if (this.config.charsetConflictPolicy() == HtmlCharsetConflictPolicy.PREFER_BEST_SCORE
                && charsetSnapshot.bestCandidate().isPresent()) {
            final Charset bestCharset = charsetSnapshot.bestCandidate().orElseThrow().charset();
            if (!sameCharset(currentCharset, bestCharset)) {
                return Optional.of(bestCharset);
            }
            return Optional.empty();
        }
        if (declaredCharset.isPresent() && !sameCharset(currentCharset, declaredCharset.orElseThrow())) {
            return declaredCharset;
        }
        return Optional.empty();
    }

    private DecodeResult decode(
            final HtmlMarkupByteSource source,
            final Charset charset,
            final List<MarkupDiagnostic> diagnostics) {
        if (source.kind() == HtmlMarkupByteSource.Kind.BYTE_ARRAY) {
            return decode(source.byteInput().copyBytes(this.config.resourceLimits().maxInputBytes()), charset, diagnostics);
        }
        try {
            return decodePath(source, charset, CodingErrorAction.REPORT);
        } catch (IOException exception) {
            if (this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
                throw new HtmlMarkupExtractionException("HTML byte input cannot be decoded with the selected charset.", exception);
            }
            diagnostics.add(diagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, "HTML byte input was decoded with replacement."));
            try {
                return decodePath(source, charset, CodingErrorAction.REPLACE);
            } catch (IOException retryException) {
                retryException.addSuppressed(exception);
                throw new HtmlMarkupExtractionException("HTML byte input cannot be decoded with replacement.", retryException);
            }
        }
    }

    private DecodeResult decode(
            final byte[] bytes,
            final Charset charset,
            final List<MarkupDiagnostic> diagnostics) {
        final int offset = hasUtf8Bom(bytes) && sameCharset(charset, StandardCharsets.UTF_8) ? UTF8_BOM_LENGTH : 0;
        final CharsetDecoder decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            final CharBuffer output = decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset));
            return new DecodeResult(output.toString());
        } catch (CharacterCodingException exception) {
            if (this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
                throw new HtmlMarkupExtractionException("HTML byte input cannot be decoded with the selected charset.", exception);
            }
            diagnostics.add(diagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, "HTML byte input was decoded with replacement."));
            final String text = new String(bytes, offset, bytes.length - offset, charset);
            return new DecodeResult(text);
        }
    }

    private DecodeResult decodePath(
            final HtmlMarkupByteSource source,
            final Charset charset,
            final CodingErrorAction codingErrorAction) throws IOException {
        final long reopenedSize = Files.size(source.path());
        if (reopenedSize > this.config.resourceLimits().maxInputBytes()) {
            throw failure("HTML byte input exceeds maxInputBytes.");
        }
        final CharsetDecoder decoder = charset.newDecoder()
                .onMalformedInput(codingErrorAction)
                .onUnmappableCharacter(codingErrorAction);
        final StringBuilder builder = new StringBuilder();
        try (SeekableByteChannel channel = Files.newByteChannel(source.path(), StandardOpenOption.READ);
                ReadableByteChannel boundedChannel = new BoundedReadableByteChannel(
                        channel,
                        this.config.resourceLimits().maxInputBytes());
                Reader reader = Channels.newReader(boundedChannel, decoder, -1)) {
            if (hasUtf8Bom(sourcePrefixBytes(source)) && sameCharset(charset, StandardCharsets.UTF_8)) {
                channel.position(UTF8_BOM_LENGTH);
            }
            final char[] buffer = new char[4_096];
            int read = reader.read(buffer);
            while (read >= 0) {
                builder.append(buffer, 0, read);
                if (builder.length() > this.config.resourceLimits().maxInputBytes()) {
                    throw failure("HTML decoded path input exceeds maxInputBytes.");
                }
                read = reader.read(buffer);
            }
        }
        return new DecodeResult(builder.toString());
    }

    private TextCharsetDetectionSnapshot trackSource(final HtmlMarkupByteSource source, final long byteLength) {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
        if (source.kind() == HtmlMarkupByteSource.Kind.BYTE_ARRAY) {
            final byte[] bytes = source.byteInput().copyBytes(this.config.resourceLimits().maxInputBytes());
            tracker.accept(bytes, 0, bytes.length);
            return tracker.finish();
        }
        final ByteBuffer buffer = ByteBuffer.allocate(BYTE_READ_BUFFER_SIZE);
        long consumed = 0L;
        try (SeekableByteChannel channel = Files.newByteChannel(source.path(), StandardOpenOption.READ)) {
            while (true) {
                buffer.clear();
                final int read = channel.read(buffer);
                if (read < 0) {
                    break;
                }
                consumed += read;
                if (consumed > this.config.resourceLimits().maxInputBytes() || consumed > byteLength) {
                    throw failure("HTML byte input exceeds maxInputBytes.");
                }
                buffer.flip();
                tracker.accept(buffer);
            }
        } catch (IOException exception) {
            throw new HtmlMarkupExtractionException("HTML byte input cannot be read.", exception);
        }
        return tracker.finish();
    }

    private long sourceByteLength(final HtmlMarkupByteSource source) {
        if (source.kind() == HtmlMarkupByteSource.Kind.BYTE_ARRAY) {
            return source.byteInput().byteLength();
        }
        try {
            return Files.size(source.path());
        } catch (IOException exception) {
            throw new HtmlMarkupExtractionException("HTML byte input size cannot be read.", exception);
        }
    }

    private byte[] sourcePrefixBytes(final HtmlMarkupByteSource source) {
        if (source.kind() == HtmlMarkupByteSource.Kind.BYTE_ARRAY) {
            final byte[] bytes = source.byteInput().copyBytes(this.config.resourceLimits().maxInputBytes());
            final int prefixLength = Math.min(bytes.length, Math.max(this.config.maxTagChars(), 8_192));
            final byte[] prefix = new byte[prefixLength];
            System.arraycopy(bytes, 0, prefix, 0, prefixLength);
            return prefix;
        }
        final long size = sourceByteLength(source);
        final long configuredLimit = Math.min(this.config.resourceLimits().maxInputBytes(), size);
        final int desiredPrefixLimit = Math.max(this.config.maxTagChars(), 8_192);
        final int prefixLimit = (int) Math.min(configuredLimit, desiredPrefixLimit);
        final ByteBuffer buffer = ByteBuffer.allocate(prefixLimit);
        try (SeekableByteChannel channel = Files.newByteChannel(source.path(), StandardOpenOption.READ)) {
            while (buffer.hasRemaining()) {
                final int read = channel.read(buffer);
                if (read < 0) {
                    break;
                }
            }
        } catch (IOException exception) {
            throw new HtmlMarkupExtractionException("HTML byte input prefix cannot be read.", exception);
        }
        final byte[] prefix = new byte[buffer.position()];
        buffer.flip();
        buffer.get(prefix);
        return prefix;
    }

    private static ArrayList<MarkupDiagnostic> charsetDiagnostics(final TextCharsetDetectionSnapshot snapshot) {
        final ArrayList<MarkupDiagnostic> diagnostics = new ArrayList<>();
        if (snapshot.ambiguous()) {
            diagnostics.add(diagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, "HTML charset evidence remains ambiguous."));
        }
        if (snapshot.activeMask().isEmpty()) {
            diagnostics.add(diagnostic(MarkupDiagnosticCode.MALFORMED_INPUT, "HTML charset tracker has no active candidates."));
        }
        return diagnostics;
    }

    private static Optional<Charset> charsetFromName(final String charsetName) {
        if (charsetName == null || charsetName.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Charset.forName(charsetName));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private Optional<Charset> rawDeclaredCharset(final byte[] bytes) {
        final int scanLimit = Math.min(bytes.length, Math.max(this.config.maxTagChars(), 8_192));
        int cursor = 0;
        while (cursor < scanLimit) {
            if (startsWithAsciiIgnoreCase(bytes, cursor, "<meta")
                    && rawTagNameBoundary(bytes, cursor + "<meta".length(), scanLimit)) {
                final int tagEnd = rawTagEnd(bytes, cursor + 5, scanLimit);
                final int effectiveEnd = tagEnd < 0 ? scanLimit : tagEnd;
                final Optional<String> charsetName = rawCharsetInMetaTag(bytes, cursor + 5, effectiveEnd);
                if (charsetName.isPresent()) {
                    return charsetFromName(charsetName.orElseThrow());
                }
                cursor = effectiveEnd + 1;
            } else {
                cursor++;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> rawCharsetInMetaTag(final byte[] bytes, final int start, final int end) {
        int cursor = start;
        String directCharset = null;
        String httpEquiv = null;
        String content = null;
        while (cursor < end) {
            cursor = skipRawSpaces(bytes, cursor, end);
            if (cursor >= end || bytes[cursor] == '/') {
                break;
            }
            final int nameStart = cursor;
            while (cursor < end && isRawNameChar((char) (bytes[cursor] & 0x7f))) {
                cursor++;
            }
            if (cursor == nameStart) {
                cursor++;
                continue;
            }
            final String attributeName = rawAsciiLower(bytes, nameStart, cursor);
            cursor = skipRawSpaces(bytes, cursor, end);
            String value = "";
            if (cursor < end && bytes[cursor] == '=') {
                cursor++;
                cursor = skipRawSpaces(bytes, cursor, end);
                final RawAttributeValue attributeValue = rawAttributeToken(bytes, cursor, end);
                value = attributeValue.value();
                cursor = attributeValue.nextIndex();
            }
            switch (attributeName) {
                case "charset" -> directCharset = value;
                case "http-equiv" -> httpEquiv = lowerAscii(value);
                case "content" -> content = value;
                default -> {
                }
            }
        }
        if (directCharset != null && !directCharset.isBlank()) {
            return Optional.of(directCharset);
        }
        if ("content-type".equals(httpEquiv)) {
            final String contentCharset = charsetFromContent(content);
            if (contentCharset != null && !contentCharset.isBlank()) {
                return Optional.of(contentCharset);
            }
        }
        return Optional.empty();
    }

    private static RawAttributeValue rawAttributeToken(final byte[] bytes, final int start, final int end) {
        if (start >= end) {
            return new RawAttributeValue("", start);
        }
        final char quote = (char) (bytes[start] & 0x7f);
        final boolean quoted = quote == '"' || quote == '\'';
        int cursor = quoted ? start + 1 : start;
        final StringBuilder builder = new StringBuilder(32);
        while (cursor < end) {
            final char ch = (char) (bytes[cursor] & 0x7f);
            if ((quoted && ch == quote)
                    || (!quoted && (Character.isWhitespace(ch) || ch == ';' || ch == '>' || ch == '/'))) {
                break;
            }
            if (ch >= 0x20 && ch < 0x7f) {
                builder.append(ch);
            } else {
                break;
            }
            cursor++;
        }
        final int nextIndex = quoted && cursor < end && ((char) (bytes[cursor] & 0x7f)) == quote
                ? cursor + 1
                : cursor;
        return new RawAttributeValue(builder.toString(), nextIndex);
    }

    private static int rawTagEnd(final byte[] bytes, final int start, final int end) {
        char quote = 0;
        for (int cursor = start; cursor < end; cursor++) {
            final char ch = (char) (bytes[cursor] & 0x7f);
            if (quote != 0) {
                if (ch == quote) {
                    quote = 0;
                }
            } else if (ch == '"' || ch == '\'') {
                quote = ch;
            } else if (ch == '>') {
                return cursor;
            }
        }
        return -1;
    }

    private static int skipRawSpaces(final byte[] bytes, final int start, final int end) {
        int cursor = start;
        while (cursor < end && Character.isWhitespace((char) (bytes[cursor] & 0x7f))) {
            cursor++;
        }
        return cursor;
    }

    private static boolean startsWithAsciiIgnoreCase(final byte[] bytes, final int offset, final String expected) {
        if (offset + expected.length() > bytes.length) {
            return false;
        }
        for (int index = 0; index < expected.length(); index++) {
            final char actual = toLowerAscii((char) (bytes[offset + index] & 0x7f));
            final char expectedChar = toLowerAscii(expected.charAt(index));
            if (actual != expectedChar) {
                return false;
            }
        }
        return true;
    }

    private static boolean rawTagNameBoundary(final byte[] bytes, final int offset, final int end) {
        if (offset >= end) {
            return true;
        }
        final char ch = (char) (bytes[offset] & 0x7f);
        return Character.isWhitespace(ch) || ch == '/' || ch == '>';
    }

    private static boolean isRawNameChar(final char ch) {
        return (ch >= 'a' && ch <= 'z')
                || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9')
                || ch == '-'
                || ch == '_'
                || ch == ':';
    }

    private static String rawAsciiLower(final byte[] bytes, final int start, final int end) {
        final StringBuilder builder = new StringBuilder(end - start);
        for (int index = start; index < end; index++) {
            builder.append(toLowerAscii((char) (bytes[index] & 0x7f)));
        }
        return builder.toString();
    }

    private static boolean hasUtf8Bom(final byte[] bytes) {
        return bytes.length >= UTF8_BOM_LENGTH
                && (bytes[0] & 0xff) == 0xef
                && (bytes[1] & 0xff) == 0xbb
                && (bytes[2] & 0xff) == 0xbf;
    }

    private static boolean sameCharset(final Charset left, final Charset right) {
        return left.name().equalsIgnoreCase(right.name());
    }

    private static MarkupDiagnostic diagnostic(final MarkupDiagnosticCode code, final String message) {
        return new MarkupDiagnostic(
                code,
                MarkupDiagnosticSeverity.WARNING,
                message,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
    }

    private HtmlMarkupExtractionException failure(final String message) {
        return new HtmlMarkupExtractionException(message);
    }

    private record DecodeResult(String text) {
    }

    private record RawAttributeValue(String value, int nextIndex) {
    }

    private static final class BoundedReadableByteChannel implements ReadableByteChannel {
        private final ReadableByteChannel delegate;
        private final long maxBytes;
        private long consumedBytes;

        BoundedReadableByteChannel(final ReadableByteChannel delegate, final long maxBytes) {
            this.delegate = Objects.requireNonNull(delegate, "delegate");
            this.maxBytes = maxBytes;
        }

        @Override
        public int read(final ByteBuffer destination) throws IOException {
            final int read = this.delegate.read(destination);
            if (read > 0) {
                this.consumedBytes += read;
                if (this.consumedBytes > this.maxBytes) {
                    throw new IOException("HTML byte input exceeds maxInputBytes.");
                }
            }
            return read;
        }

        @Override
        public boolean isOpen() {
            return this.delegate.isOpen();
        }

        @Override
        public void close() throws IOException {
            this.delegate.close();
        }
    }

    private static final class ParseResult {
        private final List<ExtractedMarkupValue> values;
        private final ArrayList<MarkupDiagnostic> diagnostics;
        private final String declaredCharsetName;

        ParseResult(
                final List<ExtractedMarkupValue> values,
                final ArrayList<MarkupDiagnostic> diagnostics,
                final String declaredCharsetName) {
            this.values = List.copyOf(values);
            this.diagnostics = diagnostics;
            this.declaredCharsetName = declaredCharsetName;
        }

        List<ExtractedMarkupValue> values() {
            return this.values;
        }

        List<MarkupDiagnostic> diagnostics() {
            return this.diagnostics;
        }

        String declaredCharsetName() {
            return this.declaredCharsetName;
        }

        void addDiagnostic(final MarkupDiagnosticCode code, final String message) {
            this.diagnostics.add(diagnostic(code, message));
        }
    }

    private static final class FieldAccumulator {
        private final ArrayList<String> fieldNames;
        private final ArrayList<StringBuilder> fieldValues;
        private final ArrayList<MarkupZoneKind> fieldZones;
        private final List<HtmlZoneFieldMapping> mappings;
        private final boolean[] pendingBoundary;
        private final MarkupResourceLimits limits;

        FieldAccumulator(final HtmlMarkupExtractionConfig config) {
            this.mappings = config.zoneMappings();
            this.limits = config.resourceLimits();
            this.fieldNames = new ArrayList<>();
            this.fieldValues = new ArrayList<>();
            this.fieldZones = new ArrayList<>();
            for (HtmlZoneFieldMapping mapping : this.mappings) {
                for (String fieldName : mapping.fieldNames()) {
                    fieldIndex(fieldName, mapping.zoneKind());
                }
            }
            this.pendingBoundary = new boolean[this.fieldNames.size()];
        }

        void emit(final MarkupZoneKind zone, final CharSequence text) {
            if (text.length() == 0) {
                return;
            }
            final boolean[] emitted = new boolean[this.fieldNames.size()];
            for (HtmlZoneFieldMapping mapping : this.mappings) {
                if (mapping.zoneKind() != zone) {
                    continue;
                }
                for (String fieldName : mapping.fieldNames()) {
                    final int fieldIndex = fieldIndex(fieldName, zone);
                    if (!emitted[fieldIndex]) {
                        append(fieldIndex, text);
                        emitted[fieldIndex] = true;
                    }
                }
            }
        }

        void boundary() {
            for (int index = 0; index < this.pendingBoundary.length; index++) {
                this.pendingBoundary[index] = true;
            }
        }

        List<ExtractedMarkupValue> values() {
            final ArrayList<ExtractedMarkupValue> values = new ArrayList<>(this.fieldNames.size());
            for (int index = 0; index < this.fieldNames.size(); index++) {
                final String text = this.fieldValues.get(index).toString().trim();
                if (!text.isEmpty()) {
                    values.add(new ExtractedMarkupValue(
                            this.fieldNames.get(index),
                            text,
                            this.fieldZones.get(index),
                            ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                            ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET));
                }
            }
            return values;
        }

        private void append(final int fieldIndex, final CharSequence text) {
            final StringBuilder builder = this.fieldValues.get(fieldIndex);
            if (this.pendingBoundary[fieldIndex] && !builder.isEmpty() && !endsWithSpace(builder)) {
                builder.append(' ');
            }
            this.pendingBoundary[fieldIndex] = false;
            for (int index = 0; index < text.length(); index++) {
                final char ch = text.charAt(index);
                if (Character.isWhitespace(ch)) {
                    if (!builder.isEmpty() && !endsWithSpace(builder)) {
                        builder.append(' ');
                    }
                } else {
                    builder.append(ch);
                }
                if (builder.length() > this.limits.maxFieldValueChars()) {
                    throw new HtmlMarkupExtractionException("HTML extracted field exceeds maxFieldValueChars.");
                }
            }
        }

        private int fieldIndex(final String fieldName, final MarkupZoneKind zone) {
            for (int index = 0; index < this.fieldNames.size(); index++) {
                if (this.fieldNames.get(index).equals(fieldName)) {
                    return index;
                }
            }
            this.fieldNames.add(fieldName);
            this.fieldValues.add(new StringBuilder());
            this.fieldZones.add(zone);
            if (this.fieldNames.size() > this.limits.maxFieldValueCount()) {
                throw new HtmlMarkupExtractionException("HTML field count exceeds maxFieldValueCount.");
            }
            return this.fieldNames.size() - 1;
        }

        private static boolean endsWithSpace(final StringBuilder builder) {
            return Character.isWhitespace(builder.charAt(builder.length() - 1));
        }
    }

    private static final class HtmlBaselineSyntaxErrorListener extends BaseErrorListener {
        private final HtmlMarkupExtractionConfig config;
        private final ArrayList<MarkupDiagnostic> diagnostics;
        private int recoveryCount;

        HtmlBaselineSyntaxErrorListener(
                final HtmlMarkupExtractionConfig config,
                final ArrayList<MarkupDiagnostic> diagnostics) {
            this.config = config;
            this.diagnostics = diagnostics;
        }

        @Override
        public void syntaxError(
                final Recognizer<?, ?> recognizer,
                final Object offendingSymbol,
                final int line,
                final int charPositionInLine,
                final String message,
                final RecognitionException exception) {
            malformed("HTML generated parser recovered from malformed syntax.");
        }

        private void malformed(final String message) {
            if (this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
                throw new HtmlMarkupExtractionException(message);
            }
            this.recoveryCount++;
            if (this.recoveryCount > this.config.resourceLimits().maxMalformedRecoveryEvents()) {
                throw new HtmlMarkupExtractionException("HTML malformed recovery exceeds maxMalformedRecoveryEvents.");
            }
            this.diagnostics.add(diagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, message));
        }
    }

    private static final class HtmlBaselineAntlrAdapter {
        private final HtmlMarkupExtractionConfig config;
        private final FieldAccumulator fields;
        private final ArrayList<MarkupDiagnostic> diagnostics;
        private final HtmlBaselineParser.DocumentContext document;
        private final String[] openElements;
        private int titleDepth;
        private int headingDepth;
        private int linkDepth;
        private int tableDepth;
        private int listDepth;
        private int preDepth;
        private int codeDepth;
        private int openDepth;
        private int recoveryCount;
        private int entityExpansionChars;
        private int skippedRawTextChars;
        private String rawSkipName = "";
        private String declaredCharsetName;

        HtmlBaselineAntlrAdapter(
                final HtmlMarkupExtractionConfig config,
                final FieldAccumulator fields,
                final ArrayList<MarkupDiagnostic> diagnostics,
                final HtmlBaselineParser.DocumentContext document) {
            this.config = config;
            this.fields = fields;
            this.diagnostics = diagnostics;
            this.document = document;
            this.openElements = new String[config.maxOpenElementDepth()];
        }

        ParseResult parse() {
            for (HtmlBaselineParser.NodeContext node : this.document.node()) {
                consume(node);
            }
            if (!this.rawSkipName.isEmpty()) {
                malformed("HTML raw-text section is unterminated.");
                this.rawSkipName = "";
            }
            if (this.openDepth != 0 && this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
                throw new HtmlMarkupExtractionException("HTML input has unclosed elements.");
            }
            return new ParseResult(this.fields.values(), this.diagnostics, this.declaredCharsetName);
        }

        private void consume(final HtmlBaselineParser.NodeContext node) {
            if (node.textNode() != null) {
                parseText(node.textNode().getText());
            } else if (node.commentNode() != null) {
                consumeComment(node.commentNode());
            } else if (node.declarationNode() != null) {
                consumeDeclaration(node.declarationNode());
            } else if (node.tagNode() != null) {
                consumeTag(node.tagNode());
            } else if (node.malformedTag() != null) {
                consumeMalformedTag(node.malformedTag());
            } else {
                malformed("HTML generated parser produced an unsupported token.");
            }
        }

        private void consumeComment(final HtmlBaselineParser.CommentNodeContext comment) {
            consumeSkipped(comment.getText().length());
        }

        private void consumeDeclaration(final HtmlBaselineParser.DeclarationNodeContext declaration) {
            consumeSkipped(declaration.getText().length());
        }

        private void parseText(final String textSource) {
            if (!this.rawSkipName.isEmpty()) {
                consumeSkipped(textSource.length());
                return;
            }
            final StringBuilder text = new StringBuilder();
            int cursor = 0;
            while (cursor < textSource.length()) {
                final char ch = textSource.charAt(cursor);
                if (ch == '&') {
                    cursor = appendEntityAt(text, textSource, cursor);
                } else {
                    text.append(ch);
                    cursor++;
                }
            }
            this.fields.emit(currentZone(), text);
        }

        private void consumeTag(final HtmlBaselineParser.TagNodeContext tagNode) {
            if (tagNode.getText().length() > this.config.maxTagChars()) {
                limit("HTML tag exceeds maxTagChars.");
            }
            final Tag tag = tagFromContext(tagNode);
            if (!this.rawSkipName.isEmpty()) {
                if (tag.end && tag.name.equals(this.rawSkipName)) {
                    this.rawSkipName = "";
                    pop(tag.name);
                } else {
                    consumeSkipped(tagNode.getText().length());
                }
                return;
            }
            applyTag(tag);
        }

        private void consumeMalformedTag(final HtmlBaselineParser.MalformedTagContext malformedTag) {
            if (!this.rawSkipName.isEmpty()) {
                consumeSkipped(malformedTag.getText().length());
                return;
            }
            malformed("HTML tag-like construct is malformed.");
            final String recovered = recoverMalformedTagText(malformedTag);
            if (!recovered.isBlank()) {
                this.fields.emit(currentZone(), recovered);
            }
        }

        private void consumeSkipped(final int charCount) {
            if (!this.rawSkipName.isEmpty()) {
                this.skippedRawTextChars += charCount;
                if (this.skippedRawTextChars > this.config.maxSkippedRawTextChars()) {
                    limit("HTML skipped raw-text section exceeds maxSkippedRawTextChars.");
                }
            }
        }

        private void applyTag(final Tag tag) {
            if (!isRecognizedTag(tag.name)) {
                if (!tag.end && !tag.originalName.isBlank()) {
                    this.fields.emit(currentZone(), tag.originalName);
                }
                return;
            }
            if (tag.end) {
                endTag(tag.name);
                return;
            }
            if (isRawSkipped(tag.name)) {
                this.rawSkipName = tag.name;
                this.skippedRawTextChars = 0;
                push(tag.name);
                return;
            }
            startTag(tag);
            if (!tag.selfClosing && !isVoidTag(tag.name)) {
                push(tag.name);
            }
        }

        private void startTag(final Tag tag) {
            if (isBoundaryTag(tag.name)) {
                this.fields.boundary();
            }
            switch (tag.name) {
                case "title" -> this.titleDepth++;
                case "a" -> this.linkDepth++;
                case "table", "thead", "tbody", "tfoot", "tr", "th", "td", "caption" -> this.tableDepth++;
                case "li" -> this.listDepth++;
                case "pre" -> this.preDepth++;
                case "code" -> this.codeDepth++;
                case "br" -> this.fields.boundary();
                case "img" -> emitAttribute(tag.alt, MarkupZoneKind.IMAGE_ALT_TEXT);
                case "meta" -> handleMeta(tag);
                default -> {
                    if (isHeading(tag.name)) {
                        this.headingDepth++;
                    }
                }
            }
        }

        private void endTag(final String name) {
            if (isBoundaryTag(name)) {
                this.fields.boundary();
            }
            pop(name);
        }

        private void exitElement(final String name) {
            switch (name) {
                case "title" -> this.titleDepth = Math.max(0, this.titleDepth - 1);
                case "a" -> this.linkDepth = Math.max(0, this.linkDepth - 1);
                case "table", "thead", "tbody", "tfoot", "tr", "th", "td", "caption" ->
                        this.tableDepth = Math.max(0, this.tableDepth - 1);
                case "li" -> this.listDepth = Math.max(0, this.listDepth - 1);
                case "pre" -> this.preDepth = Math.max(0, this.preDepth - 1);
                case "code" -> this.codeDepth = Math.max(0, this.codeDepth - 1);
                default -> {
                    if (isHeading(name)) {
                        this.headingDepth = Math.max(0, this.headingDepth - 1);
                    }
                }
            }
        }

        private void handleMeta(final Tag tag) {
            final String contentCharset = "content-type".equals(tag.nameAttribute)
                    ? charsetFromContent(tag.content)
                    : null;
            final String declared = firstNonBlank(tag.charset, contentCharset);
            if (declared != null && this.declaredCharsetName == null) {
                this.declaredCharsetName = declared;
            }
            if (tag.nameAttribute == null || tag.content == null) {
                return;
            }
            if ("description".equals(tag.nameAttribute) && this.config.includeMetaDescription()) {
                emitMetadata(tag.content);
            } else if ("keywords".equals(tag.nameAttribute) && this.config.includeMetaKeywords()) {
                emitMetadata(tag.content);
            }
        }

        private void emitMetadata(final String value) {
            final String text = value.length() > this.config.maxMetadataChars()
                    ? value.substring(0, this.config.maxMetadataChars())
                    : value;
            this.fields.boundary();
            this.fields.emit(MarkupZoneKind.METADATA, text);
            this.fields.boundary();
        }

        private void emitAttribute(final String value, final MarkupZoneKind zone) {
            if (value != null && !value.isBlank()) {
                this.fields.emit(zone, value);
            }
        }

        private Tag tagFromContext(final HtmlBaselineParser.TagNodeContext tagNode) {
            if (tagNode.startTag() != null) {
                final HtmlBaselineParser.StartTagContext startTag = tagNode.startTag();
                final Tag tag = new Tag(
                        normalizedName(startTag.tagName().getText(), this.config.maxTagNameChars(), "HTML tag name"),
                        startTag.tagName().getText(),
                        false);
                acceptAttributes(tag, startTag.attribute());
                return tag;
            }
            if (tagNode.selfClosingTag() != null) {
                final HtmlBaselineParser.SelfClosingTagContext selfClosingTag = tagNode.selfClosingTag();
                final Tag tag = new Tag(
                        normalizedName(selfClosingTag.tagName().getText(), this.config.maxTagNameChars(), "HTML tag name"),
                        selfClosingTag.tagName().getText(),
                        false);
                tag.selfClosing = true;
                acceptAttributes(tag, selfClosingTag.attribute());
                return tag;
            }
            final HtmlBaselineParser.EndTagContext endTag = tagNode.endTag();
            return new Tag(
                    normalizedName(endTag.tagName().getText(), this.config.maxTagNameChars(), "HTML tag name"),
                    endTag.tagName().getText(),
                    true);
        }

        private void acceptAttributes(
                final Tag tag,
                final List<HtmlBaselineParser.AttributeContext> attributes) {
            int attributeCount = 0;
            for (HtmlBaselineParser.AttributeContext attribute : attributes) {
                attributeCount++;
                if (attributeCount > this.config.maxAttributesPerTag()) {
                    limit("HTML tag exceeds maxAttributesPerTag.");
                }
                final String attributeName = normalizedName(
                        attribute.attributeName().getText(),
                        this.config.maxAttributeNameChars(),
                        "HTML attribute name");
                String value = "";
                boolean validValue = true;
                if (attribute.attributeValue() != null) {
                    final ParsedAttributeValue parsedValue = parseAttributeValue(attribute.attributeValue());
                    value = parsedValue.value();
                    validValue = parsedValue.valid();
                }
                tag.acceptAttribute(attributeName, value, validValue);
            }
        }

        private ParsedAttributeValue parseAttributeValue(final HtmlBaselineParser.AttributeValueContext attributeValue) {
            final String rawValue = attributeValue.getText();
            if (attributeValue.brokenQuotedAttributeValue() != null) {
                malformed("HTML quoted attribute value is unterminated.");
                return new ParsedAttributeValue(decodeAttributeValue(rawValue.substring(1)), false);
            }
            if (attributeValue.quotedAttributeValue() != null) {
                return new ParsedAttributeValue(decodeAttributeValue(rawValue.substring(1, rawValue.length() - 1)), true);
            }
            return new ParsedAttributeValue(decodeAttributeValue(rawValue), true);
        }

        private String decodeAttributeValue(final String rawValue) {
            final StringBuilder value = new StringBuilder(rawValue.length());
            int cursor = 0;
            while (cursor < rawValue.length()) {
                final char ch = rawValue.charAt(cursor);
                if (ch == '&') {
                    cursor = appendEntityAt(value, rawValue, cursor);
                } else {
                    value.append(ch);
                    cursor++;
                }
                if (value.length() > this.config.maxAttributeValueChars()) {
                    limit("HTML attribute value exceeds maxAttributeValueChars.");
                }
            }
            return value.toString();
        }

        private String recoverMalformedTagText(final HtmlBaselineParser.MalformedTagContext malformedTag) {
            final ArrayList<String> names = new ArrayList<>();
            for (HtmlBaselineParser.MalformedTagPartContext part : malformedTag.malformedTagPart()) {
                collectMalformedNameText(part, names);
            }
            if (names.isEmpty()) {
                return "";
            }
            int firstEmittedName = 0;
            if (isRecognizedTag(lowerAscii(names.get(0)))) {
                firstEmittedName = 1;
            }
            final StringBuilder builder = new StringBuilder();
            for (int index = firstEmittedName; index < names.size(); index++) {
                if (!builder.isEmpty()) {
                    builder.append(' ');
                }
                builder.append(names.get(index));
            }
            return builder.toString();
        }

        private void collectMalformedNameText(
                final HtmlBaselineParser.MalformedTagPartContext part,
                final ArrayList<String> names) {
            if (part.tagName() != null) {
                names.add(part.tagName().getText());
            } else if (part.attribute() != null) {
                names.add(part.attribute().attributeName().getText());
                if (part.attribute().attributeValue() != null) {
                    final String value = parseAttributeValue(part.attribute().attributeValue()).value();
                    if (!value.isBlank()) {
                        names.add(value);
                    }
                }
            } else if (part.attributeValue() != null) {
                final String value = parseAttributeValue(part.attributeValue()).value();
                if (!value.isBlank()) {
                    names.add(value);
                }
            }
        }

        private static String normalizedName(final String name, final int maxLength, final String label) {
            if (name.length() > maxLength) {
                throw new HtmlMarkupExtractionException(label + " exceeds configured length.");
            }
            return lowerAscii(name);
        }

        private int appendEntityAt(final StringBuilder output, final String textSource, final int entityStart) {
            final int semicolon = textSource.indexOf(';', entityStart + 1);
            final int maxEnd = Math.min(textSource.length(), entityStart + 1 + this.config.maxEntityNameChars());
            if (semicolon < 0 || semicolon > maxEnd) {
                malformed("HTML entity reference is invalid or too long.");
                output.append('&');
                return entityStart + 1;
            }
            final String body = textSource.substring(entityStart + 1, semicolon);
            final int decoded = decodeEntity(body);
            if (decoded < 0) {
                malformed("HTML entity reference is unsupported.");
                output.append('&').append(body).append(';');
            } else if (decoded == 0xA0) {
                output.append(' ');
                this.entityExpansionChars++;
            } else {
                output.appendCodePoint(decoded);
                this.entityExpansionChars += Character.charCount(decoded);
            }
            if (this.entityExpansionChars > this.config.resourceLimits().maxEntityExpansionChars()) {
                limit("HTML entity expansion exceeds maxEntityExpansionChars.");
            }
            return semicolon + 1;
        }

        private MarkupZoneKind currentZone() {
            if (this.titleDepth > 0) {
                return MarkupZoneKind.TITLE;
            }
            if (this.headingDepth > 0) {
                return MarkupZoneKind.HEADING;
            }
            if (this.linkDepth > 0) {
                return MarkupZoneKind.LINK_TEXT;
            }
            if (this.tableDepth > 0) {
                return MarkupZoneKind.TABLE_TEXT;
            }
            if (this.listDepth > 0) {
                return MarkupZoneKind.LIST_ITEM;
            }
            if (this.preDepth > 0) {
                return MarkupZoneKind.CODE_BLOCK;
            }
            if (this.codeDepth > 0) {
                return MarkupZoneKind.INLINE_CODE;
            }
            return MarkupZoneKind.BODY;
        }

        private void push(final String name) {
            if (this.openDepth >= this.openElements.length) {
                limit("HTML open element depth exceeds maxOpenElementDepth.");
            }
            this.openElements[this.openDepth] = name;
            this.openDepth++;
        }

        private void pop(final String name) {
            if (this.openDepth == 0) {
                malformed("HTML closing tag has no open element.");
                return;
            }
            if (this.openElements[this.openDepth - 1].equals(name)) {
                this.openDepth--;
                exitElement(name);
                return;
            }
            if (this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
                throw new HtmlMarkupExtractionException("HTML closing tag is mismatched.");
            }
            malformed("HTML closing tag was recovered after mismatch.");
            while (this.openDepth > 0) {
                this.openDepth--;
                final String poppedName = this.openElements[this.openDepth];
                exitElement(poppedName);
                if (poppedName.equals(name)) {
                    return;
                }
            }
        }

        private void malformed(final String message) {
            if (this.config.malformedInputPolicy() == MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
                throw new HtmlMarkupExtractionException(message);
            }
            this.recoveryCount++;
            if (this.recoveryCount > this.config.resourceLimits().maxMalformedRecoveryEvents()) {
                limit("HTML malformed recovery exceeds maxMalformedRecoveryEvents.");
            }
            this.diagnostics.add(diagnostic(MarkupDiagnosticCode.RECOVERY_APPLIED, message));
        }

        private void limit(final String message) {
            throw new HtmlMarkupExtractionException(message);
        }
    }

    private static final class Tag {
        private final String name;
        private final String originalName;
        private final boolean end;
        private boolean selfClosing;
        private String alt;
        private String charset;
        private String content;
        private String nameAttribute;

        Tag(final String name, final String originalName, final boolean end) {
            this.name = name;
            this.originalName = originalName;
            this.end = end;
        }

        void acceptAttribute(final String attributeName, final String value, final boolean validValue) {
            if (!validValue) {
                return;
            }
            switch (attributeName) {
                case "alt" -> this.alt = value;
                case "charset" -> this.charset = value;
                case "content" -> this.content = value;
                case "name" -> this.nameAttribute = lowerAscii(value);
                case "http-equiv" -> {
                    if ("content-type".equals(lowerAscii(value))) {
                        this.nameAttribute = "content-type";
                    }
                }
                default -> {
                }
            }
        }
    }

    private record ParsedAttributeValue(String value, boolean valid) {
    }

    private static boolean isHeading(final String name) {
        return name.length() == 2 && name.charAt(0) == 'h' && name.charAt(1) >= '1' && name.charAt(1) <= '6';
    }

    private static boolean isRawSkipped(final String name) {
        return "script".equals(name) || "style".equals(name) || "template".equals(name);
    }

    private static boolean isRecognizedTag(final String name) {
        return switch (name) {
            case "html", "head", "body", "title",
                    "h1", "h2", "h3", "h4", "h5", "h6",
                    "p", "div", "section", "article", "main", "header", "footer", "nav",
                    "ul", "ol", "li",
                    "table", "thead", "tbody", "tfoot", "tr", "th", "td", "caption",
                    "a", "img", "meta", "br", "pre", "code", "noscript",
                    "script", "style", "template" -> true;
            default -> false;
        };
    }

    private static boolean isVoidTag(final String name) {
        return "br".equals(name) || "img".equals(name) || "meta".equals(name)
                || "link".equals(name) || "input".equals(name) || "hr".equals(name);
    }

    private static boolean isBoundaryTag(final String name) {
        return switch (name) {
            case "p", "div", "section", "article", "main", "header", "footer", "nav",
                    "ul", "ol", "li", "table", "thead", "tbody", "tfoot", "tr", "th", "td",
                    "caption", "h1", "h2", "h3", "h4", "h5", "h6", "pre", "br" -> true;
            default -> false;
        };
    }

    private static String lowerAscii(final String text) {
        final StringBuilder builder = new StringBuilder(text.length());
        for (int index = 0; index < text.length(); index++) {
            builder.append(toLowerAscii(text.charAt(index)));
        }
        return builder.toString();
    }

    private static char toLowerAscii(final char ch) {
        if (ch >= 'A' && ch <= 'Z') {
            return (char) (ch + ('a' - 'A'));
        }
        return ch;
    }

    private static String firstNonBlank(final String first, final String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        if (second != null && !second.isBlank()) {
            return second;
        }
        return null;
    }

    private static String charsetFromContent(final String content) {
        if (content == null) {
            return null;
        }
        final String lower = content.toLowerCase(Locale.ROOT);
        final int charsetIndex = lower.indexOf("charset=");
        if (charsetIndex < 0) {
            return null;
        }
        int cursor = charsetIndex + "charset=".length();
        while (cursor < content.length() && Character.isWhitespace(content.charAt(cursor))) {
            cursor++;
        }
        final int start = cursor;
        while (cursor < content.length()) {
            final char ch = content.charAt(cursor);
            if (Character.isWhitespace(ch) || ch == ';' || ch == '"' || ch == '\'') {
                break;
            }
            cursor++;
        }
        return content.substring(start, cursor);
    }

    private static int decodeEntity(final String body) {
        if (body.isEmpty()) {
            return -1;
        }
        if (body.charAt(0) == '#') {
            return decodeNumericEntity(body);
        }
        return switch (body) {
            case "amp" -> '&';
            case "lt" -> '<';
            case "gt" -> '>';
            case "quot" -> '"';
            case "apos" -> '\'';
            case "nbsp" -> 0xA0;
            case "AElig" -> 0x00C6;
            case "Aacute" -> 0x00C1;
            case "Abreve" -> 0x0102;
            case "Acirc" -> 0x00C2;
            case "Agrave" -> 0x00C0;
            case "Amacr" -> 0x0100;
            case "Aogon" -> 0x0104;
            case "Aring" -> 0x00C5;
            case "Atilde" -> 0x00C3;
            case "Auml" -> 0x00C4;
            case "Cacute" -> 0x0106;
            case "Ccaron" -> 0x010C;
            case "Ccedil" -> 0x00C7;
            case "Ccirc" -> 0x0108;
            case "Cdot" -> 0x010A;
            case "Dcaron" -> 0x010E;
            case "Dstrok" -> 0x0110;
            case "ENG" -> 0x014A;
            case "ETH" -> 0x00D0;
            case "Eacute" -> 0x00C9;
            case "Ecaron" -> 0x011A;
            case "Ecirc" -> 0x00CA;
            case "Edot" -> 0x0116;
            case "Egrave" -> 0x00C8;
            case "Emacr" -> 0x0112;
            case "Eogon" -> 0x0118;
            case "Euml" -> 0x00CB;
            case "Gbreve" -> 0x011E;
            case "Gcedil" -> 0x0122;
            case "Gcirc" -> 0x011C;
            case "Gdot" -> 0x0120;
            case "Hcirc" -> 0x0124;
            case "Hstrok" -> 0x0126;
            case "IJlig" -> 0x0132;
            case "Iacute" -> 0x00CD;
            case "Icirc" -> 0x00CE;
            case "Idot" -> 0x0130;
            case "Igrave" -> 0x00CC;
            case "Imacr" -> 0x012A;
            case "Iogon" -> 0x012E;
            case "Itilde" -> 0x0128;
            case "Iuml" -> 0x00CF;
            case "Jcirc" -> 0x0134;
            case "Kcedil" -> 0x0136;
            case "Lacute" -> 0x0139;
            case "Lcaron" -> 0x013D;
            case "Lcedil" -> 0x013B;
            case "Lmidot" -> 0x013F;
            case "Lstrok" -> 0x0141;
            case "Nacute" -> 0x0143;
            case "Ncaron" -> 0x0147;
            case "Ncedil" -> 0x0145;
            case "Ntilde" -> 0x00D1;
            case "OElig" -> 0x0152;
            case "Oacute" -> 0x00D3;
            case "Ocirc" -> 0x00D4;
            case "Odblac" -> 0x0150;
            case "Ograve" -> 0x00D2;
            case "Omacr" -> 0x014C;
            case "Oslash" -> 0x00D8;
            case "Otilde" -> 0x00D5;
            case "Ouml" -> 0x00D6;
            case "Racute" -> 0x0154;
            case "Rcaron" -> 0x0158;
            case "Rcedil" -> 0x0156;
            case "Sacute" -> 0x015A;
            case "Scaron" -> 0x0160;
            case "Scedil" -> 0x015E;
            case "Scirc" -> 0x015C;
            case "THORN" -> 0x00DE;
            case "Tcaron" -> 0x0164;
            case "Tcedil" -> 0x0162;
            case "Tstrok" -> 0x0166;
            case "Uacute" -> 0x00DA;
            case "Ubreve" -> 0x016C;
            case "Ucirc" -> 0x00DB;
            case "Udblac" -> 0x0170;
            case "Ugrave" -> 0x00D9;
            case "Umacr" -> 0x016A;
            case "Uogon" -> 0x0172;
            case "Uring" -> 0x016E;
            case "Utilde" -> 0x0168;
            case "Uuml" -> 0x00DC;
            case "Wcirc" -> 0x0174;
            case "Yacute" -> 0x00DD;
            case "Ycirc" -> 0x0176;
            case "Yuml" -> 0x0178;
            case "Zacute" -> 0x0179;
            case "Zcaron" -> 0x017D;
            case "Zdot" -> 0x017B;
            case "aacute" -> 0x00E1;
            case "abreve" -> 0x0103;
            case "acirc" -> 0x00E2;
            case "aelig" -> 0x00E6;
            case "agrave" -> 0x00E0;
            case "amacr" -> 0x0101;
            case "angst" -> 0x00C5;
            case "aogon" -> 0x0105;
            case "aring" -> 0x00E5;
            case "atilde" -> 0x00E3;
            case "auml" -> 0x00E4;
            case "cacute" -> 0x0107;
            case "ccaron" -> 0x010D;
            case "ccedil" -> 0x00E7;
            case "ccirc" -> 0x0109;
            case "cdot" -> 0x010B;
            case "dcaron" -> 0x010F;
            case "dstrok" -> 0x0111;
            case "eacute" -> 0x00E9;
            case "ecaron" -> 0x011B;
            case "ecirc" -> 0x00EA;
            case "edot" -> 0x0117;
            case "egrave" -> 0x00E8;
            case "emacr" -> 0x0113;
            case "eng" -> 0x014B;
            case "eogon" -> 0x0119;
            case "eth" -> 0x00F0;
            case "euml" -> 0x00EB;
            case "fnof" -> 0x0192;
            case "gacute" -> 0x01F5;
            case "gbreve" -> 0x011F;
            case "gcirc" -> 0x011D;
            case "gdot" -> 0x0121;
            case "hcirc" -> 0x0125;
            case "hstrok" -> 0x0127;
            case "iacute" -> 0x00ED;
            case "icirc" -> 0x00EE;
            case "igrave" -> 0x00EC;
            case "ijlig" -> 0x0133;
            case "imacr" -> 0x012B;
            case "imath" -> 0x0131;
            case "imped" -> 0x01B5;
            case "inodot" -> 0x0131;
            case "iogon" -> 0x012F;
            case "itilde" -> 0x0129;
            case "iuml" -> 0x00EF;
            case "jcirc" -> 0x0135;
            case "jmath" -> 0x0237;
            case "kcedil" -> 0x0137;
            case "kgreen" -> 0x0138;
            case "lacute" -> 0x013A;
            case "lcaron" -> 0x013E;
            case "lcedil" -> 0x013C;
            case "lmidot" -> 0x0140;
            case "lstrok" -> 0x0142;
            case "nacute" -> 0x0144;
            case "napos" -> 0x0149;
            case "ncaron" -> 0x0148;
            case "ncedil" -> 0x0146;
            case "ntilde" -> 0x00F1;
            case "oacute" -> 0x00F3;
            case "ocirc" -> 0x00F4;
            case "odblac" -> 0x0151;
            case "oelig" -> 0x0153;
            case "ograve" -> 0x00F2;
            case "omacr" -> 0x014D;
            case "oslash" -> 0x00F8;
            case "otilde" -> 0x00F5;
            case "ouml" -> 0x00F6;
            case "racute" -> 0x0155;
            case "rcaron" -> 0x0159;
            case "rcedil" -> 0x0157;
            case "sacute" -> 0x015B;
            case "scaron" -> 0x0161;
            case "scedil" -> 0x015F;
            case "scirc" -> 0x015D;
            case "szlig" -> 0x00DF;
            case "tcaron" -> 0x0165;
            case "tcedil" -> 0x0163;
            case "thorn" -> 0x00FE;
            case "tstrok" -> 0x0167;
            case "uacute" -> 0x00FA;
            case "ubreve" -> 0x016D;
            case "ucirc" -> 0x00FB;
            case "udblac" -> 0x0171;
            case "ugrave" -> 0x00F9;
            case "umacr" -> 0x016B;
            case "uogon" -> 0x0173;
            case "uring" -> 0x016F;
            case "utilde" -> 0x0169;
            case "uuml" -> 0x00FC;
            case "wcirc" -> 0x0175;
            case "yacute" -> 0x00FD;
            case "ycirc" -> 0x0177;
            case "yuml" -> 0x00FF;
            case "zacute" -> 0x017A;
            case "zcaron" -> 0x017E;
            case "zdot" -> 0x017C;
            case "cedil" -> '¸';
            default -> -1;
        };
    }

    private static int decodeNumericEntity(final String body) {
        final boolean hexadecimal = body.length() > 2 && (body.charAt(1) == 'x' || body.charAt(1) == 'X');
        final int start = hexadecimal ? 2 : 1;
        if (start >= body.length()) {
            return -1;
        }
        int value = 0;
        for (int index = start; index < body.length(); index++) {
            final int digit = Character.digit(body.charAt(index), hexadecimal ? 16 : 10);
            if (digit < 0) {
                return -1;
            }
            value = (value * (hexadecimal ? 16 : 10)) + digit;
            if (value > Character.MAX_CODE_POINT) {
                return -1;
            }
        }
        if (value == 0 || (value >= 0xD800 && value <= 0xDFFF)) {
            return -1;
        }
        return value;
    }
}
