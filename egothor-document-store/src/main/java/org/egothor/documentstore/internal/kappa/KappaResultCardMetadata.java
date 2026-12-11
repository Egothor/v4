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
 * Safe result-card metadata assembled from Kappa-owned display/provenance evidence.
 *
 * @param sourceKeyFingerprint source-key lookup fingerprint, not raw source-key text
 * @param rawPayloadRead whether raw payload bytes were read to assemble this metadata
 * @param title safe title field
 * @param url safe clickable URL field
 * @param displayUrl safe display URL field
 * @param storedAt server-observed storage timestamp field
 * @param contentType safe content-type field
 * @param sourceType safe source-type field
 * @param description safe description field
 * @param snippetStatus closed snippet status, or {@code UNAVAILABLE} when not selected
 * @param snippetReason closed snippet reason, or {@code UNAVAILABLE} when not selected
 * @param snippetText safe snippet text field
 */
record KappaResultCardMetadata(
        String sourceKeyFingerprint,
        boolean rawPayloadRead,
        KappaResultCardField title,
        KappaResultCardField url,
        KappaResultCardField displayUrl,
        KappaResultCardField storedAt,
        KappaResultCardField contentType,
        KappaResultCardField sourceType,
        KappaResultCardField description,
        String snippetStatus,
        String snippetReason,
        KappaResultCardField snippetText) {

    private static final String UNAVAILABLE = "UNAVAILABLE";
    private static final String KEY_TITLE = "title";
    private static final String KEY_URL = "url";
    private static final String KEY_DISPLAY_URL = "display-url";
    private static final String KEY_CONTENT_TYPE = "content-type";
    private static final String KEY_SOURCE_TYPE = "source-type";
    private static final String KEY_DESCRIPTION = "description";

    KappaResultCardMetadata {
        sourceKeyFingerprint = KappaDocumentServerSecurityContext.requireToken(
                Objects.requireNonNull(sourceKeyFingerprint, "sourceKeyFingerprint"),
                "sourceKeyFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
        title = Objects.requireNonNull(title, "title");
        url = Objects.requireNonNull(url, "url");
        displayUrl = Objects.requireNonNull(displayUrl, "displayUrl");
        storedAt = Objects.requireNonNull(storedAt, "storedAt");
        contentType = Objects.requireNonNull(contentType, "contentType");
        sourceType = Objects.requireNonNull(sourceType, "sourceType");
        description = Objects.requireNonNull(description, "description");
        snippetStatus = KappaDocumentServerSecurityContext.requireToken(
                Objects.requireNonNull(snippetStatus, "snippetStatus"),
                "snippetStatus",
                96);
        snippetReason = KappaDocumentServerSecurityContext.requireToken(
                Objects.requireNonNull(snippetReason, "snippetReason"),
                "snippetReason",
                96);
        snippetText = Objects.requireNonNull(snippetText, "snippetText");
    }

    static KappaResultCardMetadata unavailable(final String sourceKeyFingerprint, final boolean rawPayloadRead) {
        return new KappaResultCardMetadata(
                sourceKeyFingerprint,
                rawPayloadRead,
                KappaResultCardField.unavailable(),
                KappaResultCardField.unavailable(),
                KappaResultCardField.unavailable(),
                KappaResultCardField.unavailable(),
                KappaResultCardField.unavailable(),
                KappaResultCardField.unavailable(),
                KappaResultCardField.unavailable(),
                UNAVAILABLE,
                UNAVAILABLE,
                KappaResultCardField.unavailable());
    }

    static KappaResultCardMetadata fromSafeEvidence(
            final String sourceKeyFingerprint,
            final boolean rawPayloadRead,
            final List<MetadataEntry> metadataEntries,
            final String serverObservedStoredAt,
            final SnippetResult snippetResult) {
        KappaResultCardField title = KappaResultCardField.unavailable();
        KappaResultCardField url = KappaResultCardField.unavailable();
        KappaResultCardField displayUrl = KappaResultCardField.unavailable();
        KappaResultCardField contentType = KappaResultCardField.unavailable();
        KappaResultCardField sourceType = KappaResultCardField.unavailable();
        KappaResultCardField description = KappaResultCardField.unavailable();
        for (final MetadataEntry entry : List.copyOf(Objects.requireNonNull(metadataEntries, "metadataEntries"))) {
            if (entry.disclosure() == DisclosureClassification.REDACTED_SUMMARY) {
                if (KEY_TITLE.equals(entry.key())) {
                    title = KappaResultCardField.redacted();
                } else if (KEY_URL.equals(entry.key())) {
                    url = KappaResultCardField.redacted();
                } else if (KEY_DISPLAY_URL.equals(entry.key())) {
                    displayUrl = KappaResultCardField.redacted();
                } else if (KEY_CONTENT_TYPE.equals(entry.key())) {
                    contentType = KappaResultCardField.redacted();
                } else if (KEY_SOURCE_TYPE.equals(entry.key())) {
                    sourceType = KappaResultCardField.redacted();
                } else if (KEY_DESCRIPTION.equals(entry.key())) {
                    description = KappaResultCardField.redacted();
                }
            } else if (entry.disclosure() == DisclosureClassification.SAFE_DISPLAY
                    || entry.disclosure() == DisclosureClassification.EXPLICIT_RAW_VALUE) {
                if (KEY_TITLE.equals(entry.key())) {
                    title = KappaResultCardField.titleEvidence(entry.value());
                } else if (KEY_URL.equals(entry.key())) {
                    url = KappaResultCardField.urlEvidence(entry.value());
                } else if (KEY_DISPLAY_URL.equals(entry.key())) {
                    displayUrl = KappaResultCardField.displayUrlEvidence(entry.value());
                } else if (KEY_CONTENT_TYPE.equals(entry.key())) {
                    contentType = KappaResultCardField.contentTypeEvidence(entry.value());
                } else if (KEY_SOURCE_TYPE.equals(entry.key())) {
                    sourceType = KappaResultCardField.sourceTypeEvidence(entry.value());
                } else if (KEY_DESCRIPTION.equals(entry.key())) {
                    description = KappaResultCardField.descriptionEvidence(entry.value());
                }
            }
        }
        final KappaResultCardField storedAt = serverObservedStoredAt == null
                ? KappaResultCardField.unavailable()
                : KappaResultCardField.storedAtEvidence(serverObservedStoredAt);
        return new KappaResultCardMetadata(
                sourceKeyFingerprint,
                rawPayloadRead,
                title,
                url,
                displayUrl,
                storedAt,
                contentType,
                sourceType,
                description,
                snippetStatus(snippetResult),
                snippetReason(snippetResult),
                snippetText(snippetResult));
    }

    KappaResultCardMetadata withSnippet(final SnippetResult snippetResult) {
        return new KappaResultCardMetadata(
                sourceKeyFingerprint,
                rawPayloadRead,
                title,
                url,
                displayUrl,
                storedAt,
                contentType,
                sourceType,
                descriptionWithSnippetFallback(description, snippetResult),
                snippetStatus(snippetResult),
                snippetReason(snippetResult),
                snippetText(snippetResult));
    }

    @Override
    public String toString() {
        return "KappaResultCardMetadata[hasSourceKeyFingerprint="
                + (sourceKeyFingerprint != null)
                + ", rawPayloadRead="
                + rawPayloadRead
                + ", titleStatus="
                + title.status()
                + ", urlStatus="
                + url.status()
                + ", displayUrlStatus="
                + displayUrl.status()
                + ", storedAtStatus="
                + storedAt.status()
                + ", contentTypeStatus="
                + contentType.status()
                + ", sourceTypeStatus="
                + sourceType.status()
                + ", descriptionStatus="
                + description.status()
                + ", snippetStatus="
                + snippetStatus
                + ", snippetTextStatus="
                + snippetText.status()
                + ']';
    }

    private static KappaResultCardField descriptionWithSnippetFallback(
            final KappaResultCardField currentDescription,
            final SnippetResult snippetResult) {
        if (currentDescription.status() != KappaResultCardFieldStatus.UNAVAILABLE
                || snippetResult == null
                || snippetResult.descriptions().isEmpty()) {
            return currentDescription;
        }
        return KappaResultCardField.descriptionEvidence(snippetResult.descriptions().get(0).text());
    }

    private static String snippetStatus(final SnippetResult snippetResult) {
        return snippetResult == null ? UNAVAILABLE : snippetResult.status().name();
    }

    private static String snippetReason(final SnippetResult snippetResult) {
        return snippetResult == null ? UNAVAILABLE : snippetResult.reason().name();
    }

    private static KappaResultCardField snippetText(final SnippetResult snippetResult) {
        if (snippetResult == null || snippetResult.snippets().isEmpty()) {
            return KappaResultCardField.unavailable();
        }
        return KappaResultCardField.snippetTextEvidence(snippetResult.snippets().get(0).text());
    }
}
