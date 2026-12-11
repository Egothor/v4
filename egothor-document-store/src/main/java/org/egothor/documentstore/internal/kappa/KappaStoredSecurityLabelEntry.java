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

import java.util.Objects;

/**
 * Durable security-label evidence bound to one stored Kappa object surface.
 *
 * @param domainId owning document-store domain
 * @param scope stored-object surface
 * @param itemId stored item id
 * @param itemVersionId item-version id for version and file-version surfaces
 * @param fileEntryId file-entry id for file-version surfaces
 * @param fileVersionId file-version id for file-version surfaces
 * @param label Kappa-owned effective security-domain label evidence
 */
record KappaStoredSecurityLabelEntry(
        DocumentStoreDomainId domainId,
        KappaStoredSecurityLabelScope scope,
        StoredItemId itemId,
        StoredItemVersionId itemVersionId,
        StoredFileEntryId fileEntryId,
        StoredFileVersionId fileVersionId,
        SecurityDomainLabel label) {

    KappaStoredSecurityLabelEntry {
        domainId = Objects.requireNonNull(domainId, "domainId");
        scope = Objects.requireNonNull(scope, "scope");
        itemId = Objects.requireNonNull(itemId, "itemId");
        label = Objects.requireNonNull(label, "label");
        if (!label.documentStoreDomainId().equals(domainId)) {
            throw new IllegalArgumentException("Stored security label domain is inconsistent.");
        }
        if (scope == KappaStoredSecurityLabelScope.ITEM) {
            if (itemVersionId != null || fileEntryId != null || fileVersionId != null) {
                throw new IllegalArgumentException("Stored item labels must not include version or file identifiers.");
            }
        } else if (scope == KappaStoredSecurityLabelScope.ITEM_VERSION) {
            itemVersionId = Objects.requireNonNull(itemVersionId, "itemVersionId");
            if (fileEntryId != null || fileVersionId != null) {
                throw new IllegalArgumentException("Stored item-version labels must not include file identifiers.");
            }
        } else if (scope == KappaStoredSecurityLabelScope.FILE_VERSION) {
            itemVersionId = Objects.requireNonNull(itemVersionId, "itemVersionId");
            fileEntryId = Objects.requireNonNull(fileEntryId, "fileEntryId");
            fileVersionId = Objects.requireNonNull(fileVersionId, "fileVersionId");
        } else {
            throw new IllegalArgumentException("Stored security label scope is unsupported.");
        }
    }

    boolean matchesItem(final StoredItemId candidateItemId) {
        return scope == KappaStoredSecurityLabelScope.ITEM && itemId.equals(candidateItemId);
    }

    boolean matchesItemVersion(
            final StoredItemId candidateItemId,
            final StoredItemVersionId candidateVersionId) {
        return scope == KappaStoredSecurityLabelScope.ITEM_VERSION
                && itemId.equals(candidateItemId)
                && itemVersionId.equals(candidateVersionId);
    }

    boolean matchesFileVersion(
            final StoredItemId candidateItemId,
            final StoredItemVersionId candidateVersionId,
            final StoredFileEntryId candidateFileEntryId) {
        return scope == KappaStoredSecurityLabelScope.FILE_VERSION
                && itemId.equals(candidateItemId)
                && itemVersionId.equals(candidateVersionId)
                && fileEntryId.equals(candidateFileEntryId);
    }

    boolean sameBinding(final KappaStoredSecurityLabelEntry other) {
        return scope == other.scope
                && itemId.equals(other.itemId)
                && Objects.equals(itemVersionId, other.itemVersionId)
                && Objects.equals(fileEntryId, other.fileEntryId)
                && Objects.equals(fileVersionId, other.fileVersionId);
    }
}
