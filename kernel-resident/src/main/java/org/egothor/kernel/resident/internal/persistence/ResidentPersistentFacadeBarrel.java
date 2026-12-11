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

package org.egothor.kernel.resident.internal.persistence;

import java.io.IOException;
import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.api.storage.BarrelFileSet;
import org.egothor.kernel.resident.ResidentDiagnosticsSnapshot;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReaderFactory;

/**
 * Reopened persistent barrel state intended for later resident facade integration.
 *
 * <p>This record is public only for use by the root resident facade package inside this module.
 * It is located in a non-exported package and is not a downstream API. Instances are immutable and
 * retain the heap-resident encoded posting index and generation-owned liveDocs view loaded through
 * {@code CURRENT -> manifest -> barrel/liveDocs} validation.</p>
 *
 * <p><strong>Resource model:</strong> the encoded posting index and liveDocs are reopened before
 * facade publication. Optional full-hash field-term lookup sidecars are retained through
 * file-backed descriptor ownership when accepted; those descriptors are closed by the resident
 * manifest-state lifecycle after snapshot pins drain. The current implementation does not use mmap
 * or background resource ownership.</p>
 *
 * @param barrelId persistent barrel identifier
 * @param barrelGeneration persistent barrel generation
 * @param postingIndex reopened encoded posting index
 * @param liveDocs generation-owned liveDocs view
 * @param maxDoc maximum local document count
 * @param liveCount live document count in this manifest generation
 * @param deletedCount deleted document count in this manifest generation
 * @param fileSet durable file-set descriptor metadata
 * @param barrelFileName typed immutable barrel file name
 * @param liveDocsFileName typed generation-owned liveDocs file name
 * @param barrelFileLength referenced barrel file length
 * @param barrelChecksumCrc32c referenced barrel file CRC32C checksum
 * @param liveDocsFileLength referenced liveDocs file length
 * @param liveDocsChecksumCrc32c referenced liveDocs file CRC32C checksum
 * @param documentKeyLookupIndex optional derived document-key lookup accelerator loaded from
 *        `.gdbdk`, or {@code null} when absent or invalid
 * @param documentKeyIndexFileName optional manifest-referenced document-key index file name
 * @param documentKeyIndexFileLength optional document-key index file length, or zero when absent
 * @param documentKeyIndexChecksumCrc32c optional document-key index file CRC32C checksum, or zero
 *        when absent
 * @param canonicalTermEvidence validated canonical term evidence descriptor, or an absent descriptor
 * @param mandatoryLocalLexiconSource validated mandatory local lexicon source, or {@code null}
 *        when the active manifest does not reference one
 * @param authoritativePositionsPresent whether this reopened barrel has a manifest-referenced
 *        authoritative positional artifact that must be preserved by rewrite planning
 * @param externalPositionRecordReaderFactory optional operation-scoped reader factory for
 *        manifest-referenced persistent position records
 * @param positionalEvidenceDiagnostics durable barrel positional evidence diagnostics loaded from
 *        manifest-owned static attributes
 */
