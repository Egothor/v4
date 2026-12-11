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
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Writes lazy owner-bound {@code .gdblx} sidecars without replacing an existing trusted sidecar.
 */
final class ResidentPersistentLocalLexiconWriter {

    private static final int CLAIM_ATTEMPTS = 1024;

    private ResidentPersistentLocalLexiconWriter() {
    }

    static PublicationResult writeIfAbsent(
            final Path directory,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        if (!owner.canonicalTermEvidence().present()) {
            throw new IllegalArgumentException("Lazy local lexicon sidecar requires canonical term evidence.");
        }
        Files.createDirectories(directory);
        final ResidentPersistentBarrelFileReference ownerReference = owner.fileReference();
        final Path target = directory.resolve(ResidentPersistentFormat.localLexiconFileName(
                ownerReference.barrelId(),
                ownerReference.barrelGeneration()));
        final ResidentPersistentLocalLexicon.ReadResult existing =
                ResidentPersistentLocalLexicon.readIfPresent(directory, ownerReference, bounds);
        if (existing.available()) {
            return PublicationResult.existing(existing.descriptor());
        }
        if (existing.present()) {
            return PublicationResult.unavailableExisting(target, existing.reason(), existing.cause());
        }
        final Path temporary = Files.createTempFile(directory, target.getFileName().toString(), ".tmp");
        try {
            final ResidentCanonicalTermEvidence evidence =
                    ResidentPersistentCanonicalTermEvidence.materialize(owner.canonicalTermEvidence());
            final byte[] bytes = ResidentPersistentLocalLexicon.toBytes(
                    ownerReference,
                    owner.postingIndex(),
                    evidence,
                    bounds);
            bounds.validateLocalLexiconTempFileBytes(bytes.length);
            try (FileChannel channel = FileChannel.open(
                    temporary,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                ResidentPersistentIo.writeFully(channel, bytes);
                ResidentPersistentIo.forceFile(channel, policy);
            }
            ResidentPersistentLocalLexicon.readTemporary(temporary, ownerReference, bounds);
            return publishWithClaim(directory, temporary, target, ownerReference, policy, bounds);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static ResidentPersistentLocalLexiconFileReference writeMandatory(
            final Path directory,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(owner, "owner");
        if (!owner.canonicalTermEvidence().present()) {
            throw new IllegalArgumentException("Mandatory local lexicon publication requires canonical term bytes.");
        }
        final ResidentCanonicalTermEvidence evidence =
                ResidentPersistentCanonicalTermEvidence.materialize(owner.canonicalTermEvidence());
        return writeMandatory(directory, owner.fileReference(), owner.postingIndex(), evidence, policy, bounds);
    }

    static ResidentPersistentLocalLexiconFileReference writeMandatory(
            final Path directory,
            final ResidentPersistentBarrelFileReference ownerReference,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        return writeMandatory(
                directory,
                ownerReference,
                postingIndex,
                postingIndex.canonicalTermEvidence(),
                policy,
                bounds);
    }

    private static ResidentPersistentLocalLexiconFileReference writeMandatory(
            final Path directory,
            final ResidentPersistentBarrelFileReference ownerReference,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentCanonicalTermEvidence evidence,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(ownerReference, "ownerReference");
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        if (evidence.count() == 0) {
            throw new IllegalArgumentException("Mandatory local lexicon publication requires canonical term bytes.");
        }
        Files.createDirectories(directory);
        final Path target = directory.resolve(ResidentPersistentFormat.localLexiconFileName(
                ownerReference.barrelId(),
                ownerReference.barrelGeneration()));
        final Path temporary = directory.resolve(target.getFileName().toString() + ".mandatory.tmp");
        boolean moved = false;
        try {
            final byte[] bytes = ResidentPersistentLocalLexicon.toBytes(
                    ownerReference,
                    postingIndex,
                    evidence,
                    bounds,
                    ResidentPersistentLocalLexicon.MANDATORY_MANIFEST_REFERENCED_MODE);
            bounds.validateLocalLexiconTempFileBytes(bytes.length);
            try (FileChannel channel = FileChannel.open(
                    temporary,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                ResidentPersistentIo.writeFully(channel, bytes);
                ResidentPersistentIo.forceFile(channel, policy);
            }
            final ResidentPersistentLocalLexicon.Descriptor descriptor =
                    ResidentPersistentLocalLexicon.readMandatoryTemporary(temporary, ownerReference, bounds);
            final ResidentPersistentLocalLexiconFileReference reference =
                    new ResidentPersistentLocalLexiconFileReference(
                            target.getFileName().toString(),
                            ownerReference.barrelId(),
                            ownerReference.barrelGeneration(),
                            descriptor.fileLength(),
                            descriptor.checksumCrc32c(),
                            ResidentPersistentFormat.LOCAL_LEXICON_OWNER_BOUND_FORMAT_ID,
                            ResidentPersistentLocalLexicon.MANDATORY_MANIFEST_REFERENCED_MODE,
                            ResidentPersistentLocalLexicon.VERSION);
            ResidentPersistentIo.atomicMove(temporary, target, policy);
            moved = true;
            ResidentPersistentIo.forceDirectory(directory, policy);
            return ResidentPersistentLocalLexicon.readMandatory(target, reference, ownerReference, postingIndex, bounds);
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporary);
            }
        }
    }

    static String fileName(final long barrelId, final long barrelGeneration) {
        return ResidentPersistentFormat.localLexiconFileName(barrelId, barrelGeneration);
    }

    private static PublicationResult publishWithClaim(
            final Path directory,
            final Path source,
            final Path target,
            final ResidentPersistentBarrelFileReference ownerReference,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final Path claim = target.resolveSibling(target.getFileName().toString() + ".claim.tmp");
        for (int attempt = 0; attempt < CLAIM_ATTEMPTS; attempt++) {
            boolean claimed = false;
            try {
                Files.createFile(claim);
                claimed = true;
                final ResidentPersistentLocalLexicon.ReadResult existing =
                        ResidentPersistentLocalLexicon.readIfPresent(directory, ownerReference, bounds);
                if (existing.available()) {
                    return PublicationResult.concurrentWinner(existing.descriptor());
                }
                if (existing.present()) {
                    return PublicationResult.unavailableExisting(target, existing.reason(), existing.cause());
                }
                publishAbsentCanonical(source, target, policy);
                ResidentPersistentIo.forceDirectory(directory, policy);
                return PublicationResult.published(ResidentPersistentLocalLexicon.read(target, ownerReference, bounds));
            } catch (final FileAlreadyExistsException exception) {
                final ResidentPersistentLocalLexicon.ReadResult existing =
                        ResidentPersistentLocalLexicon.readIfPresent(directory, ownerReference, bounds);
                if (existing.available()) {
                    return PublicationResult.concurrentWinner(existing.descriptor());
                }
                if (existing.present()) {
                    return PublicationResult.unavailableExisting(target, existing.reason(), existing.cause());
                }
            } finally {
                if (claimed) {
                    Files.deleteIfExists(claim);
                }
            }
        }
        return PublicationResult.unavailableExisting(
                target,
                "local lexicon publication claim already exists",
                null);
    }

    static void publishAbsentCanonical(
            final Path source,
            final Path target,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        try {
            Files.createLink(target, source);
        } catch (final FileAlreadyExistsException exception) {
            throw exception;
        } catch (final IOException | UnsupportedOperationException exception) {
            moveAbsentCanonical(source, target, policy, exception);
        }
    }

    private static void moveAbsentCanonical(
            final Path source,
            final Path target,
            final ResidentManifestPublicationPolicy policy,
            final Exception linkFailure) throws IOException {
        if (Files.exists(target)) {
            throw new FileAlreadyExistsException(target.toString());
        }
        try {
            /*
             * The createLink path above is the preferred create-new publication primitive because it cannot replace an
             * existing target. Some filesystems disallow hard links; in that case the target-specific claim file
             * serializes cooperating lazy builders, and this move is issued without REPLACE_EXISTING. Non-cooperating
             * external writers are still treated as filesystem interference rather than a supported publication race.
             */
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (final FileAlreadyExistsException exception) {
            throw exception;
        } catch (final AtomicMoveNotSupportedException exception) {
            if (policy.requireAtomicMove()) {
                final ManifestCommitException publicationFailure = new ManifestCommitException(
                        "Required atomic move is not supported for lazy local lexicon publication.",
                        exception);
                publicationFailure.addSuppressed(linkFailure);
                throw publicationFailure;
            }
            Files.move(source, target);
        }
    }

    /**
     * Result of a replace-free lazy sidecar publication attempt.
     */
    record PublicationResult(
            boolean published,
            boolean existingWon,
            boolean available,
            Path path,
            ResidentPersistentLocalLexicon.Descriptor descriptor,
            String unavailableReason,
            Throwable cause) {

        static PublicationResult existing(final ResidentPersistentLocalLexicon.Descriptor descriptor) {
            return new PublicationResult(false, false, true, descriptor.file(), descriptor, null, null);
        }

        static PublicationResult published(final ResidentPersistentLocalLexicon.Descriptor descriptor) {
            return new PublicationResult(true, false, true, descriptor.file(), descriptor, null, null);
        }

        static PublicationResult concurrentWinner(final ResidentPersistentLocalLexicon.Descriptor descriptor) {
            return new PublicationResult(false, true, true, descriptor.file(), descriptor, null, null);
        }

        static PublicationResult unavailableExisting(
                final Path path,
                final String reason,
                final Throwable cause) {
            return new PublicationResult(false, false, false, path, null, reason, cause);
        }

        PublicationResult {
            path = Objects.requireNonNull(path, "path");
            if (available) {
                descriptor = Objects.requireNonNull(descriptor, "descriptor");
            }
        }
    }
}
