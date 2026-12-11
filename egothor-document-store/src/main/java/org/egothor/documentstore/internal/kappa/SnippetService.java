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
 * Package-internal bounded snippet and description selector over safe projection fields.
 *
 * <p>This service does not authenticate, authorize, audit, read raw payload bytes, run parsers,
 * execute search queries, rank results, or inspect kernel state. It must be called only after a
 * caller has selected authorized, audit-compatible projection material for disclosure.</p>
 */
final class SnippetService {

    SnippetResult select(final SnippetRequest request) {
        Objects.requireNonNull(request, "request");
        final ArrayList<SnippetDiagnostic> diagnostics = new ArrayList<>();
        final ArrayList<FieldSource> fields = collectFields(request, diagnostics);
        if (request.projections().isEmpty()) {
            return result(SnippetStatus.NO_PROJECTION, SnippetReason.NO_PROJECTION_RECORDS, List.of(), List.of(),
                    diagnostics);
        }
        if (fields.isEmpty()) {
            if (hasProjectionUnavailableDiagnostic(diagnostics)) {
                return result(SnippetStatus.PROJECTION_UNAVAILABLE, projectionUnavailableReason(diagnostics),
                        List.of(), List.of(), diagnostics);
            }
            return result(SnippetStatus.NO_TEXT_MATERIAL, SnippetReason.NO_SAFE_TEXT_FIELD, List.of(), List.of(),
                    diagnostics);
        }

        final ArrayList<Snippet> snippets = new ArrayList<>();
        if (!request.selectedTokens().isEmpty()) {
            selectSnippets(request, fields, snippets, diagnostics);
        }

        final ArrayList<Description> descriptions = new ArrayList<>(1);
        final boolean mayDescribeWithoutTokens =
                request.selectedTokens().isEmpty() && request.policy().allowDescriptionWithoutTokens();
        final boolean mayDescribeNoMatch = snippets.isEmpty()
                && !request.selectedTokens().isEmpty()
                && request.policy().allowDescriptionFallbackOnNoMatch();
        if (request.descriptionRequested() || mayDescribeWithoutTokens || mayDescribeNoMatch) {
            final Description description = selectDescription(request.policy(), fields);
            if (description != null) {
                descriptions.add(description);
            } else {
                diagnostics.add(new SnippetDiagnostic(
                        SnippetDiagnosticCode.DESCRIPTION_UNAVAILABLE,
                        "description-unavailable"));
            }
        }

        return finalResult(request, snippets, descriptions, diagnostics);
    }

    boolean requiresRawPayloadRead() {
        return false;
    }

    private static ArrayList<FieldSource> collectFields(
            final SnippetRequest request,
            final ArrayList<SnippetDiagnostic> diagnostics) {
        final ArrayList<FieldSource> fields = new ArrayList<>();
        int fieldCount = 0;
        int inspectedCharacters = 0;
        for (final ProjectionRecord projection : request.projections()) {
            final ProjectionDescriptor descriptor = projection.descriptor();
            if (!descriptor.status().exposesProjectionContent()) {
                diagnostics.add(new SnippetDiagnostic(
                        SnippetDiagnosticCode.PROJECTION_STATUS_UNAVAILABLE,
                        descriptor.status().name().toLowerCase(java.util.Locale.ROOT)));
                continue;
            }
            if (request.expectedCompatibility() != null && !descriptor.isCompatibleWith(request.expectedCompatibility())) {
                diagnostics.add(new SnippetDiagnostic(
                        SnippetDiagnosticCode.COMPATIBILITY_MISMATCH,
                        "projection-compatibility-mismatch"));
                continue;
            }
            for (final ProjectionField field : projection.fields()) {
                if (fieldCount >= request.policy().maxInputFields()) {
                    diagnostics.add(new SnippetDiagnostic(SnippetDiagnosticCode.BOUND_REACHED, "max-input-fields"));
                    return fields;
                }
                fieldCount++;
                if (!isTextField(field.kind())) {
                    diagnostics.add(new SnippetDiagnostic(SnippetDiagnosticCode.NON_TEXT_FIELD_IGNORED, field.name()));
                    continue;
                }
                if (!isSafeDisclosure(field.disclosure())) {
                    diagnostics.add(new SnippetDiagnostic(SnippetDiagnosticCode.UNSAFE_FIELD_DISCLOSURE, field.name()));
                    continue;
                }
                if (SafeText.containsUnsafeMarker(field.value())) {
                    diagnostics.add(new SnippetDiagnostic(SnippetDiagnosticCode.UNSAFE_FIELD_TEXT, field.name()));
                    continue;
                }
                final int remaining = request.policy().maxTotalInspectedCharacters() - inspectedCharacters;
                if (remaining <= 0) {
                    diagnostics.add(new SnippetDiagnostic(SnippetDiagnosticCode.BOUND_REACHED, "max-inspected-text"));
                    return fields;
                }
                final int allowedCharacters = Math.min(request.policy().maxFieldTextCharacters(), remaining);
                final String consideredText = trimToCodePoints(field.value(), allowedCharacters);
                inspectedCharacters += consideredText.codePointCount(0, consideredText.length());
                fields.add(new FieldSource(descriptor, field, consideredText, disclosureMode(field.disclosure())));
            }
        }
        return fields;
    }

