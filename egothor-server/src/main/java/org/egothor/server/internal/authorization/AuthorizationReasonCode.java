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

package org.egothor.server.internal.authorization;

/**
 * Bounded redacted authorization reason codes.
 */
public enum AuthorizationReasonCode {
    /**
     * The request was allowed by the complete evaluator chain.
     */
    ALLOWED,
    /**
     * Catalog index state does not allow the requested operation.
     */
    INDEX_STATE_DENIED,
    /**
     * The session authentication method or provider metadata is not accepted by index policy.
     */
    AUTHENTICATION_METHOD_DENIED,
    /**
     * The per-index ACL layer denied the request.
     */
    ACL_DENIED,
    /**
     * The index owner satisfied the ACL layer.
     */
    OWNER_ALLOWED,
    /**
     * An administrator permission satisfied the ACL/RBAC layer.
     */
    ADMIN_ALLOWED,
    /**
     * Bell-LaPadula read policy denied the request.
     */
    BLP_READ_DENIED,
    /**
     * Bell-LaPadula write policy denied the request.
     */
    BLP_WRITE_DENIED,
    /**
     * Biba read policy denied the request.
     */
    BIBA_READ_DENIED,
    /**
     * Biba write policy denied the request.
     */
    BIBA_WRITE_DENIED,
    /**
     * Chinese Wall conflict-of-interest policy denied the request.
     */
    CHINESE_WALL_DENIED,
    /**
     * Delete-by-query was requested without the dedicated permission.
     */
    DELETE_BY_QUERY_PERMISSION_REQUIRED,
    /**
     * The requested operation is not covered by the caller's index permissions.
     */
    OPERATION_PERMISSION_DENIED,
    /**
     * Existence hiding converted a denial to a not-found outcome.
     */
    EXISTENCE_HIDDEN,
    /**
     * The local subject is disabled.
     */
    SUBJECT_DISABLED,
    /**
     * The session is expired, stale, or cannot be matched to an enabled subject.
     */
    SESSION_INVALID,
    /**
     * Catalog, identity, or request metadata is inconsistent.
     */
    CONFIGURATION_MISMATCH
}
