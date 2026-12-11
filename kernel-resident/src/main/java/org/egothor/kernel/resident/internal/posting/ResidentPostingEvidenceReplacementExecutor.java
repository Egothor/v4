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

package org.egothor.kernel.resident.internal.posting;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;

/**
 * Internal bridge for executing posting-evidence replacement operations.
 *
 * <p>This class is public only for same-module callers in non-exported resident packages. It is
 * not part of the supported public API. The executor delegates to the package-private M5a
 * compaction and merge substrate while preserving a narrow boundary for the resident facade.</p>
 */
public final class ResidentPostingEvidenceReplacementExecutor {

    private ResidentPostingEvidenceReplacementExecutor() {
    }

    /**
     * Executes one-barrel compaction over already indexed posting evidence.
     *
     * @param postingIndex encoded posting index to compact
     * @param liveDocs liveDocs for the source barrel
     * @return replacement result, possibly without a replacement index when no live evidence
     *         remains
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Result compact(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs) {
        return compact(
                postingIndex,
                liveDocs,
                Objects.requireNonNull(postingIndex, "postingIndex").canonicalTermEvidence(),
                ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(postingIndex.canonicalTermEvidence()));
    }

    /**
     * Executes one-barrel compaction over already indexed posting evidence with explicit
     * canonical term evidence.
     *
     * @param postingIndex encoded posting index to compact
     * @param liveDocs liveDocs for the source barrel
     * @param canonicalTermEvidence source canonical term evidence, or empty evidence for exact-only
     *        sources
     * @return replacement result, possibly without a replacement index when no live evidence
     *         remains
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Result compact(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final ResidentCanonicalTermEvidence canonicalTermEvidence) {
        return compact(
                postingIndex,
                liveDocs,
                canonicalTermEvidence,
                ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(canonicalTermEvidence));
    }

    /**
     * Executes one-barrel compaction over already indexed posting evidence with explicit
     * canonical term evidence and requirement metadata.
     *
     * @param postingIndex encoded posting index to compact
     * @param liveDocs liveDocs for the source barrel
     * @param canonicalTermEvidence source canonical term evidence, or empty evidence for exact-only
     *        sources
     * @param canonicalTermEvidenceRequirement fields that require canonical evidence
     * @return replacement result, possibly without a replacement index when no live evidence
     *         remains
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Result compact(
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final ResidentCanonicalTermEvidence canonicalTermEvidence,
            final ResidentCanonicalTermEvidenceRequirement canonicalTermEvidenceRequirement) {
        validateCanonicalTermEvidence(
                Objects.requireNonNull(postingIndex, "postingIndex"),
                Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence"));
        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.compact(
                postingIndex,
                Objects.requireNonNull(liveDocs, "liveDocs"),
                canonicalTermEvidence,
                Objects.requireNonNull(canonicalTermEvidenceRequirement, "canonicalTermEvidenceRequirement"));
        return toResult(result);
    }

    /**
     * Executes bounded k-way merge over already indexed posting evidence.
     *
     * @param sources source posting evidence and liveDocs, in deterministic active-barrel order
     * @param maxInputBarrels caller-approved maximum merge fan-in
     * @return replacement result, possibly without a replacement index when no live evidence
     *         remains
     * @throws NullPointerException if {@code sources} or any source is {@code null}
     * @throws IllegalArgumentException if fan-in or source metadata is invalid
     */
    public static Result merge(
            final List<Source> sources,
            final int maxInputBarrels) {
        Objects.requireNonNull(sources, "sources");
        final ArrayList<ResidentPostingEvidenceSource> mergeSources = new ArrayList<>(sources.size());
        int pageTargetBytes = -1;
        for (int index = 0; index < sources.size(); index++) {
            final Source source = Objects.requireNonNull(sources.get(index), "sources[" + index + "]");
            if (pageTargetBytes < 0) {
                pageTargetBytes = source.postingIndex().pageTargetBytes();
            } else if (pageTargetBytes != source.postingIndex().pageTargetBytes()) {
                throw new IllegalArgumentException("Replacement merge sources must use the same page target.");
            }
            mergeSources.add(new ResidentPostingEvidenceSource(
                    source.postingIndex(),
                    source.liveDocs(),
                    source.canonicalTermEvidence(),
                    source.canonicalTermEvidenceRequirement(),
                    source.externalPositionRecordReaderFactory()));
        }
        final int targetPageBytes =
                pageTargetBytes < 0 ? ResidentMinimalPostingLayoutPlanner.DEFAULT_PAGE_TARGET_BYTES : pageTargetBytes;
        return toResult(ResidentPostingEvidenceMerger.merge(
                List.copyOf(mergeSources),
                maxInputBarrels,
                targetPageBytes,
                ResidentPostingEvidenceMerger.DEFAULT_DECODE_BATCH_SIZE));
    }

    private static Result toResult(final ResidentPostingEvidenceMergeResult result) {
        if (!result.hasReplacement()) {
            return Result.noReplacement();
        }
        return Result.replacement(result.replacementIndex());
    }

