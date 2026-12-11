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
 * Immutable descriptor for the active Kappa domain catalog generation.
 *
 * @param domainId document-store domain id bound to the generation
 * @param generationId active catalog generation id
 * @param policyFingerprint placeholder policy/profile fingerprint recorded in the generation
 * @param generationFingerprint SHA-256 fingerprint covering the generation metadata bytes
 * @param segmentEntries deterministic segment directory selected by the generation
 * @param itemEntries deterministic current item directory selected by the generation
 * @param itemVersionEntries deterministic current item-version directory selected by the generation
 * @param fileVersionEntries deterministic current file-version directory selected by the generation
 */
record KappaDomainCatalogSnapshot(
        DocumentStoreDomainId domainId,
        KappaCatalogGenerationId generationId,
        KappaSha256Fingerprint policyFingerprint,
        KappaSha256Fingerprint generationFingerprint,
        List<KappaCatalogSegmentEntry> segmentEntries,
        List<KappaCatalogItemEntry> itemEntries,
        List<KappaCatalogItemVersionEntry> itemVersionEntries,
        List<KappaCatalogFileVersionEntry> fileVersionEntries) {

    KappaDomainCatalogSnapshot {
        domainId = Objects.requireNonNull(domainId, "domainId");
        generationId = Objects.requireNonNull(generationId, "generationId");
        policyFingerprint = Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        generationFingerprint = Objects.requireNonNull(generationFingerprint, "generationFingerprint");
        segmentEntries = List.copyOf(Objects.requireNonNull(segmentEntries, "segmentEntries"));
        itemEntries = List.copyOf(Objects.requireNonNull(itemEntries, "itemEntries"));
        itemVersionEntries = List.copyOf(Objects.requireNonNull(itemVersionEntries, "itemVersionEntries"));
        fileVersionEntries = List.copyOf(Objects.requireNonNull(fileVersionEntries, "fileVersionEntries"));
        for (final KappaCatalogSegmentEntry entry : segmentEntries) {
            if (!entry.domainId().equals(domainId) || !entry.catalogGenerationId().equals(generationId)) {
                throw new IllegalArgumentException("Catalog snapshot segment entry binding is inconsistent.");
            }
        }
        for (final KappaCatalogItemEntry entry : itemEntries) {
            if (!entry.domainId().equals(domainId)) {
                throw new IllegalArgumentException("Catalog snapshot item entry domain is inconsistent.");
            }
        }
        for (final KappaCatalogItemVersionEntry entry : itemVersionEntries) {
            if (!entry.domainId().equals(domainId) || !entry.catalogGenerationId().equals(generationId)) {
                throw new IllegalArgumentException("Catalog snapshot item-version entry binding is inconsistent.");
            }
        }
        for (final KappaCatalogFileVersionEntry entry : fileVersionEntries) {
            if (!entry.domainId().equals(domainId)) {
                throw new IllegalArgumentException("Catalog snapshot file-version entry domain is inconsistent.");
            }
        }
        KappaCatalogFormat.validateLogicalEntries(domainId, generationId, itemEntries, itemVersionEntries,
                fileVersionEntries);
    }

    KappaCatalogItemEntry itemEntry(final StoredItemId itemId) {
        Objects.requireNonNull(itemId, "itemId");
        for (final KappaCatalogItemEntry entry : itemEntries) {
            if (entry.itemId().equals(itemId)) {
                return entry;
            }
        }
        throw new IllegalArgumentException("Catalog snapshot does not contain the requested item.");
    }

    KappaCatalogItemVersionEntry currentItemVersion(final StoredItemId itemId) {
        final KappaCatalogItemEntry itemEntry = itemEntry(itemId);
        for (final KappaCatalogItemVersionEntry entry : itemVersionEntries) {
            if (entry.itemId().equals(itemId) && entry.itemVersionId().equals(itemEntry.currentItemVersionId())) {
                return entry;
            }
        }
        throw new IllegalArgumentException("Catalog snapshot does not contain the requested current item version.");
    }

    List<KappaCatalogFileVersionEntry> currentFileVersions(final StoredItemId itemId) {
        final KappaCatalogItemVersionEntry versionEntry = currentItemVersion(itemId);
        final int firstIndex = versionEntry.firstFileVersionIndex();
        final int endIndex = Math.addExact(firstIndex, versionEntry.fileEntryCount());
        return List.copyOf(fileVersionEntries.subList(firstIndex, endIndex));
    }

    KappaCatalogFileVersionEntry currentFileVersion(
            final StoredItemId itemId,
            final StoredFileEntryId fileEntryId) {
        Objects.requireNonNull(fileEntryId, "fileEntryId");
        final List<KappaCatalogFileVersionEntry> files = currentFileVersions(itemId);
        for (final KappaCatalogFileVersionEntry entry : files) {
            if (entry.fileEntryId().equals(fileEntryId)) {
                return entry;
            }
        }
        throw new IllegalArgumentException("Catalog snapshot does not contain the requested current file version.");
    }
}
