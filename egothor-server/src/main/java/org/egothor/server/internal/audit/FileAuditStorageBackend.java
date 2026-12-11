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

package org.egothor.server.internal.audit;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * NIO file-backed audit storage backend.
 */
final class FileAuditStorageBackend implements AuditStorageBackend {

    @Override
    public void appendLine(
            final Path segmentPath,
            final byte[] bytes,
            final AuditFlushPolicy flushPolicy) throws IOException {
        Files.createDirectories(segmentPath.getParent());
        try (FileChannel channel = FileChannel.open(
                segmentPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
                StandardOpenOption.APPEND)) {
            final ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            if (flushPolicy == AuditFlushPolicy.FORCE_EACH_EVENT) {
                channel.force(true);
            }
        }
    }

    @Override
    public void writeState(
            final Path statePath,
            final String stateJson,
            final AuditFlushPolicy flushPolicy) throws IOException {
        Files.createDirectories(statePath.getParent());
        final Path temp = statePath.resolveSibling("chain-state.tmp");
        Files.write(temp, AuditValidation.encodeUtf8Strict(stateJson, "audit chain state"));
        Files.move(temp, statePath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        if (flushPolicy == AuditFlushPolicy.FORCE_EACH_EVENT) {
            try (FileChannel channel = FileChannel.open(statePath, StandardOpenOption.READ)) {
                channel.force(true);
            }
        }
    }

    @Override
    public void forceSegment(final Path segmentPath) throws IOException {
        if (Files.isRegularFile(segmentPath)) {
            try (FileChannel channel = FileChannel.open(segmentPath, StandardOpenOption.READ)) {
                channel.force(true);
            }
        }
    }
}