    private static void selectSnippets(
            final SnippetRequest request,
            final ArrayList<FieldSource> fields,
            final ArrayList<Snippet> snippets,
            final ArrayList<SnippetDiagnostic> diagnostics) {
        for (final FieldSource field : fields) {
            int fieldSnippetCount = 0;
            for (final SelectedToken token : request.selectedTokens()) {
                if (token.fieldHint() != null && !token.fieldHint().equals(field.field().name())) {
                    continue;
                }
                int searchFrom = 0;
                while (searchFrom < field.text().length()) {
                    final int matchStart = findMatch(field.text(), token.text(), searchFrom);
                    if (matchStart < 0) {
                        break;
                    }
                    final int matchEnd = matchStart + token.text().length();
                    final Snippet snippet = createSnippet(request.policy(), field, matchStart, matchEnd);
                    if (acceptSnippet(request.policy(), snippets, snippet, diagnostics)) {
                        snippets.add(snippet);
                        fieldSnippetCount++;
                    }
                    if (snippets.size() >= request.policy().maxSnippetsPerRequest()
                            || fieldSnippetCount >= request.policy().maxSnippetsPerField()) {
                        return;
                    }
                    searchFrom = Math.max(matchStart + 1, matchEnd);
                }
            }
        }
        if (snippets.isEmpty()) {
            diagnostics.add(new SnippetDiagnostic(SnippetDiagnosticCode.NO_TOKEN_MATCH, "no-token-match"));
        }
    }

    private static Snippet createSnippet(
            final SnippetPolicy policy,
            final FieldSource field,
            final int matchStart,
            final int matchEnd) {
        final Window window = window(field.text(), matchStart, matchEnd, policy);
        final String text = field.text().substring(window.start(), window.end());
        return new Snippet(
                field.descriptor().projectionId(),
                field.field().name(),
                text,
                window.start(),
                window.end(),
                field.disclosureMode());
    }

    private static boolean acceptSnippet(
            final SnippetPolicy policy,
            final ArrayList<Snippet> snippets,
            final Snippet candidate,
            final ArrayList<SnippetDiagnostic> diagnostics) {
        for (final Snippet existing : snippets) {
            final boolean sameSource = existing.projectionId().equals(candidate.projectionId())
                    && existing.fieldName().equals(candidate.fieldName());
            if (policy.suppressDuplicateSnippets() && existing.text().equals(candidate.text())) {
                diagnostics.add(new SnippetDiagnostic(
                        SnippetDiagnosticCode.DUPLICATE_SNIPPET_SUPPRESSED,
                        candidate.fieldName()));
                return false;
            }
            if (policy.mergeNearbyMatches() && sameSource && overlaps(existing, candidate)) {
                diagnostics.add(new SnippetDiagnostic(
                        SnippetDiagnosticCode.OVERLAPPING_SNIPPET_SUPPRESSED,
                        candidate.fieldName()));
                return false;
            }
        }
        return true;
    }

    private static Description selectDescription(final SnippetPolicy policy, final ArrayList<FieldSource> fields) {
        for (final FieldSource field : fields) {
            final String descriptionText = firstNonBlankSpan(field.text(), policy.maxDescriptionCharacters());
            if (!descriptionText.isEmpty()) {
                return new Description(
                        field.descriptor().projectionId(),
                        field.field().name(),
                        descriptionText,
                        field.disclosureMode());
            }
        }
        return null;
    }

    private static SnippetResult finalResult(
            final SnippetRequest request,
            final ArrayList<Snippet> snippets,
            final ArrayList<Description> descriptions,
            final ArrayList<SnippetDiagnostic> diagnostics) {
        if (!snippets.isEmpty() && !descriptions.isEmpty()) {
            return result(SnippetStatus.SNIPPETS_AND_DESCRIPTION_AVAILABLE, SnippetReason.MATCHED_SELECTED_TOKEN,
                    snippets, descriptions, diagnostics);
        }
        if (!snippets.isEmpty()) {
            return result(SnippetStatus.SNIPPETS_AVAILABLE, SnippetReason.MATCHED_SELECTED_TOKEN, snippets,
                    descriptions, diagnostics);
        }
        if (!descriptions.isEmpty()) {
            final SnippetReason reason = request.selectedTokens().isEmpty()
                    ? SnippetReason.DESCRIPTION_REQUESTED
                    : SnippetReason.DESCRIPTION_FALLBACK;
            return result(SnippetStatus.DESCRIPTION_AVAILABLE, reason, snippets, descriptions, diagnostics);
        }
        if (request.selectedTokens().isEmpty()) {
            return result(SnippetStatus.NO_SNIPPET_AVAILABLE, SnippetReason.NO_SELECTED_TOKENS, snippets,
                    descriptions, diagnostics);
        }
        return result(SnippetStatus.NO_MATCH, SnippetReason.NO_TOKEN_MATCH, snippets, descriptions, diagnostics);
    }

