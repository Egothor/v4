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

package org.egothor.kernel.resident;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.manifest.BarrelDescriptor;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.storage.BarrelFileSet;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyCandidateFilter;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;
import org.egothor.kernel.resident.internal.persistence.ResidentPersistentLocalLexiconBinding;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReaderFactory;
import org.egothor.kernel.resident.internal.posting.ResidentScoringStatistics;
import org.egothor.kernel.ingest.ResidentBarrel;

/**
 * Immutable bridge between a barrel payload and its persistent publication metadata.
 *
 * <p>Instances own the posting index snapshot for one barrel and are created either from a freshly
 * built ingest barrel or from reopened persistent barrel artifacts. The type is immutable and safe for
 * concurrent read access.</p>
 */
final class ResidentIndexedBarrel {

    private final long barrelId;
    private final long barrelGeneration;
    private final ResidentBarrel barrel;
    private final ResidentEncodedPostingIndex postingIndex;
    private final PostingDirectory postingDirectory;
    private final int maxDoc;
    private final BarrelFileSet fileSet;
    private final ResidentDocumentKeyLookupIndex documentKeyLookupIndex;
    private final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter;
    private final boolean documentKeyCandidateFilterRejected;
    private final ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding;
    private final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory;
    private final ResidentScoringStatistics scoringStatistics;
    private final ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics positionalEvidenceDiagnostics;

    /**
     * Creates an indexed barrel wrapping an ingest-only barrel and deriving its own path set.
     *
     * @param barrelId persistent barrel identifier
     * @param barrelGeneration generation embedded in manifest entries
     * @param barrel source ingest barrel that owns decoded posting data
     */
    ResidentIndexedBarrel(final long barrelId, final long barrelGeneration, final ResidentBarrel barrel) {
        this(barrelId, barrelGeneration, barrel, null);
    }

