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

import java.util.List;
import java.util.Objects;

/**
 * Item-scoped metadata and provenance envelope for one stored item version.
 *
 * @param domainId Kappa domain id
 * @param itemId stored item id
 * @param itemVersionId stored item-version id
 * @param itemMetadata item-scoped metadata entries
 * @param itemProvenance item-scoped provenance
 * @param files file-scoped envelopes for compound item entries
 */
record MetadataEnvelope(
        DocumentStoreDomainId domainId,
        StoredItemId itemId,
        StoredItemVersionId itemVersionId,
        List<MetadataEntry> itemMetadata,
        SourceProvenance itemProvenance,
        List<FileMetadataEnvelope> files) {

    MetadataEnvelope {
        domainId = Objects.requireNonNull(domainId, "domainId");
        itemId = Objects.requireNonNull(itemId, "itemId");
        itemVersionId = Objects.requireNonNull(itemVersionId, "itemVersionId");
        itemMetadata = List.copyOf(Objects.requireNonNull(itemMetadata, "itemMetadata"));
        itemProvenance = Objects.requireNonNull(itemProvenance, "itemProvenance");
        files = List.copyOf(Objects.requireNonNull(files, "files"));
        if (files.isEmpty()) {
            throw new IllegalArgumentException("Kappa metadata envelope must contain at least one file envelope.");
        }
        if (itemProvenance.scope() != ProvenanceScope.ITEM_VERSION
                || !domainId.equals(itemProvenance.domainId())
                || !itemId.equals(itemProvenance.itemId())
                || !itemVersionId.equals(itemProvenance.itemVersionId())) {
            throw new IllegalArgumentException("Item metadata provenance must match item identifiers.");
        }
        for (final MetadataEntry entry : itemMetadata) {
            Objects.requireNonNull(entry, "itemMetadata entry");
            if (entry.scope() != MetadataScope.ITEM_VERSION) {
                throw new IllegalArgumentException("Item metadata envelope accepts only item-scoped metadata.");
            }
        }
        for (final FileMetadataEnvelope file : files) {
            Objects.requireNonNull(file, "files entry");
            if (!domainId.equals(file.provenance().domainId())
                    || !itemId.equals(file.provenance().itemId())
                    || !itemVersionId.equals(file.provenance().itemVersionId())) {
                throw new IllegalArgumentException("File metadata envelope must match item identifiers.");
            }
        }
    }

    boolean requiresRawPayloadRead() {
        return false;
    }
}
