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
 * Closed K11d document-server operation vocabulary.
 */
enum KappaDocumentServerOperationKind {
    /**
     * Read the current stored item/file surface.
     */
    READ_CURRENT(KappaDocumentServerOperationSemantic.DISCLOSURE, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
    /**
     * Read a retained historical stored item/file surface.
     */
    READ_HISTORICAL(KappaDocumentServerOperationSemantic.DISCLOSURE, KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
    /**
     * List retained versions for a stored item.
     */
    LIST_VERSIONS(KappaDocumentServerOperationSemantic.DISCLOSURE, KappaDocumentPermission.DOCUMENT_LIST_VERSIONS),
    /**
     * Read bounded safe metadata for a stored item or file.
     */
    READ_SAFE_METADATA(KappaDocumentServerOperationSemantic.DISCLOSURE, KappaDocumentPermission.DOCUMENT_READ_METADATA),
    /**
     * Read a derived projection for a stored item or file.
     */
    READ_PROJECTION(KappaDocumentServerOperationSemantic.DISCLOSURE, KappaDocumentPermission.DOCUMENT_READ_PROJECTION),
    /**
     * Read bounded snippet material for a stored item or file.
     */
    SNIPPET(KappaDocumentServerOperationSemantic.DISCLOSURE, KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
    /**
     * Materialize a search result from stored document-server evidence.
     */
    RESULT_MATERIALIZATION(
            KappaDocumentServerOperationSemantic.DISCLOSURE,
            KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT),
    /**
     * Store a first durable object under a source key or internal item id.
     */
    STORE_NEW_OBJECT(KappaDocumentServerOperationSemantic.MUTATION, KappaDocumentPermission.DOCUMENT_STORE),
    /**
     * Create a new retained version for an existing stored item.
     */
    CREATE_VERSION(KappaDocumentServerOperationSemantic.MUTATION, KappaDocumentPermission.DOCUMENT_STORE),
    /**
     * Replace the current stored object version.
     */
    REPLACE(KappaDocumentServerOperationSemantic.MUTATION, KappaDocumentPermission.DOCUMENT_STORE),
    /**
     * Request a stored-label relabeling or declassification workflow.
     */
    RELABEL(KappaDocumentServerOperationSemantic.GOVERNANCE, KappaDocumentPermission.DOCUMENT_RECLASSIFY),
    /**
     * Request purge, delete, retention mutation, or reachable-history removal.
     */
    PURGE_DELETE(KappaDocumentServerOperationSemantic.GOVERNANCE, KappaDocumentPermission.DOCUMENT_PURGE),
    /**
     * Disclose a stored source object to an indexing path.
     */
    INDEX_FROM_SOURCE(KappaDocumentServerOperationSemantic.INDEX_FROM_SOURCE,
            KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE);

    private final KappaDocumentServerOperationSemantic semantic;
    private final KappaDocumentPermission requiredPermission;

    KappaDocumentServerOperationKind(
            final KappaDocumentServerOperationSemantic semantic,
            final KappaDocumentPermission requiredPermission) {
        this.semantic = semantic;
        this.requiredPermission = requiredPermission;
    }

    KappaDocumentServerOperationSemantic semantic() {
        return semantic;
    }

    KappaDocumentPermission requiredPermission() {
        return requiredPermission;
    }
}
