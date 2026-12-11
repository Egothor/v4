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
 * Bounded K11g document-server-backed search result card.
 *
 * @param status closed materialization status
 * @param metadata safe result-card metadata when materialized
 */
record KappaDocumentServerBackedResultCard(
        KappaDocumentServerBackedResultCardStatus status,
        KappaResultCardMetadata metadata) {

    KappaDocumentServerBackedResultCard {
        status = Objects.requireNonNull(status, "status");
        if (status == KappaDocumentServerBackedResultCardStatus.MATERIALIZED) {
            metadata = Objects.requireNonNull(metadata, "metadata");
        } else if (metadata != null) {
            throw new IllegalArgumentException("Non-materialized result cards must not carry disclosure fields.");
        }
    }

    static KappaDocumentServerBackedResultCard ordinaryHit() {
        return new KappaDocumentServerBackedResultCard(
                KappaDocumentServerBackedResultCardStatus.ORDINARY_HIT,
                null);
    }

    static KappaDocumentServerBackedResultCard denied() {
        return new KappaDocumentServerBackedResultCard(
                KappaDocumentServerBackedResultCardStatus.DENIED,
                null);
    }

    static KappaDocumentServerBackedResultCard auditUnavailable() {
        return new KappaDocumentServerBackedResultCard(
                KappaDocumentServerBackedResultCardStatus.AUDIT_UNAVAILABLE,
                null);
    }

    static KappaDocumentServerBackedResultCard materialized(
            final KappaSourceKeyDocumentMetadata metadata,
            final SnippetResult snippetResult) {
        return new KappaDocumentServerBackedResultCard(
                KappaDocumentServerBackedResultCardStatus.MATERIALIZED,
                Objects.requireNonNull(metadata, "metadata").resultCardMetadata().withSnippet(snippetResult));
    }

    @Override
    public String toString() {
        return "KappaDocumentServerBackedResultCard[status="
                + status
                + ", hasSourceKeyFingerprint="
                + (metadata != null)
                + ", hasDisplayUrl="
                + hasValue(metadata == null ? null : metadata.displayUrl())
                + ", hasTitle="
                + hasValue(metadata == null ? null : metadata.title())
                + ", hasStoredAt="
                + hasValue(metadata == null ? null : metadata.storedAt())
                + ", snippetStatus="
                + (metadata == null ? null : metadata.snippetStatus())
                + ", hasSnippetText="
                + hasValue(metadata == null ? null : metadata.snippetText())
                + ']';
    }

    private static boolean hasValue(final KappaResultCardField field) {
        return field != null && field.status() == KappaResultCardFieldStatus.AVAILABLE;
    }
}
