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

package org.egothor.kernel.analysis.internal;

import java.util.Objects;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;

/**
 * Unicode-aware plain-text tokenizer for the Gamma G2a analyzer runtime.
 *
 * <p>The tokenizer scans UTF-8 input directly. It treats Unicode letters and digits as token
 * characters, attaches combining marks to an already-open token, and applies precompiled
 * apostrophe, hyphen, dash, and underscore policies. It buffers raw token bytes and hands each
 * token to the compiled filter chain in descriptor order. The token loop uses no regular
 * expressions, descriptor maps, stream operations, SPI lookup, or per-token objects.</p>
 */
public final class PlainTextTokenizer implements CompiledTokenizer {

    private static final int RIGHT_SINGLE_QUOTATION_MARK = 0x2019;
    private static final int HYPHEN = 0x2010;
    private static final int NON_BREAKING_HYPHEN = 0x2011;
    private static final int FIGURE_DASH = 0x2012;
    private static final int EN_DASH = 0x2013;
    private static final int EM_DASH = 0x2014;
    private static final int HORIZONTAL_BAR = 0x2015;
    private static final int MINUS_SIGN = 0x2212;

    private final PlainTextTokenizerOptions options;

    /**
     * Creates a tokenizer with resolved options.
     *
     * @param options tokenizer options
     */
    public PlainTextTokenizer(final PlainTextTokenizerOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    /**
     * Tokenizes one UTF-8 input slice and emits normalized tokens to a sink.
     *
     * @param emitter compiled downstream emitter
     * @param fieldId field identifier
     * @param bytes input bytes
     * @param offset first input byte
     * @param length input byte length
     * @param zoneKind emitted zone
     * @param effectiveWeight emitted token weight
     * @param workspace reusable workspace
     * @param sink token sink
     * @return number of source token positions consumed by this input slice
     */
    @Override
    public int tokenize(
            final TokenEmitter emitter,
            final int fieldId,
            final byte[] bytes,
            final int offset,
            final int length,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final AnalyzerTokenWorkspace workspace,
            final WeightedTokenSink sink) {
        final int end = offset + length;
        int index = offset;
        int position = 0;
        int sourceOrdinal = 0;
        boolean previousLetter = false;
        boolean previousLetterOrDigit = false;
        workspace.resetNormalizedTerm();
        while (index < end) {
            final int codePoint = decodeCodePoint(bytes, index, end);
            final int nextIndex = index + utf8Length(codePoint);
            if (isLetterOrDigit(codePoint)) {
                appendCodePoint(workspace, codePoint);
                previousLetter = Character.isLetter(codePoint);
                previousLetterOrDigit = true;
            } else if (isCombiningMark(codePoint) && workspace.hasNormalizedTerm()) {
                appendCodePoint(workspace, codePoint);
            } else if (shouldRetainInternalPunctuation(
                    codePoint,
                    previousLetter,
                    previousLetterOrDigit,
                    bytes,
                    nextIndex,
                    end)) {
                appendCodePoint(workspace, codePoint);
                previousLetter = false;
                previousLetterOrDigit = false;
            } else if (codePoint == '_' && this.options.retainUnderscore()) {
                appendCodePoint(workspace, codePoint);
                previousLetter = false;
                previousLetterOrDigit = false;
            } else if (workspace.hasNormalizedTerm()) {
                emit(emitter, fieldId, zoneKind, effectiveWeight, workspace, sink, position, sourceOrdinal);
                position++;
                sourceOrdinal++;
                workspace.resetNormalizedTerm();
                previousLetter = false;
                previousLetterOrDigit = false;
            } else {
                previousLetter = false;
                previousLetterOrDigit = false;
            }
            index = nextIndex;
        }
        if (workspace.hasNormalizedTerm()) {
            emit(emitter, fieldId, zoneKind, effectiveWeight, workspace, sink, position, sourceOrdinal);
            position++;
            workspace.resetNormalizedTerm();
        }
        return position;
    }

    private void emit(
            final TokenEmitter emitter,
            final int fieldId,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final AnalyzerTokenWorkspace workspace,
            final WeightedTokenSink sink,
            final int position,
            final int sourceOrdinal) {
        emitter.emitToken(fieldId, position, zoneKind, effectiveWeight, sourceOrdinal, workspace, sink);
    }

    private void appendCodePoint(
            final AnalyzerTokenWorkspace workspace,
            final int codePoint) {
        workspace.appendUtf8(codePoint, this.options.maxTokenUtf8Bytes());
    }

    private boolean shouldRetainInternalPunctuation(
            final int codePoint,
            final boolean previousLetter,
            final boolean previousLetterOrDigit,
            final byte[] bytes,
            final int nextIndex,
            final int end) {
        if (isApostrophe(codePoint)) {
            if (!this.options.retainInternalApostrophe() || !previousLetter || nextIndex >= end) {
                return false;
            }
            return Character.isLetter(decodeCodePoint(bytes, nextIndex, end));
        }
        if (isHyphenOrDash(codePoint)) {
            if (!this.options.retainInternalHyphen() || !previousLetterOrDigit || nextIndex >= end) {
                return false;
            }
            return isLetterOrDigit(decodeCodePoint(bytes, nextIndex, end));
        }
        return false;
    }

    private static boolean isLetterOrDigit(final int codePoint) {
        return Character.isLetterOrDigit(codePoint);
    }

    private static boolean isCombiningMark(final int codePoint) {
        final int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static boolean isApostrophe(final int codePoint) {
        return codePoint == '\'' || codePoint == RIGHT_SINGLE_QUOTATION_MARK;
    }

    private static boolean isHyphenOrDash(final int codePoint) {
        return codePoint == '-'
                || codePoint == HYPHEN
                || codePoint == NON_BREAKING_HYPHEN
                || codePoint == FIGURE_DASH
                || codePoint == EN_DASH
                || codePoint == EM_DASH
                || codePoint == HORIZONTAL_BAR
                || codePoint == MINUS_SIGN;
    }

    private static int decodeCodePoint(final byte[] bytes, final int index, final int end) {
        final int first = bytes[index] & 0xff;
        if (first < 0x80) {
            return first;
        }
        if (first >= 0xc2 && first <= 0xdf) {
            requireAvailable(index, end, 2);
            final int second = continuation(bytes, index + 1);
            return ((first & 0x1f) << 6) | second;
        }
        if (first >= 0xe0 && first <= 0xef) {
            requireAvailable(index, end, 3);
            final int second = continuation(bytes, index + 1);
            final int third = continuation(bytes, index + 2);
            if (first == 0xe0 && second < 0x20 || first == 0xed && second >= 0x20) {
                throw invalidUtf8(index);
            }
            return ((first & 0x0f) << 12) | (second << 6) | third;
        }
        if (first >= 0xf0 && first <= 0xf4) {
            requireAvailable(index, end, 4);
            final int second = continuation(bytes, index + 1);
            final int third = continuation(bytes, index + 2);
            final int fourth = continuation(bytes, index + 3);
            if (first == 0xf0 && second < 0x10 || first == 0xf4 && second > 0x0f) {
                throw invalidUtf8(index);
            }
            return ((first & 0x07) << 18) | (second << 12) | (third << 6) | fourth;
        }
        throw invalidUtf8(index);
    }

    private static int utf8Length(final int codePoint) {
        if (codePoint <= 0x7f) {
            return 1;
        }
        if (codePoint <= 0x7ff) {
            return 2;
        }
        if (codePoint <= 0xffff) {
            return 3;
        }
        return 4;
    }

    private static void requireAvailable(final int index, final int end, final int length) {
        if (index > end - length) {
            throw invalidUtf8(index);
        }
    }

    private static int continuation(final byte[] bytes, final int index) {
        final int value = bytes[index] & 0xff;
        if ((value & 0xc0) != 0x80) {
            throw invalidUtf8(index);
        }
        return value & 0x3f;
    }

    private static IllegalArgumentException invalidUtf8(final int index) {
        return new IllegalArgumentException("Input is not valid UTF-8 at byte offset " + index + ".");
    }
}
