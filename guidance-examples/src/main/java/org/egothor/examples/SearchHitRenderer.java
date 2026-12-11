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

package org.egothor.examples;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchQueryDiagnostic;

/**
 * Deterministic renderer for example search hit output.
 *
 * <p>Hit serialization in this module is intentionally educational: output tokens are safe and
 * stable for reuse in bug reports, but they are not part of any index persistence format.</p>
 */
final class SearchHitRenderer {

    private SearchHitRenderer() {
    }

    /**
     * Render the complete flow summary for a first-open + reopen exact-search command.
     *
     * @param out output stream.
     * @param commandName command token for prefixing stable anchors.
     * @param exampleId example identifier.
     * @param indexingPhase index-phase counters captured after commit.
     * @param searchPhase search result captured after reopen.
     * @param printDocumentKey whether to include public {@link DocumentKey} materialization.
     */
    static void renderExampleOutput(
            final PrintWriter out,
            final String commandName,
            final String exampleId,
            final PersistentExampleSupport.IndexingPhase indexingPhase,
            final PersistentExampleSupport.SearchPhase searchPhase,
            final boolean printDocumentKey) {
        renderExampleOutput(out, commandName, exampleId, indexingPhase, searchPhase, printDocumentKey, List.of());
    }

    /**
     * Render the complete flow summary with command-specific detail lines after the example id.
     *
     * @param out output stream.
     * @param commandName command token for prefixing stable anchors.
     * @param exampleId example identifier.
     * @param indexingPhase index-phase counters captured after commit.
     * @param searchPhase search result captured after reopen.
     * @param printDocumentKey whether to include public {@link DocumentKey} materialization.
     * @param detailLines stable command-specific key-value lines without command prefix.
     */
    static void renderExampleOutput(
            final PrintWriter out,
            final String commandName,
            final String exampleId,
            final PersistentExampleSupport.IndexingPhase indexingPhase,
            final PersistentExampleSupport.SearchPhase searchPhase,
            final boolean printDocumentKey,
            final List<String> detailLines) {
        renderExampleOutput(
                out,
                commandName,
                exampleId,
                indexingPhase,
                searchPhase,
                printDocumentKey,
                true,
                detailLines);
    }

    /**
     * Render the complete flow summary with command-specific detail lines and explicit materialization
     * controls.
     *
     * @param out output stream.
     * @param commandName command token for prefixing stable anchors.
     * @param exampleId example identifier.
     * @param indexingPhase index-phase counters captured after commit.
     * @param searchPhase search result captured after reopen.
     * @param printDocumentKey whether to include public {@link DocumentKey} materialization.
     * @param printMetadata whether to include public {@link DocumentMetadata} materialization.
     * @param detailLines stable command-specific key-value lines without command prefix.
     */
    static void renderExampleOutput(
            final PrintWriter out,
            final String commandName,
            final String exampleId,
            final PersistentExampleSupport.IndexingPhase indexingPhase,
            final PersistentExampleSupport.SearchPhase searchPhase,
            final boolean printDocumentKey,
            final boolean printMetadata,
            final List<String> detailLines) {
        out.println(commandName + ": example-id=" + exampleId);
        for (final String detailLine : detailLines) {
            out.println(commandName + ": " + detailLine);
        }
        out.println(commandName + ": phase=first-open");
        out.println(commandName + ": first-open-generation=" + indexingPhase.generation());
        out.println(commandName + ": first-open-added-documents=" + indexingPhase.addedDocuments());
        out.println(commandName + ": first-open-deleted-documents=" + indexingPhase.deletedDocuments());
        out.println(commandName + ": phase=reopen-open");
        out.println(commandName + ": reopen-generation=" + searchPhase.generation());
        out.println(commandName + ": query-term=" + searchPhase.queryTerm());
        out.println(commandName + ": exact-hits=" + searchPhase.result().totalHits());
            out.println(commandName + ": result-count=" + searchPhase.result().hits().size());
        renderSearchHits(out, commandName, searchPhase.result().hits(), printDocumentKey, printMetadata);
    }

