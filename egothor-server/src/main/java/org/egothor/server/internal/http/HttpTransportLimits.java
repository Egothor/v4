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

package org.egothor.server.internal.http;

record HttpTransportLimits(
        long maxRequestBodyBytes,
        long maxCompressedIndexBytes,
        long maxUncompressedIndexBytes,
        int maxSingleDocumentBytes,
        int maxDocumentCount,
        int maxQueryBytes,
        int maxConcurrentRequests,
        int maxConcurrentOperationsPerFamily,
        int maxActiveOperationsPerIndex,
        int maxConcurrentWritesPerIndex,
        int maxSearchHits,
        int maxSearchFirstRankInclusive,
        int maxStreamingResultRecords,
        long requestTimeoutMillis,
        long drainTimeoutMillis) {

    static HttpTransportLimits defaults() {
        return new HttpTransportLimits(
                8L * 1024L * 1024L,
                8L * 1024L * 1024L,
                32L * 1024L * 1024L,
                1_048_576,
                10_000,
                16_384,
                64,
                16,
                32,
                1,
                100,
                10_000,
                128,
                30_000L,
                1_000L);
    }

    HttpTransportLimits {
        if (maxRequestBodyBytes < 1L
                || maxCompressedIndexBytes < 1L
                || maxUncompressedIndexBytes < 1L
                || maxSingleDocumentBytes < 1
                || maxDocumentCount < 1
                || maxQueryBytes < 1
                || maxConcurrentRequests < 1
                || maxConcurrentOperationsPerFamily < 1
                || maxActiveOperationsPerIndex < 1
                || maxConcurrentWritesPerIndex < 1
                || maxSearchHits < 1
                || maxSearchFirstRankInclusive < 1
                || maxStreamingResultRecords < 1
                || requestTimeoutMillis < 1L
                || drainTimeoutMillis < 0L) {
            throw new IllegalArgumentException("HTTP transport limits must be positive.");
        }
    }
}
