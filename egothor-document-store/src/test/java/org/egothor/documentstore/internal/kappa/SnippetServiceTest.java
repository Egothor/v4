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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the internal K6 bounded snippet and description selector.
 */
final class SnippetServiceTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final StoredItemId ITEM_ID = new StoredItemId("itm-contract");
    private static final StoredItemVersionId ITEM_VERSION_ID = new StoredItemVersionId("ivn-0001");
    private static final StoredFileEntryId FILE_ID = new StoredFileEntryId("fle-main");
    private static final StoredFileVersionId FILE_VERSION_ID = new StoredFileVersionId("fvn-main-0001");
    private static final SnippetService SERVICE = new SnippetService();

    @Test
    void selectedTokenExactCaseInsensitiveMatchCreatesBoundedSnippet() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "Alpha beta gamma delta")))),
                List.of(token("BETA")),
                null,
                policy(3, 2, 12, 3, 3, true, true),
                false));

        assertEquals(SnippetStatus.SNIPPETS_AVAILABLE, result.status());
        assertEquals(1, result.snippets().size());
        assertTrue(result.snippets().getFirst().text().toLowerCase(java.util.Locale.ROOT).contains("beta"));
        assertTrue(result.snippets().getFirst().text().length() <= 12);
        assertTrue(result.diagnostics().isEmpty());
    }

    @Test
    void multipleTokensAreDeterministicAndMaximumSnippetsAreEnforced() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "alpha beta alpha gamma beta delta")))),
                List.of(token("alpha"), token("beta")),
                null,
                policy(2, 2, 20, 2, 2, true, true),
                false));

        assertEquals(SnippetStatus.SNIPPETS_AVAILABLE, result.status());
        assertEquals(2, result.snippets().size());
        assertTrue(result.snippets().get(0).text().toLowerCase(java.util.Locale.ROOT).contains("alpha"));
        assertTrue(result.snippets().get(1).text().toLowerCase(java.util.Locale.ROOT).contains("alpha"));
    }

    @Test
    void snippetWindowRespectsMaximumLengthAndUnicodeBoundaries() {
        final String text = "abc \uD83D\uDE00 needle \uD83D\uDE00 xyz";
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", text)))),
                List.of(token("needle")),
                null,
                policy(1, 1, 9, 3, 3, true, true),
                false));

        final String snippet = result.snippets().getFirst().text();
        assertTrue(snippet.contains("needle"));
        assertTrue(snippet.codePointCount(0, snippet.length()) <= 9);
        for (int index = 0; index < snippet.length(); index++) {
            assertFalse(Character.isLowSurrogate(snippet.charAt(index))
                    && (index == 0 || !Character.isHighSurrogate(snippet.charAt(index - 1))));
            assertFalse(Character.isHighSurrogate(snippet.charAt(index))
                    && (index == snippet.length() - 1 || !Character.isLowSurrogate(snippet.charAt(index + 1))));
        }
    }

    @Test
    void duplicateOrOverlappingSnippetsAreSuppressedByPolicy() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "alpha beta")))),
                List.of(token("alpha"), token("beta")),
                null,
                policy(5, 5, 20, 6, 6, true, true),
                false));

        assertEquals(1, result.snippets().size());
        assertTrue(hasDiagnostic(result, SnippetDiagnosticCode.OVERLAPPING_SNIPPET_SUPPRESSED)
                || hasDiagnostic(result, SnippetDiagnosticCode.DUPLICATE_SNIPPET_SUPPRESSED));
    }

    @Test
    void noMatchCanProduceDescriptionFallbackWhenPolicyAllows() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "First safe projection sentence for description.")))),
                List.of(token("absent")),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false));

        assertEquals(SnippetStatus.DESCRIPTION_AVAILABLE, result.status());
        assertTrue(result.snippets().isEmpty());
        assertEquals(1, result.descriptions().size());
        assertTrue(result.descriptions().getFirst().text().startsWith("First safe projection"));
    }

    @Test
    void noMatchDoesNotProduceDescriptionWhenFallbackIsDisabled() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "First safe projection sentence.")))),
                List.of(token("absent")),
                null,
                policy(3, 2, 40, 8, 8, false, true),
                false));

        assertEquals(SnippetStatus.NO_MATCH, result.status());
        assertTrue(result.snippets().isEmpty());
        assertTrue(result.descriptions().isEmpty());
    }

    @Test
    void noSelectedTokenCanProduceDescriptionWhenRequestedAndAllowed() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "Description only projection text.")))),
                List.of(),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                true));

        assertEquals(SnippetStatus.DESCRIPTION_AVAILABLE, result.status());
        assertTrue(result.snippets().isEmpty());
        assertEquals("Description only projection text.", result.descriptions().getFirst().text());
    }

    @Test
    void unavailableProjectionStatusesAndCompatibilityMismatchProduceSafeNoSnippetResult() {
        for (final ProjectionStatus status : List.of(
                ProjectionStatus.DISABLED,
                ProjectionStatus.UNSUPPORTED_FORMAT,
                ProjectionStatus.FAILED_RESOURCE_LIMIT,
                ProjectionStatus.FAILED_MALFORMED_INPUT,
                ProjectionStatus.FAILED_POLICY_REJECTED,
                ProjectionStatus.FAILED_INTERNAL,
                ProjectionStatus.STALE_INCOMPATIBLE)) {
            final SnippetResult result = SERVICE.select(request(
                    List.of(projection(status, compatibility("source", "payload", "extractor"), List.of())),
                    List.of(token("alpha")),
                    null,
                    policy(3, 2, 40, 8, 8, true, true),
                    false));

            assertTrue(result.snippets().isEmpty());
            assertTrue(result.status() == SnippetStatus.NO_TEXT_MATERIAL
                    || result.status() == SnippetStatus.PROJECTION_UNAVAILABLE);
            if (result.status() == SnippetStatus.PROJECTION_UNAVAILABLE) {
                assertEquals(SnippetReason.PROJECTION_NOT_DISCLOSABLE, result.reason());
            }
        }

        final SnippetResult incompatible = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "alpha")))),
                List.of(token("alpha")),
                compatibility("source", "payload", "other"),
                policy(3, 2, 40, 8, 8, true, true),
                false));
        assertTrue(incompatible.snippets().isEmpty());
        assertEquals(SnippetStatus.PROJECTION_UNAVAILABLE, incompatible.status());
        assertEquals(SnippetReason.PROJECTION_COMPATIBILITY_MISMATCH, incompatible.reason());
        assertTrue(hasDiagnostic(incompatible, SnippetDiagnosticCode.COMPATIBILITY_MISMATCH));
    }

    @Test
    void unsafeProjectionFieldsAreIgnoredAndHtmlIsPlainTextOnly() {
        final SnippetResult unsafe = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(new ProjectionField(
                                "body",
                                ProjectionFieldKind.TEXT,
                                DisclosureClassification.EXPLICIT_RAW_VALUE,
                                "alpha")))),
                List.of(token("alpha")),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false));
        assertTrue(unsafe.snippets().isEmpty());
        assertTrue(hasDiagnostic(unsafe, SnippetDiagnosticCode.UNSAFE_FIELD_DISCLOSURE));

        final SnippetResult html = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "<b>Alpha</b> beta")))),
                List.of(token("alpha")),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false));
        assertEquals(SnippetStatus.SNIPPETS_AVAILABLE, html.status());
        assertTrue(html.snippets().getFirst().text().contains("<b>Alpha</b>"));
    }

    @Test
    void parserDiagnosticsAndUnsafeDiagnosticTextAreNotSnippetSources() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(new ProjectionField(
                                "format.evidence",
                                ProjectionFieldKind.SAFE_FORMAT_EVIDENCE,
                                DisclosureClassification.SAFE_DISPLAY,
                                "Parser exception")))),
                List.of(token("parser")),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false));

        assertTrue(result.snippets().isEmpty());
        assertTrue(hasDiagnostic(result, SnippetDiagnosticCode.NON_TEXT_FIELD_IGNORED));
        assertThrows(IllegalArgumentException.class, () -> new SnippetDiagnostic(
                SnippetDiagnosticCode.DESCRIPTION_UNAVAILABLE,
                "/home/user/source-segment-g00000000000000000001-s00000000000000000001.kpsg"));
        assertThrows(IllegalArgumentException.class, () -> new SnippetDiagnostic(
                SnippetDiagnosticCode.DESCRIPTION_UNAVAILABLE,
                "barrelId/localDocId token=secret"));
    }

    @Test
    void selectedTokensAreBoundedAndSafe() {
        assertThrows(IllegalArgumentException.class, () -> token("x".repeat(SafeText.MAX_SELECTED_TOKEN_BYTES + 1)));
        assertThrows(IllegalArgumentException.class, () -> token("<b>"));
        assertThrows(IllegalArgumentException.class, () -> token("/home/user/source"));
    }

    @Test
    void snippetServiceDoesNotRequireRawPayloadRead() {
        final SnippetResult result = SERVICE.select(request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "alpha")))),
                List.of(token("alpha")),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false));

        assertFalse(SERVICE.requiresRawPayloadRead());
        assertFalse(result.requiresRawPayloadRead());
    }

    @Test
    void diagnosticPostureSummaryIsPackageInternalAndNonRouteVisible() {
        final SnippetProjectionDiagnostics.PostureSummary summary =
                SnippetProjectionDiagnostics.postureSummary();
        final String safeSummary = summary.safeSummary();

        assertEquals(SnippetProjectionDiagnostics.PostureState.PRESENT, summary.snippetSelector());
        assertEquals(SnippetProjectionDiagnostics.PostureState.PACKAGE_INTERNAL, summary.diagnosticBoundary());
        assertEquals(SnippetProjectionDiagnostics.PostureState.ROUTE_NOT_EXPOSED, summary.routeVisibility());
        assertEquals(
                SnippetProjectionDiagnostics.PostureState.REQUIRED_IF_ROUTE_VISIBLE,
                summary.authorization());
        assertEquals(SnippetProjectionDiagnostics.PostureState.REQUIRED_IF_ROUTE_VISIBLE, summary.strictAudit());
        assertEquals(SnippetProjectionDiagnostics.PostureState.NOT_USED, summary.rawPayloadRead());
        assertEquals(SnippetProjectionDiagnostics.PostureState.NOT_USED, summary.parserInvocation());
        assertEquals(SnippetProjectionDiagnostics.PostureState.DISCLOSURE_MATERIAL, summary.projectionMaterial());
        assertEquals(SnippetProjectionDiagnostics.PostureState.REDACTED_NOT_EMITTED, summary.diagnosticMaterial());
        assertTrue(safeSummary.contains("routeVisibility=ROUTE_NOT_EXPOSED"));
        assertFalse(safeSummary.contains("/"));
    }

    @Test
    void diagnosticResultSummaryDistinguishesCompatibilityMismatchWithoutMaterialLeakage() {
        final SnippetRequest request = request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "alpha confidential projection text")))),
                List.of(token("alpha")),
                compatibility("source", "payload", "other"),
                policy(3, 2, 40, 8, 8, true, true),
                false);
        final SnippetResult result = SERVICE.select(request);

        final SnippetProjectionDiagnostics.ResultSummary summary =
                SnippetProjectionDiagnostics.summarize(request, result);
        final String safeSummary = summary.safeSummary();

        assertEquals(SnippetStatus.PROJECTION_UNAVAILABLE, summary.status());
        assertEquals(SnippetReason.PROJECTION_COMPATIBILITY_MISMATCH, summary.reason());
        assertEquals(
                SnippetProjectionDiagnostics.ProjectionState.PROJECTION_COMPATIBILITY_MISMATCH,
                summary.projectionState());
        assertEquals(SnippetProjectionDiagnostics.TokenState.TOKENS_SUPPLIED, summary.tokenState());
        assertEquals(SnippetProjectionDiagnostics.SnippetOutputState.SNIPPET_UNAVAILABLE, summary.outputState());
        assertEquals(SnippetProjectionDiagnostics.PostureState.NOT_USED, summary.rawPayloadRead());
        assertEquals(SnippetProjectionDiagnostics.PostureState.NOT_USED, summary.parserInvocation());
        assertEquals(SnippetProjectionDiagnostics.PostureState.REDACTED_NOT_EMITTED, summary.diagnosticMaterial());
        assertEquals(1, summary.projectionRecordCount());
        assertEquals(1, summary.projectionFieldCount());
        assertEquals(1, summary.selectedTokenCount());
        assertEquals(0, summary.emittedSnippetCount());
        assertEquals(0, summary.emittedDescriptionCount());
        assertEquals(1, summary.diagnosticCount());
        assertSummaryDoesNotLeakMaterial(safeSummary);
    }

    @Test
    void diagnosticResultSummaryReportsAvailableSnippetWithoutSnippetText() {
        final SnippetRequest request = request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(textField("body", "alpha confidential projection text")))),
                List.of(token("alpha")),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false);
        final SnippetResult result = SERVICE.select(request);

        final SnippetProjectionDiagnostics.ResultSummary summary =
                SnippetProjectionDiagnostics.summarize(request, result);
        final String safeSummary = summary.safeSummary();

        assertEquals(SnippetStatus.SNIPPETS_AVAILABLE, summary.status());
        assertEquals(SnippetProjectionDiagnostics.ProjectionState.PROJECTION_AVAILABLE, summary.projectionState());
        assertEquals(SnippetProjectionDiagnostics.SnippetOutputState.SNIPPET_AVAILABLE, summary.outputState());
        assertEquals(1, summary.emittedSnippetCount());
        assertEquals(0, summary.emittedDescriptionCount());
        assertSummaryDoesNotLeakMaterial(safeSummary);
    }

    @Test
    void diagnosticResultSummaryReportsProjectionAbsentAndEmptyTokens() {
        final SnippetRequest request = request(
                List.of(),
                List.of(),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false);
        final SnippetResult result = SERVICE.select(request);

        final SnippetProjectionDiagnostics.ResultSummary summary =
                SnippetProjectionDiagnostics.summarize(request, result);

        assertEquals(SnippetStatus.NO_PROJECTION, summary.status());
        assertEquals(SnippetProjectionDiagnostics.ProjectionState.PROJECTION_ABSENT, summary.projectionState());
        assertEquals(SnippetProjectionDiagnostics.TokenState.TOKENS_EMPTY, summary.tokenState());
        assertEquals(SnippetProjectionDiagnostics.SnippetOutputState.SNIPPET_UNAVAILABLE, summary.outputState());
        assertEquals(0, summary.projectionRecordCount());
        assertEquals(0, summary.projectionFieldCount());
        assertEquals(0, summary.selectedTokenCount());
    }

    @Test
    void diagnosticResultSummaryReportsNoSafeProjectionMaterialSeparatelyFromUnavailable() {
        final SnippetRequest request = request(
                List.of(projection(
                        ProjectionStatus.SUCCEEDED,
                        compatibility("source", "payload", "extractor"),
                        List.of(new ProjectionField(
                                "format.evidence",
                                ProjectionFieldKind.SAFE_FORMAT_EVIDENCE,
                                DisclosureClassification.SAFE_DISPLAY,
                                "bounded format evidence")))),
                List.of(token("alpha")),
                null,
                policy(3, 2, 40, 8, 8, true, true),
                false);
        final SnippetResult result = SERVICE.select(request);

        final SnippetProjectionDiagnostics.ResultSummary summary =
                SnippetProjectionDiagnostics.summarize(request, result);

        assertEquals(SnippetStatus.NO_TEXT_MATERIAL, summary.status());
        assertEquals(
                SnippetProjectionDiagnostics.ProjectionState.NO_SAFE_PROJECTION_MATERIAL,
                summary.projectionState());
        assertEquals(1, summary.projectionRecordCount());
        assertEquals(1, summary.projectionFieldCount());
        assertEquals(1, summary.selectedTokenCount());
    }

    private static SnippetRequest request(
            final List<ProjectionRecord> projections,
            final List<SelectedToken> tokens,
            final ProjectionCompatibilityEvidence expectedCompatibility,
            final SnippetPolicy policy,
            final boolean descriptionRequested) {
        return new SnippetRequest(projections, tokens, expectedCompatibility, policy, descriptionRequested);
    }

    private static SelectedToken token(final String text) {
        return new SelectedToken(text, null, SnippetDisclosureMode.SAFE_PROJECTION_TEXT);
    }

    private static ProjectionField textField(final String name, final String value) {
        return new ProjectionField(name, ProjectionFieldKind.TEXT, DisclosureClassification.SAFE_DISPLAY, value);
    }

    private static ProjectionRecord projection(
            final ProjectionStatus status,
            final ProjectionCompatibilityEvidence compatibility,
            final List<ProjectionField> fields) {
        final ProjectionDescriptor descriptor = new ProjectionDescriptor(
                new KappaProjectionId("prj-main-text"),
                ProjectionKind.EXTRACTED_TEXT,
                status,
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                FILE_ID,
                FILE_VERSION_ID,
                "baseline-extractor",
                "v1",
                compatibility,
                status.exposesProjectionContent() ? 128L : 0L,
                fields.size(),
                0,
                false,
                false);
        return new ProjectionRecord(descriptor, fields, List.of());
    }

    private static ProjectionCompatibilityEvidence compatibility(
            final String source,
            final String payload,
            final String extractor) {
        return new ProjectionCompatibilityEvidence(
                KappaSha256Fingerprint.digestUtf8(source),
                KappaSha256Fingerprint.digestUtf8(payload),
                KappaSha256Fingerprint.digestUtf8(extractor),
                "extract-policy",
                KappaSha256Fingerprint.digestUtf8("projection-policy"),
                "limit-standard",
                KappaSha256Fingerprint.digestUtf8("kappa-profile"));
    }

    private static SnippetPolicy policy(
            final int maxSnippets,
            final int maxPerField,
            final int maxSnippetCharacters,
            final int contextBefore,
            final int contextAfter,
            final boolean allowFallback,
            final boolean allowDescriptionWithoutTokens) {
        return new SnippetPolicy(
                maxSnippets,
                maxPerField,
                maxSnippetCharacters,
                contextBefore,
                contextAfter,
                SnippetPolicy.DEFAULT_MAX_SELECTED_TOKENS,
                SnippetPolicy.DEFAULT_MAX_INPUT_FIELDS,
                SnippetPolicy.DEFAULT_MAX_FIELD_TEXT_CHARACTERS,
                SnippetPolicy.DEFAULT_MAX_TOTAL_INSPECTED_CHARACTERS,
                SnippetPolicy.DEFAULT_MAX_DESCRIPTION_CHARACTERS,
                true,
                true,
                allowDescriptionWithoutTokens,
                allowFallback,
                SnippetMatchMode.EXACT_CASE_INSENSITIVE);
    }

    private static boolean hasDiagnostic(final SnippetResult result, final SnippetDiagnosticCode code) {
        for (final SnippetDiagnostic diagnostic : result.diagnostics()) {
            if (diagnostic.code() == code) {
                return true;
            }
        }
        return false;
    }

    private static void assertSummaryDoesNotLeakMaterial(final String safeSummary) {
        assertFalse(safeSummary.contains("alpha"));
        assertFalse(safeSummary.contains("confidential"));
        assertFalse(safeSummary.contains("projection text"));
        assertFalse(safeSummary.contains("body"));
        assertFalse(safeSummary.contains("prj-main-text"));
        assertFalse(safeSummary.contains("itm-contract"));
        assertFalse(safeSummary.contains("fvn-main-0001"));
        assertFalse(safeSummary.contains("/"));
    }
}