public record ResidentPersistentFacadeBarrel(
        long barrelId,
        long barrelGeneration,
        ResidentEncodedPostingIndex postingIndex,
        LiveDocsView liveDocs,
        int maxDoc,
        int liveCount,
        int deletedCount,
        BarrelFileSet fileSet,
        String barrelFileName,
        String liveDocsFileName,
        long barrelFileLength,
        long barrelChecksumCrc32c,
        long liveDocsFileLength,
        long liveDocsChecksumCrc32c,
        ResidentDocumentKeyLookupIndex documentKeyLookupIndex,
        String documentKeyIndexFileName,
        long documentKeyIndexFileLength,
        long documentKeyIndexChecksumCrc32c,
        ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor canonicalTermEvidence,
        ResidentPersistentLocalLexiconSource mandatoryLocalLexiconSource,
        boolean authoritativePositionsPresent,
        ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory,
        ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics positionalEvidenceDiagnostics) {

    /**
     * Creates a validated reopened barrel state.
     *
     * @throws NullPointerException if a reference component is {@code null}
     * @throws IllegalArgumentException if metadata is inconsistent
     */
    public ResidentPersistentFacadeBarrel {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        ResidentPersistentFormat.validateDocumentCount("liveCount", liveCount);
        ResidentPersistentFormat.validateDocumentCount("deletedCount", deletedCount);
        postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        liveDocs = Objects.requireNonNull(liveDocs, "liveDocs");
        fileSet = Objects.requireNonNull(fileSet, "fileSet");
        canonicalTermEvidence = Objects.requireNonNull(canonicalTermEvidence, "canonicalTermEvidence");
        positionalEvidenceDiagnostics = Objects.requireNonNull(
                positionalEvidenceDiagnostics,
                "positionalEvidenceDiagnostics");
        barrelFileName = ResidentPersistentFormat.parseBarrelFileName(
                Objects.requireNonNull(barrelFileName, "barrelFileName")).fileName();
        liveDocsFileName = ResidentPersistentFormat.parseLiveDocsFileName(
                Objects.requireNonNull(liveDocsFileName, "liveDocsFileName")).fileName();
        if (postingIndex.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("postingIndex maxDoc must match persistent barrel maxDoc.");
        }
        if (liveDocs.maxDoc() != maxDoc || liveDocs.liveCount() != liveCount) {
            throw new IllegalArgumentException("liveDocs metadata must match persistent barrel metadata.");
        }
        if (liveCount + deletedCount != maxDoc) {
            throw new IllegalArgumentException("liveCount and deletedCount must sum to maxDoc.");
        }
        if (barrelFileLength < 0L) {
            throw new IllegalArgumentException("barrelFileLength must be non-negative: " + barrelFileLength);
        }
        if (liveDocsFileLength < 0L) {
            throw new IllegalArgumentException("liveDocsFileLength must be non-negative: " + liveDocsFileLength);
        }
        ResidentPersistentFormat.validateCrc32c("barrelChecksumCrc32c", barrelChecksumCrc32c);
        ResidentPersistentFormat.validateCrc32c("liveDocsChecksumCrc32c", liveDocsChecksumCrc32c);
        if (documentKeyIndexFileName != null) {
            documentKeyIndexFileName = ResidentPersistentFormat.validateManifestRelativeFileName(
                    java.nio.file.Path.of(documentKeyIndexFileName),
                    ResidentPersistentFormat.DOCUMENT_KEY_INDEX_EXTENSION);
            ResidentPersistentFormat.validateCrc32c(
                    "documentKeyIndexChecksumCrc32c",
                    documentKeyIndexChecksumCrc32c);
        } else if (documentKeyIndexFileLength != 0L || documentKeyIndexChecksumCrc32c != 0L
                || documentKeyLookupIndex != null) {
            throw new IllegalArgumentException("Document-key index metadata requires a file name.");
        }
        if (mandatoryLocalLexiconSource != null && !mandatoryLocalLexiconSource.mandatory()) {
            throw new IllegalArgumentException("Persistent facade mandatory local lexicon source must be mandatory.");
        }
        if (externalPositionRecordReaderFactory != null && !authoritativePositionsPresent) {
            throw new IllegalArgumentException(
                    "External position reader factory requires authoritative positional presence.");
        }
    }

    /**
     * Creates a reopened barrel state without a document-key lookup accelerator.
     *
     * @param barrelId persistent barrel identifier
     * @param barrelGeneration persistent barrel generation
     * @param postingIndex reopened encoded posting index
     * @param liveDocs generation-owned liveDocs view
     * @param maxDoc maximum local document count
     * @param liveCount live document count in this manifest generation
     * @param deletedCount deleted document count in this manifest generation
     * @param fileSet durable file-set descriptor metadata
     * @param barrelFileName typed immutable barrel file name
     * @param liveDocsFileName typed generation-owned liveDocs file name
     * @param barrelFileLength referenced barrel file length
     * @param barrelChecksumCrc32c referenced barrel file CRC32C checksum
     * @param liveDocsFileLength referenced liveDocs file length
     * @param liveDocsChecksumCrc32c referenced liveDocs file CRC32C checksum
     */
    public ResidentPersistentFacadeBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final LiveDocsView liveDocs,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final BarrelFileSet fileSet,
            final String barrelFileName,
            final String liveDocsFileName,
            final long barrelFileLength,
            final long barrelChecksumCrc32c,
            final long liveDocsFileLength,
            final long liveDocsChecksumCrc32c) {
        this(
                barrelId,
                barrelGeneration,
                postingIndex,
                liveDocs,
                maxDoc,
                liveCount,
                deletedCount,
                fileSet,
                barrelFileName,
                liveDocsFileName,
                barrelFileLength,
                barrelChecksumCrc32c,
                liveDocsFileLength,
                liveDocsChecksumCrc32c,
                null,
                null,
                0L,
                0L,
                ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor.absent(),
                null,
                false,
                null,
                ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics.none());
    }

    /**
     * Returns whether the reopened persistent barrel retained validated canonical term evidence.
     *
     * @return {@code true} when a canonical term evidence descriptor is present
     */
    public boolean hasCanonicalTermEvidence() {
        return this.canonicalTermEvidence.present();
    }

    /**
     * Returns the number of validated canonical term evidence entries retained by this barrel.
     *
     * @return non-negative canonical term evidence entry count
     */
    public int canonicalTermEvidenceEntryCount() {
        return this.canonicalTermEvidence.entryCount();
    }

    /**
     * Returns whether this reopened barrel owns authoritative positional evidence.
     *
     * <p>The marker is derived from manifest-referenced persistent positional metadata, not from
     * RAM build-side positional evidence. Replacement planning uses it to route live positional
     * evidence through the streaming preservation path instead of silently dropping it.</p>
     *
     * @return {@code true} when authoritative positional evidence is present
     */
    public boolean hasAuthoritativePositions() {
        return this.authoritativePositionsPresent;
    }

    /**
     * Returns the operation-scoped external position-record reader factory.
     *
     * @return position-record reader factory
     * @throws IllegalStateException if this barrel does not own authoritative external positions
     */
    public ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory() {
        if (this.externalPositionRecordReaderFactory == null) {
            throw new IllegalStateException("Persistent barrel does not own external positional records.");
        }
        return this.externalPositionRecordReaderFactory;
    }

    /**
     * Materializes validated canonical term evidence for replacement publication.
     *
     * <p>Persistent reopen keeps canonical term bytes descriptor-backed by default. Replacement
     * publication is a build path that may need authoritative source evidence to produce a new
     * replacement barrel, so this method reads the validated owner-bound evidence into a bounded
     * immutable heap carrier only for that operation.</p>
     *
     * @return immutable canonical term evidence, or an empty evidence snapshot
     * @throws IOException if the descriptor-owned barrel file cannot be read or no longer matches
     *         the validated file checksum
     */
    public ResidentCanonicalTermEvidence canonicalTermEvidenceForReplacement() throws IOException {
        return ResidentPersistentCanonicalTermEvidence.materialize(this.canonicalTermEvidence);
    }
}