    private static SnippetResult result(
            final SnippetStatus status,
            final SnippetReason reason,
            final List<Snippet> snippets,
            final List<Description> descriptions,
            final List<SnippetDiagnostic> diagnostics) {
        return new SnippetResult(status, reason, snippets, descriptions, diagnostics);
    }

    private static boolean isTextField(final ProjectionFieldKind kind) {
        return kind == ProjectionFieldKind.TEXT || kind == ProjectionFieldKind.METADATA_TEXT;
    }

    private static boolean isSafeDisclosure(final DisclosureClassification disclosure) {
        return disclosure == DisclosureClassification.SAFE_DISPLAY
                || disclosure == DisclosureClassification.REDACTED_SUMMARY;
    }

    private static SnippetDisclosureMode disclosureMode(final DisclosureClassification disclosure) {
        if (disclosure == DisclosureClassification.REDACTED_SUMMARY) {
            return SnippetDisclosureMode.REDACTED_PROJECTION_TEXT;
        }
        return SnippetDisclosureMode.SAFE_PROJECTION_TEXT;
    }

    private static int findMatch(final String text, final String token, final int start) {
        final int maxStart = text.length() - token.length();
        for (int index = start; index <= maxStart; index++) {
            if (text.regionMatches(true, index, token, 0, token.length())) {
                return index;
            }
        }
        return -1;
    }

    private static Window window(
            final String text,
            final int matchStart,
            final int matchEnd,
            final SnippetPolicy policy) {
        final int matchCodePoints = text.codePointCount(matchStart, matchEnd);
        if (matchCodePoints >= policy.maxSnippetCharacters()) {
            return new Window(matchStart, moveForward(text, matchStart, policy.maxSnippetCharacters()));
        }
        final int available = policy.maxSnippetCharacters() - matchCodePoints;
        final int before = Math.min(policy.contextCharactersBefore(), available / 2);
        final int after = Math.min(policy.contextCharactersAfter(), available - before);
        final int start = moveBackward(text, matchStart, before);
        final int end = moveForward(text, matchEnd, after);
        return new Window(start, end);
    }

    private static int moveBackward(final String text, final int offset, final int codePointCount) {
        int index = offset;
        for (int count = 0; count < codePointCount && index > 0; count++) {
            index = text.offsetByCodePoints(index, -1);
        }
        return index;
    }

    private static int moveForward(final String text, final int offset, final int codePointCount) {
        int index = offset;
        for (int count = 0; count < codePointCount && index < text.length(); count++) {
            index = text.offsetByCodePoints(index, 1);
        }
        return index;
    }

    private static String trimToCodePoints(final String text, final int maxCodePoints) {
        if (text.codePointCount(0, text.length()) <= maxCodePoints) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }

    private static String firstNonBlankSpan(final String text, final int maxCodePoints) {
        int start = 0;
        while (start < text.length() && Character.isWhitespace(text.codePointAt(start))) {
            start = text.offsetByCodePoints(start, 1);
        }
        if (start == text.length()) {
            return "";
        }
        final int end = moveForward(text, start, maxCodePoints);
        return text.substring(start, end).trim();
    }

    private static boolean overlaps(final Snippet first, final Snippet second) {
        return first.startOffset() < second.endOffset() && second.startOffset() < first.endOffset();
    }

    private static boolean hasProjectionUnavailableDiagnostic(final ArrayList<SnippetDiagnostic> diagnostics) {
        for (final SnippetDiagnostic diagnostic : diagnostics) {
            if (diagnostic.code() == SnippetDiagnosticCode.PROJECTION_STATUS_UNAVAILABLE
                    || diagnostic.code() == SnippetDiagnosticCode.COMPATIBILITY_MISMATCH) {
                return true;
            }
        }
        return false;
    }

    private static SnippetReason projectionUnavailableReason(final ArrayList<SnippetDiagnostic> diagnostics) {
        for (final SnippetDiagnostic diagnostic : diagnostics) {
            if (diagnostic.code() == SnippetDiagnosticCode.COMPATIBILITY_MISMATCH) {
                return SnippetReason.PROJECTION_COMPATIBILITY_MISMATCH;
            }
        }
        return SnippetReason.PROJECTION_NOT_DISCLOSABLE;
    }

    private record FieldSource(
            ProjectionDescriptor descriptor,
            ProjectionField field,
            String text,
            SnippetDisclosureMode disclosureMode) {
    }

    private record Window(
            int start,
            int end) {
    }
}
