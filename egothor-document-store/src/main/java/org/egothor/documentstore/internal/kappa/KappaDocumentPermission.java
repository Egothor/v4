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

package org.egothor.documentstore.internal.kappa;

/**
 * Internal K3 document-operation permission vocabulary consumed from the backend authority layer.
 *
 * <p>These values are not a persisted user, role, or permission administration repository. They are
 * the narrow operation permissions that an adapter from the existing backend session/authorization
 * substrate must supply after verifying the caller.</p>
 */
enum KappaDocumentPermission {
    /**
     * Permission to store or replace a current Kappa item version.
     */
    DOCUMENT_STORE,
    /**
     * Permission to read the current file payload for a known item.
     */
    DOCUMENT_READ_CURRENT,
    /**
     * Permission to read a historical file payload for a known item version.
     */
    DOCUMENT_READ_HISTORICAL,
    /**
     * Permission to list versions for a known item.
     */
    DOCUMENT_LIST_VERSIONS,
    /**
     * Permission to read bounded metadata for a known item or file entry.
     */
    DOCUMENT_READ_METADATA,
    /**
     * Permission to read a stored derived projection for a known item or file entry.
     */
    DOCUMENT_READ_PROJECTION,
    /**
     * Permission to read bounded snippet or description material for a known item or file entry.
     */
    DOCUMENT_READ_SNIPPET,
    /**
     * Permission to materialize a search result from authorized document-store evidence.
     */
    DOCUMENT_MATERIALIZE_RESULT,
    /**
     * Permission to report target-agnostic source-indexing marker evidence.
     */
    DOCUMENT_REPORT_SOURCE_INDEXING_MARKER,
    /**
     * Permission to disclose a stored source object to an indexing path.
     */
    DOCUMENT_INDEX_FROM_SOURCE,
    /**
     * Permission to request document-store reclassification planning or mutation.
     */
    DOCUMENT_RECLASSIFY,
    /**
     * Permission to request retention-state mutation under the selected policy.
     */
    DOCUMENT_RETENTION_MUTATE,
    /**
     * Permission to request document-store purge or reachable-history removal.
     */
    DOCUMENT_PURGE,
    /**
     * Permission to issue short-lived document-server authorization tokens.
     */
    DOCUMENT_TOKEN_ISSUE
}
