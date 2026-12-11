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
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentKeyLookupIndex;

/**
 * Reads and validates derived per-barrel `.gdbdk` lookup accelerator files.
 */
final class ResidentPersistentDocumentKeyIndexReader {

    private ResidentPersistentDocumentKeyIndexReader() {
    }

    static ResidentPersistentDocumentKeyIndexFile read(
            final Path file,
            final long expectedBarrelId,
            final long expectedBarrelGeneration,
            final int expectedMaxDoc) throws IOException {
        return read(
                file,
                expectedBarrelId,
                expectedBarrelGeneration,
                expectedMaxDoc,
                ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentDocumentKeyIndexFile read(
            final Path file,
            final long expectedBarrelId,
            final long expectedBarrelGeneration,
            final int expectedMaxDoc,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(bounds, "bounds");
        if (!Files.isRegularFile(file)) {
            throw new CorruptBarrelException("Persistent document-key index file is missing.");
        }
        final long fileLength = Files.size(file);
        bounds.validateBarrelFileBytes(fileLength);
        if (fileLength > Integer.MAX_VALUE) {
            throw new CorruptBarrelException("Persistent document-key index file exceeds supported heap read size.");
        }
        final byte[] bytes = readBoundedBytes(file, Math.toIntExact(fileLength));
        final ResidentDocumentKeyLookupIndex index = ResidentPersistentDocumentKeyIndexCodec.fromBytes(
                bytes,
                expectedBarrelId,
                expectedBarrelGeneration,
                expectedMaxDoc);
        final ResidentPersistentDocumentKeyIndexFileReference reference =
                new ResidentPersistentDocumentKeyIndexFileReference(
                        file.getFileName().toString(),
                        expectedBarrelId,
                        expectedBarrelGeneration,
                        bytes.length,
                        ResidentPersistentIo.crc32c(file));
        return new ResidentPersistentDocumentKeyIndexFile(reference, index);
    }

    static ResidentPersistentDocumentKeyIndexFile read(
            final Path file,
            final ResidentPersistentDocumentKeyIndexFileReference expected,
            final int expectedMaxDoc) throws IOException {
        return read(file, expected, expectedMaxDoc, ResidentPersistentResourceBounds.unboundedInternal());
    }

    static ResidentPersistentDocumentKeyIndexFile read(
            final Path file,
            final ResidentPersistentDocumentKeyIndexFileReference expected,
            final int expectedMaxDoc,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(bounds, "bounds");
        if (!Files.isRegularFile(file)) {
            throw new CorruptBarrelException("Persistent document-key index file is missing.");
        }
        final long fileLength = Files.size(file);
        bounds.validateBarrelFileBytes(fileLength);
        if (fileLength != expected.fileLength()) {
            throw new CorruptBarrelException("Persistent document-key index file length does not match manifest.");
        }
        if (ResidentPersistentIo.crc32c(file) != expected.checksumCrc32c()) {
            throw new CorruptBarrelException("Persistent document-key index checksum does not match manifest.");
        }
        final ResidentPersistentDocumentKeyIndexFile fileResult = read(
                file,
                expected.barrelId(),
                expected.barrelGeneration(),
                expectedMaxDoc,
                bounds);
        if (!fileResult.reference().equals(expected)) {
            throw new CorruptBarrelException("Persistent document-key index metadata does not match manifest.");
        }
        return fileResult;
    }

    static ResidentPersistentDocumentKeyIndexFile read(
            final Path file,
            final ResidentPersistentDocumentKeyIndexFileReference expected,
            final ResidentDocumentKeyLookupIndex expectedLookup,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(expectedLookup, "expectedLookup");
        final ResidentPersistentDocumentKeyIndexFile fileResult = read(
                file,
                expected,
                expectedLookup.maxDoc(),
                bounds);
        if (!fileResult.lookupIndex().hasSameContent(expectedLookup)) {
            throw new CorruptBarrelException(
                    "Persistent document-key index does not match authoritative barrel identity metadata.");
        }
        return fileResult;
    }

    private static byte[] readBoundedBytes(final Path file, final int fileLength) throws IOException {
        final ByteBuffer buffer = ByteBuffer.allocate(fileLength);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            ResidentPersistentIo.readFully(channel, buffer, 0L);
        }
        return buffer.array();
    }
}
