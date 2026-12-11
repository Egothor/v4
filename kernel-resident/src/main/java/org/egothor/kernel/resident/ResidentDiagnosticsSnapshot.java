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

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.diagnostics.DiagnosticMessage;
import org.egothor.kernel.api.diagnostics.KernelDiagnostics;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationFallbackReason;
import org.egothor.kernel.api.identity.DocumentMutationResolverDiagnostics;
import org.egothor.kernel.api.identity.DocumentMutationResolverStrategy;

/**
 * Immutable on-demand diagnostics for a resident tanker instance.
 *
 * <p>The snapshot is a control-plane report. It describes the resident manifest, active barrel
 * population, query execution model, compact posting layout, persistent storage policy, and
 * resident-internal dynamization status without exposing mutable implementation arrays or
 * persistent file-format structures. Values are copied from one heap-visible manifest generation
 * and remain stable after the kernel publishes later generations.</p>
 *
 * <p>Per-barrel positional evidence diagnostics expose only durable, bounded barrel attributes
 * that are already part of the manifest-owned publication state. They are operator diagnostics,
 * not query inputs, and they do not expose document text, per-document position lists, or
 * implementation-specific persistent records.</p>
 *
 * <p>The diagnostics are intended for alpha validation, operators, tests, and explain output. They
 * are not part of the query or posting hot path and do not install caches, background workers, or
 * persistent state. Physical barrel identifiers and local document counts are diagnostic metadata;
 * they must not be treated as a global document routing table.</p>
 *
 * <p>Document mutation resolver diagnostics report resolver control-plane configuration and the
 * most relevant candidate-bound, fallback, duplicate, and collision policy state exposed by the
 * resident kernel. They do not contain stable physical document identifiers, do not pin reader
 * snapshots, and do not make resolver candidates valid beyond the manifest generation that a
 * resolver observed.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. List-valued
 * components are defensively copied and contain immutable elements.</p>
 *
 * @param manifest manifest-generation and aggregate active-barrel diagnostics
 * @param barrels immutable per-active-barrel diagnostics in manifest order
 * @param query resident query execution model diagnostics
 * @param storage compact layout, checksum, and atomic-boundary policy diagnostics
 * @param dynamization resident-internal replacement and minimal strategy diagnostics
 * @param documentMutationResolver document-key mutation resolver diagnostics
 * @param messages stable human-readable diagnostic messages
 */
