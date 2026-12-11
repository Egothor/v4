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

package org.egothor.server.internal.identity;

/**
 * Safe closed reason codes for external enrollment policy processing.
 */
public enum ExternalEnrollmentReason {
    /**
     * Processing completed successfully.
     */
    SUCCESS,
    /**
     * No enabled policy matched the normalized evidence.
     */
    NO_MATCHING_POLICY,
    /**
     * More than one enabled policy matched and fail-closed behavior was applied.
     */
    AMBIGUOUS_POLICY,
    /**
     * The matched policy is disabled.
     */
    POLICY_DISABLED,
    /**
     * The policy configuration is invalid for the requested operation.
     */
    POLICY_INVALID,
    /**
     * The pending enrollment is missing, expired, rejected, approved, or otherwise unavailable.
     */
    ENROLLMENT_UNAVAILABLE,
    /**
     * The target subject is missing, disabled, or not eligible for a low/default bind.
     */
    SUBJECT_UNAVAILABLE,
    /**
     * The operation would elevate a subject above the policy-defined low/default posture.
     */
    ELEVATION_REJECTED,
    /**
     * The durable identity repository rejected the mutation.
     */
    STORE_REJECTED,
    /**
     * The caller lacks security-administration authority.
     */
    SECURITY_ADMIN_REQUIRED
}
