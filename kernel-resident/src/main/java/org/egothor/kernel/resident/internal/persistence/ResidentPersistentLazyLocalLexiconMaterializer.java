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
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Internal service for lazy owner-bound {@code .gdblx} materialization and reuse.
 */
final class ResidentPersistentLazyLocalLexiconMaterializer {

    private static final int CLAIM_ATTEMPTS = 1024;
    private static final int COMPARE_BUFFER_BYTES = 4096;
    private static final SourceValidation TERM_BYTES_MISMATCH = SourceValidation.invalidResult(
            new CorruptBarrelException(
                    "Lazy local lexicon term bytes do not match authoritative canonical term evidence."));

    private ResidentPersistentLazyLocalLexiconMaterializer() {
    }

    static ResidentPersistentLazyLocalLexiconResult ensure(
            final Path directory,
            final ResidentPersistentEncodedBarrel owner,
            final boolean manifestReferencedMandatoryLocalLexicon,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(policy, "policy").validateImplemented();
        Objects.requireNonNull(bounds, "bounds");
        final ResidentPersistentBarrelFileReference ownerReference = owner.fileReference();
        final Path target = directory.resolve(ResidentPersistentFormat.localLexiconFileName(
                ownerReference.barrelId(),
                ownerReference.barrelGeneration()));
        if (manifestReferencedMandatoryLocalLexicon) {
            return ResidentPersistentLazyLocalLexiconResult.unavailable(
                    ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED,
                    target,
                    "Lazy local lexicon materialization must not modify a manifest-referenced mandatory local lexicon.",
                    null);
        }
        try {
            Files.createDirectories(directory);
            final ResidentPersistentLocalLexicon.ReadResult existing =
                    ResidentPersistentLocalLexicon.readIfPresent(directory, ownerReference, bounds);
            if (existing.available()) {
                final SourceValidation validation = validateAgainstAuthoritativeEvidence(existing.descriptor(), owner);
                if (validation.valid()) {
                    return ResidentPersistentLazyLocalLexiconResult.existing(existing.descriptor());
                }
                return rebuildInvalidExisting(directory, target, owner, policy, bounds, validation.failure());
            }
            if (existing.present()) {
                if (isValidMandatoryLocalLexicon(target, owner, bounds)) {
                    return ResidentPersistentLazyLocalLexiconResult.unavailable(
                            ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED,
                            target,
                            "A valid mandatory-mode local lexicon is present at the owner-bound path; lazy materialization will not modify it.",
                            existing.cause());
                }
                return rebuildInvalidExisting(directory, target, owner, policy, bounds, existing.cause());
            }
            if (!owner.canonicalTermEvidence().present()) {
                return ResidentPersistentLazyLocalLexiconResult.unavailable(
                        ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE,
                        target,
                        "Missing lazy local lexicon cannot be rebuilt because the owner barrel has no canonical term evidence.",
                        null);
            }
            return publishMissing(directory, target, owner, policy, bounds);
        } catch (final IOException exception) {
            return ResidentPersistentLazyLocalLexiconResult.unavailable(
                    ResidentPersistentLazyLocalLexiconResult.Status.FAILED_IO_OR_PUBLICATION,
                    target,
                    "Lazy local lexicon materialization failed during filesystem publication.",
                    exception);
        } catch (final CorruptBarrelException | IllegalArgumentException | ArithmeticException exception) {
            return ResidentPersistentLazyLocalLexiconResult.unavailable(
                    ResidentPersistentLazyLocalLexiconResult.Status.FAILED_MALFORMED_SOURCE_EVIDENCE,
                    target,
                    "Lazy local lexicon materialization failed while reading authoritative canonical term evidence.",
                    exception);
        }
    }

    private static ResidentPersistentLazyLocalLexiconResult rebuildInvalidExisting(
            final Path directory,
            final Path target,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final Throwable invalidCause) throws IOException {
        if (!owner.canonicalTermEvidence().present()) {
            return ResidentPersistentLazyLocalLexiconResult.unavailable(
                    ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE,
                    target,
                    "Invalid lazy local lexicon cannot be rebuilt because the owner barrel has no canonical term evidence.",
                    invalidCause);
        }
        return publishAfterDiscardingInvalidExisting(directory, target, owner, policy, bounds);
    }

    private static ResidentPersistentLazyLocalLexiconResult publishMissing(
            final Path directory,
            final Path target,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final Path temporary = writeTemporary(directory, target, owner, policy, bounds);
            return publishPrepared(directory, target, temporary, owner, policy, bounds, null);
    }

    private static ResidentPersistentLazyLocalLexiconResult publishAfterDiscardingInvalidExisting(
            final Path directory,
            final Path target,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final Path temporary = writeTemporary(directory, target, owner, policy, bounds);
        return publishPrepared(directory, target, temporary, owner, policy, bounds, null);
    }

