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

import java.util.Objects;
import org.egothor.kernel.api.query.Query;

/**
 * Internal request for deleting documents selected by a public kernel query object.
 *
 * <p>The request intentionally carries no caller-controlled query descriptor. T11 derives only
 * redacted, bounded audit payloads from the operation type and never persists raw query text.</p>
 *
 * @param indexId target index id
 * @param query public kernel query object; raw query text is not accepted by T11
 */
public record DeleteDocumentsByQueryRequest(String indexId, Query query) {

    /**
     * Creates a validated immutable delete-by-query request.
     *
     * <p>Validation is limited to request-shape checks that do not inspect index-local state.
     * Query tree bounds are enforced by {@link DocumentMutationService} before authorization using
     * public kernel query DTOs only.</p>
     *
     * @throws NullPointerException if {@code indexId} or {@code query} is {@code null}
     * @throws IllegalArgumentException if {@code indexId} is blank or too long
     */
    public DeleteDocumentsByQueryRequest {
        indexId = DocumentMutationDocumentKey.requireText(indexId, "indexId", 64);
        query = Objects.requireNonNull(query, "query");
    }
}
