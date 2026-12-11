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
 * Manifest reference for a mandatory committed per-barrel local lexicon file.
 *
 * <p>The referenced {@code .gdblx} file is part of the committed barrel capability. A manifest
 * generation that references this file is valid only when the file is present, owner-bound to the
 * referenced barrel, structurally valid, and checksum-valid.</p>
 *
 * @param fileName canonical {@code .gdblx} file name
 * @param barrelId owner barrel id
 * @param barrelGeneration owner barrel generation
 * @param fileLength file length in bytes
 * @param checksumCrc32c local-lexicon body CRC32C recorded in the {@code .gdblx} footer
 * @param formatId local-lexicon compatibility format identifier
 * @param mode local-lexicon capability mode
 * @param version local-lexicon binary format version
 */
record ResidentPersistentLocalLexiconFileReference(
        String fileName,
        long barrelId,
        long barrelGeneration,
        long fileLength,
        long checksumCrc32c,
        int formatId,
        int mode,
        int version) {

    ResidentPersistentLocalLexiconFileReference {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        fileName = ResidentPersistentFormat.validateManifestRelativeFileName(
                java.nio.file.Path.of(fileName),
                ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION);
        final String expected = ResidentPersistentFormat.localLexiconFileName(barrelId, barrelGeneration);
        if (!expected.equals(fileName)) {
            throw new IllegalArgumentException("Local lexicon file name does not match owner barrel.");
        }
        if (fileLength < 0L) {
            throw new IllegalArgumentException("fileLength must be non-negative: " + fileLength);
        }
        ResidentPersistentFormat.validateCrc32c("localLexiconChecksumCrc32c", checksumCrc32c);
        if (formatId != ResidentPersistentFormat.LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID) {
            throw new IllegalArgumentException("Local lexicon format id is not supported: " + formatId);
        }
        if (mode != ResidentPersistentLocalLexicon.MANDATORY_MANIFEST_REFERENCED_MODE) {
            throw new IllegalArgumentException("Local lexicon mode is not mandatory: " + mode);
        }
        if (version != ResidentPersistentLocalLexicon.VERSION) {
            throw new IllegalArgumentException("Local lexicon version is not supported: " + version);
        }
    }
}
