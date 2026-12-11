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
 * Parsed immutable snapshot of the CURRENT file contract used for durable reopen.
 * <p>
 * The record is validated at creation to ensure the manifest generation, file identity, and checksum
 * values are structurally consistent before publication or recovery is attempted.
 * </p>
 *
 * @param manifestGeneration current manifest generation in {@code CURRENT}
 * @param manifestFileName canonical manifest file name referenced by {@code CURRENT}
 * @param manifestFileLength expected file length for reopen validation
 * @param manifestChecksumCrc32c expected CRC32C checksum for reopen validation
 */
record ResidentPersistentCurrentPointer(
        long manifestGeneration,
        String manifestFileName,
        long manifestFileLength,
        long manifestChecksumCrc32c) {

    /**
     * Creates a validated CURRENT pointer snapshot.
     *
     * @param manifestGeneration active manifest generation
     * @param manifestFileName CURRENT target filename (normalized)
     * @param manifestFileLength expected persisted manifest file length
     * @param manifestChecksumCrc32c expected manifest checksum
     */
    ResidentPersistentCurrentPointer {
        final ResidentPersistentManifestFileName parsed =
                ResidentPersistentFormat.validateCurrentManifestTarget(manifestFileName);
        if (parsed.manifestGeneration() != manifestGeneration) {
            throw new IllegalArgumentException("CURRENT manifest target does not match its generation.");
        }
        if (manifestFileLength < 0L) {
            throw new IllegalArgumentException("manifestFileLength must be non-negative: " + manifestFileLength);
        }
        ResidentPersistentFormat.validateCrc32c("manifestChecksumCrc32c", manifestChecksumCrc32c);
        manifestFileName = parsed.fileName();
    }
}