    private static ResidentPersistentLazyLocalLexiconResult publishPrepared(
            final Path directory,
            final Path target,
            final Path temporary,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds,
            final Path alreadyDiscardedPath) throws IOException {
        final ResidentPersistentBarrelFileReference ownerReference = owner.fileReference();
        Path discardedPath = alreadyDiscardedPath;
        final ResidentPersistentLocalLexicon.ReadResult existing =
                ResidentPersistentLocalLexicon.readIfPresent(directory, ownerReference, bounds);
        if (existing.available()) {
            final SourceValidation validation = validateAgainstAuthoritativeEvidence(existing.descriptor(), owner);
            if (validation.valid()) {
                return ResidentPersistentLazyLocalLexiconResult.concurrentWinner(
                        existing.descriptor(),
                        discardedPath);
            }
            discardedPath = discardExistingCanonical(target, policy);
        } else if (existing.present()) {
            if (isValidMandatoryLocalLexicon(target, owner, bounds)) {
                return ResidentPersistentLazyLocalLexiconResult.unavailable(
                        ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED,
                        target,
                        "A valid mandatory-mode local lexicon is present at the owner-bound path; lazy materialization will not modify it.",
                        existing.cause());
            }
            discardedPath = discardExistingCanonical(target, policy);
        }
        try {
            ResidentPersistentLocalLexiconWriter.publishAbsentCanonical(temporary, target, policy);
            ResidentPersistentIo.forceDirectory(directory, policy);
        } catch (final FileAlreadyExistsException exception) {
            final ResidentPersistentLocalLexicon.ReadResult winner =
                    ResidentPersistentLocalLexicon.readIfPresent(directory, ownerReference, bounds);
            if (winner.available()) {
                final SourceValidation validation = validateAgainstAuthoritativeEvidence(winner.descriptor(), owner);
                if (validation.valid()) {
                    return ResidentPersistentLazyLocalLexiconResult.concurrentWinner(winner.descriptor(), discardedPath);
                }
            }
            throw exception;
        }
        final ResidentPersistentLocalLexicon.Descriptor descriptor =
                ResidentPersistentLocalLexicon.read(target, ownerReference, bounds);
        final SourceValidation validation = validateAgainstAuthoritativeEvidence(descriptor, owner);
        if (!validation.valid()) {
            throw new CorruptBarrelException("Published lazy local lexicon does not match authoritative evidence.",
                    validation.failure());
        }
        Files.deleteIfExists(temporary);
        return ResidentPersistentLazyLocalLexiconResult.built(descriptor, discardedPath);
    }

