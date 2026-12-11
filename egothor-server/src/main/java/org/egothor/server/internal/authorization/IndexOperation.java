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
 * Fine-grained index operation names evaluated by the T7 authorization layer.
 */
public enum IndexOperation {
    /**
     * Search an index.
     */
    INDEX_SEARCH,
    /**
     * Read redacted index metadata.
     */
    INDEX_READ_METADATA,
    /**
     * Read a document or document materialization result.
     */
    INDEX_READ_DOCUMENT,
    /**
     * Add a document to an index.
     */
    INDEX_ADD_DOCUMENT,
    /**
     * Update or replace a document in an index.
     */
    INDEX_UPDATE_DOCUMENT,
    /**
     * Delete one document by document identity.
     */
    INDEX_DELETE_DOCUMENT,
    /**
     * Delete documents selected by a query.
     */
    INDEX_DELETE_BY_QUERY,
    /**
     * Open an index runtime handle.
     */
    INDEX_OPEN,
    /**
     * Close an index runtime handle.
     */
    INDEX_CLOSE,
    /**
     * Archive an index.
     */
    INDEX_ARCHIVE,
    /**
     * Permanently delete a whole index through product lifecycle orchestration.
     */
    INDEX_DELETE_INDEX,
    /**
     * Restore an archived index.
     */
    INDEX_RESTORE,
    /**
     * Perform general index management.
     */
    INDEX_MANAGE,
    /**
     * Configure index security metadata.
     */
    INDEX_CONFIGURE_SECURITY,
    /**
     * Configure index pipeline bindings.
     */
    INDEX_CONFIGURE_PIPELINE,
    /**
     * Configure index auto-start behavior.
     */
    INDEX_CONFIGURE_AUTOSTART,
    /**
     * Read redacted index diagnostics.
     */
    INDEX_READ_DIAGNOSTICS,
    /**
     * Export a redacted support bundle for an index.
     */
    INDEX_EXPORT_SUPPORT_BUNDLE
}
