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

package org.egothor.kernel.api.posting;

/**
 * Physical payload reference for a posting page or related byte range.
 *
 * @param payloadOffset non-negative byte offset in the resolved barrel payload resource
 * @param payloadLength non-negative payload length in bytes
 */
public record PageRef(long payloadOffset, int payloadLength) {

    /**
     * Creates a validated payload reference.
     */
    public PageRef {
        if (payloadOffset < 0L) {
            throw new IllegalArgumentException("payloadOffset must be non-negative: " + payloadOffset);
        }
        if (payloadLength < 0) {
            throw new IllegalArgumentException("payloadLength must be non-negative: " + payloadLength);
        }
    }

    /**
     * Returns a sentinel reference for optional payloads that are intentionally absent.
     *
     * <p>The sentinel is suitable for descriptor fields such as a separate frequency payload
     * reference when the selected codec stores frequencies inline or has no frequency stream. A
     * descriptor that uses this value must document the semantic reason why no external payload
     * range is required.
     *
     * @return zero-length absent payload reference
     */
    public static PageRef none() {
        return new PageRef(0L, 0);
    }

    /**
     * Reports whether this reference denotes an intentionally absent optional payload range.
     *
     * @return {@code true} when this reference is the zero-length absent-payload sentinel
     */
    public boolean isAbsent() {
        return payloadOffset == 0L && payloadLength == 0;
    }
}
