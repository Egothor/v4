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

package org.egothor.kernel.ingest;

import java.util.Objects;

/**
 * Produces a lower-case primary form and, when different, an ASCII-folded equivalent form.
 *
 * <p>The implementation is deterministic and allocation-free in the hot path. It supports ASCII
 * lower-casing and a deliberately small set of common Latin and Czech two-byte UTF-8 characters.
 * Deployments needing full Unicode normalization should provide a specialized producer.</p>
 */
public final class LatinAsciiFoldVariantProducer implements LexicalVariantProducer {

    private final int alternativeEvidenceWeight;

    /**
     * Creates a producer with a compact alternative evidence weight.
     *
     * @param alternativeEvidenceWeight positive integer weight assigned to folded alternatives
     * @throws IllegalArgumentException if {@code alternativeEvidenceWeight} is not positive
     */
    public LatinAsciiFoldVariantProducer(final int alternativeEvidenceWeight) {
        if (alternativeEvidenceWeight <= 0) {
            throw new IllegalArgumentException(
                    "alternativeEvidenceWeight must be positive: " + alternativeEvidenceWeight);
        }
        this.alternativeEvidenceWeight = alternativeEvidenceWeight;
    }

    /**
     * Produces a primary lower-case variant and an optional folded alternative.
     *
     * @param workspace reusable workspace receiving normalized bytes
     * @param sourceBytes byte array containing the source token
     * @param offset first byte of the token
     * @param length number of bytes in the token
     * @param maxEvidenceWeight maximum configured evidence weight
     * @param sink variant sink
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IndexOutOfBoundsException if the token slice is outside {@code sourceBytes}
     * @throws IllegalArgumentException if the token is empty or the alternative weight is too large
     */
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
        if (this.alternativeEvidenceWeight > maxEvidenceWeight) {
            throw new IllegalArgumentException("alternativeEvidenceWeight exceeds maxEvidenceWeight.");
        }

        final int primaryOffset = workspace.termScratchSize();
        final int primaryLength = appendLower(workspace, sourceBytes, offset, length);
        sink.acceptVariant(
                workspace.termScratchBytes(),
                primaryOffset,
                primaryLength,
                LexicalVariantKind.PRIMARY.ordinal(),
                maxEvidenceWeight,
                WeightSemantics.EXACT.ordinal());

        final int foldedOffset = workspace.termScratchSize();
        final int foldedLength = appendFolded(workspace, sourceBytes, offset, length);
        if (foldedLength > 0 && !same(
                workspace.termScratchBytes(),
                primaryOffset,
                primaryLength,
                workspace.termScratchBytes(),
                foldedOffset,
                foldedLength)) {
            sink.acceptVariant(
                    workspace.termScratchBytes(),
                    foldedOffset,
                    foldedLength,
                    LexicalVariantKind.EQUIVALENT_FORM.ordinal(),
                    this.alternativeEvidenceWeight,
                    WeightSemantics.CONFIDENCE.ordinal());
        }
    }

    private static int appendLower(final IngestWorkspace workspace, final byte[] bytes, final int offset, final int length) {
        final int before = workspace.termScratchSize();
        final int end = offset + length;
        for (int index = offset; index < end; index++) {
            workspace.appendTermScratchByte(lower(bytes[index]));
        }
        return workspace.termScratchSize() - before;
    }

    private static int appendFolded(final IngestWorkspace workspace, final byte[] bytes, final int offset, final int length) {
        final int before = workspace.termScratchSize();
        final int end = offset + length;
        int index = offset;
        while (index < end) {
            final int first = bytes[index] & 0xff;
            if (first < 0x80) {
                workspace.appendTermScratchByte(lower((byte) first));
                index++;
            } else if (index + 1 < end) {
                final byte mapped = fold(first, bytes[index + 1] & 0xff);
                if (mapped != 0) {
                    workspace.appendTermScratchByte(mapped);
                }
                index += 2;
            } else {
                index++;
            }
        }
        return workspace.termScratchSize() - before;
    }

    private static byte fold(final int first, final int second) {
        if (first == 0xc3) {
            return switch (second) {
                case 0x80, 0x81, 0x82, 0x83, 0x84, 0x85, 0xa0, 0xa1, 0xa2, 0xa3, 0xa4, 0xa5 -> 'a';
                case 0x87, 0xa7 -> 'c';
                case 0x88, 0x89, 0x8a, 0x8b, 0xa8, 0xa9, 0xaa, 0xab -> 'e';
                case 0x8c, 0x8d, 0x8e, 0x8f, 0xac, 0xad, 0xae, 0xaf -> 'i';
                case 0x91, 0xb1 -> 'n';
                case 0x92, 0x93, 0x94, 0x95, 0x96, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6 -> 'o';
                case 0x99, 0x9a, 0x9b, 0x9c, 0xb9, 0xba, 0xbb, 0xbc -> 'u';
                case 0x9d, 0xbd, 0xbf -> 'y';
                default -> 0;
            };
        }
        if (first == 0xc4) {
            return switch (second) {
                case 0x8c, 0x8d -> 'c';
                case 0x8e, 0x8f -> 'd';
                case 0x9a, 0x9b -> 'e';
                default -> 0;
            };
        }
        if (first == 0xc5) {
            return switch (second) {
                case 0x87, 0x88 -> 'n';
                case 0x98, 0x99 -> 'r';
                case 0xa0, 0xa1 -> 's';
                case 0xa4, 0xa5 -> 't';
                case 0xae, 0xaf -> 'u';
                case 0xbd, 0xbe -> 'z';
                default -> 0;
            };
        }
        return 0;
    }

    private static byte lower(final byte value) {
        if (value >= 'A' && value <= 'Z') {
            return (byte) (value + ('a' - 'A'));
        }
        return value;
    }

    private static boolean same(
            final byte[] left,
            final int leftOffset,
            final int leftLength,
            final byte[] right,
            final int rightOffset,
            final int rightLength) {
        if (leftLength != rightLength) {
            return false;
        }
        for (int index = 0; index < leftLength; index++) {
            if (left[leftOffset + index] != right[rightOffset + index]) {
                return false;
            }
        }
        return true;
    }
}
