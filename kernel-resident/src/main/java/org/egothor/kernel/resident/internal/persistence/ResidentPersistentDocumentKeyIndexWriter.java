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
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;

/**
 * Writes derived per-barrel `.gdbdk` lookup accelerator files.
 */
final class ResidentPersistentDocumentKeyIndexWriter {

    private ResidentPersistentDocumentKeyIndexWriter() {
    }

    static Path write(
            final Path directory,
            final ResidentDocumentKeyLookupIndex index,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(index, "index");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Files.createDirectories(directory);
        final Path target = directory.resolve(ResidentPersistentFormat.documentKeyIndexFileName(
                index.barrelId(),
                index.barrelGeneration()));
        final Path temporary = Files.createTempFile(directory, target.getFileName().toString(), ".tmp");
        boolean moved = false;
        try {
            final byte[] bytes = ResidentPersistentDocumentKeyIndexCodec.toBytes(index);
            try (FileChannel channel = FileChannel.open(
                    temporary,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                ResidentPersistentIo.writeFully(channel, bytes);
                ResidentPersistentIo.forceFile(channel, policy);
            }
            ResidentPersistentDocumentKeyIndexCodec.fromBytes(
                    bytes,
                    index.barrelId(),
                    index.barrelGeneration(),
                    index.maxDoc());
            ResidentPersistentIo.atomicMove(temporary, target, policy);
            moved = true;
            ResidentPersistentIo.forceDirectory(directory, policy);
            return target;
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporary);
            }
        }
    }
}
