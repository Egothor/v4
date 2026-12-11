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

/**
 * Persistent manifest entry describing one active barrel and its live-doc companion.
 * <p>
 * The constructor validates cross-field consistency (including document-count accounting and checksums)
 * so corrupt or truncated manifest rows cannot be accepted as active state.
 * </p>
 *
 * @param barrelId barrel identifier
 * @param barrelGeneration generation of the referenced barrel file
 * @param maxDoc total documents in the barrel
 * @param liveCount live document count at publish time
 * @param deletedCount deleted document count at publish time
 * @param barrelFileName canonical barrel file name
 * @param liveDocsFileName canonical live-doc file name
 * @param barrelFileLength persisted barrel file length in bytes
 * @param barrelChecksumCrc32c persisted barrel checksum
 * @param liveDocsFileLength persisted live-doc file length in bytes
 * @param liveDocsChecksumCrc32c persisted live-doc checksum
 * @param documentKeyIndexFileName optional document-key index file name
 * @param documentKeyIndexFileLength optional document-key index file length
 * @param documentKeyIndexChecksumCrc32c optional document-key index checksum
 * @param localLexiconFileName optional mandatory local lexicon file name
 * @param localLexiconFileLength optional mandatory local lexicon file length
 * @param localLexiconChecksumCrc32c optional mandatory local lexicon checksum
 * @param localLexiconFormatId optional mandatory local lexicon format id
 * @param localLexiconMode optional mandatory local lexicon capability mode
 * @param localLexiconVersion optional mandatory local lexicon binary version
 * @param positionsFileName optional authoritative G5 positions artifact file name
 * @param positionsFileLength optional authoritative G5 positions artifact file length
 * @param positionsChecksumCrc32c optional authoritative G5 positions artifact checksum
 * @param positionsFormatId optional authoritative G5 positions artifact format id
 * @param positionsLayoutId optional authoritative G5 positions artifact layout id
 * @param positionsVersion optional authoritative G5 positions artifact version
 * @param staticAttributes fixed-width durable barrel build attributes
 */
