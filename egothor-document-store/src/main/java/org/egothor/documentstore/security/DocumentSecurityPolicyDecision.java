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

package org.egothor.documentstore.security;

import java.util.Objects;

/**
 * Immutable result of one shared document security policy semantic check.
 *
 * @param outcome closed allow/deny outcome
 * @param reason bounded redacted reason
 */
public record DocumentSecurityPolicyDecision(
        DocumentSecurityPolicyOutcome outcome,
        DocumentSecurityPolicyReason reason) {

    /**
     * Creates a validated decision.
     */
    public DocumentSecurityPolicyDecision {
        outcome = Objects.requireNonNull(outcome, "outcome");
        reason = Objects.requireNonNull(reason, "reason");
        if (outcome == DocumentSecurityPolicyOutcome.ALLOW
                && reason != DocumentSecurityPolicyReason.ALLOWED) {
            throw new IllegalArgumentException("Allowed document security decisions must use the allowed reason.");
        }
        if (outcome == DocumentSecurityPolicyOutcome.DENY
                && reason == DocumentSecurityPolicyReason.ALLOWED) {
            throw new IllegalArgumentException("Denied document security decisions require a denial reason.");
        }
    }

    /**
     * Returns an allowed decision.
     *
     * @return allowed decision
     */
    public static DocumentSecurityPolicyDecision allow() {
        return new DocumentSecurityPolicyDecision(
                DocumentSecurityPolicyOutcome.ALLOW,
                DocumentSecurityPolicyReason.ALLOWED);
    }

    /**
     * Returns a denied decision with a bounded reason.
     *
     * @param reason denial reason
     * @return denied decision
     */
    public static DocumentSecurityPolicyDecision deny(final DocumentSecurityPolicyReason reason) {
        return new DocumentSecurityPolicyDecision(DocumentSecurityPolicyOutcome.DENY, reason);
    }

    /**
     * Returns whether the semantic check was allowed.
     *
     * @return {@code true} when allowed
     */
    public boolean allowed() {
        return outcome == DocumentSecurityPolicyOutcome.ALLOW;
    }
}
