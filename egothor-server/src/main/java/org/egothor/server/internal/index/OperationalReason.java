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

package org.egothor.server.internal.index;

/**
 * Closed safe T15 operational reason set.
 */
public enum OperationalReason {
    /**
     * Operation completed normally.
     */
    OK,

    /**
     * Caller lacks required operational permission.
     */
    AUTHORIZATION_DENIED,

    /**
     * Server lifecycle state is not ready.
     */
    LIFECYCLE_NOT_READY,

    /**
     * Catalog state is unavailable or invalid.
     */
    CATALOG_UNAVAILABLE,

    /**
     * Identity repository state is unavailable or invalid.
     */
    IDENTITY_UNAVAILABLE,

    /**
     * Audit state is unavailable or a required precommit audit failed.
     */
    AUDIT_UNAVAILABLE,

    /**
     * A component has no configured safe readiness probe.
     */
    NOT_EVALUATED,

    /**
     * Provider availability is degraded.
     */
    PROVIDER_DEGRADED,

    /**
     * Runtime handle state is degraded or unavailable.
     */
    RUNTIME_DEGRADED,

    /**
     * Fsck completed without errors or warnings.
     */
    FSCK_PASSED,

    /**
     * Fsck observed unsafe persistent state or could not complete.
     */
    FSCK_FAILED,

    /**
     * Whole-index deletion completed.
     */
    INDEX_DELETED,

    /**
     * Whole-index deletion failed safely.
     */
    INDEX_DELETE_FAILED,

    /**
     * Index-local product state was retained after catalog removal.
     */
    INDEX_LOCAL_STATE_RETAINED,

    /**
     * A postcommit audit failed after durable success.
     */
    POSTCOMMIT_AUDIT_FAILED,

    /**
     * The active request was not found or already completed.
     */
    ACTIVE_REQUEST_NOT_FOUND,

    /**
     * The active request cannot be safely cancelled by the current transport substrate.
     */
    ACTIVE_REQUEST_NOT_CANCELLABLE
}
