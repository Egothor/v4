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
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyCandidateFilter;

/**
 * Reads and validates optional derived `.gdbkf` candidate filters.
 */
final class ResidentPersistentDocumentKeyFilterReader {

    private ResidentPersistentDocumentKeyFilterReader() {
    }

    static ResidentDocumentKeyCandidateFilter readIfPresent(
            final Path directory,
            final long expectedBarrelId,
            final long expectedBarrelGeneration,
            final ResidentDocumentIdentityIndex expectedIdentity,
            final String expectedKeyPolicyId,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(expectedIdentity, "expectedIdentity");
        Objects.requireNonNull(expectedKeyPolicyId, "expectedKeyPolicyId");
        Objects.requireNonNull(bounds, "bounds");
        final Path file = directory.resolve(ResidentPersistentFormat.documentKeyFilterFileName(
                expectedBarrelId,
                expectedBarrelGeneration));
        if (!Files.isRegularFile(file)) {
            return null;
        }
        final long fileLength = Files.size(file);
        bounds.validateBarrelFileBytes(fileLength);
        if (fileLength > Integer.MAX_VALUE) {
            throw new IOException("Persistent document-key filter file exceeds supported heap read size.");
        }
        final ByteBuffer buffer = ByteBuffer.allocate(Math.toIntExact(fileLength));
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            ResidentPersistentIo.readFully(channel, buffer, 0L);
        }
        return ResidentPersistentDocumentKeyFilterCodec.fromBytes(
                buffer.array(),
                expectedBarrelId,
                expectedBarrelGeneration,
                expectedIdentity,
                expectedKeyPolicyId);
    }
}
