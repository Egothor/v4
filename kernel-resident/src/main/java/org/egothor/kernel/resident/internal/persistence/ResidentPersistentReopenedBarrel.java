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
 * Immutable pair of reopened barrel and its live-doc companion.
 *
 * @param barrel validated persistent encoded barrel
 * @param liveDocs validated persistent live-doc file
 * @param documentKeyIndex optional manifest-referenced document-key index file
 * @param positionsFileReference optional manifest-referenced authoritative positions artifact
 * @param positionsDescriptor optional structurally validated positions artifact descriptor
 * @param skipDirectoryFileReferences optional manifest-referenced skip-directory artifacts
 * @param mandatoryLocalLexiconReference optional manifest-referenced mandatory local lexicon
 * @param mandatoryLocalLexiconSource validated query-planning source for the mandatory local
 *        lexicon, or {@code null} when absent
 * @param staticAttributes durable typed barrel build attributes
 */
record ResidentPersistentReopenedBarrel(
        ResidentPersistentEncodedBarrel barrel,
        ResidentPersistentLiveDocsFile liveDocs,
        ResidentPersistentDocumentKeyIndexFile documentKeyIndex,
        ResidentPersistentPositionsFileReference positionsFileReference,
        ResidentPersistentPositionsArtifact.Descriptor positionsDescriptor,
        ResidentPersistentSkipDirectoryFileReference[] skipDirectoryFileReferences,
        ResidentPersistentLocalLexiconFileReference mandatoryLocalLexiconReference,
        ResidentPersistentLocalLexiconSource mandatoryLocalLexiconSource,
        ResidentBarrelStaticAttributes staticAttributes) {

    ResidentPersistentReopenedBarrel(
            final ResidentPersistentEncodedBarrel barrel,
            final ResidentPersistentLiveDocsFile liveDocs) {
        this(barrel, liveDocs, null, null, null, new ResidentPersistentSkipDirectoryFileReference[0], null, null,
                ResidentBarrelStaticAttributes.absent());
    }

    ResidentPersistentReopenedBarrel(
            final ResidentPersistentEncodedBarrel barrel,
            final ResidentPersistentLiveDocsFile liveDocs,
            final ResidentPersistentDocumentKeyIndexFile documentKeyIndex) {
        this(barrel, liveDocs, documentKeyIndex, null, null,
                new ResidentPersistentSkipDirectoryFileReference[0], null, null,
                ResidentBarrelStaticAttributes.absent());
    }

    /**
     * Creates a validated coupling of barrel and live-doc descriptors read from persistent storage.
     *
     * <p>Both descriptors must be non-null and represent the same manifest-generation lineage.</p>
     *
     * @param barrel validated persistent barrel descriptor
     * @param liveDocs validated persistent live-doc descriptor
     */
    ResidentPersistentReopenedBarrel {
        if (barrel == null) {
            throw new NullPointerException("barrel");
        }
        if (liveDocs == null) {
            throw new NullPointerException("liveDocs");
        }
        if (mandatoryLocalLexiconSource != null && mandatoryLocalLexiconReference == null) {
            throw new IllegalArgumentException("Mandatory local lexicon source requires a manifest reference.");
        }
        if ((positionsFileReference == null) != (positionsDescriptor == null)) {
            throw new IllegalArgumentException("Positions descriptor requires a manifest positions reference.");
        }
        skipDirectoryFileReferences = skipDirectoryFileReferences == null
                ? new ResidentPersistentSkipDirectoryFileReference[0]
                : skipDirectoryFileReferences.clone();
        if (staticAttributes == null) {
            staticAttributes = ResidentBarrelStaticAttributes.absent();
        }
    }
}
