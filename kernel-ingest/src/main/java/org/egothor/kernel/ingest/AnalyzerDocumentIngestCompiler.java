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

package org.egothor.kernel.ingest;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.analysis.AnalyzerWorkspace;
import org.egothor.kernel.api.analysis.AnalyzedTermKind;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHashFunction;

/**
 * Package-internal G3 bridge from compiled analyzer output to existing ingest evidence.
 */
final class AnalyzerDocumentIngestCompiler implements WeightedTokenSink {

    private final AnalyzerIngestRoute[] routes;
    private final AnalyzerWorkspace[] analyzerWorkspaces;
    private final boolean[] retainCanonicalEvidence;
    private final boolean[] positionalEvidenceRequired;
    private final TermHashFunction hashFunction;
    private final IngestProfile profile;
    private final IngestWorkspace workspace;
    private final PreparedDocumentBuilder activeBuilder;

    private boolean compilationActive;
    private int activeRouteIndex;
    private int basePosition;
    private int emittedTerms;
    private int acceptedPositions;
    private int consumedPositions;
    private int previousPosition;

    AnalyzerDocumentIngestCompiler(
            final List<AnalyzerIngestRoute> routes,
            final TermHashFunction hashFunction,
            final IngestProfile profile) {
        Objects.requireNonNull(routes, "routes");
        if (routes.isEmpty()) {
            throw new IllegalArgumentException("routes must not be empty.");
        }
        this.routes = new AnalyzerIngestRoute[routes.size()];
        this.analyzerWorkspaces = new AnalyzerWorkspace[routes.size()];
        this.retainCanonicalEvidence = new boolean[routes.size()];
        this.positionalEvidenceRequired = new boolean[routes.size()];
        for (int index = 0; index < routes.size(); index++) {
            final AnalyzerIngestRoute route = Objects.requireNonNull(routes.get(index), "routes[" + index + "]");
            this.routes[index] = route;
            this.analyzerWorkspaces[index] = route.analyzerPlan().newWorkspace();
            this.retainCanonicalEvidence[index] =
                    route.retentionMode() == AnalyzerIngestRetentionMode.HASH_AND_CANONICAL_EVIDENCE;
            this.positionalEvidenceRequired[index] = route.positionalEvidenceRequired();
        }
        this.hashFunction = Objects.requireNonNull(hashFunction, "hashFunction");
        this.profile = Objects.requireNonNull(profile, "profile");
        this.workspace = new IngestWorkspace(profile);
        this.activeBuilder = this.workspace.builder;
        this.activeRouteIndex = -1;
    }

    PreparedIngestDocument compile(final DocumentInput document) {
        Objects.requireNonNull(document, "document");
        this.workspace.resetForDocument();
        this.compilationActive = true;
        try {
            final List<DocumentField> fields = document.fields();
            final int fieldCount = fields.size();
            for (int fieldIndex = 0; fieldIndex < fieldCount; fieldIndex++) {
                final DocumentField field = fields.get(fieldIndex);
                byte[] fieldValue = null;
                for (int routeIndex = 0; routeIndex < this.routes.length; routeIndex++) {
                    final AnalyzerIngestRoute route = this.routes[routeIndex];
                    if (!route.sourceFieldName().equals(field.fieldName())) {
                        continue;
                    }
                    if (fieldValue == null) {
                        fieldValue = field.value();
                    }
                    process(fieldValue, routeIndex);
                }
            }
            for (int index = 0; index < this.workspace.fields.count(); index++) {
                this.activeBuilder.addLength(this.workspace.fields.idAt(index), this.workspace.fields.lengthAt(index));
            }
            return this.activeBuilder.build(
                    document.externalId(),
                    document.hasDocumentKey() ? document.documentKey() : null,
                    document.hasMetadata() ? document.metadata() : null);
        } finally {
            this.compilationActive = false;
            this.activeRouteIndex = -1;
        }
    }