    /**
     * Source evidence for one active barrel.
     *
     * @param postingIndex encoded posting index
     * @param liveDocs generation-owned liveDocs for the source barrel
     * @param canonicalTermEvidence canonical term evidence owned by the source barrel
     * @param canonicalTermEvidenceRequirement source fields that require canonical term evidence
     * @param externalPositionRecordReaderFactory optional external position reader factory for a
     *        reopened persistent positional source
     */
    public record Source(
            ResidentEncodedPostingIndex postingIndex,
            LiveDocsView liveDocs,
            ResidentCanonicalTermEvidence canonicalTermEvidence,
            ResidentCanonicalTermEvidenceRequirement canonicalTermEvidenceRequirement,
            ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory) {

        /**
         * Creates a validated source descriptor.
         *
         * @param postingIndex encoded posting index
         * @param liveDocs generation-owned liveDocs for the source barrel
         */
        public Source(final ResidentEncodedPostingIndex postingIndex, final LiveDocsView liveDocs) {
            this(
                    postingIndex,
                    liveDocs,
                    Objects.requireNonNull(postingIndex, "postingIndex").canonicalTermEvidence());
        }

        /**
         * Creates a validated source descriptor with explicit canonical term evidence.
         *
         * @param postingIndex encoded posting index
         * @param liveDocs generation-owned liveDocs for the source barrel
         * @param canonicalTermEvidence canonical term evidence owned by the source barrel
         */
        public Source(
                final ResidentEncodedPostingIndex postingIndex,
                final LiveDocsView liveDocs,
                final ResidentCanonicalTermEvidence canonicalTermEvidence) {
            this(
                    postingIndex,
                    liveDocs,
                    canonicalTermEvidence,
                    ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(canonicalTermEvidence),
                    null);
        }

        /**
         * Creates a validated source descriptor.
         *
         * @throws NullPointerException if a component is {@code null}
         * @throws IllegalArgumentException if source maxDoc metadata is inconsistent
         */
        public Source {
            Objects.requireNonNull(postingIndex, "postingIndex");
            Objects.requireNonNull(liveDocs, "liveDocs");
            Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
            Objects.requireNonNull(canonicalTermEvidenceRequirement, "canonicalTermEvidenceRequirement");
            if (postingIndex.maxDoc() != liveDocs.maxDoc()) {
                throw new IllegalArgumentException("postingIndex maxDoc must match liveDocs maxDoc.");
            }
            if (externalPositionRecordReaderFactory != null && !postingIndex.hasExternalPositionReferences()) {
                throw new IllegalArgumentException(
                        "External position reader requires primary G5 position-reference evidence.");
            }
            validateCanonicalTermEvidence(postingIndex, canonicalTermEvidence);
        }
    }

    private static void validateCanonicalTermEvidence(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentCanonicalTermEvidence evidence) {
        for (int index = 0; index < evidence.count(); index++) {
            if (postingIndex.postingCountForFieldTermKey(
                    evidence.fieldIdAt(index),
                    evidence.hashHighAt(index),
                    evidence.hashLowAt(index)) < 0) {
                throw new IllegalArgumentException(
                        "Replacement source canonical term evidence references a term absent from the posting index.");
            }
        }
    }

    /**
     * Result of an internal replacement execution.
     *
     * <p>A result without a replacement index represents the zero-live policy. The resident facade
     * may retire selected input barrels without adding a replacement barrel.</p>
     */
    public static final class Result {

        private final ResidentEncodedPostingIndex replacementIndex;

        private Result(final ResidentEncodedPostingIndex replacementIndex) {
            this.replacementIndex = replacementIndex;
        }

        /**
         * Returns a zero-live no-replacement result.
         *
         * @return no-replacement result
         */
        public static Result noReplacement() {
            return new Result(null);
        }

        /**
         * Returns a result containing a replacement encoded index.
         *
         * @param replacementIndex replacement encoded index
         * @return replacement result
         * @throws NullPointerException if {@code replacementIndex} is {@code null}
         */
        public static Result replacement(final ResidentEncodedPostingIndex replacementIndex) {
            return new Result(Objects.requireNonNull(replacementIndex, "replacementIndex"));
        }

        /**
         * Returns whether this result contains a replacement index.
         *
         * @return {@code true} when a replacement index exists
         */
        public boolean hasReplacement() {
            return this.replacementIndex != null;
        }

        /**
         * Returns the replacement index.
         *
         * @return replacement encoded index
         * @throws IllegalStateException if this is a no-replacement result
         */
        public ResidentEncodedPostingIndex replacementIndex() {
            if (this.replacementIndex == null) {
                throw new IllegalStateException("Replacement execution produced no replacement index.");
            }
            return this.replacementIndex;
        }

        /**
         * Returns the target maxDoc of the replacement barrel, or zero for no-replacement results.
         *
         * @return replacement maxDoc, or zero
         */
        public int targetMaxDoc() {
            if (this.replacementIndex == null) {
                return 0;
            }
            return this.replacementIndex.maxDoc();
        }
    }
}
