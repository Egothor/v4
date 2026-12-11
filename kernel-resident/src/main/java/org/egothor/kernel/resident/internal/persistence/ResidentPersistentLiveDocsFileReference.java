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
 * Typed metadata for one immutable generation-owned liveDocs file referenced by a manifest.
 *
 * <p>The metadata is an internal typed view over existing manifest fields and validated liveDocs
 * headers. It prevents durable publication code from treating liveDocs file names as untyped
 * strings while preserving the current v0.1 manifest byte layout.</p>
 */
record ResidentPersistentLiveDocsFileReference(
        String fileName,
        long manifestGeneration,
        long barrelId,
        int maxDoc,
        int liveCount,
        int deletedCount,
        long fileLength,
        long checksumCrc32c) {

    ResidentPersistentLiveDocsFileReference {
        final ResidentPersistentLiveDocsFileName parsed =
                ResidentPersistentFormat.parseLiveDocsFileName(fileName);
        if (parsed.manifestGeneration() != manifestGeneration || parsed.barrelId() != barrelId) {
            throw new IllegalArgumentException("LiveDocs file name does not match durable liveDocs identity.");
        }
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        ResidentPersistentFormat.validateDocumentCount("liveCount", liveCount);
        ResidentPersistentFormat.validateDocumentCount("deletedCount", deletedCount);
        if (liveCount + deletedCount != maxDoc) {
            throw new IllegalArgumentException("liveCount and deletedCount must sum to maxDoc.");
        }
        if (fileLength < 0L) {
            throw new IllegalArgumentException("fileLength must be non-negative: " + fileLength);
        }
        ResidentPersistentFormat.validateCrc32c("checksumCrc32c", checksumCrc32c);
        fileName = parsed.fileName();
    }

    static ResidentPersistentLiveDocsFileReference fromManifestEntry(
            final long manifestGeneration,
            final ResidentPersistentManifestEntry entry) {
        return new ResidentPersistentLiveDocsFileReference(
                entry.liveDocsFileName(),
                manifestGeneration,
                entry.barrelId(),
                entry.maxDoc(),
                entry.liveCount(),
                entry.deletedCount(),
                entry.liveDocsFileLength(),
                entry.liveDocsChecksumCrc32c());
    }
}
