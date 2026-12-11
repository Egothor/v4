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

package org.egothor.server.internal.pipeline;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Atomic file-backed store for the T9 global pipeline registry.
 *
 * <p>The store uses {@code <serverRoot>/pipelines/pipeline-registry.json}. Writes are validated,
 * written to a same-directory temporary file, and published only through {@link
 * StandardCopyOption#ATOMIC_MOVE}. Existing index records are never modified by this store.</p>
 */
final class PipelineRegistryStore {

    private static final String REGISTRY_DIRECTORY = "pipelines";
    private static final String REGISTRY_FILE = "pipeline-registry.json";

    private final Path registryDirectory;
    private final Path registryFile;
    private final PipelineRegistryCodec codec;
    private final Clock clock;

    PipelineRegistryStore(final Path serverRoot, final Clock clock) {
        final Path normalizedRoot = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        this.registryDirectory = normalizedRoot.resolve(REGISTRY_DIRECTORY).normalize();
        this.registryFile = registryDirectory.resolve(REGISTRY_FILE).normalize();
        this.codec = new PipelineRegistryCodec();
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    Path registryFile() {
        return registryFile;
    }

    PipelineRegistrySnapshot initializeIfAbsent(final PipelineComponentRegistry componentRegistry) {
        if (Files.isRegularFile(registryFile)) {
            return load(componentRegistry);
        }
        final PipelineRegistrySnapshot snapshot = new PipelineRegistrySnapshot(
                PipelineValidation.newRegistryId(),
                0L,
                PipelineBuiltIns.templates(clock.instant()));
        validateSnapshot(snapshot, componentRegistry);
        writeExact(snapshot);
        return snapshot;
    }

    PipelineRegistrySnapshot load(final PipelineComponentRegistry componentRegistry) {
        if (!Files.isRegularFile(registryFile)) {
            throw new PipelineRegistryFormatException("Pipeline registry file is missing.");
        }
        final long size;
        try {
            size = Files.size(registryFile);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to inspect pipeline registry file.", exception);
        }
        if (size <= 0L || size > PipelineValidation.MAX_REGISTRY_FILE_BYTES) {
            throw new PipelineRegistryFormatException("Pipeline registry file size is invalid.");
        }
        final String content;
        try {
            content = Files.readString(registryFile, StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read pipeline registry file.", exception);
        }
        final PipelineRegistrySnapshot snapshot = codec.decode(content);
        validateSnapshot(snapshot, componentRegistry);
        return snapshot;
    }

    PipelineRegistrySnapshot store(
            final PipelineRegistrySnapshot proposed,
            final PipelineComponentRegistry componentRegistry) {
        final PipelineRegistrySnapshot active = load(componentRegistry);
        if (!active.registryId().equals(proposed.registryId()) || active.sequence() != proposed.sequence()) {
            throw new PipelineRegistryFormatException(
                    "Pipeline registry rejected stale sequence or incompatible registry snapshot.");
        }
        validateSnapshot(proposed, componentRegistry);
        final PipelineRegistrySnapshot next = proposed.withNextSequence();
        writeExact(next);
        return next;
    }

    private void writeExact(final PipelineRegistrySnapshot snapshot) {
        final String encoded = codec.encode(snapshot);
        final PipelineRegistrySnapshot decoded = codec.decode(encoded);
        if (!snapshot.equals(decoded)) {
            throw new PipelineRegistryFormatException("Pipeline registry serialization failed validation.");
        }
        try {
            Files.createDirectories(registryDirectory);
            final Path tempFile = registryDirectory.resolve("pipeline-registry-" + UUID.randomUUID() + ".tmp");
            Files.writeString(tempFile, encoded, StandardCharsets.UTF_8);
            try {
                Files.move(
                        tempFile,
                        registryFile,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (final AtomicMoveNotSupportedException exception) {
                Files.deleteIfExists(tempFile);
                throw new UncheckedIOException("Atomic pipeline registry replacement is not supported.", exception);
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to write pipeline registry file.", exception);
        }
    }

    private static void validateSnapshot(
            final PipelineRegistrySnapshot snapshot,
            final PipelineComponentRegistry componentRegistry) {
        Objects.requireNonNull(componentRegistry, "componentRegistry");
        final List<PipelineTemplateRecord> templates = snapshot.templates();
        for (final PipelineTemplateRecord template : templates) {
            for (final PipelineTemplateVersion version : template.versions()) {
                componentRegistry.validateDescriptor(version.descriptor());
            }
        }
    }
}