    @Override
    public void emit(
            final int fieldId,
            final AnalyzerId analyzerId,
            final int position,
            final int positionLength,
            final byte[] canonicalNormalizedTermBytes,
            final int offset,
            final int length,
            final AnalyzedTermKind termKind,
            final TokenZoneKind zoneKind,
            final float effectiveWeight,
            final int sourceTokenOrdinal,
            final int alternativeIndex,
            final int alternativeCount) {
        Objects.requireNonNull(analyzerId, "analyzerId");
        Objects.requireNonNull(canonicalNormalizedTermBytes, "canonicalNormalizedTermBytes");
        Objects.requireNonNull(termKind, "termKind");
        Objects.requireNonNull(zoneKind, "zoneKind");
        if (!this.compilationActive || this.activeRouteIndex < 0) {
            throw new IllegalStateException("No active analyzer document compilation is in progress.");
        }
        final AnalyzerIngestRoute route = this.routes[this.activeRouteIndex];
        if (fieldId != route.targetFieldId()) {
            throw new IllegalArgumentException("Analyzer output field id does not match the active ingest route.");
        }
        if (!analyzerId.equals(route.analyzerId())) {
            throw new IllegalArgumentException("Analyzer output identity does not match the active ingest route.");
        }
        if (position < 0 || positionLength <= 0 || sourceTokenOrdinal < 0 || alternativeIndex < 0
                || alternativeCount <= 0 || alternativeIndex >= alternativeCount) {
            throw new IllegalArgumentException("Analyzer output contains invalid positional or alternative metadata.");
        }
        if (this.positionalEvidenceRequired[this.activeRouteIndex]) {
            route.requireSupportedPositionLength(positionLength);
        }
        if (!Float.isFinite(effectiveWeight) || effectiveWeight <= 0.0f) {
            throw new IllegalArgumentException("Analyzer output weight must be finite and positive.");
        }
        if (offset < 0 || length <= 0 || offset > canonicalNormalizedTermBytes.length - length) {
            throw new IndexOutOfBoundsException("Analyzer canonical byte slice is outside the supplied byte array.");
        }
        this.hashFunction.hashInto(
                analyzerId,
                canonicalNormalizedTermBytes,
                offset,
                length,
                this.workspace.hashScratch);
        final boolean added = this.activeBuilder.add(
                fieldId,
                Math.addExact(this.basePosition, position),
                positionLength,
                this.workspace.hashScratch[0],
                this.workspace.hashScratch[1],
                variantKind(termKind),
                sourceTokenOrdinal,
                alternativeIndex,
                alternativeCount,
                evidenceWeight(effectiveWeight),
                WeightSemantics.RELATIVE_PREFERENCE.ordinal());
        if (this.retainCanonicalEvidence[this.activeRouteIndex]) {
            this.activeBuilder.addCanonicalTermEvidence(
                    fieldId,
                    analyzerId,
                    this.workspace.hashScratch[0],
                    this.workspace.hashScratch[1],
                    canonicalNormalizedTermBytes,
                    offset,
                    length);
        }
        if (added) {
            this.emittedTerms++;
        }
        final int coveredPositions = Math.addExact(position, positionLength);
        if (coveredPositions > this.consumedPositions) {
            this.consumedPositions = coveredPositions;
        }
        if (position < this.previousPosition) {
            throw new IllegalArgumentException("Analyzer output positions must be monotonically non-decreasing.");
        }
        if (added && position != this.previousPosition) {
            this.acceptedPositions++;
            this.previousPosition = position;
        }
    }

    private void process(
            final byte[] value,
            final int routeIndex) {
        final AnalyzerIngestRoute route = this.routes[routeIndex];
        this.workspace.fields.begin(route.targetFieldId(), route.fieldBoundaryGap());
        this.activeRouteIndex = routeIndex;
        this.basePosition = this.workspace.fields.position(route.targetFieldId());
        this.emittedTerms = 0;
        this.acceptedPositions = 0;
        this.consumedPositions = 0;
        this.previousPosition = -1;
        final int consumedSourcePositions = route.analyzerPlan().analyzeToSink(
                route.targetFieldId(),
                value,
                0,
                value.length,
                route.zoneKind(),
                route.effectiveWeight(),
                this.analyzerWorkspaces[routeIndex],
                this);
        if (consumedSourcePositions < this.consumedPositions) {
            throw new IllegalArgumentException(
                    "Analyzer consumed-position count must cover every emitted token position.");
        }
        this.workspace.fields.analyzed(
                route.targetFieldId(),
                this.profile.fieldLengthPolicy(),
                consumedSourcePositions,
                this.acceptedPositions,
                this.emittedTerms);
        this.activeRouteIndex = -1;
    }

    private int evidenceWeight(final float effectiveWeight) {
        final float scaled = effectiveWeight * (float) this.profile.maxEvidenceWeight();
        final int rounded = Math.round(scaled);
        if (rounded <= 0) {
            return 1;
        }
        return Math.min(rounded, this.profile.maxEvidenceWeight());
    }

    private static int variantKind(final AnalyzedTermKind termKind) {
        return switch (termKind) {
            case ORIGINAL -> LexicalVariantKind.PRIMARY.ordinal();
            case STEM -> LexicalVariantKind.STEM_CANDIDATE.ordinal();
            case SYNTHETIC -> LexicalVariantKind.DERIVED_FORM.ordinal();
        };
    }
}
