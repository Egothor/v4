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
 * Manifest reference for one optional owner-bound G5 skip-directory sidecar.
 */
record ResidentPersistentSkipDirectoryFileReference(
        String fileName,
        long barrelId,
        long barrelGeneration,
        int levelIndex,
        int relativeStride,
        long fileLength,
        long checksumCrc32c,
        int formatId,
        int layoutId,
        int version,
        long ownerBarrelFileLength,
        long ownerBarrelChecksumCrc32c) {

    ResidentPersistentSkipDirectoryFileReference {
        final ResidentPersistentSkipDirectoryFileName parsed =
                ResidentPersistentFormat.parseSkipDirectoryFileName(fileName);
        if (parsed.barrelId() != barrelId
                || parsed.barrelGeneration() != barrelGeneration
                || parsed.levelIndex() != levelIndex) {
            throw new IllegalArgumentException("Skip-directory file name does not match its owner identity.");
        }
        if (relativeStride < 2) {
            throw new IllegalArgumentException("relativeStride must be at least 2: " + relativeStride);
        }
        if (fileLength < 0L) {
            throw new IllegalArgumentException("fileLength must be non-negative: " + fileLength);
        }
        ResidentPersistentFormat.validateCrc32c("checksumCrc32c", checksumCrc32c);
        if (ownerBarrelFileLength < 0L) {
            throw new IllegalArgumentException("ownerBarrelFileLength must be non-negative: "
                    + ownerBarrelFileLength);
        }
        ResidentPersistentFormat.validateCrc32c("ownerBarrelChecksumCrc32c", ownerBarrelChecksumCrc32c);
        fileName = parsed.fileName();
    }

    boolean hasSupportedFormatMetadata() {
        return this.formatId == ResidentPersistentFormat.G5_SKIP_DIRECTORY_FORMAT_ID
                && this.layoutId == ResidentPersistentFormat.G5_HIERARCHICAL_SKIP_DIRECTORY_LAYOUT_ID
                && this.version == ResidentPersistentFormat.G5_SKIP_DIRECTORY_VERSION;
    }
}
