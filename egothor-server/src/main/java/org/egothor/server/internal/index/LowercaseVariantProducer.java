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

package org.egothor.server.internal.index;

import java.util.Objects;
import org.egothor.kernel.ingest.IngestWorkspace;
import org.egothor.kernel.ingest.LexicalVariantKind;
import org.egothor.kernel.ingest.LexicalVariantProducer;
import org.egothor.kernel.ingest.LexicalVariantSink;
import org.egothor.kernel.ingest.WeightSemantics;

/**
 * Server-side lowercase lexical variant producer for plain-text index publication.
 */
enum LowercaseVariantProducer implements LexicalVariantProducer {

    /** Singleton instance. */
    INSTANCE;

    @Override
    public void produceVariants(
            final IngestWorkspace workspace,
            final byte[] sourceBytes,
            final int offset,
            final int length,
            final int maxEvidenceWeight,
            final LexicalVariantSink sink) {

        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(sourceBytes, "sourceBytes");
        Objects.requireNonNull(sink, "sink");
        if (offset < 0 || length <= 0 || offset > sourceBytes.length - length) {
            throw new IndexOutOfBoundsException("Token slice is outside the source byte array or empty.");
        }
        if (maxEvidenceWeight <= 0) {
            throw new IllegalArgumentException("maxEvidenceWeight must be positive: " + maxEvidenceWeight);
        }
        final int normalizedOffset = workspace.termScratchSize();
        final int normalizedLength = appendLowercase(workspace, sourceBytes, offset, length);
        sink.acceptVariant(
                workspace.termScratchBytes(),
                normalizedOffset,
                normalizedLength,
                LexicalVariantKind.PRIMARY.ordinal(),
                maxEvidenceWeight,
                WeightSemantics.EXACT.ordinal());
    }

    private static int appendLowercase(
            final IngestWorkspace workspace,
            final byte[] sourceBytes,
            final int offset,
            final int length) {
        final int before = workspace.termScratchSize();
        final int end = offset + length;
        int index = offset;
        while (index < end) {
            final int codePoint = decodeCodePoint(sourceBytes, index, end);
            appendUtf8(workspace, Character.toLowerCase(codePoint));
            index += utf8Length(sourceBytes[index]);
        }
        return workspace.termScratchSize() - before;
    }

    private static int decodeCodePoint(final byte[] bytes, final int offset, final int end) {
        final int first = bytes[offset] & 0xff;
        if (first < 0x80) {
            return first;
        }
        final int width = utf8Length((byte) first);
        if (offset > end - width) {
            throw new IllegalArgumentException("Token contains truncated UTF-8 input.");
        }
        if (width == 2) {
            final int second = continuation(bytes[offset + 1]);
            final int codePoint = ((first & 0x1f) << 6) | second;
            if (codePoint < 0x80) {
                throw new IllegalArgumentException("Token contains non-canonical UTF-8 input.");
            }
            return codePoint;
        }
        if (width == 3) {
            final int second = continuation(bytes[offset + 1]);
            final int third = continuation(bytes[offset + 2]);
            final int codePoint = ((first & 0x0f) << 12) | (second << 6) | third;
            if (codePoint < 0x800 || Character.isSurrogate((char) codePoint)) {
                throw new IllegalArgumentException("Token contains non-canonical UTF-8 input.");
            }
            return codePoint;
        }
        final int second = continuation(bytes[offset + 1]);
        final int third = continuation(bytes[offset + 2]);
        final int fourth = continuation(bytes[offset + 3]);
        final int codePoint = ((first & 0x07) << 18) | (second << 12) | (third << 6) | fourth;
        if (codePoint < 0x1_0000 || codePoint > Character.MAX_CODE_POINT) {
            throw new IllegalArgumentException("Token contains non-canonical UTF-8 input.");
        }
        return codePoint;
    }

    private static int continuation(final byte value) {
        final int unsigned = value & 0xff;
        if ((unsigned & 0xc0) != 0x80) {
            throw new IllegalArgumentException("Token contains malformed UTF-8 input.");
        }
        return unsigned & 0x3f;
    }

    private static int utf8Length(final byte value) {
        final int unsigned = value & 0xff;
        if (unsigned < 0x80) {
            return 1;
        }
        if ((unsigned & 0xe0) == 0xc0) {
            return 2;
        }
        if ((unsigned & 0xf0) == 0xe0) {
            return 3;
        }
        if ((unsigned & 0xf8) == 0xf0) {
            return 4;
        }
        throw new IllegalArgumentException("Token contains malformed UTF-8 input.");
    }

    private static void appendUtf8(final IngestWorkspace workspace, final int codePoint) {
        if (codePoint < 0x80) {
            workspace.appendTermScratchByte((byte) codePoint);
        } else if (codePoint < 0x800) {
            workspace.appendTermScratchByte((byte) (0xc0 | (codePoint >>> 6)));
            workspace.appendTermScratchByte((byte) (0x80 | (codePoint & 0x3f)));
        } else if (codePoint < 0x1_0000) {
            workspace.appendTermScratchByte((byte) (0xe0 | (codePoint >>> 12)));
            workspace.appendTermScratchByte((byte) (0x80 | ((codePoint >>> 6) & 0x3f)));
            workspace.appendTermScratchByte((byte) (0x80 | (codePoint & 0x3f)));
        } else {
            workspace.appendTermScratchByte((byte) (0xf0 | (codePoint >>> 18)));
            workspace.appendTermScratchByte((byte) (0x80 | ((codePoint >>> 12) & 0x3f)));
            workspace.appendTermScratchByte((byte) (0x80 | ((codePoint >>> 6) & 0x3f)));
            workspace.appendTermScratchByte((byte) (0x80 | (codePoint & 0x3f)));
        }
    }
}