    /**
     * Creates an indexed barrel wrapping an ingest-only barrel and selecting positional evidence
     * from a schema snapshot when one is supplied.
     *
     * @param barrelId persistent barrel identifier
     * @param barrelGeneration generation embedded in manifest entries
     * @param barrel source ingest barrel that owns decoded posting data
     * @param schemaSnapshot schema snapshot used to select positional-capable fields, or
     *        {@code null} for the legacy non-positional resident reader path
     */
    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentBarrel barrel,
            final SchemaSnapshot schemaSnapshot) {
        this(barrelId, barrelGeneration, buildContext(barrel, schemaSnapshot));
    }

    private ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final BuildContext context) {
        this(
                barrelId,
                barrelGeneration,
                context.barrel(),
                context.postingIndex(),
                context.maxDoc(),
                new BarrelFileSet(List.of(Path.of(
                        "resident",
                        "barrels",
                        "barrel-" + barrelId + "-generation-" + barrelGeneration))),
                null,
                null,
                false,
                null,
                null,
                context.scoringStatistics(),
                ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics.none());
    }

    private static BuildContext buildContext(final ResidentBarrel barrel, final SchemaSnapshot schemaSnapshot) {
        final ResidentBarrel requiredBarrel = Objects.requireNonNull(barrel, "barrel");
        final ResidentEncodedPostingIndex postingIndex = buildPostingIndex(requiredBarrel, schemaSnapshot);
        return new BuildContext(
                requiredBarrel,
                postingIndex,
                requiredBarrel.localDocumentCount(),
                scoringStatistics(requiredBarrel.localDocumentCount(), postingIndex, schemaSnapshot));
    }

    private static ResidentEncodedPostingIndex buildPostingIndex(
            final ResidentBarrel barrel,
            final SchemaSnapshot schemaSnapshot) {
        if (schemaSnapshot == null) {
            return ResidentEncodedPostingIndex.build(barrel);
        }
        return ResidentEncodedPostingIndex.build(barrel, schemaSnapshot);
    }

    private static ResidentScoringStatistics scoringStatistics(
            final int maxDoc,
            final ResidentEncodedPostingIndex postingIndex,
            final SchemaSnapshot schemaSnapshot) {
        if (schemaSnapshot == null) {
            return ResidentScoringStatistics.unavailable(maxDoc);
        }
        return ResidentScoringStatistics.fromSchema(maxDoc, postingIndex, schemaSnapshot);
    }

    private record BuildContext(
            ResidentBarrel barrel,
            ResidentEncodedPostingIndex postingIndex,
            int maxDoc,
            ResidentScoringStatistics scoringStatistics) {
    }

    /**
     * Creates an indexed barrel for reopened persistent barrel data.
     *
     * @param barrelId barrel identity from the manifest
     * @param barrelGeneration barrel generation identifier
     * @param postingIndex prebuilt posting index snapshot
     * @param maxDoc stable local document count
     * @param fileSet persisted file set describing this barrel payload
     */
    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet) {
        this(
                barrelId,
                barrelGeneration,
                null,
                postingIndex,
                maxDoc,
                fileSet,
                null,
                null,
                false,
                null,
                null,
                ResidentScoringStatistics.unavailable(maxDoc),
                ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics.none());
    }

    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex) {
        this(
                barrelId,
                barrelGeneration,
                null,
                postingIndex,
                maxDoc,
                fileSet,
                documentKeyLookupIndex,
                null,
                false,
                null,
                null,
                ResidentScoringStatistics.unavailable(maxDoc),
                ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics.none());
    }

    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
            final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter) {
        this(
                barrelId,
                barrelGeneration,
                postingIndex,
                maxDoc,
                fileSet,
                documentKeyLookupIndex,
                documentKeyCandidateFilter,
                null);
    }

    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
            final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter,
            final ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding) {
        this(
                barrelId,
                barrelGeneration,
                postingIndex,
                maxDoc,
                fileSet,
                documentKeyLookupIndex,
                documentKeyCandidateFilter,
                persistentLocalLexiconBinding,
                null,
                (SchemaSnapshot) null);
    }

    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
            final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter,
            final ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding,
            final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory,
            final SchemaSnapshot schemaSnapshot) {
        this(
                barrelId,
                barrelGeneration,
                postingIndex,
                maxDoc,
                fileSet,
                documentKeyLookupIndex,
                documentKeyCandidateFilter,
                persistentLocalLexiconBinding,
                externalPositionRecordReaderFactory,
                schemaSnapshot,
                ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics.none());
    }

    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
            final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter,
            final ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding,
            final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory,
            final SchemaSnapshot schemaSnapshot,
            final ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics positionalEvidenceDiagnostics) {
        this(
                barrelId,
                barrelGeneration,
                null,
                postingIndex,
                maxDoc,
                fileSet,
                documentKeyLookupIndex,
                documentKeyCandidateFilter,
                false,
                persistentLocalLexiconBinding,
                externalPositionRecordReaderFactory,
                scoringStatistics(maxDoc, postingIndex, schemaSnapshot),
                positionalEvidenceDiagnostics);
    }

    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
            final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter,
            final ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding,
            final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory) {
        this(
                barrelId,
                barrelGeneration,
                postingIndex,
                maxDoc,
                fileSet,
                documentKeyLookupIndex,
                documentKeyCandidateFilter,
                persistentLocalLexiconBinding,
                externalPositionRecordReaderFactory,
                ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics.none());
    }

    ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
            final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter,
            final ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding,
            final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory,
            final ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics positionalEvidenceDiagnostics) {
        this(
                barrelId,
                barrelGeneration,
                null,
                postingIndex,
                maxDoc,
                fileSet,
                documentKeyLookupIndex,
                documentKeyCandidateFilter,
                false,
                persistentLocalLexiconBinding,
                externalPositionRecordReaderFactory,
                ResidentScoringStatistics.unavailable(maxDoc),
                positionalEvidenceDiagnostics);
    }

    /**
     * Internal canonical constructor used by both ingest and reopened persistent paths.
     *
     * @param barrelId barrel identifier
     * @param barrelGeneration barrel generation from manifest metadata
     * @param barrel ingest barrel, or {@code null} for reopened persistent data
     * @param postingIndex validated posting index for this barrel
     * @param maxDoc maximum local document id plus one
     * @param fileSet barrel file set used for future publication and reopen paths
     */
    private ResidentIndexedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentBarrel barrel,
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final BarrelFileSet fileSet,
            final ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
            final ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter,
            final boolean documentKeyCandidateFilterRejected,
            final ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding,
            final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory,
            final ResidentScoringStatistics scoringStatistics,
            final ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics positionalEvidenceDiagnostics) {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (barrelGeneration < 0L) {
            throw new IllegalArgumentException("barrelGeneration must be non-negative: " + barrelGeneration);
        }
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.barrelId = barrelId;
        this.barrelGeneration = barrelGeneration;
        this.barrel = barrel;
        this.postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        if (this.postingIndex.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("postingIndex maxDoc must match indexed barrel maxDoc.");
        }
        this.postingIndex.validateDocumentMaterialization();
        this.postingDirectory = this.postingIndex.postingDirectory();
        this.maxDoc = maxDoc;
        this.fileSet = Objects.requireNonNull(fileSet, "fileSet");
        this.documentKeyLookupIndex = documentKeyLookupIndex;
        this.documentKeyCandidateFilter = documentKeyCandidateFilter;
        this.documentKeyCandidateFilterRejected = documentKeyCandidateFilterRejected;
        this.persistentLocalLexiconBinding = persistentLocalLexiconBinding;
        this.scoringStatistics = Objects.requireNonNull(scoringStatistics, "scoringStatistics")
                .withBarrelIdentity(barrelId, barrelGeneration);
        this.positionalEvidenceDiagnostics = Objects.requireNonNull(
                positionalEvidenceDiagnostics,
                "positionalEvidenceDiagnostics");
        if (this.scoringStatistics.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("scoringStatistics maxDoc must match indexed barrel maxDoc.");
        }
        if (externalPositionRecordReaderFactory != null && !this.postingIndex.hasExternalPositionReferences()) {
            throw new IllegalArgumentException(
                    "External position reader requires primary G5 position-reference evidence.");
        }
        this.externalPositionRecordReaderFactory = externalPositionRecordReaderFactory;
    }

    /**
     * Barrel identifier for stable ordering and descriptor consistency.
     *
     * @return barrel id
     */
    long barrelId() {
        return this.barrelId;
    }

    /**
     * Barrel generation captured during publication.
     *
     * @return barrel generation
     */
    long barrelGeneration() {
        return this.barrelGeneration;
    }

    /**
     * Returns underlying ingest barrel if retained in volatile mode.
     *
     * @return resident barrel
     * @throws IllegalStateException when operating on a reopened persistent-only barrel
     */
    ResidentBarrel barrel() {
        if (this.barrel == null) {
            throw new IllegalStateException("Reopened persistent barrels do not retain an ingest resident barrel.");
        }
        return this.barrel;
    }

    /**
     * Maximum local document count.
     *
     * @return maxDoc
     */
    int maxDoc() {
        return this.maxDoc;
    }

    /**
     * Posting index for query-time term lookups.
     *
     * @return posting index
     */
    ResidentEncodedPostingIndex postingIndex() {
        return this.postingIndex;
    }

    void closeOwnedResources() {
        this.postingIndex.closeOwnedResources();
    }

    void retainOwnedResources() {
        this.postingIndex.retainOwnedResources();
    }

    ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics positionalEvidenceDiagnostics() {
        return this.positionalEvidenceDiagnostics;
    }

    boolean hasPositionalEvidence() {
        return this.postingIndex.hasPositionalEvidence()
                || this.postingIndex.hasPersistentPositionReferences();
    }

    ResidentDocumentIdentityIndex identityIndex() {
        return this.postingIndex.identityIndex();
    }

    ResidentDocumentKeyLookupIndex documentKeyLookupIndex() {
        return this.documentKeyLookupIndex;
    }

    ResidentDocumentKeyCandidateFilter documentKeyCandidateFilter() {
        return this.documentKeyCandidateFilter;
    }

    boolean documentKeyCandidateFilterRejected() {
        return this.documentKeyCandidateFilterRejected;
    }

    ResidentIndexedBarrel withDocumentKeyCandidateFilter(
            final ResidentDocumentKeyCandidateFilter candidateFilter) {
        if (candidateFilter != null
                && (candidateFilter.barrelId() != this.barrelId
                || candidateFilter.barrelGeneration() != this.barrelGeneration
                || candidateFilter.maxDoc() != this.maxDoc)) {
            throw new IllegalArgumentException("Candidate filter owner metadata must match indexed barrel.");
        }
        return new ResidentIndexedBarrel(
                this.barrelId,
                this.barrelGeneration,
                this.barrel,
                this.postingIndex,
                this.maxDoc,
                this.fileSet,
                this.documentKeyLookupIndex,
                candidateFilter,
                false,
                this.persistentLocalLexiconBinding,
                this.externalPositionRecordReaderFactory,
                this.scoringStatistics,
                this.positionalEvidenceDiagnostics);
    }

    ResidentIndexedBarrel withRejectedDocumentKeyCandidateFilter() {
        return new ResidentIndexedBarrel(
                this.barrelId,
                this.barrelGeneration,
                this.barrel,
                this.postingIndex,
                this.maxDoc,
                this.fileSet,
                this.documentKeyLookupIndex,
                null,
                true,
                this.persistentLocalLexiconBinding,
                this.externalPositionRecordReaderFactory,
                this.scoringStatistics,
                this.positionalEvidenceDiagnostics);
    }

    ResidentPersistentLocalLexiconBinding persistentLocalLexiconBinding() {
        return this.persistentLocalLexiconBinding;
    }

    ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory() {
        return this.externalPositionRecordReaderFactory;
    }

    ResidentScoringStatistics scoringStatistics() {
        return this.scoringStatistics;
    }

    /**
     * Posting directory view for term existence and descriptor access.
     *
     * @return posting directory
     */
    PostingDirectory postingDirectory() {
        return this.postingDirectory;
    }

    /**
     * Builds a barrel descriptor for manifest publication.
     *
     * @param liveDocumentCount current live-doc count
     * @return descriptor with deleted count derived from maxDoc-liveDocumentCount
     */
    BarrelDescriptor descriptor(final int liveDocumentCount) {
        if (liveDocumentCount < 0 || liveDocumentCount > this.maxDoc) {
            throw new IllegalArgumentException("liveDocumentCount is outside the barrel document range.");
        }
        return new BarrelDescriptor(
                this.barrelId,
                this.barrelGeneration,
                liveDocumentCount,
                this.maxDoc - liveDocumentCount,
                this.fileSet);
    }
}
