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
 * Immutable current item-version entry selected by one Kappa catalog generation.
 *
 * @param domainId owning document-store domain
 * @param itemId owning item id
 * @param itemVersionId item version id
 * @param catalogGenerationId generation that published this item version entry
 * @param firstFileVersionIndex first file-version entry index in the catalog file-version directory
 * @param fileEntryCount number of current file-version entries for this item version
 * @param versionStorageKind representation policy marker; this slice supports full payloads only
 */
record KappaCatalogItemVersionEntry(
        DocumentStoreDomainId domainId,
        StoredItemId itemId,
        StoredItemVersionId itemVersionId,
        KappaCatalogGenerationId catalogGenerationId,
        int firstFileVersionIndex,
        int fileEntryCount,
        KappaVersionStorageKind versionStorageKind) {

    KappaCatalogItemVersionEntry {
        domainId = Objects.requireNonNull(domainId, "domainId");
        itemId = Objects.requireNonNull(itemId, "itemId");
        itemVersionId = Objects.requireNonNull(itemVersionId, "itemVersionId");
        catalogGenerationId = Objects.requireNonNull(catalogGenerationId, "catalogGenerationId");
        firstFileVersionIndex = KappaValidation.validateNonNegativeInt(firstFileVersionIndex, "firstFileVersionIndex");
        if (fileEntryCount <= 0 || fileEntryCount > KappaCatalogFormat.MAX_FILES_PER_ITEM_VERSION) {
            throw new IllegalArgumentException("Catalog item version file count is outside the supported bound.");
        }
        versionStorageKind = Objects.requireNonNull(versionStorageKind, "versionStorageKind");
        if (versionStorageKind != KappaVersionStorageKind.FULL_PAYLOAD) {
            throw new IllegalArgumentException("Catalog item versions currently support only full-payload storage.");
        }
    }
}
