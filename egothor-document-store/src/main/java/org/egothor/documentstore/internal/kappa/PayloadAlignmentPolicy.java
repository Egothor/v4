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
 * Payload-record alignment policy used as a hint for lower filesystem/block-layer deduplication.
 *
 * @param mode selected filesystem deduplication layout mode
 * @param payloadRecordAlignmentBytes power-of-two alignment, or zero when disabled
 */
record PayloadAlignmentPolicy(
        FilesystemDeduplicationMode mode,
        int payloadRecordAlignmentBytes) {

    private static final int MIN_ALIGNMENT_BYTES = 4096;
    private static final int MAX_ALIGNMENT_BYTES = 65536;

    PayloadAlignmentPolicy {
        mode = Objects.requireNonNull(mode, "mode");
        if (mode == FilesystemDeduplicationMode.NONE) {
            if (payloadRecordAlignmentBytes != 0) {
                throw new IllegalArgumentException("Disabled payload alignment must use zero alignment bytes.");
            }
        } else {
            if (payloadRecordAlignmentBytes < MIN_ALIGNMENT_BYTES
                    || payloadRecordAlignmentBytes > MAX_ALIGNMENT_BYTES
                    || Integer.bitCount(payloadRecordAlignmentBytes) != 1) {
                throw new IllegalArgumentException("Payload record alignment must be a bounded power of two.");
            }
        }
    }

    static PayloadAlignmentPolicy none() {
        return new PayloadAlignmentPolicy(FilesystemDeduplicationMode.NONE, 0);
    }

    static PayloadAlignmentPolicy alignPayloadRecords(final int payloadRecordAlignmentBytes) {
        return new PayloadAlignmentPolicy(
                FilesystemDeduplicationMode.ALIGN_PAYLOAD_RECORDS,
                payloadRecordAlignmentBytes);
    }

    long align(final long offset) {
        if (mode == FilesystemDeduplicationMode.NONE || offset == 0L) {
            return offset;
        }
        final long mask = payloadRecordAlignmentBytes - 1L;
        return Math.addExact(offset, mask) & ~mask;
    }
}
