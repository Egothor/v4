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

/**
 * Redacted bounded failure reason for T13 delete-by-query governance operations.
 */
public enum DeleteByQueryGovernanceFailureReason {
    /**
     * The index is not currently open through T10.
     */
    INDEX_NOT_OPEN,
    /**
     * The index is offline and unavailable for destructive mutation.
     */
    INDEX_OFFLINE,
    /**
     * The index is archived and unavailable for destructive mutation.
     */
    INDEX_ARCHIVED,
    /**
     * The index has no assigned owner.
     */
    OWNER_UNASSIGNED,
    /**
     * T7 denied the dedicated delete-by-query operation.
     */
    UNAUTHORIZED,
    /**
     * Request validation failed for a reason that is not represented more specifically.
     */
    VALIDATION_FAILED,
    /**
     * One or more named query or request limits rejected the operation.
     */
    PAYLOAD_TOO_LARGE,
    /**
     * The index-local capability set disables the requested destructive operation.
     */
    CAPABILITY_DISABLED,
    /**
     * A required public kernel delete-by-query API is unavailable.
     */
    KERNEL_API_GAP,
    /**
     * The public kernel delete-by-query call failed with a controlled server result.
     */
    KERNEL_MUTATION_FAILED,
    /**
     * A fail-closed audit write failed before the destructive mutation could run.
     */
    AUDIT_PRECOMMIT_FAILED
}
