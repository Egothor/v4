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
 * Typed metadata for one immutable resident barrel file referenced by a manifest.
 *
 * <p>The metadata exists to keep durable mutation preparation from inferring persistent barrel
 * identity from generic public file sets or positional file lists. The serialized manifest v0.1
 * bytes are unchanged; this record is an internal typed view over the existing fixed-width manifest
 * fields and validated barrel header.</p>
 */
record ResidentPersistentBarrelFileReference(
        String fileName,
        long barrelId,
        long barrelGeneration,
        int maxDoc,
        long fileLength,
        long checksumCrc32c,
        int codecFormatId,
        int layoutFormatId) {

    ResidentPersistentBarrelFileReference {
        final ResidentPersistentBarrelFileName parsed =
                ResidentPersistentFormat.parseBarrelFileName(fileName);
        if (parsed.barrelId() != barrelId || parsed.barrelGeneration() != barrelGeneration) {
            throw new IllegalArgumentException("Barrel file name does not match durable barrel identity.");
        }
        ResidentPersistentFormat.validateDocumentCount("maxDoc", maxDoc);
        if (fileLength < 0L) {
            throw new IllegalArgumentException("fileLength must be non-negative: " + fileLength);
        }
        ResidentPersistentFormat.validateCrc32c("checksumCrc32c", checksumCrc32c);
        if (codecFormatId != ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID) {
            throw new IllegalArgumentException("Barrel codec format id is not supported: " + codecFormatId);
        }
        if (layoutFormatId != ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID) {
            throw new IllegalArgumentException("Barrel layout format id is not supported: " + layoutFormatId);
        }
        fileName = parsed.fileName();
    }

    static ResidentPersistentBarrelFileReference fromManifestEntry(
            final ResidentPersistentManifestEntry entry) {
        return new ResidentPersistentBarrelFileReference(
                entry.barrelFileName(),
                entry.barrelId(),
                entry.barrelGeneration(),
                entry.maxDoc(),
                entry.barrelFileLength(),
                entry.barrelChecksumCrc32c(),
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
    }
}