    private static Path writeTemporary(
            final Path directory,
            final Path target,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentManifestPublicationPolicy policy,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        final ResidentCanonicalTermEvidence evidence =
                ResidentPersistentCanonicalTermEvidence.materialize(owner.canonicalTermEvidence());
        if (evidence.count() == 0) {
            throw new CorruptBarrelException("Authoritative canonical term evidence is absent.");
        }
        final byte[] bytes = ResidentPersistentLocalLexicon.toBytes(
                owner.fileReference(),
                owner.postingIndex(),
                evidence,
                bounds);
        bounds.validateLocalLexiconTempFileBytes(bytes.length);
        final Path temporary = Files.createTempFile(directory, target.getFileName().toString(), ".tmp");
        try (FileChannel channel = FileChannel.open(
                temporary,
                StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ResidentPersistentIo.writeFully(channel, bytes);
            ResidentPersistentIo.forceFile(channel, policy);
        }
        ResidentPersistentLocalLexicon.readTemporary(temporary, owner.fileReference(), bounds);
        return temporary;
    }

    private static Path discardExistingCanonical(
            final Path target,
            final ResidentManifestPublicationPolicy policy) throws IOException {
        for (int attempt = 0; attempt < CLAIM_ATTEMPTS; attempt++) {
            final Path discarded = target.resolveSibling(discardedFileName(target, attempt));
            try {
                Files.move(target, discarded, StandardCopyOption.ATOMIC_MOVE);
                return discarded;
            } catch (final NoSuchFileException exception) {
                return null;
            } catch (final FileAlreadyExistsException exception) {
                continue;
            } catch (final AtomicMoveNotSupportedException exception) {
                if (policy.requireAtomicMove()) {
                    throw exception;
                }
                try {
                    Files.move(target, discarded);
                    return discarded;
                } catch (final FileAlreadyExistsException retry) {
                    continue;
                }
            }
        }
        throw new FileAlreadyExistsException("No discard path is available for invalid lazy local lexicon sidecar.");
    }

    private static boolean isValidMandatoryLocalLexicon(
            final Path target,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentPersistentResourceBounds bounds) {
        try {
            ResidentPersistentLocalLexicon.readMandatoryTemporary(target, owner.fileReference(), bounds);
            return true;
        } catch (final IOException | CorruptBarrelException | IllegalArgumentException | ArithmeticException exception) {
            return false;
        }
    }

    private static String discardedFileName(final Path target, final int attempt) {
        final String fileName = target.getFileName().toString();
        if (attempt == 0) {
            return fileName + ".invalid.tmp";
        }
        return fileName + ".invalid-" + attempt + ".tmp";
    }

    private static SourceValidation validateAgainstAuthoritativeEvidence(
            final ResidentPersistentLocalLexicon.Descriptor descriptor,
            final ResidentPersistentEncodedBarrel owner) throws IOException {
        final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor evidence =
                owner.canonicalTermEvidence();
        if (!evidence.present()) {
            return SourceValidation.invalidResult(new CorruptBarrelException(
                    "Owner barrel has no authoritative canonical term evidence."));
        }
        if (descriptor.termCount() != evidence.entryCount()) {
            return SourceValidation.invalidResult(new CorruptBarrelException(
                    "Lazy local lexicon term count does not match authoritative canonical term evidence."));
        }
        final ResidentEncodedPostingIndex postingIndex = owner.postingIndex();
        try (FileChannel lexiconChannel = descriptor.openValidatedChannel();
                FileChannel evidenceChannel = evidence.openValidatedChannel()) {
            final ByteBuffer lexiconBuffer = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
            final ByteBuffer evidenceBuffer = ByteBuffer.allocate(COMPARE_BUFFER_BYTES);
            for (int index = 0; index < descriptor.termCount(); index++) {
                final SourceValidation metadata = validateEntryMetadata(descriptor, evidence, postingIndex, index);
                if (!metadata.valid()) {
                    return metadata;
                }
                final int comparison = compareBytes(
                        lexiconChannel,
                        descriptor.arenaOffset() + descriptor.byteOffsetAt(index),
                        evidenceChannel,
                        evidence.arenaOffset() + evidence.byteOffsetAt(index),
                        descriptor.byteLengthAt(index),
                        lexiconBuffer,
                        evidenceBuffer);
                if (comparison != 0) {
                    return TERM_BYTES_MISMATCH;
                }
            }
        }
        return SourceValidation.validResult();
    }

    private static SourceValidation validateEntryMetadata(
            final ResidentPersistentLocalLexicon.Descriptor descriptor,
            final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor evidence,
            final ResidentEncodedPostingIndex postingIndex,
            final int index) {
        if (descriptor.fieldIdAt(index) != evidence.fieldIdAt(index)
                || !descriptor.analyzerIdAt(index).equals(evidence.analyzerIdAt(index))
                || descriptor.hashHighAt(index) != evidence.hashHighAt(index)
                || descriptor.hashLowAt(index) != evidence.hashLowAt(index)
                || descriptor.byteLengthAt(index) != evidence.byteLengthAt(index)) {
            return SourceValidation.invalidResult(new CorruptBarrelException(
                    "Lazy local lexicon entry metadata does not match authoritative canonical term evidence."));
        }
        final int postingCount = postingIndex.postingCountForFieldTermKey(
                descriptor.fieldIdAt(index),
                descriptor.hashHighAt(index),
                descriptor.hashLowAt(index));
        if (postingCount != descriptor.postingCountAt(index)) {
            return SourceValidation.invalidResult(new CorruptBarrelException(
                    "Lazy local lexicon posting count does not match the owner posting dictionary."));
        }
        return SourceValidation.validResult();
    }

    private static int compareBytes(
            final FileChannel leftChannel,
            final long leftOffset,
            final FileChannel rightChannel,
            final long rightOffset,
            final int length,
            final ByteBuffer leftBuffer,
            final ByteBuffer rightBuffer) throws IOException {
        int compared = 0;
        while (compared < length) {
            final int chunk = Math.min(leftBuffer.capacity(), length - compared);
            leftBuffer.clear();
            rightBuffer.clear();
            leftBuffer.limit(chunk);
            rightBuffer.limit(chunk);
            ResidentPersistentLocalLexicon.readFully(
                    leftChannel,
                    leftBuffer,
                    leftOffset + compared,
                    "Persistent local lexicon file is truncated during source comparison.");
            ResidentPersistentLocalLexicon.readFully(
                    rightChannel,
                    rightBuffer,
                    rightOffset + compared,
                    "Persistent canonical term evidence file is truncated during local lexicon comparison.");
            for (int index = 0; index < chunk; index++) {
                final int left = leftBuffer.get(index) & 0xff;
                final int right = rightBuffer.get(index) & 0xff;
                if (left != right) {
                    return left < right ? -1 : 1;
                }
            }
            compared += chunk;
        }
        return 0;
    }

    private record SourceValidation(boolean valid, Throwable failure) {

        static SourceValidation validResult() {
            return new SourceValidation(true, null);
        }

        static SourceValidation invalidResult(final Throwable failure) {
            return new SourceValidation(false, Objects.requireNonNull(failure, "failure"));
        }
    }
}