record ResidentPersistentManifestEntry(
        long barrelId,
        long barrelGeneration,
        int maxDoc,
        int liveCount,
        int deletedCount,
        String barrelFileName,
        String liveDocsFileName,
        long barrelFileLength,
        long barrelChecksumCrc32c,
        long liveDocsFileLength,
        long liveDocsChecksumCrc32c,
        String documentKeyIndexFileName,
        long documentKeyIndexFileLength,
        long documentKeyIndexChecksumCrc32c,
        String localLexiconFileName,
        long localLexiconFileLength,
        long localLexiconChecksumCrc32c,
        int localLexiconFormatId,
        int localLexiconMode,
        int localLexiconVersion,
        String positionsFileName,
        long positionsFileLength,
        long positionsChecksumCrc32c,
        int positionsFormatId,
        int positionsLayoutId,
        int positionsVersion,
        ResidentPersistentSkipDirectoryFileReference[] skipDirectoryFileReferences,
        ResidentBarrelStaticAttributes staticAttributes) {

    ResidentPersistentManifestEntry(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final String barrelFileName,
            final String liveDocsFileName,
            final long barrelFileLength,
            final long barrelChecksumCrc32c,
            final long liveDocsFileLength,
            final long liveDocsChecksumCrc32c) {
        this(
                barrelId,
                barrelGeneration,
                maxDoc,
                liveCount,
                deletedCount,
                barrelFileName,
                liveDocsFileName,
                barrelFileLength,
                barrelChecksumCrc32c,
                liveDocsFileLength,
                liveDocsChecksumCrc32c,
                null,
                0L,
                0L,
                null,
                0L,
                0L,
                0,
                0,
                0,
                null,
                0L,
                0L,
                0,
                0,
                0,
                new ResidentPersistentSkipDirectoryFileReference[0],
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentManifestEntry(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final String barrelFileName,
            final String liveDocsFileName,
            final long barrelFileLength,
            final long barrelChecksumCrc32c,
            final long liveDocsFileLength,
            final long liveDocsChecksumCrc32c,
            final String documentKeyIndexFileName,
            final long documentKeyIndexFileLength,
            final long documentKeyIndexChecksumCrc32c) {
        this(
                barrelId,
                barrelGeneration,
                maxDoc,
                liveCount,
                deletedCount,
                barrelFileName,
                liveDocsFileName,
                barrelFileLength,
                barrelChecksumCrc32c,
                liveDocsFileLength,
                liveDocsChecksumCrc32c,
                documentKeyIndexFileName,
                documentKeyIndexFileLength,
                documentKeyIndexChecksumCrc32c,
                null,
                0L,
                0L,
                0,
                0,
                0,
                null,
                0L,
                0L,
                0,
                0,
                0,
                new ResidentPersistentSkipDirectoryFileReference[0],
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentManifestEntry(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final String barrelFileName,
            final String liveDocsFileName,
            final long barrelFileLength,
            final long barrelChecksumCrc32c,
            final long liveDocsFileLength,
            final long liveDocsChecksumCrc32c,
            final String documentKeyIndexFileName,
            final long documentKeyIndexFileLength,
            final long documentKeyIndexChecksumCrc32c,
            final String localLexiconFileName,
            final long localLexiconFileLength,
            final long localLexiconChecksumCrc32c,
            final int localLexiconFormatId,
            final int localLexiconMode,
            final int localLexiconVersion) {
        this(
                barrelId,
                barrelGeneration,
                maxDoc,
                liveCount,
                deletedCount,
                barrelFileName,
                liveDocsFileName,
                barrelFileLength,
                barrelChecksumCrc32c,
                liveDocsFileLength,
                liveDocsChecksumCrc32c,
                documentKeyIndexFileName,
                documentKeyIndexFileLength,
                documentKeyIndexChecksumCrc32c,
                localLexiconFileName,
                localLexiconFileLength,
                localLexiconChecksumCrc32c,
                localLexiconFormatId,
                localLexiconMode,
                localLexiconVersion,
                null,
                0L,
                0L,
                0,
                0,
                0,
                new ResidentPersistentSkipDirectoryFileReference[0],
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentManifestEntry(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final String barrelFileName,
            final String liveDocsFileName,
            final long barrelFileLength,
            final long barrelChecksumCrc32c,
            final long liveDocsFileLength,
            final long liveDocsChecksumCrc32c,
            final String documentKeyIndexFileName,
            final long documentKeyIndexFileLength,
            final long documentKeyIndexChecksumCrc32c,
            final String localLexiconFileName,
            final long localLexiconFileLength,
            final long localLexiconChecksumCrc32c,
            final int localLexiconFormatId,
            final int localLexiconMode,
            final int localLexiconVersion,
            final String positionsFileName,
            final long positionsFileLength,
            final long positionsChecksumCrc32c,
            final int positionsFormatId,
            final int positionsLayoutId,
            final int positionsVersion) {
        this(
                barrelId,
                barrelGeneration,
                maxDoc,
                liveCount,
                deletedCount,
                barrelFileName,
                liveDocsFileName,
                barrelFileLength,
                barrelChecksumCrc32c,
                liveDocsFileLength,
                liveDocsChecksumCrc32c,
                documentKeyIndexFileName,
                documentKeyIndexFileLength,
                documentKeyIndexChecksumCrc32c,
                localLexiconFileName,
                localLexiconFileLength,
                localLexiconChecksumCrc32c,
                localLexiconFormatId,
                localLexiconMode,
                localLexiconVersion,
                positionsFileName,
                positionsFileLength,
                positionsChecksumCrc32c,
                positionsFormatId,
                positionsLayoutId,
                positionsVersion,
                new ResidentPersistentSkipDirectoryFileReference[0],
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentManifestEntry(
            final long barrelId,
            final long barrelGeneration,
            final int maxDoc,
            final int liveCount,
            final int deletedCount,
            final String barrelFileName,
            final String liveDocsFileName,
            final long barrelFileLength,
            final long barrelChecksumCrc32c,
            final long liveDocsFileLength,
            final long liveDocsChecksumCrc32c,
            final String documentKeyIndexFileName,
            final long documentKeyIndexFileLength,
            final long documentKeyIndexChecksumCrc32c,
            final String localLexiconFileName,
            final long localLexiconFileLength,
            final long localLexiconChecksumCrc32c,
            final int localLexiconFormatId,
            final int localLexiconMode,
            final int localLexiconVersion,
            final String positionsFileName,
            final long positionsFileLength,
            final long positionsChecksumCrc32c,
            final int positionsFormatId,
            final int positionsLayoutId,
            final int positionsVersion,
            final ResidentPersistentSkipDirectoryFileReference[] skipDirectoryFileReferences) {
        this(
                barrelId,
                barrelGeneration,
                maxDoc,
                liveCount,
                deletedCount,
                barrelFileName,
                liveDocsFileName,
                barrelFileLength,
                barrelChecksumCrc32c,
                liveDocsFileLength,
                liveDocsChecksumCrc32c,
                documentKeyIndexFileName,
                documentKeyIndexFileLength,
                documentKeyIndexChecksumCrc32c,
                localLexiconFileName,
                localLexiconFileLength,
                localLexiconChecksumCrc32c,
                localLexiconFormatId,
                localLexiconMode,
                localLexiconVersion,
                positionsFileName,
                positionsFileLength,
                positionsChecksumCrc32c,
                positionsFormatId,
                positionsLayoutId,
                positionsVersion,
                skipDirectoryFileReferences,
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentManifestEntry {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        ResidentPersistentFormat.validateDocumentCount("liveCount", liveCount);
        ResidentPersistentFormat.validateDocumentCount("deletedCount", deletedCount);
        if (liveCount + deletedCount != maxDoc) {
            throw new IllegalArgumentException("liveCount and deletedCount must sum to maxDoc");
        }
        if (barrelFileLength < 0L) {
            throw new IllegalArgumentException("barrelFileLength must be non-negative: " + barrelFileLength);
        }
        if (liveDocsFileLength < 0L) {
            throw new IllegalArgumentException("liveDocsFileLength must be non-negative: " + liveDocsFileLength);
        }
        if (documentKeyIndexFileLength < 0L) {
            throw new IllegalArgumentException(
                    "documentKeyIndexFileLength must be non-negative: " + documentKeyIndexFileLength);
        }
        if (localLexiconFileLength < 0L) {
            throw new IllegalArgumentException("localLexiconFileLength must be non-negative: " + localLexiconFileLength);
        }
        if (positionsFileLength < 0L) {
            throw new IllegalArgumentException("positionsFileLength must be non-negative: " + positionsFileLength);
        }
        ResidentPersistentFormat.validateCrc32c("barrelChecksumCrc32c", barrelChecksumCrc32c);
        ResidentPersistentFormat.validateCrc32c("liveDocsChecksumCrc32c", liveDocsChecksumCrc32c);
        final ResidentPersistentBarrelFileReference barrelReference =
                new ResidentPersistentBarrelFileReference(
                        barrelFileName,
                        barrelId,
                        barrelGeneration,
                        maxDoc,
                        barrelFileLength,
                        barrelChecksumCrc32c,
                        ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                        ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
        final ResidentPersistentLiveDocsFileName parsedLiveDocsFileName =
                ResidentPersistentFormat.parseLiveDocsFileName(liveDocsFileName);
        if (parsedLiveDocsFileName.barrelId() != barrelId) {
            throw new IllegalArgumentException("LiveDocs file name does not match manifest entry barrel id");
        }
        barrelFileName = barrelReference.fileName();
        liveDocsFileName = parsedLiveDocsFileName.fileName();
        if (documentKeyIndexFileName != null) {
            final ResidentPersistentDocumentKeyIndexFileReference documentKeyReference =
                    new ResidentPersistentDocumentKeyIndexFileReference(
                            documentKeyIndexFileName,
                            barrelId,
                            barrelGeneration,
                            documentKeyIndexFileLength,
                            documentKeyIndexChecksumCrc32c);
            documentKeyIndexFileName = documentKeyReference.fileName();
        } else if (documentKeyIndexFileLength != 0L || documentKeyIndexChecksumCrc32c != 0L) {
            throw new IllegalArgumentException("Document-key index metadata requires a file name.");
        }
        if (localLexiconFileName != null) {
            final ResidentPersistentLocalLexiconFileReference localLexiconReference =
                    new ResidentPersistentLocalLexiconFileReference(
                            localLexiconFileName,
                            barrelId,
                            barrelGeneration,
                            localLexiconFileLength,
                            localLexiconChecksumCrc32c,
                            localLexiconFormatId,
                            localLexiconMode,
                            localLexiconVersion);
            localLexiconFileName = localLexiconReference.fileName();
        } else if (localLexiconFileLength != 0L
                || localLexiconChecksumCrc32c != 0L
                || localLexiconFormatId != 0
                || localLexiconMode != 0
                || localLexiconVersion != 0) {
            throw new IllegalArgumentException("Local lexicon metadata requires a file name.");
        }
        if (positionsFileName != null) {
            final ResidentPersistentPositionsFileReference positionsReference =
                    new ResidentPersistentPositionsFileReference(
                            positionsFileName,
                            barrelId,
                            barrelGeneration,
                            positionsFileLength,
                            positionsChecksumCrc32c,
                            positionsFormatId,
                            positionsLayoutId,
                            positionsVersion,
                            barrelFileLength,
                            barrelChecksumCrc32c);
            positionsFileName = positionsReference.fileName();
        } else if (positionsFileLength != 0L
                || positionsChecksumCrc32c != 0L
                || positionsFormatId != 0
                || positionsLayoutId != 0
                || positionsVersion != 0) {
            throw new IllegalArgumentException("Positions artifact metadata requires a file name.");
        }
        skipDirectoryFileReferences = validateSkipDirectoryReferences(
                barrelId,
                barrelGeneration,
                barrelFileLength,
                barrelChecksumCrc32c,
                skipDirectoryFileReferences);
        if (staticAttributes == null) {
            staticAttributes = ResidentBarrelStaticAttributes.absent();
        }
    }

    ResidentPersistentBarrelFileReference barrelFileReference() {
        return ResidentPersistentBarrelFileReference.fromManifestEntry(this);
    }

    ResidentPersistentLiveDocsFileReference liveDocsFileReference(final long manifestGeneration) {
        return ResidentPersistentLiveDocsFileReference.fromManifestEntry(manifestGeneration, this);
    }

    boolean hasDocumentKeyIndexFileReference() {
        return this.documentKeyIndexFileName != null;
    }

    ResidentPersistentDocumentKeyIndexFileReference documentKeyIndexFileReference() {
        if (this.documentKeyIndexFileName == null) {
            throw new IllegalStateException("Manifest entry does not reference a document-key index file.");
        }
        return new ResidentPersistentDocumentKeyIndexFileReference(
                this.documentKeyIndexFileName,
                this.barrelId,
                this.barrelGeneration,
                this.documentKeyIndexFileLength,
                this.documentKeyIndexChecksumCrc32c);
    }

    boolean hasMandatoryLocalLexiconFileReference() {
        return this.localLexiconFileName != null;
    }

    ResidentPersistentLocalLexiconFileReference mandatoryLocalLexiconFileReference() {
        if (this.localLexiconFileName == null) {
            throw new IllegalStateException("Manifest entry does not reference a mandatory local lexicon file.");
        }
        return new ResidentPersistentLocalLexiconFileReference(
                this.localLexiconFileName,
                this.barrelId,
                this.barrelGeneration,
                this.localLexiconFileLength,
                this.localLexiconChecksumCrc32c,
                this.localLexiconFormatId,
                this.localLexiconMode,
                this.localLexiconVersion);
    }

    boolean hasPositionsFileReference() {
        return this.positionsFileName != null;
    }

    ResidentPersistentPositionsFileReference positionsFileReference() {
        if (this.positionsFileName == null) {
            throw new IllegalStateException("Manifest entry does not reference a positions artifact file.");
        }
        return ResidentPersistentPositionsFileReference.fromManifestEntry(this);
    }

    boolean hasSkipDirectoryFileReferences() {
        return this.skipDirectoryFileReferences.length > 0;
    }

    ResidentPersistentSkipDirectoryFileReference[] skipDirectoryFileReferencesCopy() {
        return java.util.Arrays.copyOf(this.skipDirectoryFileReferences, this.skipDirectoryFileReferences.length);
    }

    private static ResidentPersistentSkipDirectoryFileReference[] validateSkipDirectoryReferences(
            final long barrelId,
            final long barrelGeneration,
            final long barrelFileLength,
            final long barrelChecksumCrc32c,
            final ResidentPersistentSkipDirectoryFileReference[] references) {
        if (references == null) {
            return new ResidentPersistentSkipDirectoryFileReference[0];
        }
        if (references.length > org.egothor.kernel.resident.ResidentSkipDirectoryProfile.MAX_LEVEL_COUNT) {
            throw new IllegalArgumentException("Too many skip-directory manifest references.");
        }
        final ResidentPersistentSkipDirectoryFileReference[] copy =
                java.util.Arrays.copyOf(references, references.length);
        for (int index = 0; index < copy.length; index++) {
            final ResidentPersistentSkipDirectoryFileReference reference = copy[index];
            if (reference == null) {
                throw new NullPointerException("skipDirectoryFileReferences[" + index + "]");
            }
            if (reference.barrelId() != barrelId
                    || reference.barrelGeneration() != barrelGeneration
                    || reference.levelIndex() != index
                    || reference.ownerBarrelFileLength() != barrelFileLength
                    || reference.ownerBarrelChecksumCrc32c() != barrelChecksumCrc32c) {
                throw new IllegalArgumentException("Skip-directory reference does not match manifest barrel owner.");
            }
        }
        return copy;
    }
}
