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

import java.util.Objects;

/**
 * One selected field/value text stream produced by markup extraction.
 *
 * <p>The text is immutable and ready for later lexical tokenization. This record does not represent
 * analyzed tokens and does not carry term hashes or analyzer identity.</p>
 *
 * @param fieldName stable target field name or selector
 * @param text extracted value text
 * @param zoneKind coarse source zone associated with the value
 * @param sourceStartOffset zero-based source character offset, or
 *        {@link #UNKNOWN_SOURCE_OFFSET} when offsets are not emitted
 * @param sourceEndOffset exclusive zero-based source character offset, or
 *        {@link #UNKNOWN_SOURCE_OFFSET} when offsets are not emitted
 */
public record ExtractedMarkupValue(
        String fieldName,
        String text,
        MarkupZoneKind zoneKind,
        long sourceStartOffset,
        long sourceEndOffset) {

    /**
     * Offset value used when an extractor does not emit source offsets.
     */
    public static final long UNKNOWN_SOURCE_OFFSET = -1L;

    /**
     * Creates an extracted value.
     *
     * @param fieldName stable target field name or selector
     * @param text extracted value text
     * @param zoneKind source zone kind
     * @param sourceStartOffset source start offset, or {@link #UNKNOWN_SOURCE_OFFSET}
     * @param sourceEndOffset exclusive source end offset, or {@link #UNKNOWN_SOURCE_OFFSET}
     * @throws NullPointerException if {@code fieldName}, {@code text}, or {@code zoneKind} is
     *         {@code null}
     * @throws IllegalArgumentException if field text is blank or unsafe, or the source offset range
     *         is inconsistent
     */
    public ExtractedMarkupValue {
        fieldName = MarkupText.requireStableText(fieldName, "fieldName");
        text = Objects.requireNonNull(text, "text");
        zoneKind = Objects.requireNonNull(zoneKind, "zoneKind");
        requireOffsetRange(sourceStartOffset, sourceEndOffset);
    }

    private static void requireOffsetRange(final long sourceStartOffset, final long sourceEndOffset) {
        if (sourceStartOffset == UNKNOWN_SOURCE_OFFSET && sourceEndOffset == UNKNOWN_SOURCE_OFFSET) {
            return;
        }
        if (sourceStartOffset < 0L || sourceEndOffset < 0L || sourceEndOffset < sourceStartOffset) {
            throw new IllegalArgumentException("source offset range must be unknown or a non-negative ordered range.");
        }
    }
}
