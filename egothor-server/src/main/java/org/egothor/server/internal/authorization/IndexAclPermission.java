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
 * Per-index ACL permissions persisted in T7 catalog metadata.
 */
public enum IndexAclPermission {
    /**
     * Permission to search an index.
     */
    INDEX_SEARCH,
    /**
     * Permission to read redacted index metadata.
     */
    INDEX_READ_METADATA,
    /**
     * Permission to read document materialization results.
     */
    INDEX_READ_DOCUMENT,
    /**
     * Permission to add documents.
     */
    INDEX_ADD_DOCUMENT,
    /**
     * Permission to update documents.
     */
    INDEX_UPDATE_DOCUMENT,
    /**
     * Permission to delete one document by identity.
     */
    INDEX_DELETE_DOCUMENT,
    /**
     * Permission to delete documents selected by a query.
     */
    INDEX_DELETE_BY_QUERY,
    /**
     * Permission to open an index.
     */
    INDEX_OPEN,
    /**
     * Permission to close an index.
     */
    INDEX_CLOSE,
    /**
     * Permission to archive an index.
     */
    INDEX_ARCHIVE,
    /**
     * Permission to permanently delete a whole index.
     */
    INDEX_DELETE_INDEX,
    /**
     * Permission to restore an archived index.
     */
    INDEX_RESTORE,
    /**
     * Permission to perform general index management.
     */
    INDEX_MANAGE,
    /**
     * Permission to configure index security metadata.
     */
    INDEX_CONFIGURE_SECURITY,
    /**
     * Permission to configure index pipeline bindings.
     */
    INDEX_CONFIGURE_PIPELINE,
    /**
     * Permission to configure index auto-start behavior.
     */
    INDEX_CONFIGURE_AUTOSTART,
    /**
     * Permission to read redacted index diagnostics.
     */
    INDEX_READ_DIAGNOSTICS,
    /**
     * Permission to export a redacted support bundle.
     */
    INDEX_EXPORT_SUPPORT_BUNDLE
}
