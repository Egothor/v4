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
import java.io.UncheckedIOException;
import java.io.BufferedReader;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Internal verifier for local audit JSONL segments and chain-state tail checkpoint.
 */
final class AuditLogVerifier {

    private static final String AUDIT_DIRECTORY = "audit";
    private static final String SEGMENTS_DIRECTORY = "segments";
    private static final String STATE_FILE = "chain-state.json";

    private final AuditJsonCodec codec = new AuditJsonCodec();
    private final long maxVerificationSegmentBytes;
    private final long maxVerificationEvents;

    AuditLogVerifier() {
        this(AuditValidation.MAX_VERIFICATION_SEGMENT_BYTES, AuditValidation.MAX_VERIFICATION_EVENTS);
    }

    AuditLogVerifier(final long maxVerificationSegmentBytes, final long maxVerificationEvents) {
        if (maxVerificationSegmentBytes <= 0L || maxVerificationEvents <= 0L) {
            throw new AuditException("Audit verification bounds must be positive.");
        }
        this.maxVerificationSegmentBytes = maxVerificationSegmentBytes;
        this.maxVerificationEvents = maxVerificationEvents;
    }

    AuditVerificationResult verify(final Path serverRoot) {
        final Path auditDirectory = serverRoot.toAbsolutePath().normalize().resolve(AUDIT_DIRECTORY).normalize();
        final Path segmentsDirectory = auditDirectory.resolve(SEGMENTS_DIRECTORY).normalize();
        final Path stateFile = auditDirectory.resolve(STATE_FILE).normalize();
        try {
            if (!Files.exists(auditDirectory)) {
                return AuditVerificationResult.valid(0L, 0L);
            }
            final List<Path> segments = segments(segmentsDirectory);
            if (segments.isEmpty()) {
                return Files.exists(stateFile)
                        ? AuditVerificationResult.invalid("STATE_WITHOUT_SEGMENTS")
                        : AuditVerificationResult.valid(0L, 0L);
            }
            String expectedPreviousHash = AuditValidation.GENESIS_HASH;
            long expectedEventSequence = 1L;
            long expectedSegmentIndex = 1L;
            long eventCount = 0L;
            for (final Path segment : segments) {
                final long segmentIndex = AuditLogStore.segmentIndex(segment);
                if (segmentIndex != expectedSegmentIndex) {
                    return AuditVerificationResult.invalid("SEGMENT_SEQUENCE_GAP");
                }
                final SegmentVerification segmentVerification = verifySegment(
                        segment,
                        expectedPreviousHash,
                        expectedEventSequence,
                        segmentIndex);
                if (!segmentVerification.valid()) {
                    return AuditVerificationResult.invalid(segmentVerification.diagnosticCode());
                }
                expectedPreviousHash = segmentVerification.lastHash();
                expectedEventSequence = segmentVerification.nextEventSequence();
                eventCount += segmentVerification.eventCount();
                expectedSegmentIndex++;
            }
            if (!Files.isRegularFile(stateFile)) {
                return AuditVerificationResult.invalid("CHAIN_STATE_MISSING");
            }
            final AuditChainState state = codec.decodeState(Files.readString(stateFile, StandardCharsets.UTF_8));
            if (state.lastEventSequence() != expectedEventSequence - 1L
                    || !state.lastEventHash().equals(expectedPreviousHash)
                    || state.activeSegmentIndex() != expectedSegmentIndex - 1L) {
                return AuditVerificationResult.invalid("CHAIN_STATE_MISMATCH");
            }
            return AuditVerificationResult.valid(eventCount, segments.size());
        } catch (final MalformedInputException exception) {
            return AuditVerificationResult.invalid("MALFORMED_UTF8");
        } catch (final AuditException exception) {
            return AuditVerificationResult.invalid("INVALID_AUDIT_LOG");
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to verify audit log.", exception);
        }
    }

    private SegmentVerification verifySegment(
            final Path segment,
            final String startingPreviousHash,
            final long startingEventSequence,
            final long segmentIndex) throws IOException {
        final long size = Files.size(segment);
        if (size <= 0L) {
            return SegmentVerification.invalid("EMPTY_SEGMENT");
        }
        if (size > maxVerificationSegmentBytes) {
            return SegmentVerification.invalid("SEGMENT_TOO_LARGE");
        }
        String previousHash = startingPreviousHash;
        long expectedEventSequence = startingEventSequence;
        long expectedSegmentSequence = 1L;
        long eventCount = 0L;
        try (BufferedReader reader = Files.newBufferedReader(segment, StandardCharsets.UTF_8)) {
            String line = reader.readLine();
            while (line != null) {
                eventCount++;
                if (eventCount > maxVerificationEvents) {
                    return SegmentVerification.invalid("TOO_MANY_EVENTS");
                }
                final byte[] lineBytes = AuditValidation.encodeUtf8Strict(line, "audit verification line");
                if (line.isBlank() || lineBytes.length > AuditValidation.MAX_LINE_BYTES) {
                    return SegmentVerification.invalid("INVALID_LINE");
                }
                final AuditEventRecord record = codec.decodeLine(line);
                if (!codec.encodeLine(record).equals(line)) {
                    return SegmentVerification.invalid("NON_CANONICAL_LINE");
                }
                if (!record.segmentId().equals(AuditLogStore.segmentId(segmentIndex))
                        || record.eventSequence() != expectedEventSequence
                        || record.segmentSequence() != expectedSegmentSequence
                        || !record.previousEventHash().equals(previousHash)) {
                    return SegmentVerification.invalid("CHAIN_MISMATCH");
                }
                final String expectedHash = AuditHashes.sha256Hex(codec.encodeBody(record));
                if (!record.eventHash().equals(expectedHash)) {
                    return SegmentVerification.invalid("EVENT_HASH_MISMATCH");
                }
                previousHash = record.eventHash();
                expectedEventSequence++;
                expectedSegmentSequence++;
                line = reader.readLine();
            }
        }
        if (eventCount == 0L) {
            return SegmentVerification.invalid("EMPTY_SEGMENT");
        }
        return SegmentVerification.valid(previousHash, expectedEventSequence, eventCount);
    }

    private static List<Path> segments(final Path segmentsDirectory) throws IOException {
        if (!Files.isDirectory(segmentsDirectory)) {
            return List.of();
        }
        final ArrayList<Path> segments = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(segmentsDirectory)) {
            for (final Path path : stream) {
                if (AuditLogStore.isSegmentFile(path)) {
                    segments.add(path);
                }
            }
        }
        segments.sort(Comparator.comparingLong(AuditLogStore::segmentIndex));
        return List.copyOf(segments);
    }

    private record SegmentVerification(
            boolean valid,
            String diagnosticCode,
            String lastHash,
            long nextEventSequence,
            long eventCount) {

        static SegmentVerification valid(
                final String lastHash,
                final long nextEventSequence,
                final long eventCount) {
            return new SegmentVerification(true, "VALID", lastHash, nextEventSequence, eventCount);
        }

        static SegmentVerification invalid(final String diagnosticCode) {
            return new SegmentVerification(false, diagnosticCode, AuditValidation.GENESIS_HASH, 0L, 0L);
        }
    }
}
