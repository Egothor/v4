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

package org.egothor.documentstore.internal.kappa;

import java.util.Objects;

/**
 * Monotonic Kappa source-payload segment identifier.
 */
record KappaSourceSegmentId(long sequence) {

    private static final String FILE_PREFIX = "source-segment-g";
    private static final String SEGMENT_SEPARATOR = "-s";
    private static final String FILE_SUFFIX = ".kpsg";
    private static final int SEQUENCE_DIGITS = 20;
    private static final int FILE_NAME_LENGTH =
            FILE_PREFIX.length() + SEQUENCE_DIGITS + SEGMENT_SEPARATOR.length() + SEQUENCE_DIGITS
                    + FILE_SUFFIX.length();

    KappaSourceSegmentId {
        if (sequence <= 0L) {
            throw new IllegalArgumentException("Source segment sequence must be positive.");
        }
    }

    String fileName(final KappaCatalogGenerationId ownerGenerationId) {
        Objects.requireNonNull(ownerGenerationId, "ownerGenerationId");
        final char[] chars = new char[FILE_NAME_LENGTH];
        FILE_PREFIX.getChars(0, FILE_PREFIX.length(), chars, 0);
        writePaddedSequence(ownerGenerationId.sequence(), chars, FILE_PREFIX.length());
        final int segmentPrefixOffset = FILE_PREFIX.length() + SEQUENCE_DIGITS;
        SEGMENT_SEPARATOR.getChars(0, SEGMENT_SEPARATOR.length(), chars, segmentPrefixOffset);
        writePaddedSequence(sequence, chars, segmentPrefixOffset + SEGMENT_SEPARATOR.length());
        FILE_SUFFIX.getChars(0, FILE_SUFFIX.length(), chars, FILE_NAME_LENGTH - FILE_SUFFIX.length());
        return new String(chars);
    }

    static KappaSourceSegmentFileName parseFileName(final String fileName) {
        Objects.requireNonNull(fileName, "fileName");
        if (fileName.length() != FILE_NAME_LENGTH
                || !fileName.startsWith(FILE_PREFIX)
                || !fileName.endsWith(FILE_SUFFIX)) {
            throw new IllegalArgumentException("Source segment file name is not a supported Kappa segment name.");
        }
        final int segmentPrefixOffset = FILE_PREFIX.length() + SEQUENCE_DIGITS;
        if (!fileName.startsWith(SEGMENT_SEPARATOR, segmentPrefixOffset)) {
            throw new IllegalArgumentException("Source segment file name is not a supported Kappa segment name.");
        }
        final long generationSequence = parsePaddedSequence(fileName, FILE_PREFIX.length());
        final long segmentSequence = parsePaddedSequence(
                fileName,
                segmentPrefixOffset + SEGMENT_SEPARATOR.length());
        final KappaCatalogGenerationId ownerGenerationId = new KappaCatalogGenerationId(generationSequence);
        final KappaSourceSegmentId segmentId = new KappaSourceSegmentId(segmentSequence);
        return new KappaSourceSegmentFileName(ownerGenerationId, segmentId, segmentId.fileName(ownerGenerationId));
    }

    static KappaSourceSegmentId parseFileName(
            final KappaCatalogGenerationId ownerGenerationId,
            final String fileName) {
        Objects.requireNonNull(ownerGenerationId, "ownerGenerationId");
        final KappaSourceSegmentFileName parsed = parseFileName(fileName);
        if (!parsed.ownerGenerationId().equals(ownerGenerationId)) {
            throw new IllegalArgumentException("Source segment file name owner generation is inconsistent.");
        }
        return parsed.segmentId();
    }

    private static void writePaddedSequence(final long sequence, final char[] chars, final int offset) {
        long remaining = sequence;
        for (int index = 0; index < SEQUENCE_DIGITS; index++) {
            chars[offset + SEQUENCE_DIGITS - index - 1] = (char) ('0' + (remaining % 10L));
            remaining /= 10L;
        }
    }

    private static long parsePaddedSequence(final String fileName, final int offset) {
        long parsed = 0L;
        for (int index = 0; index < SEQUENCE_DIGITS; index++) {
            final char character = fileName.charAt(offset + index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("Source segment file name contains a non-digit sequence.");
            }
            final int digit = character - '0';
            if (parsed > (Long.MAX_VALUE - digit) / 10L) {
                throw new IllegalArgumentException("Source segment file name sequence exceeds the supported range.");
            }
            parsed = (parsed * 10L) + digit;
        }
        return parsed;
    }
}