    /**
     * Render a single search phase used by lifecycle commands where multiple probe terms are
     * executed through the same command flow.
     *
     * @param out output stream.
     * @param commandName command token for stable prefixes.
     * @param phaseLabel phase marker used by tests and docs.
     * @param searchPhase search result for one exact term.
     * @param printDocumentKey whether to print document key when the hit exposes one.
     */
    static void renderSearchPhaseOutput(
            final PrintWriter out,
            final String commandName,
            final String phaseLabel,
            final PersistentExampleSupport.SearchPhase searchPhase,
            final boolean printDocumentKey) {
        out.println(commandName + ": phase=" + phaseLabel);
        out.println(commandName + ": reopen-generation=" + searchPhase.generation());
        out.println(commandName + ": query-term=" + searchPhase.queryTerm());
        out.println(commandName + ": exact-hits=" + searchPhase.result().totalHits());
        out.println(commandName + ": result-count=" + searchPhase.result().hits().size());
        renderSearchHits(out, commandName, searchPhase.result().hits(), printDocumentKey, true);
    }

    /**
     * Render a GE5 search command flow using public query-family labels rather than exact-term
     * labels.
     *
     * @param out output stream.
     * @param commandName command token for stable prefixes.
     * @param exampleId example identifier.
     * @param fixtureSetId fixture-set identifier.
     * @param queryKind query family demonstrated by the command.
     * @param apiSurface concise public API summary.
     * @param scoringModel scoring model label, or {@code none}.
     * @param indexingPhase index-phase counters captured after commit.
     * @param searchPhase search result captured after reopen.
     */
    static void renderSearchExampleOutput(
            final PrintWriter out,
            final String commandName,
            final String exampleId,
            final String fixtureSetId,
            final String queryKind,
            final String apiSurface,
            final String scoringModel,
            final PersistentExampleSupport.IndexingPhase indexingPhase,
            final PersistentExampleSupport.SearchPhase searchPhase) {
        out.println(commandName + ": example-id=" + exampleId);
        out.println(commandName + ": fixture-set=" + fixtureSetId);
        out.println(commandName + ": query-kind=" + queryKind);
        out.println(commandName + ": public-api=" + apiSurface);
        out.println(commandName + ": scoring-model=" + scoringModel);
        out.println(commandName + ": output-status=demonstration-only-not-production-evidence");
        out.println(commandName + ": phase=first-open");
        out.println(commandName + ": first-open-generation=" + indexingPhase.generation());
        out.println(commandName + ": first-open-added-documents=" + indexingPhase.addedDocuments());
        out.println(commandName + ": first-open-deleted-documents=" + indexingPhase.deletedDocuments());
        out.println(commandName + ": phase=reopen-open");
        out.println(commandName + ": reopen-generation=" + searchPhase.generation());
        out.println(commandName + ": query-expression=" + searchPhase.queryTerm());
        out.println(commandName + ": total-hits=" + searchPhase.result().totalHits());
        out.println(commandName + ": result-count=" + searchPhase.result().hits().size());
        out.println(commandName + ": query-diagnostic-count="
                + searchPhase.result().diagnostics().queryDiagnostics().size());
        out.println(commandName + ": prefix-diagnostic-count="
                + searchPhase.result().diagnostics().prefixExpansions().size());
        renderSearchHits(out, commandName, searchPhase.result().hits(), true, true);
    }

