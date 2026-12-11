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
 * Redacted bounded failure reason for internal document mutation operations.
 */
public enum DocumentMutationFailureReason {
    /**
     * The index is not currently open through T10.
     */
    INDEX_NOT_OPEN,
    /**
     * The index is offline and unavailable for mutation.
     */
    INDEX_OFFLINE,
    /**
     * The index is archived and unavailable for mutation.
     */
    INDEX_ARCHIVED,
    /**
     * The index has no assigned owner.
     */
    OWNER_UNASSIGNED,
    /**
     * T7 denied the requested mutation operation.
     */
    UNAUTHORIZED,
    /**
     * Request validation failed for a reason that is not represented more specifically.
     */
    VALIDATION_FAILED,
    /**
     * The index document-key policy requires a key and the request omitted it.
     */
    DOCUMENT_KEY_REQUIRED,
    /**
     * The request referenced a field that is not allowed by the index-local schema.
     */
    FIELD_NOT_ALLOWED,
    /**
     * The request field type does not match the index-local schema.
     */
    FIELD_TYPE_MISMATCH,
    /**
     * One or more named mutation limits rejected the request.
     */
    PAYLOAD_TOO_LARGE,
    /**
     * The index-local kernel feature summary does not enable the requested mutation.
     */
    CAPABILITY_DISABLED,
    /**
     * A required public kernel mutation API is unavailable.
     */
    KERNEL_API_GAP,
    /**
     * The public kernel mutation call failed with a controlled server result.
     */
    KERNEL_MUTATION_FAILED,
    /**
     * A fail-closed precommit audit write failed before kernel mutation.
     */
    AUDIT_PRECOMMIT_FAILED
}
