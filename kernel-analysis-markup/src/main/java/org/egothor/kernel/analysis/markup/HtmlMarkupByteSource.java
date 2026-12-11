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

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Restartable byte source for charset-aware HTML extraction.
 *
 * <p>This immutable descriptor supports bounded in-memory byte arrays and restartable path-based
 * sources. Path sources are reopened by {@link HtmlMarkupExtractor} for charset evidence and for
 * each bounded decode attempt; the source does not retain raw bytes solely to support parser
 * restart. Paths are caller-owned. The extractor opens and closes its own NIO channels and does not
 * store absolute path text in diagnostics or analyzer identity evidence.</p>
 *
 * <p>Instances are immutable and thread-safe. The source owns no charset selection, attempted
 * charset state, parser state, or restart decision. E2h owns those producer responsibilities, while
 * {@code kernel-analysis-text} remains limited to byte-level candidate evidence.</p>
 */
public final class HtmlMarkupByteSource {

    enum Kind {
        BYTE_ARRAY,
        PATH
    }

    private final Kind kind;
    private final HtmlMarkupByteInput byteInput;
    private final Path path;
    private final String sourceLabel;
    private final Optional<Charset> externalCharsetHint;
    private final boolean restartable;

    private HtmlMarkupByteSource(
            final Kind kind,
            final HtmlMarkupByteInput byteInput,
            final Path path,
            final String sourceLabel,
            final Optional<Charset> externalCharsetHint,
            final boolean restartable) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.byteInput = byteInput;
        this.path = path;
        this.sourceLabel = MarkupText.requireStableText(sourceLabel, "sourceLabel");
        this.externalCharsetHint = Objects.requireNonNull(externalCharsetHint, "externalCharsetHint");
        this.externalCharsetHint.ifPresent(charset -> Objects.requireNonNull(charset, "charset"));
        this.restartable = restartable;
    }

    /**
     * Creates a restartable byte-array source.
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @return restartable byte source
     */
    public static HtmlMarkupByteSource restartableBytes(final String sourceLabel, final byte[] bytes) {
        return fromByteInput(HtmlMarkupByteInput.restartable(sourceLabel, bytes));
    }

    /**
     * Creates a restartable byte-array source with an external charset hint.
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @param externalCharsetHint caller-provided charset hint
     * @return restartable byte source
     */
    public static HtmlMarkupByteSource restartableBytes(
            final String sourceLabel,
            final byte[] bytes,
            final Charset externalCharsetHint) {
        return fromByteInput(HtmlMarkupByteInput.restartable(sourceLabel, bytes, externalCharsetHint));
    }

    /**
     * Creates a source from an existing byte input descriptor.
     *
     * @param input byte input descriptor
     * @return byte source
     * @throws NullPointerException if {@code input} is {@code null}
     */
    public static HtmlMarkupByteSource fromByteInput(final HtmlMarkupByteInput input) {
        final HtmlMarkupByteInput checkedInput = Objects.requireNonNull(input, "input");
        return new HtmlMarkupByteSource(
                Kind.BYTE_ARRAY,
                checkedInput,
                null,
                checkedInput.sourceLabel(),
                checkedInput.externalCharsetHint(),
                checkedInput.restartable());
    }

    /**
     * Creates a restartable path source without an external charset hint.
     *
     * @param sourceLabel safe diagnostic label
     * @param path caller-owned path to read through NIO
     * @return restartable path source
     * @throws NullPointerException if {@code path} is {@code null}
     */
    public static HtmlMarkupByteSource restartablePath(final String sourceLabel, final Path path) {
        return restartablePath(sourceLabel, path, Optional.empty());
    }

    /**
     * Creates a restartable path source with an external charset hint.
     *
     * @param sourceLabel safe diagnostic label
     * @param path caller-owned path to read through NIO
     * @param externalCharsetHint caller-provided charset hint
     * @return restartable path source
     * @throws NullPointerException if an argument is {@code null}
     */
    public static HtmlMarkupByteSource restartablePath(
            final String sourceLabel,
            final Path path,
            final Charset externalCharsetHint) {
        return restartablePath(sourceLabel, path, Optional.of(Objects.requireNonNull(externalCharsetHint, "externalCharsetHint")));
    }

    private static HtmlMarkupByteSource restartablePath(
            final String sourceLabel,
            final Path path,
            final Optional<Charset> externalCharsetHint) {
        return new HtmlMarkupByteSource(
                Kind.PATH,
                null,
                Objects.requireNonNull(path, "path"),
                sourceLabel,
                externalCharsetHint,
                true);
    }

    /**
     * Returns the safe source label used in diagnostics.
     *
     * @return source label
     */
    public String sourceLabel() {
        return this.sourceLabel;
    }

    /**
     * Returns the external charset hint.
     *
     * @return external charset hint, or empty
     */
    public Optional<Charset> externalCharsetHint() {
        return this.externalCharsetHint;
    }

    /**
     * Returns whether the extractor may reopen or replay the source for bounded charset restarts.
     *
     * @return {@code true} if restartable
     */
    public boolean restartable() {
        return this.restartable;
    }

    Kind kind() {
        return this.kind;
    }

    HtmlMarkupByteInput byteInput() {
        return this.byteInput;
    }

    Path path() {
        return this.path;
    }
}
