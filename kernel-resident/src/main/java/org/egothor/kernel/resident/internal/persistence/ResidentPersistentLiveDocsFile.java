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
 * Immutable live-docs container read from disk with validated identity and checksum.
 *
 * @param manifestGeneration manifest generation owning this live-doc snapshot
 * @param barrelId barrel identifier for this live-doc companion
 * @param liveDocs parsed live-doc view
 * @param fileLength persisted live-doc file length
 * @param fileChecksumCrc32c persisted live-doc checksum
 * @param fileReference canonical file identity from the manifest
 */
record ResidentPersistentLiveDocsFile(
        long manifestGeneration,
        long barrelId,
        ResidentPersistentLiveDocs liveDocs,
        long fileLength,
        long fileChecksumCrc32c,
        ResidentPersistentLiveDocsFileReference fileReference) {

    ResidentPersistentLiveDocsFile {
        ResidentPersistentFormat.validateNonNegativeId("manifestGeneration", manifestGeneration);
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        if (liveDocs == null) {
            throw new NullPointerException("liveDocs");
        }
        if (fileLength < 0L) {
            throw new IllegalArgumentException("fileLength must be non-negative: " + fileLength);
        }
        ResidentPersistentFormat.validateCrc32c("fileChecksumCrc32c", fileChecksumCrc32c);
        if (fileReference == null) {
            throw new NullPointerException("fileReference");
        }
        if (fileReference.manifestGeneration() != manifestGeneration
                || fileReference.barrelId() != barrelId
                || fileReference.maxDoc() != liveDocs.maxDoc()
                || fileReference.liveCount() != liveDocs.liveCount()
                || fileReference.deletedCount() != liveDocs.deletedCount()
                || fileReference.fileLength() != fileLength
                || fileReference.checksumCrc32c() != fileChecksumCrc32c) {
            throw new IllegalArgumentException("LiveDocs file reference must match reopened liveDocs metadata.");
        }
    }
}
