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

import org.egothor.kernel.resident.internal.persistence.ResidentPersistentResourceBounds;

/**
 * Public resource limits for opening and publishing resident persistent storage.
 *
 * <p>The persistent resident opener eagerly validates and loads compact encoded barrel payloads
 * and generation-owned liveDocs into heap memory. These limits bound the public reopen surface
 * before large allocation and are translated to the module-internal persistence validators.
 * Persistent mutation publication uses the same limits when estimating and validating a target
 * generation before avoidable durable writes. Active-barrel count, manifest size, liveDocs size,
 * encoded barrel size, payload size, compatibility metadata size, and total referenced resident
 * bytes may therefore reject add, delete, update, or mixed mutation publication.</p>
 *
 * <p>Where the target size is known from metadata, publication validates it before final durable
 * names become visible. Exact encoded barrel sizes are validated after encoding to temporary or
 * staged files and before manifest/{@code CURRENT} publication. A resource-bound failure must not
 * publish {@code CURRENT} and must not swap the heap-visible resident state.</p>
 *
 * <p>The type intentionally does not expose persistent file names, region tables, publication
 * strategies, or internal storage classes.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param maxActiveBarrels maximum active barrels accepted in one reopened or newly published
 *        manifest
 * @param maxManifestBytes maximum manifest file size in bytes for open and publication
 * @param maxBarrelFileBytes maximum encoded barrel file size in bytes for open and publication
 * @param maxLiveDocsBytes maximum encoded {@code .gdbld} file size and decoded live-bitset runtime
 *        footprint in bytes for open and publication; decoded deleted-list heap and scratch limits
 *        are configured by {@code liveDocsRepresentationPolicy}
 * @param maxCompatibilityMetadataBytes maximum manifest compatibility metadata size in bytes
 * @param maxPayloadBytes maximum encoded posting payload bytes accepted in one barrel
 * @param maxDocumentMetadataBlockBytes maximum encoded metadata block length for one document
 * @param maxDocumentMetadataArenaBytes maximum metadata arena bytes accepted in one barrel
 * @param maxDocumentMetadataDirectoryBytes maximum metadata directory bytes accepted in one barrel
 * @param maxDocumentMetadataMaterializationBytes maximum metadata payload bytes materialized for
 *        one public search result
 * @param maxTotalResidentBytes maximum total referenced resident file bytes accepted during open
 *        and target-generation publication
 * @param liveDocsRepresentationPolicy policy controlling persistent liveDocs representation
 *        selection and decoded deleted-list runtime limits
 */
