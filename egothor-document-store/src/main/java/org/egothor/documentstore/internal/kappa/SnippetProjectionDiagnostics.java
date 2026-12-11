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
 * Package-internal safe diagnostics for snippet and projection interpretation.
 *
 * <p>The summaries contain only closed states and aggregate counts. They do not retain or expose
 * snippet text, projection text, selected-token text, metadata values, source keys, URLs, parser
 * diagnostics, payload bytes, paths, fingerprints, route claims, authorization-completeness claims,
 * or audit-completeness claims.</p>
 */
final class SnippetProjectionDiagnostics {

    private SnippetProjectionDiagnostics() {
        throw new AssertionError("No instances of SnippetProjectionDiagnostics are allowed.");
    }

    static PostureSummary postureSummary() {
        return new PostureSummary(
                PostureState.PRESENT,
                PostureState.PACKAGE_INTERNAL,
                PostureState.ROUTE_NOT_EXPOSED,
                PostureState.REQUIRED_IF_ROUTE_VISIBLE,
                PostureState.REQUIRED_IF_ROUTE_VISIBLE,
                PostureState.NOT_USED,
                PostureState.NOT_USED,
                PostureState.DISCLOSURE_MATERIAL,
                PostureState.REDACTED_NOT_EMITTED,
                PostureState.NOT_APPLICABLE);
    }

    static ResultSummary summarize(final SnippetRequest request, final SnippetResult result) {
        final SnippetRequest checkedRequest = Objects.requireNonNull(request, "request");
        final SnippetResult checkedResult = Objects.requireNonNull(result, "result");
        return new ResultSummary(
                checkedResult.status(),
                checkedResult.reason(),
                projectionState(checkedRequest, checkedResult),
                tokenState(checkedRequest),
                resultState(checkedResult),
                PostureState.NOT_USED,
                PostureState.NOT_USED,
                PostureState.REDACTED_NOT_EMITTED,
                checkedRequest.projections().size(),
                countProjectionFields(checkedRequest),
                checkedRequest.selectedTokens().size(),
                checkedResult.snippets().size(),
                checkedResult.descriptions().size(),
                checkedResult.diagnostics().size(),
                hasDiagnostic(checkedResult, SnippetDiagnosticCode.BOUND_REACHED)
                        ? SummaryState.TRUNCATED
                        : SummaryState.NOT_APPLICABLE);
    }

    private static ProjectionState projectionState(
            final SnippetRequest request,
            final SnippetResult result) {
        if (request.projections().isEmpty()) {
            return ProjectionState.PROJECTION_ABSENT;
        }
        if (result.reason() == SnippetReason.PROJECTION_COMPATIBILITY_MISMATCH) {
            return ProjectionState.PROJECTION_COMPATIBILITY_MISMATCH;
        }
        if (result.reason() == SnippetReason.PROJECTION_NOT_DISCLOSABLE) {
            return ProjectionState.PROJECTION_NOT_DISCLOSABLE;
        }
        if (!hasProjectionField(request)) {
            return ProjectionState.PROJECTION_EMPTY;
        }
        if (result.status() == SnippetStatus.NO_TEXT_MATERIAL) {
            return ProjectionState.NO_SAFE_PROJECTION_MATERIAL;
        }
        return ProjectionState.PROJECTION_AVAILABLE;
    }

    private static TokenState tokenState(final SnippetRequest request) {
        return request.selectedTokens().isEmpty() ? TokenState.TOKENS_EMPTY : TokenState.TOKENS_SUPPLIED;
    }

    private static SnippetOutputState resultState(final SnippetResult result) {
        if (!result.snippets().isEmpty()) {
            return SnippetOutputState.SNIPPET_AVAILABLE;
        }
        if (!result.descriptions().isEmpty()) {
            return SnippetOutputState.DESCRIPTION_AVAILABLE;
        }
        return SnippetOutputState.SNIPPET_UNAVAILABLE;
    }

