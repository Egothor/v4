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
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable byte-array input for charset-aware HTML extraction.
 *
 * <p>This type models caller-owned in-memory bytes for the E2h baseline extractor. The supplied
 * bytes are defensively copied after a retained-byte limit is checked, and callers can inspect the
 * retained byte length without obtaining another array copy. The extractor uses the retained bytes
 * for bounded restart attempts when {@link #restartable()} is {@code true}. Path-based source
 * ownership and reopening are modeled by {@link HtmlMarkupByteSource}.</p>
 *
 * <p>Instances are immutable and thread-safe. The byte-oriented input owns no charset detection
 * state, no attempted-charset state, no parser state, and no restart policy. Those responsibilities
 * belong to {@link HtmlMarkupExtractor}. The public {@link #bytes()} method returns a defensive
 * copy and no public API exposes the internal retained byte array.</p>
 */
public final class HtmlMarkupByteInput {

    private static final long DEFAULT_MAX_RETAINED_BYTES = MarkupResourceLimits.defaults().maxInputBytes();

    private final String sourceLabel;
    private final byte[] bytes;
    private final Optional<Charset> externalCharsetHint;
    private final boolean restartable;

    private HtmlMarkupByteInput(
            final String sourceLabel,
            final byte[] bytes,
            final Optional<Charset> externalCharsetHint,
            final boolean restartable,
            final long maxRetainedBytes) {
        this.sourceLabel = MarkupText.requireStableText(sourceLabel, "sourceLabel");
        Objects.requireNonNull(bytes, "bytes");
        if (maxRetainedBytes <= 0L) {
            throw new IllegalArgumentException("maxRetainedBytes must be positive: " + maxRetainedBytes);
        }
        if (bytes.length > maxRetainedBytes) {
            throw new IllegalArgumentException("HTML byte input exceeds maxRetainedBytes.");
        }
        this.bytes = Arrays.copyOf(bytes, bytes.length);
        this.externalCharsetHint = Objects.requireNonNull(externalCharsetHint, "externalCharsetHint");
        this.externalCharsetHint.ifPresent(charset -> Objects.requireNonNull(charset, "charset"));
        this.restartable = restartable;
    }

    /**
     * Creates restartable byte-array input without an external charset hint.
     *
     * <p>The retained copy is bounded by the default markup input-byte limit. Use
     * {@link #restartable(String, byte[], long)} when a caller intentionally pairs the input with a
     * larger extraction profile.</p>
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @return restartable byte input
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the label is unsafe or the retained-byte limit is exceeded
     */
    public static HtmlMarkupByteInput restartable(final String sourceLabel, final byte[] bytes) {
        return restartable(sourceLabel, bytes, DEFAULT_MAX_RETAINED_BYTES);
    }

    /**
     * Creates restartable byte-array input without an external charset hint.
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @param maxRetainedBytes maximum bytes retained by the immutable input object
     * @return restartable byte input
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the label is unsafe or the retained-byte limit is exceeded
     */
    public static HtmlMarkupByteInput restartable(
            final String sourceLabel,
            final byte[] bytes,
            final long maxRetainedBytes) {
        return new HtmlMarkupByteInput(sourceLabel, bytes, Optional.empty(), true, maxRetainedBytes);
    }

    /**
     * Creates restartable byte-array input with an external charset hint.
     *
     * <p>The retained copy is bounded by the default markup input-byte limit. Use
     * {@link #restartable(String, byte[], Charset, long)} when a caller intentionally pairs the input
     * with a larger extraction profile.</p>
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @param externalCharsetHint caller-provided charset hint
     * @return restartable byte input
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the label is unsafe or the retained-byte limit is exceeded
     */
    public static HtmlMarkupByteInput restartable(
            final String sourceLabel,
            final byte[] bytes,
            final Charset externalCharsetHint) {
        return restartable(sourceLabel, bytes, externalCharsetHint, DEFAULT_MAX_RETAINED_BYTES);
    }

    /**
     * Creates restartable byte-array input with an external charset hint.
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @param externalCharsetHint caller-provided charset hint
     * @param maxRetainedBytes maximum bytes retained by the immutable input object
     * @return restartable byte input
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the label is unsafe or the retained-byte limit is exceeded
     */
    public static HtmlMarkupByteInput restartable(
            final String sourceLabel,
            final byte[] bytes,
            final Charset externalCharsetHint,
            final long maxRetainedBytes) {
        return new HtmlMarkupByteInput(
                sourceLabel,
                bytes,
                Optional.of(Objects.requireNonNull(externalCharsetHint, "externalCharsetHint")),
                true,
                maxRetainedBytes);
    }

    /**
     * Creates non-restartable byte-array input with an external charset hint.
     *
     * <p>The retained copy is bounded by the default markup input-byte limit. Use
     * {@link #singlePass(String, byte[], Charset, long)} when a caller intentionally pairs the input
     * with a larger extraction profile.</p>
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @param externalCharsetHint caller-provided charset hint
     * @return non-restartable byte input
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the label is unsafe or the retained-byte limit is exceeded
     */
    public static HtmlMarkupByteInput singlePass(
            final String sourceLabel,
            final byte[] bytes,
            final Charset externalCharsetHint) {
        return singlePass(sourceLabel, bytes, externalCharsetHint, DEFAULT_MAX_RETAINED_BYTES);
    }

    /**
     * Creates non-restartable byte-array input with an external charset hint.
     *
     * @param sourceLabel safe diagnostic label
     * @param bytes source bytes
     * @param externalCharsetHint caller-provided charset hint
     * @param maxRetainedBytes maximum bytes retained by the immutable input object
     * @return non-restartable byte input
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the label is unsafe or the retained-byte limit is exceeded
     */
    public static HtmlMarkupByteInput singlePass(
            final String sourceLabel,
            final byte[] bytes,
            final Charset externalCharsetHint,
            final long maxRetainedBytes) {
        return new HtmlMarkupByteInput(
                sourceLabel,
                bytes,
                Optional.of(Objects.requireNonNull(externalCharsetHint, "externalCharsetHint")),
                false,
                maxRetainedBytes);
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
     * Returns a defensive copy of the retained source bytes.
     *
     * @return copied source bytes
     */
    public byte[] bytes() {
        return Arrays.copyOf(this.bytes, this.bytes.length);
    }

    /**
     * Returns the retained byte length without copying the source bytes.
     *
     * @return retained byte length
     */
    public int byteLength() {
        return this.bytes.length;
    }

    /**
     * Returns the caller-provided external charset hint.
     *
     * @return external charset hint, or empty
     */
    public Optional<Charset> externalCharsetHint() {
        return this.externalCharsetHint;
    }

    /**
     * Returns whether bounded charset restarts may replay this input.
     *
     * @return {@code true} when the input is restartable
     */
    public boolean restartable() {
        return this.restartable;
    }

    byte[] copyBytes(final long maxBytes) {
        if (this.bytes.length > maxBytes) {
            throw new HtmlMarkupExtractionException("HTML byte input exceeds maxInputBytes.");
        }
        return Arrays.copyOf(this.bytes, this.bytes.length);
    }
}