    /**
     * Render a controlled failed-query diagnostic example.
     *
     * @param out output stream.
     * @param commandName command token for stable prefixes.
     * @param exampleId example identifier.
     * @param fixtureSetId fixture-set identifier.
     * @param apiSurface concise public API summary.
     * @param indexingPhase index-phase counters captured after commit.
     * @param failedQueryPhase public diagnostic summary captured after reopen.
     */
    static void renderFailedQueryOutput(
            final PrintWriter out,
            final String commandName,
            final String exampleId,
            final String fixtureSetId,
            final String apiSurface,
            final PersistentExampleSupport.IndexingPhase indexingPhase,
            final PersistentExampleSupport.FailedQueryPhase failedQueryPhase) {
        out.println(commandName + ": example-id=" + exampleId);
        out.println(commandName + ": fixture-set=" + fixtureSetId);
        out.println(commandName + ": query-kind=failed-query-diagnostics");
        out.println(commandName + ": public-api=" + apiSurface);
        out.println(commandName + ": output-status=demonstration-only-not-production-evidence");
        out.println(commandName + ": phase=first-open");
        out.println(commandName + ": first-open-generation=" + indexingPhase.generation());
        out.println(commandName + ": first-open-added-documents=" + indexingPhase.addedDocuments());
        out.println(commandName + ": first-open-deleted-documents=" + indexingPhase.deletedDocuments());
        out.println(commandName + ": phase=reopen-open");
        out.println(commandName + ": reopen-generation=" + failedQueryPhase.generation());
        out.println(commandName + ": query-expression=" + failedQueryPhase.queryExpression());
        out.println(commandName + ": failure-status=failed-closed");
        out.println(commandName + ": exception-class=" + failedQueryPhase.exceptionClassName());
        out.println(commandName + ": query-diagnostic-count="
                + failedQueryPhase.diagnostics().queryDiagnostics().size());
        out.println(commandName + ": prefix-diagnostic-count="
                + failedQueryPhase.diagnostics().prefixExpansions().size());
        final List<SearchQueryDiagnostic> queryDiagnostics = failedQueryPhase.diagnostics().queryDiagnostics();
        for (int index = 0; index < queryDiagnostics.size(); index++) {
            final SearchQueryDiagnostic diagnostic = queryDiagnostics.get(index);
            out.println(commandName + "-diagnostic[" + index + "]: code=" + diagnostic.code()
                    + ", severity=" + diagnostic.severity());
        }
    }

    /**
     * Emit stable hit lines in index order.
     *
     * <p>Hits are rendered with explicit fields only from public APIs. This method intentionally
     * avoids any serialization of raw source text to keep output concise and privacy-safe.</p>
     *
     * @param out output stream.
     * @param commandName command token for stable prefixes.
     * @param hits search result hits.
     * @param printDocumentKey whether to print a public key marker.
     * @param printMetadata whether to print public metadata markers.
     */
    private static void renderSearchHits(
            final PrintWriter out,
            final String commandName,
            final List<SearchHit> hits,
            final boolean printDocumentKey,
            final boolean printMetadata) {
        if (hits.isEmpty()) {
            out.println(commandName + ": no-hits");
            return;
        }
        for (int index = 0; index < hits.size(); index++) {
            out.println(formatHit(index, commandName, hits.get(index), printDocumentKey, printMetadata));
        }
    }

    private static String formatHit(
            final int index,
            final String commandName,
            final SearchHit hit,
            final boolean printDocumentKey,
            final boolean printMetadata) {
        final StringBuilder builder = new StringBuilder(128);
        builder.append(commandName)
                .append("-hit[")
                .append(index)
                .append("]: score=")
                .append(hit.score());
        if (printDocumentKey && hit.hasDocumentKey()) {
            builder.append(", key=").append(documentKeyToString(hit.documentKey()));
        }
        if (printMetadata && hit.hasMetadata()) {
            builder.append(", metadata-format=").append(hit.metadata().formatId());
            if (hit.metadata().formatId() == DocumentMetadata.FORMAT_UTF8) {
                builder.append(", metadata=").append(sanitizeMetadataText(hit.metadata().utf8Text()));
            } else {
                builder.append(", metadata-bytes=").append(hit.metadata().payloadLength());
            }
        }
        return builder.toString();
    }

    /**
     * Replace line breaks in metadata for deterministic one-line output.
     *
     * <p>The public API exposes UTF-8 text; this helper preserves content while keeping fixtures
     * copy-safe in shell logs and assertion messages.</p>
     *
     * @param metadata metadata text from public result APIs.
     * @return metadata text with normalized line endings.
     */
    private static String sanitizeMetadataText(final String metadata) {
        final String normalized = metadata.replace('\r', ' ');
        return normalized.replace('\n', ' ');
    }

    /**
     * Render public document key bytes as UTF-8 text.
     *
     * @param documentKey public document key.
     * @return stable textual key representation for deterministic debug output.
     */
    private static String documentKeyToString(final DocumentKey documentKey) {
        return new String(documentKey.copyNormalizedKeyBytes(), StandardCharsets.UTF_8);
    }
}
