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

package org.egothor.server.internal.governance;

import java.util.Objects;
import org.egothor.kernel.api.query.Query;

/**
 * Internal T13 request for governed delete-by-query execution.
 *
 * <p>The request carries only the target index and the public kernel query object. It intentionally
 * has no dry-run flag, confirmation token, confirmation field, maximum-deleted-count field, or
 * caller-controlled audit descriptor. Calling the service method is the explicit destructive
 * intent, and the resulting deletion remains all-or-fail according to the existing T11 public-kernel
 * delete-by-query semantics.</p>
 *
 * @param indexId target index id
 * @param query public kernel query object accepted by the existing T11 delete-by-query path
 */
public record DeleteByQueryGovernanceRequest(String indexId, Query query) {

    /**
     * Creates a validated governance request.
     *
     * @throws NullPointerException if {@code indexId} or {@code query} is {@code null}
     * @throws IllegalArgumentException if {@code indexId} is blank or too long
     */
    public DeleteByQueryGovernanceRequest {
        indexId = GovernanceValidation.requireText(indexId, "indexId", 64);
        query = Objects.requireNonNull(query, "query");
    }

    @Override
    public String toString() {
        return "DeleteByQueryGovernanceRequest[indexId=" + indexId + ", query=<redacted-query>]";
    }
}
