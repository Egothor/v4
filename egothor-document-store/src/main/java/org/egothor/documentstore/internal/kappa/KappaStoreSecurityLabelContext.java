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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Effective security-label context accepted for one internal Kappa store operation.
 *
 * <p>This context represents already accepted policy/session evidence at the internal operation
 * boundary. It is not derived from caller metadata, file names, source keys, or payload content.
 * K11b persists the labels supplied here and deliberately does not make authorization decisions.</p>
 *
 * @param profile selected label-persistence profile
 * @param itemLabel effective stored-item label for regulated profiles
 * @param itemVersionLabel effective stored-item-version label for regulated profiles
 * @param fileLabels effective file-version labels in request file order for regulated profiles
 */
record KappaStoreSecurityLabelContext(
        SecurityDomainProfile profile,
        SecurityDomainLabel itemLabel,
        SecurityDomainLabel itemVersionLabel,
        List<SecurityDomainLabel> fileLabels) {

    KappaStoreSecurityLabelContext {
        profile = Objects.requireNonNull(profile, "profile");
        fileLabels = List.copyOf(Objects.requireNonNull(fileLabels, "fileLabels"));
        if (profile.requiresRegulatedEvidence()) {
            itemLabel = Objects.requireNonNull(itemLabel, "itemLabel");
            itemVersionLabel = Objects.requireNonNull(itemVersionLabel, "itemVersionLabel");
            if (fileLabels.isEmpty()) {
                throw new IllegalArgumentException("Regulated Kappa stores require file security labels.");
            }
            for (final SecurityDomainLabel label : fileLabels) {
                Objects.requireNonNull(label, "fileLabels entry");
            }
        } else {
            if (itemLabel != null || itemVersionLabel != null || !fileLabels.isEmpty()) {
                throw new IllegalArgumentException("Ordinary Kappa stores must not carry regulated label evidence.");
            }
        }
    }

    static KappaStoreSecurityLabelContext ordinary() {
        return new KappaStoreSecurityLabelContext(SecurityDomainProfile.ORDINARY, null, null, List.of());
    }

    static KappaStoreSecurityLabelContext regulated(
            final SecurityDomainLabel itemLabel,
            final SecurityDomainLabel itemVersionLabel,
            final List<SecurityDomainLabel> fileLabels) {
        return new KappaStoreSecurityLabelContext(
                SecurityDomainProfile.REGULATED,
                itemLabel,
                itemVersionLabel,
                fileLabels);
    }

    boolean requiresStoredLabels() {
        return profile.requiresRegulatedEvidence();
    }

    List<KappaStoredSecurityLabelEntry> entriesFor(
            final DocumentStoreDomainId domainId,
            final KappaStoreItemRequest request) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(request, "request");
        if (!requiresStoredLabels()) {
            return List.of();
        }
        if (fileLabels.size() != request.files().size()) {
            throw new IllegalArgumentException("Regulated Kappa stores require one file security label per file.");
        }
        validateLabelDomain(domainId, itemLabel);
        validateLabelDomain(domainId, itemVersionLabel);
        final ArrayList<KappaStoredSecurityLabelEntry> entries = new ArrayList<>(
                Math.addExact(2, request.files().size()));
        entries.add(new KappaStoredSecurityLabelEntry(
                domainId,
                KappaStoredSecurityLabelScope.ITEM,
                request.itemId(),
                null,
                null,
                null,
                itemLabel));
        entries.add(new KappaStoredSecurityLabelEntry(
                domainId,
                KappaStoredSecurityLabelScope.ITEM_VERSION,
                request.itemId(),
                request.itemVersionId(),
                null,
                null,
                itemVersionLabel));
        for (int index = 0; index < request.files().size(); index++) {
            final KappaStoreFileInput file = request.files().get(index);
            final SecurityDomainLabel fileLabel = fileLabels.get(index);
            validateLabelDomain(domainId, fileLabel);
            entries.add(new KappaStoredSecurityLabelEntry(
                    domainId,
                    KappaStoredSecurityLabelScope.FILE_VERSION,
                    request.itemId(),
                    request.itemVersionId(),
                    file.fileEntryId(),
                    file.fileVersionId(),
                    fileLabel));
        }
        return List.copyOf(entries);
    }

    private static void validateLabelDomain(
            final DocumentStoreDomainId domainId,
            final SecurityDomainLabel label) {
        if (!label.documentStoreDomainId().equals(domainId)) {
            throw new IllegalArgumentException("Regulated Kappa store label domain is inconsistent.");
        }
    }
}
