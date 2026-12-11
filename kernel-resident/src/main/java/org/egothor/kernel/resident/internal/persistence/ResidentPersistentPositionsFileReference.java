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
 * Manifest reference for an authoritative G5 positional occurrence artifact.
 *
 * <p>The referenced {@code .gdbpos} file is authoritative when present in a manifest entry. This
 * type validates only the manifest-level contract introduced by G5b3a: canonical naming, owner
 * binding, supported reference identifiers, byte bounds, and checksum metadata. Payload header and
 * position-record validation belongs to the later G5 payload reader slice.</p>
 *
 * @param fileName canonical {@code .gdbpos} file name
 * @param barrelId owner barrel id
 * @param barrelGeneration owner barrel generation
 * @param fileLength file length in bytes
 * @param checksumCrc32c whole-file CRC32C checksum
 * @param formatId authoritative positions artifact format identifier
 * @param layoutId authoritative positions layout identifier
 * @param version authoritative positions reference version
 * @param boundBarrelFileLength owning {@code .gdbb} file length from the same manifest entry
 * @param boundBarrelChecksumCrc32c owning {@code .gdbb} checksum from the same manifest entry
 */
record ResidentPersistentPositionsFileReference(
        String fileName,
        long barrelId,
        long barrelGeneration,
        long fileLength,
        long checksumCrc32c,
        int formatId,
        int layoutId,
        int version,
        long boundBarrelFileLength,
        long boundBarrelChecksumCrc32c) {

    ResidentPersistentPositionsFileReference {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        final ResidentPersistentPositionsFileName parsed =
                ResidentPersistentFormat.parsePositionsFileName(fileName);
        if (parsed.barrelId() != barrelId || parsed.barrelGeneration() != barrelGeneration) {
            throw new IllegalArgumentException("Positions file name does not match owner barrel.");
        }
        if (fileLength <= 0L) {
            throw new IllegalArgumentException("fileLength must be positive: " + fileLength);
        }
        ResidentPersistentFormat.validateCrc32c("positionsChecksumCrc32c", checksumCrc32c);
        if (formatId != ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID) {
            throw new IllegalArgumentException("Positions artifact format id is not supported: " + formatId);
        }
        if (layoutId != ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID) {
            throw new IllegalArgumentException("Positions artifact layout id is not supported: " + layoutId);
        }
        if (version != ResidentPersistentFormat.G5_POSITIONS_VERSION) {
            throw new IllegalArgumentException("Positions artifact version is not supported: " + version);
        }
        if (boundBarrelFileLength < 0L) {
            throw new IllegalArgumentException(
                    "boundBarrelFileLength must be non-negative: " + boundBarrelFileLength);
        }
        ResidentPersistentFormat.validateCrc32c("boundBarrelChecksumCrc32c", boundBarrelChecksumCrc32c);
        fileName = parsed.fileName();
    }

    static ResidentPersistentPositionsFileReference fromManifestEntry(
            final ResidentPersistentManifestEntry entry) {
        return new ResidentPersistentPositionsFileReference(
                entry.positionsFileName(),
                entry.barrelId(),
                entry.barrelGeneration(),
                entry.positionsFileLength(),
                entry.positionsChecksumCrc32c(),
                entry.positionsFormatId(),
                entry.positionsLayoutId(),
                entry.positionsVersion(),
                entry.barrelFileLength(),
                entry.barrelChecksumCrc32c());
    }
}
