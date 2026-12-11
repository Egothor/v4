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

/**
 * Redacted failure reasons returned by the internal T12 search service.
 */
public enum ServerSearchFailureReason {
    /**
     * T7 denied the search operation.
     */
    UNAUTHORIZED,
    /**
     * Index is not open through T10.
     */
    INDEX_NOT_OPEN,
    /**
     * Index is offline.
     */
    INDEX_OFFLINE,
    /**
     * Index is archived.
     */
    INDEX_ARCHIVED,
    /**
     * Index owner is not assigned.
     */
    OWNER_UNASSIGNED,
    /**
     * Required public kernel search support is unavailable.
     */
    KERNEL_API_GAP,
    /**
     * Query shape, query text, or requested ranked window exceeds T12 bounds.
     */
    QUERY_TOO_LARGE,
    /**
     * Query shape is not supported by the internal service policy.
     */
    QUERY_UNSUPPORTED,
    /**
     * Public kernel query validation or execution rejected the query.
     */
    QUERY_INVALID,
    /**
     * Target field is not searchable according to index-local configuration.
     */
    FIELD_NOT_SEARCHABLE,
    /**
     * Prefix or wildcard execution is disabled by index-local capability or profile policy.
     */
    PREFIX_NOT_ALLOWED,
    /**
     * Requested capability is disabled by index-local configuration.
     */
    CAPABILITY_DISABLED,
    /**
     * Fail-closed precommit audit could not be durably recorded.
     */
    AUDIT_PRECOMMIT_FAILED,
    /**
     * Required terminal denial or failure audit could not be durably recorded.
     */
    AUDIT_FAILURE,
    /**
     * Public kernel search failed after authorization.
     */
    KERNEL_SEARCH_FAILED,
    /**
     * Kernel results could not be safely shaped under the result policy.
     */
    RESULT_REDACTION_FAILED,
    /**
     * Generic request validation failed.
     */
    VALIDATION_FAILED
}
