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

package org.egothor.server.internal.document;

/**
 * Named document mutation request limits.
 *
 * @param maxDocumentsPerBulkRequest maximum documents accepted in one bulk request
 * @param maxFieldsPerDocument maximum field values accepted in one document
 * @param maxDocumentKeyBytes maximum normalized document-key byte length
 * @param maxFieldNameBytes maximum UTF-8 field-name byte length
 * @param maxFieldValueBytes maximum field value byte length
 * @param maxMetadataBytes maximum metadata byte length
 * @param maxTotalMutationRequestBytes maximum aggregate request payload byte count
 * @param maxQueryShapeBytes maximum public query shape byte budget
 * @param maxQueryNodeCount maximum public query node count
 * @param maxQueryDepth maximum public query tree depth
 * @param maxItemResultCount maximum per-item result count returned by T11
 */
public record DocumentMutationLimits(
        int maxDocumentsPerBulkRequest,
        int maxFieldsPerDocument,
        int maxDocumentKeyBytes,
        int maxFieldNameBytes,
        int maxFieldValueBytes,
        int maxMetadataBytes,
        int maxTotalMutationRequestBytes,
        int maxQueryShapeBytes,
        int maxQueryNodeCount,
        int maxQueryDepth,
        int maxItemResultCount) {

    /**
     * Creates validated named mutation limits.
     *
     * <p>Limits are immutable and apply before kernel mutation. Query limits describe the bounded
     * public DTO shapes that T11 accepts for direct delete-by-query; they are not caller-controlled
     * audit descriptor limits.</p>
     *
     * @throws IllegalArgumentException if any limit is less than one
     */
    public DocumentMutationLimits {
        requirePositive(maxDocumentsPerBulkRequest, "maxDocumentsPerBulkRequest");
        requirePositive(maxFieldsPerDocument, "maxFieldsPerDocument");
        requirePositive(maxDocumentKeyBytes, "maxDocumentKeyBytes");
        requirePositive(maxFieldNameBytes, "maxFieldNameBytes");
        requirePositive(maxFieldValueBytes, "maxFieldValueBytes");
        requirePositive(maxMetadataBytes, "maxMetadataBytes");
        requirePositive(maxTotalMutationRequestBytes, "maxTotalMutationRequestBytes");
        requirePositive(maxQueryShapeBytes, "maxQueryShapeBytes");
        requirePositive(maxQueryNodeCount, "maxQueryNodeCount");
        requirePositive(maxQueryDepth, "maxQueryDepth");
        requirePositive(maxItemResultCount, "maxItemResultCount");
    }

    /**
     * Returns conservative default limits for the first T11 implementation.
     *
     * @return default mutation limits
     */
    public static DocumentMutationLimits defaults() {
        return new DocumentMutationLimits(
                128,
                128,
                4096,
                96,
                1_048_576,
                65_536,
                16 * 1_048_576,
                4096,
                64,
                8,
                128);
    }

    private static void requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }
}
