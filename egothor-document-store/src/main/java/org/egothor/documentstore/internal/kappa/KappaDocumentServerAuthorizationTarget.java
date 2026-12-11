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
 * Durable stored-label evidence selected for one K11d operation target.
 *
 * @param itemLabel item-level stored-label evidence
 * @param itemVersionLabel item-version stored-label evidence
 * @param fileVersionLabel file-version stored-label evidence
 * @param malformedLabelEvidence whether label decode or validation failed before authorization
 */
record KappaDocumentServerAuthorizationTarget(
        KappaDocumentServerAuthorizationTarget.Binding binding,
        KappaStoredSecurityLabelEntry itemLabel,
        KappaStoredSecurityLabelEntry itemVersionLabel,
        KappaStoredSecurityLabelEntry fileVersionLabel,
        boolean malformedLabelEvidence) {

    KappaDocumentServerAuthorizationTarget {
        if (malformedLabelEvidence
                && (binding != null || itemLabel != null || itemVersionLabel != null || fileVersionLabel != null)) {
            throw new IllegalArgumentException("Malformed authorization targets must not carry stored labels.");
        }
        if (!malformedLabelEvidence && binding == null
                && (itemLabel != null || itemVersionLabel != null || fileVersionLabel != null)) {
            throw new IllegalArgumentException("Authorization target labels require durable target binding evidence.");
        }
        if (itemLabel != null && itemLabel.scope() != KappaStoredSecurityLabelScope.ITEM) {
            throw new IllegalArgumentException("Item authorization label has an unsupported scope.");
        }
        if (itemVersionLabel != null && itemVersionLabel.scope() != KappaStoredSecurityLabelScope.ITEM_VERSION) {
            throw new IllegalArgumentException("Item-version authorization label has an unsupported scope.");
        }
        if (fileVersionLabel != null && fileVersionLabel.scope() != KappaStoredSecurityLabelScope.FILE_VERSION) {
            throw new IllegalArgumentException("File-version authorization label has an unsupported scope.");
        }
        validateBinding(binding, itemLabel, itemVersionLabel, fileVersionLabel);
    }

    static KappaDocumentServerAuthorizationTarget empty() {
        return new KappaDocumentServerAuthorizationTarget(null, null, null, null, false);
    }

    static KappaDocumentServerAuthorizationTarget malformed() {
        return new KappaDocumentServerAuthorizationTarget(null, null, null, null, true);
    }

    static KappaDocumentServerAuthorizationTarget item(final KappaStoredSecurityLabelEntry itemLabel) {
        final KappaStoredSecurityLabelEntry checkedItemLabel = Objects.requireNonNull(itemLabel, "itemLabel");
        return new KappaDocumentServerAuthorizationTarget(Binding.item(
                checkedItemLabel.domainId(),
                checkedItemLabel.itemId()), checkedItemLabel, null, null,
                false);
    }

    static KappaDocumentServerAuthorizationTarget itemVersion(
            final KappaStoredSecurityLabelEntry itemLabel,
            final KappaStoredSecurityLabelEntry itemVersionLabel) {
        final KappaStoredSecurityLabelEntry checkedItemVersionLabel =
                Objects.requireNonNull(itemVersionLabel, "itemVersionLabel");
        return new KappaDocumentServerAuthorizationTarget(
                Binding.itemVersion(
                        checkedItemVersionLabel.domainId(),
                        checkedItemVersionLabel.itemId(),
                        checkedItemVersionLabel.itemVersionId()),
                Objects.requireNonNull(itemLabel, "itemLabel"),
                checkedItemVersionLabel,
                null,
                false);
    }

    static KappaDocumentServerAuthorizationTarget itemVersionFile(
            final Binding binding,
            final KappaStoredSecurityLabelEntry itemLabel,
            final KappaStoredSecurityLabelEntry itemVersionLabel,
            final KappaStoredSecurityLabelEntry fileVersionLabel) {
        return new KappaDocumentServerAuthorizationTarget(
                Objects.requireNonNull(binding, "binding"),
                Objects.requireNonNull(itemLabel, "itemLabel"),
                Objects.requireNonNull(itemVersionLabel, "itemVersionLabel"),
                Objects.requireNonNull(fileVersionLabel, "fileVersionLabel"),
                false);
    }

    private static void validateBinding(
            final Binding binding,
            final KappaStoredSecurityLabelEntry itemLabel,
            final KappaStoredSecurityLabelEntry itemVersionLabel,
            final KappaStoredSecurityLabelEntry fileVersionLabel) {
        if (itemLabel != null) {
            requireExpectedItemBinding(binding, itemLabel);
        }
        if (itemVersionLabel != null) {
            requireExpectedVersionBinding(binding, itemVersionLabel);
        }
        if (fileVersionLabel != null) {
            requireExpectedFileBinding(binding, fileVersionLabel);
        }
    }

    private static void requireExpectedItemBinding(
            final Binding binding,
            final KappaStoredSecurityLabelEntry itemLabel) {
        if (!binding.domainId().equals(itemLabel.domainId()) || !binding.itemId().equals(itemLabel.itemId())) {
            throw new IllegalArgumentException("Authorization target labels are not bound to the same stored item.");
        }
    }

    private static void requireExpectedVersionBinding(
            final Binding binding,
            final KappaStoredSecurityLabelEntry itemVersionLabel) {
        if (binding.itemVersionId() == null
                || !binding.domainId().equals(itemVersionLabel.domainId())
                || !binding.itemId().equals(itemVersionLabel.itemId())
                || !binding.itemVersionId().equals(itemVersionLabel.itemVersionId())) {
            throw new IllegalArgumentException(
                    "Authorization target labels are not bound to the same stored item version.");
        }
    }

    private static void requireExpectedFileBinding(
            final Binding binding,
            final KappaStoredSecurityLabelEntry fileVersionLabel) {
        if (binding.itemVersionId() == null
                || binding.fileEntryId() == null
                || binding.fileVersionId() == null
                || !binding.domainId().equals(fileVersionLabel.domainId())
                || !binding.itemId().equals(fileVersionLabel.itemId())
                || !binding.itemVersionId().equals(fileVersionLabel.itemVersionId())
                || !binding.fileEntryId().equals(fileVersionLabel.fileEntryId())
                || !binding.fileVersionId().equals(fileVersionLabel.fileVersionId())) {
            throw new IllegalArgumentException(
                    "Authorization target labels are not bound to the same stored file version.");
        }
    }

    /**
     * Durable Kappa-owned binding for the operation target selected before authorization.
     *
     * @param domainId owning document-store domain
     * @param itemId stored item id
     * @param itemVersionId item-version id when the target reaches a version or file surface
     * @param fileEntryId file-entry id when the target reaches a file-version surface
     * @param fileVersionId file-version id when the target reaches a file-version surface
     */
    record Binding(
            DocumentStoreDomainId domainId,
            StoredItemId itemId,
            StoredItemVersionId itemVersionId,
            StoredFileEntryId fileEntryId,
            StoredFileVersionId fileVersionId) {

        Binding {
            domainId = Objects.requireNonNull(domainId, "domainId");
            itemId = Objects.requireNonNull(itemId, "itemId");
            if (itemVersionId == null && (fileEntryId != null || fileVersionId != null)) {
                throw new IllegalArgumentException("File binding requires item-version binding evidence.");
            }
            if ((fileEntryId == null) != (fileVersionId == null)) {
                throw new IllegalArgumentException("File binding must include both file entry and file version ids.");
            }
        }

        static Binding item(final DocumentStoreDomainId domainId, final StoredItemId itemId) {
            return new Binding(domainId, itemId, null, null, null);
        }

        static Binding itemVersion(
                final DocumentStoreDomainId domainId,
                final StoredItemId itemId,
                final StoredItemVersionId itemVersionId) {
            return new Binding(domainId, itemId, Objects.requireNonNull(itemVersionId, "itemVersionId"), null, null);
        }

        static Binding fileVersion(
                final DocumentStoreDomainId domainId,
                final StoredItemId itemId,
                final StoredItemVersionId itemVersionId,
                final StoredFileEntryId fileEntryId,
                final StoredFileVersionId fileVersionId) {
            return new Binding(
                    domainId,
                    itemId,
                    Objects.requireNonNull(itemVersionId, "itemVersionId"),
                    Objects.requireNonNull(fileEntryId, "fileEntryId"),
                    Objects.requireNonNull(fileVersionId, "fileVersionId"));
        }
    }
}
