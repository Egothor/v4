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

package org.egothor.kernel.resident.internal.posting;

/**
 * Immutable metadata slice for a single contiguous term posting segment.
 *
 * <p>A slice references a contiguous byte-range inside a payload page and stores enough structural
 * metadata to decode the postings for one ordered group of occurrences in a term partition.</p>
 */
record ResidentPostingSlice(
        int termIndex,
        int physicalPageIndex,
        int payloadOffset,
        int pageOffset,
        int payloadLength,
        int docPayloadLength,
        int firstLocalDocId,
        int lastLocalDocId,
        int postingCount,
        int codecKind,
        int flags) {

    /**
     * Creates a validated posting slice descriptor for one key-local partition.
     *
     * @param termIndex ordered term index in the sorted term list
     * @param physicalPageIndex physical page containing this slice payload
     * @param payloadOffset absolute payload offset of the slice
     * @param pageOffset page-local payload offset within {@code physicalPageIndex}
     * @param payloadLength total encoded bytes occupied by this slice
     * @param docPayloadLength byte length of the doc-id stream
     * @param firstLocalDocId first local doc id in this slice
     * @param lastLocalDocId last local doc id in this slice
     * @param postingCount number of postings carried by this slice
     * @param codecKind codec identifier for the encoded streams
     * @param flags slice-level flags for future expansion
     */
    ResidentPostingSlice {
        if (termIndex < 0) {
            throw new IllegalArgumentException("termIndex must be non-negative: " + termIndex);
        }
        if (physicalPageIndex < 0) {
            throw new IllegalArgumentException("physicalPageIndex must be non-negative: " + physicalPageIndex);
        }
        if (payloadOffset < 0) {
            throw new IllegalArgumentException("payloadOffset must be non-negative: " + payloadOffset);
        }
        if (pageOffset < 0) {
            throw new IllegalArgumentException("pageOffset must be non-negative: " + pageOffset);
        }
        if (payloadLength <= 0) {
            throw new IllegalArgumentException("payloadLength must be positive: " + payloadLength);
        }
        if (!ResidentSliceDocuments.validLength(codecKind, docPayloadLength) || docPayloadLength >= payloadLength) {
            throw new IllegalArgumentException("docPayloadLength is outside the payload range: " + docPayloadLength);
        }
        if (firstLocalDocId < 0) {
            throw new IllegalArgumentException("firstLocalDocId must be non-negative: " + firstLocalDocId);
        }
        if (lastLocalDocId < firstLocalDocId) {
            throw new IllegalArgumentException("lastLocalDocId must be greater than or equal to firstLocalDocId.");
        }
        if (postingCount <= 0) {
            throw new IllegalArgumentException("postingCount must be positive: " + postingCount);
        }
        if (codecKind < ResidentSliceDocuments.DELTA || codecKind > ResidentSliceDocuments.BITMAP) {
            throw new IllegalArgumentException("Unsupported resident posting slice codec kind: " + codecKind);
        }
    }
}
