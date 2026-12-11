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

package org.egothor.server.internal.search;

import java.util.List;
import java.util.Objects;

/**
 * Bounded internal T12 search response.
 *
 * @param status response status
 * @param failureReason redacted failure reason, or {@code null}
 * @param hits shaped hits in kernel rank order
 * @param hitCount shaped hit-count metadata, or {@code null}
 * @param auditWarnings bounded audit warning identifiers
 */
public record ServerSearchResponse(
        ServerSearchStatus status,
        ServerSearchFailureReason failureReason,
        List<ServerSearchHit> hits,
        ServerSearchHitCount hitCount,
        List<String> auditWarnings) {

    /**
     * Creates a validated response.
     */
    public ServerSearchResponse {
        status = Objects.requireNonNull(status, "status");
        hits = List.copyOf(Objects.requireNonNull(hits, "hits"));
        auditWarnings = List.copyOf(Objects.requireNonNull(auditWarnings, "auditWarnings"));
    }

    /**
     * Returns an accepted validation response.
     *
     * @return accepted response
     */
    public static ServerSearchResponse accepted() {
        return new ServerSearchResponse(
                ServerSearchStatus.ACCEPTED,
                null,
                List.of(),
                null,
                List.of());
    }

    /**
     * Returns a rejected response.
     *
     * @param reason redacted failure reason
     * @return rejected response
     */
    public static ServerSearchResponse rejected(final ServerSearchFailureReason reason) {
        return new ServerSearchResponse(
                ServerSearchStatus.REJECTED,
                Objects.requireNonNull(reason, "reason"),
                List.of(),
                null,
                List.of());
    }

    /**
     * Returns a failed response.
     *
     * @param reason redacted failure reason
     * @return failed response
     */
    public static ServerSearchResponse failed(final ServerSearchFailureReason reason) {
        return new ServerSearchResponse(
                ServerSearchStatus.FAILED,
                Objects.requireNonNull(reason, "reason"),
                List.of(),
                null,
                List.of());
    }
}