    private static boolean hasProjectionField(final SnippetRequest request) {
        for (final ProjectionRecord projection : request.projections()) {
            if (!projection.fields().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static int countProjectionFields(final SnippetRequest request) {
        int count = 0;
        for (final ProjectionRecord projection : request.projections()) {
            count = Math.addExact(count, projection.fields().size());
        }
        return count;
    }

    private static boolean hasDiagnostic(final SnippetResult result, final SnippetDiagnosticCode code) {
        for (final SnippetDiagnostic diagnostic : result.diagnostics()) {
            if (diagnostic.code() == code) {
                return true;
            }
        }
        return false;
    }

    enum PostureState {
        PRESENT,
        PACKAGE_INTERNAL,
        ROUTE_NOT_EXPOSED,
        REQUIRED_IF_ROUTE_VISIBLE,
        NOT_USED,
        DISCLOSURE_MATERIAL,
        REDACTED_NOT_EMITTED,
        NOT_APPLICABLE
    }

    enum ProjectionState {
        PROJECTION_AVAILABLE,
        PROJECTION_ABSENT,
        PROJECTION_EMPTY,
        PROJECTION_NOT_DISCLOSABLE,
        PROJECTION_COMPATIBILITY_MISMATCH,
        NO_SAFE_PROJECTION_MATERIAL
    }

    enum TokenState {
        TOKENS_EMPTY,
        TOKENS_SUPPLIED
    }

    enum SnippetOutputState {
        SNIPPET_AVAILABLE,
        DESCRIPTION_AVAILABLE,
        SNIPPET_UNAVAILABLE
    }

    enum SummaryState {
        TRUNCATED,
        NOT_APPLICABLE
    }

    record PostureSummary(
            PostureState snippetSelector,
            PostureState diagnosticBoundary,
            PostureState routeVisibility,
            PostureState authorization,
            PostureState strictAudit,
            PostureState rawPayloadRead,
            PostureState parserInvocation,
            PostureState projectionMaterial,
            PostureState diagnosticMaterial,
            PostureState supportBundleArchive) {

        PostureSummary {
            snippetSelector = requireState(snippetSelector, "snippetSelector");
            diagnosticBoundary = requireState(diagnosticBoundary, "diagnosticBoundary");
            routeVisibility = requireState(routeVisibility, "routeVisibility");
            authorization = requireState(authorization, "authorization");
            strictAudit = requireState(strictAudit, "strictAudit");
            rawPayloadRead = requireState(rawPayloadRead, "rawPayloadRead");
            parserInvocation = requireState(parserInvocation, "parserInvocation");
            projectionMaterial = requireState(projectionMaterial, "projectionMaterial");
            diagnosticMaterial = requireState(diagnosticMaterial, "diagnosticMaterial");
            supportBundleArchive = requireState(supportBundleArchive, "supportBundleArchive");
        }

        String safeSummary() {
            return "snippetProjectionPosture{"
                    + "snippetSelector=" + this.snippetSelector
                    + ", diagnosticBoundary=" + this.diagnosticBoundary
                    + ", routeVisibility=" + this.routeVisibility
                    + ", authorization=" + this.authorization
                    + ", strictAudit=" + this.strictAudit
                    + ", rawPayloadRead=" + this.rawPayloadRead
                    + ", parserInvocation=" + this.parserInvocation
                    + ", projectionMaterial=" + this.projectionMaterial
                    + ", diagnosticMaterial=" + this.diagnosticMaterial
                    + ", supportBundleArchive=" + this.supportBundleArchive
                    + '}';
        }
    }

    record ResultSummary(
            SnippetStatus status,
            SnippetReason reason,
            ProjectionState projectionState,
            TokenState tokenState,
            SnippetOutputState outputState,
            PostureState rawPayloadRead,
            PostureState parserInvocation,
            PostureState diagnosticMaterial,
            int projectionRecordCount,
            int projectionFieldCount,
            int selectedTokenCount,
            int emittedSnippetCount,
            int emittedDescriptionCount,
            int diagnosticCount,
            SummaryState summaryState) {

        ResultSummary {
            status = Objects.requireNonNull(status, "status");
            reason = Objects.requireNonNull(reason, "reason");
            projectionState = requireState(projectionState, "projectionState");
            tokenState = requireState(tokenState, "tokenState");
            outputState = requireState(outputState, "outputState");
            rawPayloadRead = requireState(rawPayloadRead, "rawPayloadRead");
            parserInvocation = requireState(parserInvocation, "parserInvocation");
            diagnosticMaterial = requireState(diagnosticMaterial, "diagnosticMaterial");
            projectionRecordCount = requireNonNegative(projectionRecordCount, "projectionRecordCount");
            projectionFieldCount = requireNonNegative(projectionFieldCount, "projectionFieldCount");
            selectedTokenCount = requireNonNegative(selectedTokenCount, "selectedTokenCount");
            emittedSnippetCount = requireNonNegative(emittedSnippetCount, "emittedSnippetCount");
            emittedDescriptionCount = requireNonNegative(emittedDescriptionCount, "emittedDescriptionCount");
            diagnosticCount = requireNonNegative(diagnosticCount, "diagnosticCount");
            summaryState = requireState(summaryState, "summaryState");
        }

        String safeSummary() {
            return "snippetProjectionResult{"
                    + "status=" + this.status
                    + ", reason=" + this.reason
                    + ", projectionState=" + this.projectionState
                    + ", tokenState=" + this.tokenState
                    + ", outputState=" + this.outputState
                    + ", rawPayloadRead=" + this.rawPayloadRead
                    + ", parserInvocation=" + this.parserInvocation
                    + ", diagnosticMaterial=" + this.diagnosticMaterial
                    + ", projectionRecordCount=" + this.projectionRecordCount
                    + ", projectionFieldCount=" + this.projectionFieldCount
                    + ", selectedTokenCount=" + this.selectedTokenCount
                    + ", emittedSnippetCount=" + this.emittedSnippetCount
                    + ", emittedDescriptionCount=" + this.emittedDescriptionCount
                    + ", diagnosticCount=" + this.diagnosticCount
                    + ", summaryState=" + this.summaryState
                    + '}';
        }
    }

    private static PostureState requireState(final PostureState state, final String name) {
        return Objects.requireNonNull(state, name);
    }

    private static ProjectionState requireState(final ProjectionState state, final String name) {
        return Objects.requireNonNull(state, name);
    }

    private static TokenState requireState(final TokenState state, final String name) {
        return Objects.requireNonNull(state, name);
    }

    private static SnippetOutputState requireState(final SnippetOutputState state, final String name) {
        return Objects.requireNonNull(state, name);
    }

    private static SummaryState requireState(final SummaryState state, final String name) {
        return Objects.requireNonNull(state, name);
    }

    private static int requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative.");
        }
        return value;
    }
}
