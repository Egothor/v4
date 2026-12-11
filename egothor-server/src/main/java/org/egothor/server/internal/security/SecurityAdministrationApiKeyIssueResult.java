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

package org.egothor.server.internal.security;

import java.util.Objects;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Safe API-key issuance result with one-time secret ownership.
 *
 * <p>The one-time secret is present only for successful issue operations. Callers must render it
 * only in an explicit custody surface, avoid persistence, and close this result after use so the
 * owned secret buffer is wiped. The {@link #toString()} method redacts the secret.</p>
 */
public final class SecurityAdministrationApiKeyIssueResult implements AutoCloseable {

    private final SecurityAdministrationResult result;
    private final SecurityAdministrationApiKeySummary summary;
    private final WipeableSecret oneTimeSecret;

    private SecurityAdministrationApiKeyIssueResult(
            final SecurityAdministrationResult result,
            final SecurityAdministrationApiKeySummary summary,
            final WipeableSecret oneTimeSecret) {
        this.result = Objects.requireNonNull(result, "result");
        this.summary = summary;
        this.oneTimeSecret = oneTimeSecret;
    }

    /**
     * Returns a successful issuance result.
     *
     * @param summary redacted created credential summary
     * @param oneTimeSecret one-time bearer secret
     * @return successful issue result
     */
    public static SecurityAdministrationApiKeyIssueResult success(
            final SecurityAdministrationApiKeySummary summary,
            final WipeableSecret oneTimeSecret) {
        return new SecurityAdministrationApiKeyIssueResult(
                SecurityAdministrationResult.success(1),
                Objects.requireNonNull(summary, "summary"),
                Objects.requireNonNull(oneTimeSecret, "oneTimeSecret"));
    }

    /**
     * Returns a non-successful issuance result.
     *
     * @param result aggregate result
     * @return rejected, denied, unsupported, or failed issue result
     */
    public static SecurityAdministrationApiKeyIssueResult notIssued(final SecurityAdministrationResult result) {
        return new SecurityAdministrationApiKeyIssueResult(result, null, null);
    }

    /**
     * Returns the aggregate operation result.
     *
     * @return aggregate result
     */
    public SecurityAdministrationResult result() {
        return result;
    }

    /**
     * Returns the created credential summary for successful issuance.
     *
     * @return redacted summary, or {@code null} for non-success
     */
    public SecurityAdministrationApiKeySummary summary() {
        return summary;
    }

    /**
     * Returns the one-time bearer secret for successful issuance.
     *
     * @return one-time secret holder, or {@code null} for non-success
     */
    public WipeableSecret oneTimeSecret() {
        return oneTimeSecret;
    }

    @Override
    public void close() {
        if (oneTimeSecret != null) {
            oneTimeSecret.close();
        }
    }

    @Override
    public String toString() {
        return "SecurityAdministrationApiKeyIssueResult[result=" + result
                + ",summary=" + summary
                + ",oneTimeSecret=<redacted>]";
    }
}
