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

package org.egothor.kernel.resident;

import java.util.Objects;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.Query;

/**
 * Stateful helper that decodes postings into caller-provided buffers and applies delete callbacks.
 *
 * <p>The class is reused per delete path invocation with fixed scratch buffers sized at construction
 * time to avoid per-invocation array allocation.</p>
 */
final class ResidentDeleteEnumerator {

    /**
     * Scratch local document buffers reused while walking decoded posting batches.
     */
    private final int[] localDocIds;
    /**
     * Scratch frequency buffers reused while walking decoded posting batches.
     */
    private final int[] frequencies;

    /**
     * Creates an enumerator with fixed scratch buffers for one mutable batch size.
     *
     * @param batchSize number of entries that can be decoded per batch
     */
    ResidentDeleteEnumerator(final int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be positive: " + batchSize);
        }
        this.localDocIds = new int[batchSize];
        this.frequencies = new int[batchSize];
    }

    /**
     * Deletes all matches for the provided query from a single barrel.
     *
     * <p>Only exact-term queries are supported for deletion enumeration.
     * The barrel-local live-doc tracking is updated through a sink to keep this
     * class independent from live-doc implementation details.</p>
     *
     * @param query delete query
     * @param barrel target barrel
     * @param sink accumulator that applies deletion to target live-doc state
     * @return number of documents whose live state changed to deleted
     */
    long delete(final Query query, final ResidentPublishedBarrel barrel, final LocalDocIdSink sink) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(barrel, "barrel");
        Objects.requireNonNull(sink, "sink");
        validateSupported(query);
        final ExactTermQuery exactTermQuery = (ExactTermQuery) query;
        final PostingCursor cursor = barrel.reader().lookup(exactTermQuery.key());
        long deleted = 0L;
        int decoded = cursor.decodeNext(this.localDocIds, this.frequencies);
        while (decoded > 0) {
            for (int index = 0; index < decoded; index++) {
                if (sink.delete(this.localDocIds[index])) {
                    deleted++;
                }
            }
            decoded = cursor.decodeNext(this.localDocIds, this.frequencies);
        }
        return deleted;
    }

    /**
     * Validates that a query can be enumerated by the resident delete path.
     *
     * @param query delete query
     * @throws NullPointerException if {@code query} is {@code null}
     * @throws UnsupportedQueryException if the query root is not supported
     */
    static void validateSupported(final Query query) {
        Objects.requireNonNull(query, "query");
        if (!supports(query)) {
            throw new UnsupportedQueryException("Resident delete supports only ExactTermQuery roots.");
        }
    }

    /**
     * Reports whether a query can be enumerated by the resident delete path.
     *
     * @param query delete query
     * @return {@code true} if the query root is supported
     * @throws NullPointerException if {@code query} is {@code null}
     */
    static boolean supports(final Query query) {
        Objects.requireNonNull(query, "query");
        return query instanceof ExactTermQuery;
    }

    /**
     * Callback contract for applying local document deletion into live-doc state.
     */
    interface LocalDocIdSink {

        /**
         * Marks a local document as deleted if currently live.
         *
         * @param localDocId document-local identifier
         * @return {@code true} when this call changed live state
         */
        boolean delete(int localDocId);
    }
}
