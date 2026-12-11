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

import java.util.Objects;

/**
 * Codec-agnostic directory descriptor for one posting page.
 *
 * @param pageIndex zero-based page index within the posting list
 * @param firstLocalDocId first local document id represented by the page
 * @param lastLocalDocId last local document id represented by the page
 * @param postingCount number of postings represented by the page
 * @param payloadRef physical payload reference for the page
 * @param flags codec-agnostic page flags
 * @param impactMetadata optional impact metadata
 */
public record PostingPageDescriptor(int pageIndex, int firstLocalDocId, int lastLocalDocId, int postingCount,
                                    PageRef payloadRef, int flags, ImpactMetadata impactMetadata) {

    /**
     * Creates a validated posting page descriptor.
     */
    public PostingPageDescriptor {
        if (pageIndex < 0) {
            throw new IllegalArgumentException("pageIndex must be non-negative: " + pageIndex);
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
        payloadRef = Objects.requireNonNull(payloadRef, "payloadRef");
        impactMetadata = Objects.requireNonNull(impactMetadata, "impactMetadata");
    }
}