public record ResidentDiagnosticsSnapshot(
        ManifestDiagnostics manifest,
        List<BarrelDiagnostics> barrels,
        QueryDiagnostics query,
        StorageDiagnostics storage,
        DynamizationDiagnostics dynamization,
        DocumentMutationResolverDiagnostics documentMutationResolver,
        List<DiagnosticMessage> messages) implements KernelDiagnostics {

    /**
     * Creates an immutable resident diagnostics snapshot.
     *
     * <p>The constructor defensively copies list-valued components. It does not open files, query
     * barrels, resolve document keys, or refresh the resident manifest state.</p>
     *
     * @throws NullPointerException if any component or list element is {@code null}
     */
    public ResidentDiagnosticsSnapshot {
        manifest = Objects.requireNonNull(manifest, "manifest");
        barrels = copyElements(barrels, "barrels");
        query = Objects.requireNonNull(query, "query");
        storage = Objects.requireNonNull(storage, "storage");
        dynamization = Objects.requireNonNull(dynamization, "dynamization");
        documentMutationResolver = Objects.requireNonNull(documentMutationResolver, "documentMutationResolver");
        messages = copyElements(messages, "messages");
    }

    /**
     * Creates an immutable resident diagnostics snapshot with document-key resolver diagnostics
     * disabled.
     *
     * <p>This constructor preserves the pre-B1 source and binary construction shape for callers
     * that instantiate this diagnostics record directly. It reports no configured document-key
     * resolver, no fallback, no candidates, and no scanned or filtered barrels.</p>
     *
     * @param manifest manifest-generation and aggregate active-barrel diagnostics
     * @param barrels immutable per-active-barrel diagnostics in manifest order
     * @param query resident query execution model diagnostics
     * @param storage compact layout, checksum, and atomic-boundary policy diagnostics
     * @param dynamization resident-internal replacement and minimal strategy diagnostics
     * @param messages stable human-readable diagnostic messages
     */
    public ResidentDiagnosticsSnapshot(
            final ManifestDiagnostics manifest,
            final List<BarrelDiagnostics> barrels,
            final QueryDiagnostics query,
            final StorageDiagnostics storage,
            final DynamizationDiagnostics dynamization,
            final List<DiagnosticMessage> messages) {
        this(
                manifest,
                barrels,
                query,
                storage,
                dynamization,
                disabledResolverDiagnostics(),
                messages);
    }

    private static DocumentMutationResolverDiagnostics disabledResolverDiagnostics() {
        return new DocumentMutationResolverDiagnostics(
                DocumentMutationResolverStrategy.NONE,
                List.of(),
                DocumentMutationResolverStrategy.NONE,
                0,
                0,
                0,
                0,
                0,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY,
                DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES,
                DocumentMutationFallbackReason.NONE,
                "none");
    }

    /**
     * Manifest-level resident diagnostics.
     *
     * @param generation current manifest generation
     * @param nextBarrelId next monotonic barrel identifier reserved by the resident state
     * @param activeBarrelCount number of active barrels in the manifest snapshot
     * @param maxDocCount sum of active barrel {@code maxDoc} counts
     * @param liveDocumentCount sum of live documents across active barrels
     * @param deletedDocumentCount sum of deleted documents across active barrels
     * @param pinnedReaderSnapshotCount active reader snapshots pinned to this manifest state
     * @param persistent whether the kernel was opened from resident persistent storage
     * @param lifecycleMode symbolic lifecycle mode, such as {@code volatile} or {@code persistent}
     */
    public record ManifestDiagnostics(
            long generation,
            long nextBarrelId,
            int activeBarrelCount,
            int maxDocCount,
            int liveDocumentCount,
            int deletedDocumentCount,
            int pinnedReaderSnapshotCount,
            boolean persistent,
            String lifecycleMode) {

        /**
         * Creates validated manifest diagnostics.
         *
         * @throws IllegalArgumentException if a numeric count is negative or inconsistent
         * @throws NullPointerException if {@code lifecycleMode} is {@code null}
         */
        public ManifestDiagnostics {
            requireNonNegative("generation", generation);
            requireNonNegative("nextBarrelId", nextBarrelId);
            requireNonNegative("activeBarrelCount", activeBarrelCount);
            requireNonNegative("maxDocCount", maxDocCount);
            requireNonNegative("liveDocumentCount", liveDocumentCount);
            requireNonNegative("deletedDocumentCount", deletedDocumentCount);
            requireNonNegative("pinnedReaderSnapshotCount", pinnedReaderSnapshotCount);
            if (liveDocumentCount + deletedDocumentCount != maxDocCount) {
                throw new IllegalArgumentException("liveDocumentCount plus deletedDocumentCount must equal maxDocCount.");
            }
            lifecycleMode = requireNonBlank(lifecycleMode, "lifecycleMode");
        }
    }

    /**
     * Diagnostics for one active resident barrel.
     *
     * @param barrelId immutable active barrel identifier
     * @param barrelGeneration barrel generation carried by the manifest entry
     * @param maxDoc barrel-local document id space size
     * @param liveDocumentCount live documents in this barrel
     * @param deletedDocumentCount deleted documents in this barrel
     * @param termCount encoded field-term row count
     * @param sliceCount encoded posting slice count
     * @param pageCount compact logical payload page count
     * @param pageTargetBytes compact logical page target in bytes
     * @param payloadBytes encoded payload bytes
     * @param usedBytes sum of used payload bytes across compact logical pages
     * @param freeBytes sum of unused bytes across compact logical pages
     * @param paddingBytes explicit padding bytes; compact resident alpha layout reports zero
     * @param pageUtilizationRatio total used bytes divided by total target page capacity
     * @param positionalEvidence durable positional evidence diagnostics for this barrel
     */
    public record BarrelDiagnostics(
            long barrelId,
            long barrelGeneration,
            int maxDoc,
            int liveDocumentCount,
            int deletedDocumentCount,
            int termCount,
            int sliceCount,
            int pageCount,
            int pageTargetBytes,
            int payloadBytes,
            int usedBytes,
            int freeBytes,
            int paddingBytes,
            double pageUtilizationRatio,
            PositionalEvidenceDiagnostics positionalEvidence) {

        /**
         * Creates active-barrel diagnostics without durable positional evidence attributes.
         *
         * <p>This constructor preserves the earlier source construction shape for tests and callers
         * that build diagnostics snapshots directly. It reports no lossy positional evidence and no
         * mixed positional storage-mode marker.</p>
         *
         * @param barrelId immutable active barrel identifier
         * @param barrelGeneration barrel generation carried by the manifest entry
         * @param maxDoc barrel-local document id space size
         * @param liveDocumentCount live documents in this barrel
         * @param deletedDocumentCount deleted documents in this barrel
         * @param termCount encoded field-term row count
         * @param sliceCount encoded posting slice count
         * @param pageCount compact logical payload page count
         * @param pageTargetBytes compact logical page target in bytes
         * @param payloadBytes encoded payload bytes
         * @param usedBytes sum of used payload bytes across compact logical pages
         * @param freeBytes sum of unused bytes across compact logical pages
         * @param paddingBytes explicit padding bytes
         * @param pageUtilizationRatio total used bytes divided by total target page capacity
         */
        public BarrelDiagnostics(
                final long barrelId,
                final long barrelGeneration,
                final int maxDoc,
                final int liveDocumentCount,
                final int deletedDocumentCount,
                final int termCount,
                final int sliceCount,
                final int pageCount,
                final int pageTargetBytes,
                final int payloadBytes,
                final int usedBytes,
                final int freeBytes,
                final int paddingBytes,
                final double pageUtilizationRatio) {
            this(
                    barrelId,
                    barrelGeneration,
                    maxDoc,
                    liveDocumentCount,
                    deletedDocumentCount,
                    termCount,
                    sliceCount,
                    pageCount,
                    pageTargetBytes,
                    payloadBytes,
                    usedBytes,
                    freeBytes,
                    paddingBytes,
                    pageUtilizationRatio,
                    PositionalEvidenceDiagnostics.none());
        }

        /**
         * Creates validated active-barrel diagnostics.
         *
         * @throws IllegalArgumentException if a numeric count is negative or inconsistent
         */
        public BarrelDiagnostics {
            requireNonNegative("barrelId", barrelId);
            requireNonNegative("barrelGeneration", barrelGeneration);
            requireNonNegative("maxDoc", maxDoc);
            requireNonNegative("liveDocumentCount", liveDocumentCount);
            requireNonNegative("deletedDocumentCount", deletedDocumentCount);
            requireNonNegative("termCount", termCount);
            requireNonNegative("sliceCount", sliceCount);
            requireNonNegative("pageCount", pageCount);
            requirePositive("pageTargetBytes", pageTargetBytes);
            requireNonNegative("payloadBytes", payloadBytes);
            requireNonNegative("usedBytes", usedBytes);
            requireNonNegative("freeBytes", freeBytes);
            requireNonNegative("paddingBytes", paddingBytes);
            if (liveDocumentCount + deletedDocumentCount != maxDoc) {
                throw new IllegalArgumentException("liveDocumentCount plus deletedDocumentCount must equal maxDoc.");
            }
            if (pageUtilizationRatio < 0.0d || pageUtilizationRatio > 1.0d) {
                throw new IllegalArgumentException("pageUtilizationRatio must be in the range 0.0..1.0.");
            }
            positionalEvidence = Objects.requireNonNull(positionalEvidence, "positionalEvidence");
        }
    }

    /**
     * Durable positional evidence diagnostics for one active barrel.
     *
     * <p>The record contains bounded manifest-owned attributes only. It reports whether the barrel
     * contains deliberately lossy positional evidence produced by
     * {@link ResidentPositionOverflowPolicy#TRUNCATE_WITH_DIAGNOSTIC}, the aggregate truncation
     * counters persisted for that barrel, and whether mixed positional pages were published in an
     * optimized or mirrored storage mode. It does not contain per-document or per-posting position
     * data.</p>
     *
     * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
     *
     * @param hasLossyPositionEvidence whether the barrel has durable lossy positional evidence
     * @param overflowDiagnostic bounded overflow-policy diagnostic for positional evidence
     * @param truncatedPostingCount aggregate number of postings whose stored position evidence was
     *        truncated, or zero when no lossy evidence is present
     * @param truncatedPositionCount aggregate number of source position values omitted by
     *        truncation, or zero when no lossy evidence is present
     * @param mixedPositionStorageMode durable mixed positional storage-mode marker for this barrel
     */
    public record PositionalEvidenceDiagnostics(
            boolean hasLossyPositionEvidence,
            PositionOverflowDiagnostic overflowDiagnostic,
            long truncatedPostingCount,
            long truncatedPositionCount,
            MixedPositionStorageDiagnostic mixedPositionStorageMode) {

        /**
         * Creates validated positional evidence diagnostics.
         *
         * @throws NullPointerException if an enum component is {@code null}
         * @throws IllegalArgumentException if counters are negative or inconsistent with the lossy
         *         evidence marker
         */
        public PositionalEvidenceDiagnostics {
            overflowDiagnostic = Objects.requireNonNull(overflowDiagnostic, "overflowDiagnostic");
            mixedPositionStorageMode = Objects.requireNonNull(
                    mixedPositionStorageMode,
                    "mixedPositionStorageMode");
            requireNonNegative("truncatedPostingCount", truncatedPostingCount);
            requireNonNegative("truncatedPositionCount", truncatedPositionCount);
            if (hasLossyPositionEvidence) {
                if (overflowDiagnostic != PositionOverflowDiagnostic.TRUNCATE_WITH_DIAGNOSTIC) {
                    throw new IllegalArgumentException(
                            "Lossy positional evidence requires TRUNCATE_WITH_DIAGNOSTIC diagnostics.");
                }
                if (truncatedPostingCount == 0L && truncatedPositionCount == 0L) {
                    throw new IllegalArgumentException(
                            "Lossy positional evidence requires a positive truncation counter.");
                }
            } else {
                if (overflowDiagnostic != PositionOverflowDiagnostic.NONE) {
                    throw new IllegalArgumentException(
                            "Non-lossy positional evidence must report no overflow diagnostic.");
                }
                if (truncatedPostingCount != 0L || truncatedPositionCount != 0L) {
                    throw new IllegalArgumentException(
                            "Non-lossy positional evidence must report zero truncation counters.");
                }
            }
        }

        /**
         * Returns diagnostics for a barrel without durable lossy or mixed positional attributes.
         *
         * @return immutable diagnostics with all positional evidence markers absent
         */
        public static PositionalEvidenceDiagnostics none() {
            return new PositionalEvidenceDiagnostics(
                    false,
                    PositionOverflowDiagnostic.NONE,
                    0L,
                    0L,
                    MixedPositionStorageDiagnostic.NONE);
        }
    }

    /**
     * Bounded overflow-policy diagnostic for positional evidence.
     *
     * <p>The values report only durable barrel-level evidence. {@link #NONE} means that no lossy
     * positional overflow policy was recorded for the barrel; it does not reveal which non-lossy
     * build profile was configured.</p>
     *
     * <p><strong>Thread safety:</strong> enum constants are immutable and thread-safe.</p>
     */
    public enum PositionOverflowDiagnostic {

        /**
         * No lossy positional overflow policy is recorded for this barrel.
         */
        NONE,

        /**
         * Source position evidence was truncated under
         * {@link ResidentPositionOverflowPolicy#TRUNCATE_WITH_DIAGNOSTIC}.
         */
        TRUNCATE_WITH_DIAGNOSTIC
    }

    /**
     * Bounded mixed positional storage-mode diagnostic for one barrel.
     *
     * <p>The values report whether the manifest-owned static attributes show optimized or mirrored
     * {@link ResidentG5PositionMode#POSITION_MIXED} pages. {@link #NONE} means that no mixed
     * positional pages were recorded for the barrel.</p>
     *
     * <p><strong>Thread safety:</strong> enum constants are immutable and thread-safe.</p>
     */
    public enum MixedPositionStorageDiagnostic {

        /**
         * No mixed positional storage-mode marker is recorded for this barrel.
         */
        NONE,

        /**
         * Mixed positional pages use optimized storage, with inline records stored only in the
         * primary {@code .gdbb} page and {@code .gdbpos} records emitted for external postings.
         */
        POSITION_MIXED_OPTIMIZED,

        /**
         * Mixed positional pages use mirrored storage, with a complete {@code .gdbpos} stream
         * retained alongside inline primary-page records.
         */
        POSITION_MIXED_MIRRORED
    }

    /**
     * Query execution diagnostics.
     *
     * @param supportedQueryRoot supported resident public query root
     * @param unsupportedQueryRoots unsupported query roots that are intentionally deferred; this
     *        control-plane list does not expose accepted prefix or wildcard expansion diagnostics
     * @param fanOutOverActiveBarrels whether supported search roots fan out over active barrels
     * @param numericFieldTermKeyLookup whether posting lookup uses numeric {@code FieldTermKey} values
     * @param requiresLexiconLookup whether at least one supported root requires local lexicon
     *        expansion before numeric posting lookup; this flag does not imply that public
     *        expansion diagnostics are available
     * @param liveDocsFiltering whether every query path filters through liveDocs
     * @param batchSize primitive posting decode batch size
     * @param topKOrdering deterministic top-K ordering description
     */
    public record QueryDiagnostics(
            String supportedQueryRoot,
            List<String> unsupportedQueryRoots,
            boolean fanOutOverActiveBarrels,
            boolean numericFieldTermKeyLookup,
            boolean requiresLexiconLookup,
            boolean liveDocsFiltering,
            int batchSize,
            String topKOrdering) {

        /**
         * Creates validated query diagnostics.
         *
         * @throws NullPointerException if a required component is {@code null}
         * @throws IllegalArgumentException if {@code batchSize} is not positive
         */
        public QueryDiagnostics {
            supportedQueryRoot = requireNonBlank(supportedQueryRoot, "supportedQueryRoot");
            unsupportedQueryRoots = copyStrings(unsupportedQueryRoots, "unsupportedQueryRoots");
            requirePositive("batchSize", batchSize);
            topKOrdering = requireNonBlank(topKOrdering, "topKOrdering");
        }
    }

    /**
     * Compact posting layout and storage-policy diagnostics.
     *
     * @param layoutMode selected resident posting layout mode
     * @param compactStoragePolicy compact storage policy description
     * @param compactStorageImplemented whether compact resident storage is implemented
     * @param alignedStoragePolicy aligned storage policy description
     * @param alignedStorageImplemented whether aligned storage is implemented in this alpha slice
     * @param checksumPolicy checksum policy description
     * @param atomicBoundaryPolicy atomic boundary policy description
     * @param totalPageCount total compact logical pages across active barrels
     * @param totalSliceCount total posting slices across active barrels
     * @param totalPayloadBytes total encoded payload bytes across active barrels
     * @param totalUsedBytes total used compact logical page bytes across active barrels
     * @param totalFreeBytes total free compact logical page bytes across active barrels
     * @param totalPaddingBytes total explicit padding bytes across active barrels
     */
    public record StorageDiagnostics(
            String layoutMode,
            String compactStoragePolicy,
            boolean compactStorageImplemented,
            String alignedStoragePolicy,
            boolean alignedStorageImplemented,
            String checksumPolicy,
            String atomicBoundaryPolicy,
            int totalPageCount,
            int totalSliceCount,
            int totalPayloadBytes,
            int totalUsedBytes,
            int totalFreeBytes,
            int totalPaddingBytes) {

        /**
         * Creates validated storage diagnostics.
         *
         * @throws NullPointerException if a policy string is {@code null}
         * @throws IllegalArgumentException if a numeric count is negative
         */
        public StorageDiagnostics {
            layoutMode = requireNonBlank(layoutMode, "layoutMode");
            compactStoragePolicy = requireNonBlank(compactStoragePolicy, "compactStoragePolicy");
            alignedStoragePolicy = requireNonBlank(alignedStoragePolicy, "alignedStoragePolicy");
            checksumPolicy = requireNonBlank(checksumPolicy, "checksumPolicy");
            atomicBoundaryPolicy = requireNonBlank(atomicBoundaryPolicy, "atomicBoundaryPolicy");
            requireNonNegative("totalPageCount", totalPageCount);
            requireNonNegative("totalSliceCount", totalSliceCount);
            requireNonNegative("totalPayloadBytes", totalPayloadBytes);
            requireNonNegative("totalUsedBytes", totalUsedBytes);
            requireNonNegative("totalFreeBytes", totalFreeBytes);
            requireNonNegative("totalPaddingBytes", totalPaddingBytes);
        }
    }

    /**
     * Resident-internal replacement and minimal dynamization diagnostics.
     *
     * @param postingEvidenceCompactionImplemented whether one-barrel posting-evidence compaction is
     *        implemented internally
     * @param multiBarrelMergeImplemented whether bounded multi-barrel posting-evidence merge is
     *        implemented internally
     * @param replacementPublicationImplemented whether replacement publication is implemented
     * @param zeroLiveRetirementImplemented whether all-deleted inputs can retire without a
     *        replacement barrel
     * @param strategyOwnedCandidateSelection whether candidate selection is owned by the
     *        dynamization strategy
     * @param deletedRatioCompactionCandidate whether the minimal strategy can propose deleted-ratio
     *        compaction candidates
     * @param activeBarrelPressureMergeCandidate whether the minimal strategy can propose
     *        active-barrel-pressure merge candidates
     * @param publicControlApiAvailable whether callers can invoke public dynamization controls
     * @param status human-readable resident dynamization status
     */
    public record DynamizationDiagnostics(
            boolean postingEvidenceCompactionImplemented,
            boolean multiBarrelMergeImplemented,
            boolean replacementPublicationImplemented,
            boolean zeroLiveRetirementImplemented,
            boolean strategyOwnedCandidateSelection,
            boolean deletedRatioCompactionCandidate,
            boolean activeBarrelPressureMergeCandidate,
            boolean publicControlApiAvailable,
            String status) {

        /**
         * Creates validated dynamization diagnostics.
         *
         * @throws NullPointerException if {@code status} is {@code null}
         */
        public DynamizationDiagnostics {
            status = requireNonBlank(status, "status");
        }
    }

    private static <T> List<T> copyElements(final List<T> values, final String name) {
        Objects.requireNonNull(values, name);
        for (int index = 0; index < values.size(); index++) {
            Objects.requireNonNull(values.get(index), name + "[" + index + "]");
        }
        return List.copyOf(values);
    }

    private static List<String> copyStrings(final List<String> values, final String name) {
        Objects.requireNonNull(values, name);
        for (int index = 0; index < values.size(); index++) {
            requireNonBlank(values.get(index), name + "[" + index + "]");
        }
        return List.copyOf(values);
    }

    private static String requireNonBlank(final String value, final String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return value;
    }

    private static void requirePositive(final String name, final int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void requireNonNegative(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }

    private static void requireNonNegative(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}