public record ResidentPersistentResourceLimits(
        int maxActiveBarrels,
        long maxManifestBytes,
        long maxBarrelFileBytes,
        long maxLiveDocsBytes,
        long maxCompatibilityMetadataBytes,
        long maxPayloadBytes,
        int maxDocumentMetadataBlockBytes,
        long maxDocumentMetadataArenaBytes,
        long maxDocumentMetadataDirectoryBytes,
        long maxDocumentMetadataMaterializationBytes,
        long maxTotalResidentBytes,
        ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy) {

    private static final int DEFAULT_MAX_ACTIVE_BARRELS = 4096;
    private static final long DEFAULT_MAX_MANIFEST_BYTES = 8L * 1024L * 1024L;
    private static final long DEFAULT_MAX_BARREL_FILE_BYTES = 128L * 1024L * 1024L;
    private static final long DEFAULT_MAX_LIVE_DOCS_BYTES = 16L * 1024L * 1024L;
    private static final long DEFAULT_MAX_COMPATIBILITY_METADATA_BYTES = 16L * 1024L;
    private static final long DEFAULT_MAX_PAYLOAD_BYTES = 96L * 1024L * 1024L;
    private static final int DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES = 1 * 1024 * 1024;
    private static final long DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES = 96L * 1024L * 1024L;
    private static final long DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES = 64L * 1024L * 1024L;
    private static final long DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES = 16L * 1024L * 1024L;
    private static final long DEFAULT_MAX_TOTAL_RESIDENT_BYTES = 512L * 1024L * 1024L;

    private static final int INTERNAL_MAX_BARREL_TERMS = 1_000_000;
    private static final int INTERNAL_MAX_BARREL_PHYSICAL_PAGES = 1_000_000;
    private static final int INTERNAL_MAX_BARREL_SLICES = 2_000_000;

    /**
     * Creates a resource-limit set with the default liveDocs representation policy.
     *
     * @param maxActiveBarrels maximum active barrels
     * @param maxManifestBytes maximum manifest file bytes
     * @param maxBarrelFileBytes maximum barrel file bytes
     * @param maxLiveDocsBytes maximum liveDocs file bytes
     * @param maxCompatibilityMetadataBytes maximum compatibility metadata bytes
     * @param maxPayloadBytes maximum posting payload bytes
     * @param maxTotalResidentBytes maximum total resident bytes
     */
    public ResidentPersistentResourceLimits(
            final int maxActiveBarrels,
            final long maxManifestBytes,
            final long maxBarrelFileBytes,
            final long maxLiveDocsBytes,
            final long maxCompatibilityMetadataBytes,
            final long maxPayloadBytes,
            final long maxTotalResidentBytes) {
        this(
                maxActiveBarrels,
                maxManifestBytes,
                maxBarrelFileBytes,
                maxLiveDocsBytes,
                maxCompatibilityMetadataBytes,
                maxPayloadBytes,
                DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES,
                Math.min(maxPayloadBytes, DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES),
                DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES,
                maxTotalResidentBytes,
                ResidentLiveDocsRepresentationPolicy.defaults());
    }

    /**
     * Creates a resource-limit set with explicit liveDocs representation policy and default
     * document-metadata limits derived from the barrel and payload limits.
     *
     * @param maxActiveBarrels maximum active barrels
     * @param maxManifestBytes maximum manifest file bytes
     * @param maxBarrelFileBytes maximum barrel file bytes
     * @param maxLiveDocsBytes maximum liveDocs file bytes
     * @param maxCompatibilityMetadataBytes maximum compatibility metadata bytes
     * @param maxPayloadBytes maximum posting payload bytes
     * @param maxTotalResidentBytes maximum total resident bytes
     * @param liveDocsRepresentationPolicy liveDocs representation policy
     */
    public ResidentPersistentResourceLimits(
            final int maxActiveBarrels,
            final long maxManifestBytes,
            final long maxBarrelFileBytes,
            final long maxLiveDocsBytes,
            final long maxCompatibilityMetadataBytes,
            final long maxPayloadBytes,
            final long maxTotalResidentBytes,
            final ResidentLiveDocsRepresentationPolicy liveDocsRepresentationPolicy) {
        this(
                maxActiveBarrels,
                maxManifestBytes,
                maxBarrelFileBytes,
                maxLiveDocsBytes,
                maxCompatibilityMetadataBytes,
                maxPayloadBytes,
                DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES,
                Math.min(maxPayloadBytes, DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES),
                Math.min(maxBarrelFileBytes, DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES),
                DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES,
                maxTotalResidentBytes,
                liveDocsRepresentationPolicy);
    }

    /**
     * Creates a validated immutable resource-limit set.
     *
     * @throws IllegalArgumentException if any numeric limit is zero or negative
     * @throws NullPointerException if {@code liveDocsRepresentationPolicy} is {@code null}
     */
    public ResidentPersistentResourceLimits {
        requirePositive("maxActiveBarrels", maxActiveBarrels);
        requirePositive("maxManifestBytes", maxManifestBytes);
        requirePositive("maxBarrelFileBytes", maxBarrelFileBytes);
        requirePositive("maxLiveDocsBytes", maxLiveDocsBytes);
        requirePositive("maxCompatibilityMetadataBytes", maxCompatibilityMetadataBytes);
        requirePositive("maxPayloadBytes", maxPayloadBytes);
        requirePositive("maxDocumentMetadataBlockBytes", maxDocumentMetadataBlockBytes);
        requirePositive("maxDocumentMetadataArenaBytes", maxDocumentMetadataArenaBytes);
        requirePositive("maxDocumentMetadataDirectoryBytes", maxDocumentMetadataDirectoryBytes);
        requirePositive("maxDocumentMetadataMaterializationBytes", maxDocumentMetadataMaterializationBytes);
        requirePositive("maxTotalResidentBytes", maxTotalResidentBytes);
        liveDocsRepresentationPolicy = java.util.Objects.requireNonNull(
                liveDocsRepresentationPolicy,
                "liveDocsRepresentationPolicy");
    }

    /**
     * Returns conservative finite limits for small resident persistent indexes.
     *
     * <p>The defaults are intentionally bounded. Callers that need larger persistent resident
     * indexes should provide explicit limits that match their heap budget and deployment profile.</p>
     *
     * @return default persistent resource limits
     */
    public static ResidentPersistentResourceLimits defaults() {
        return new ResidentPersistentResourceLimits(
                DEFAULT_MAX_ACTIVE_BARRELS,
                DEFAULT_MAX_MANIFEST_BYTES,
                DEFAULT_MAX_BARREL_FILE_BYTES,
                DEFAULT_MAX_LIVE_DOCS_BYTES,
                DEFAULT_MAX_COMPATIBILITY_METADATA_BYTES,
                DEFAULT_MAX_PAYLOAD_BYTES,
                DEFAULT_MAX_DOCUMENT_METADATA_BLOCK_BYTES,
                DEFAULT_MAX_DOCUMENT_METADATA_ARENA_BYTES,
                DEFAULT_MAX_DOCUMENT_METADATA_DIRECTORY_BYTES,
                DEFAULT_MAX_DOCUMENT_METADATA_MATERIALIZATION_BYTES,
                DEFAULT_MAX_TOTAL_RESIDENT_BYTES,
                ResidentLiveDocsRepresentationPolicy.defaults());
    }

    ResidentPersistentResourceBounds toInternalBounds(final int batchSize) {
        return new ResidentPersistentResourceBounds(
                this.maxActiveBarrels,
                INTERNAL_MAX_BARREL_TERMS,
                INTERNAL_MAX_BARREL_PHYSICAL_PAGES,
                INTERNAL_MAX_BARREL_SLICES,
                this.maxManifestBytes,
                this.maxBarrelFileBytes,
                this.maxLiveDocsBytes,
                this.maxCompatibilityMetadataBytes,
                this.maxPayloadBytes,
                this.maxDocumentMetadataBlockBytes,
                this.maxDocumentMetadataArenaBytes,
                this.maxDocumentMetadataDirectoryBytes,
                this.maxDocumentMetadataMaterializationBytes,
                this.maxTotalResidentBytes,
                batchSize,
                this.liveDocsRepresentationPolicy);
    }

    private static void requirePositive(final String name, final int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void requirePositive(final String name, final long value) {
        if (value <= 0L) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }
}
