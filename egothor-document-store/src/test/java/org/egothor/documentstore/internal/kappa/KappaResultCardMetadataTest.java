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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for K11j safe result-card metadata materialization.
 */
final class KappaResultCardMetadataTest {

    private static final String FINGERPRINT = KappaSha256Fingerprint.digestUtf8("k11j-source").toString();

    @Test
    void sourceKeyFingerprintFallbackKeepsRichFieldsExplicitlyUnavailable() {
        final KappaResultCardMetadata metadata = KappaResultCardMetadata.unavailable(FINGERPRINT, false);

        assertEquals(FINGERPRINT, metadata.sourceKeyFingerprint());
        assertFalse(metadata.rawPayloadRead());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.title().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.url().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.displayUrl().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.storedAt().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.contentType().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.sourceType().status());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.description().status());
        assertEquals("UNAVAILABLE", metadata.snippetStatus());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.snippetText().status());
    }

    @Test
    void safeEvidenceProducesBoundedDisplayFieldsOnly() {
        final KappaResultCardMetadata metadata = KappaResultCardMetadata.fromSafeEvidence(
                FINGERPRINT,
                false,
                List.of(
                        safeEntry("title", "Quarterly operating report"),
                        rawEntry("url", "https://example.invalid/reports/q1"),
                        rawEntry("display-url", "https://example.invalid/reports/q1"),
                        safeEntry("content-type", "text/plain"),
                        safeEntry("source-type", "document-server"),
                        safeEntry("description", "Bounded plain-text description.")),
                "2026-06-30T12:00:00Z",
                safeSnippet());

        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.title().status());
        assertEquals("Quarterly operating report", metadata.title().value());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.url().status());
        assertEquals("https://example.invalid/reports/q1", metadata.url().value());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.displayUrl().status());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.storedAt().status());
        assertEquals("2026-06-30T12:00:00Z", metadata.storedAt().value());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.contentType().status());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.sourceType().status());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.description().status());
        assertEquals("SNIPPETS_AVAILABLE", metadata.snippetStatus());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, metadata.snippetText().status());
        assertEquals("matched safe projection snippet", metadata.snippetText().value());
        assertFalse(metadata.toString().contains("Quarterly operating report"));
        assertFalse(metadata.toString().contains("https://example.invalid"));
        assertFalse(metadata.toString().contains("matched safe projection snippet"));
    }

    @Test
    void unsafeEvidenceIsNotReturnedAsDisplayValue() {
        final KappaResultCardMetadata metadata = KappaResultCardMetadata.fromSafeEvidence(
                FINGERPRINT,
                false,
                List.of(
                        safeEntry("title", "<b>not display html</b>"),
                        rawEntry("url", "javascript:alert(1)"),
                        safeEntry("description", "d".repeat(3_000))),
                null,
                null);

        assertEquals(KappaResultCardFieldStatus.MALFORMED_UNSAFE, metadata.title().status());
        assertEquals(KappaResultCardFieldStatus.MALFORMED_UNSAFE, metadata.url().status());
        assertEquals(KappaResultCardFieldStatus.MALFORMED_UNSAFE, metadata.description().status());
        assertFalse(metadata.toString().contains("javascript"));
        assertFalse(metadata.toString().contains("<b>"));
    }

    @Test
    void storedAtIgnoresCallerMetadataAndUsesOnlyServerObservedEvidence() {
        final KappaResultCardMetadata callerOnly = KappaResultCardMetadata.fromSafeEvidence(
                FINGERPRINT,
                false,
                List.of(rawEntry("stored-at", "2026-06-30T12:00:00Z")),
                null,
                null);
        final KappaResultCardMetadata serverObserved = KappaResultCardMetadata.fromSafeEvidence(
                FINGERPRINT,
                false,
                List.of(),
                "2026-06-30T12:00:00Z",
                null);

        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, callerOnly.storedAt().status());
        assertEquals(KappaResultCardFieldStatus.AVAILABLE, serverObserved.storedAt().status());
    }

    @Test
    void noProjectionSnippetResultPreservesExplicitNoProjectionStatus() {
        final SnippetResult noProjection = new SnippetResult(
                SnippetStatus.NO_PROJECTION,
                SnippetReason.NO_PROJECTION_RECORDS,
                List.of(),
                List.of(),
                List.of());
        final KappaResultCardMetadata metadata = KappaResultCardMetadata.unavailable(FINGERPRINT, false)
                .withSnippet(noProjection);

        assertEquals("NO_PROJECTION", metadata.snippetStatus());
        assertEquals("NO_PROJECTION_RECORDS", metadata.snippetReason());
        assertEquals(KappaResultCardFieldStatus.UNAVAILABLE, metadata.snippetText().status());
    }

    private static MetadataEntry safeEntry(final String key, final String value) {
        return new MetadataEntry(
                MetadataScope.ITEM_VERSION,
                ProvenanceEvidenceKind.USER_METADATA,
                DisclosureClassification.SAFE_DISPLAY,
                key,
                value);
    }

    private static MetadataEntry rawEntry(final String key, final String value) {
        return new MetadataEntry(
                MetadataScope.ITEM_VERSION,
                ProvenanceEvidenceKind.USER_METADATA,
                DisclosureClassification.EXPLICIT_RAW_VALUE,
                key,
                value);
    }

    private static SnippetResult safeSnippet() {
        return new SnippetResult(
                SnippetStatus.SNIPPETS_AVAILABLE,
                SnippetReason.MATCHED_SELECTED_TOKEN,
                List.of(new Snippet(
                        new KappaProjectionId("prj-k11j-safe"),
                        "body",
                        "matched safe projection snippet",
                        0,
                        31,
                        SnippetDisclosureMode.SAFE_PROJECTION_TEXT)),
                List.of(),
                List.of());
    }
}
