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
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Single-process synchronized append-only audit log store.
 */
final class AuditLogStore {

    private static final String AUDIT_DIRECTORY = "audit";
    private static final String SEGMENTS_DIRECTORY = "segments";
    private static final String STATE_FILE = "chain-state.json";

    private final AuditLogConfiguration configuration;
    private final AuditStorageBackend storageBackend;
    private final AuditJsonCodec codec;
    private final Path auditDirectory;
    private final Path segmentsDirectory;
    private final Path stateFile;
    private final ReentrantLock appendLock;
    private AuditChainState state;

    private AuditLogStore(
            final AuditLogConfiguration configuration,
            final AuditStorageBackend storageBackend,
            final AuditChainState state) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.storageBackend = Objects.requireNonNull(storageBackend, "storageBackend");
        this.codec = new AuditJsonCodec();
        this.auditDirectory = configuration.serverRoot().resolve(AUDIT_DIRECTORY).normalize();
        this.segmentsDirectory = auditDirectory.resolve(SEGMENTS_DIRECTORY).normalize();
        this.stateFile = auditDirectory.resolve(STATE_FILE).normalize();
        this.appendLock = new ReentrantLock();
        this.state = Objects.requireNonNull(state, "state");
    }

    static AuditLogStore open(final AuditLogConfiguration configuration) {
        return open(configuration, new FileAuditStorageBackend());
    }

    static AuditLogStore open(final AuditLogConfiguration configuration, final AuditStorageBackend storageBackend) {
        final AuditLogConfiguration validated = Objects.requireNonNull(configuration, "configuration");
        final Path auditDirectory = validated.serverRoot().resolve(AUDIT_DIRECTORY).normalize();
        final Path stateFile = auditDirectory.resolve(STATE_FILE).normalize();
        final AuditJsonCodec codec = new AuditJsonCodec();
        try {
            Files.createDirectories(auditDirectory.resolve(SEGMENTS_DIRECTORY));
            final AuditLogVerifier verifier = new AuditLogVerifier();
            final AuditVerificationResult verification = verifier.verify(validated.serverRoot());
            if (!verification.valid()) {
                throw new AuditException("Existing audit log failed verification.");
            }
            final AuditChainState state = Files.isRegularFile(stateFile)
                    ? codec.decodeState(Files.readString(stateFile, StandardCharsets.UTF_8))
                    : AuditChainState.empty(validated.clock().instant());
            return new AuditLogStore(validated, storageBackend, state);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to initialize audit log store.", exception);
        }
    }

    AuditAppendResult append(final AuditEventData eventData) {
        Objects.requireNonNull(eventData, "eventData");
        if (configuration.failurePolicy() == AuditFailurePolicy.DISABLED) {
            return AuditAppendResult.disabledResult();
        }
        appendLock.lock();
        try {
            return appendLocked(eventData);
        } finally {
            appendLock.unlock();
        }
    }

    private AuditAppendResult appendLocked(final AuditEventData eventData) {
        try {
            rotateByAgeIfNeeded(eventData.eventTime());
            byte[] bytes = buildLineBytes(eventData);
            if (bytes.length > AuditValidation.MAX_EVENT_BYTES || bytes.length > configuration.maxSegmentBytes()) {
                throw new AuditException("Audit event exceeds configured size bounds.");
            }
            final Path activeSegmentPath = segmentPath(state.activeSegmentIndex());
            final long currentSize = Files.isRegularFile(activeSegmentPath) ? Files.size(activeSegmentPath) : 0L;
            if (currentSize > 0L && Math.addExact(currentSize, bytes.length) > configuration.maxSegmentBytes()) {
                forceSegmentBoundary(activeSegmentPath);
                state = new AuditChainState(
                        state.lastEventSequence(),
                        state.lastEventHash(),
                        Math.addExact(state.activeSegmentIndex(), 1L),
                        0L,
                        eventData.eventTime());
                bytes = buildLineBytes(eventData);
            }
            final AuditEventRecord record = codec.decodeLine(new String(bytes, StandardCharsets.UTF_8).stripTrailing());
            storageBackend.appendLine(segmentPath(state.activeSegmentIndex()), bytes, configuration.flushPolicy());
            state = new AuditChainState(
                    record.eventSequence(),
                    record.eventHash(),
                    state.activeSegmentIndex(),
                    record.segmentSequence(),
                    state.activeSegmentStartedAt());
            storageBackend.writeState(stateFile, codec.encodeState(state), configuration.flushPolicy());
            return AuditAppendResult.appendedResult();
        } catch (final IOException exception) {
            if (configuration.failurePolicy() == AuditFailurePolicy.BEST_EFFORT) {
                return AuditAppendResult.bestEffortFailure();
            }
            throw new AuditException("Audit append failed.", exception);
        } catch (final AuditException exception) {
            if (configuration.failurePolicy() == AuditFailurePolicy.BEST_EFFORT) {
                return AuditAppendResult.bestEffortFailure();
            }
            throw exception;
        }
    }

    Path auditDirectory() {
        return auditDirectory;
    }

    Path segmentsDirectory() {
        return segmentsDirectory;
    }

    Path stateFile() {
        return stateFile;
    }

    private AuditEventRecord buildRecord(final AuditEventData eventData, final String eventHash) {
        return new AuditEventRecord(
                AuditValidation.EVENT_VERSION,
                Math.addExact(state.lastEventSequence(), 1L),
                segmentId(state.activeSegmentIndex()),
                Math.addExact(state.activeSegmentSequence(), 1L),
                eventData.eventTime(),
                eventData.eventType(),
                eventData.requestId().value(),
                eventData.correlationId().value(),
                eventData.actor(),
                eventData.resource(),
                eventData.action(),
                eventData.outcome(),
                eventData.reasonCode(),
                eventData.redactionProfile(),
                eventData.payload(),
                state.lastEventHash(),
                eventHash);
    }

    private byte[] buildLineBytes(final AuditEventData eventData) {
        final AuditEventRecord placeholder = buildRecord(eventData, AuditValidation.GENESIS_HASH);
        final String eventHash = AuditHashes.sha256Hex(codec.encodeBody(placeholder));
        final AuditEventRecord record = buildRecord(eventData, eventHash);
        final String line = codec.encodeLine(record) + '\n';
        return AuditValidation.encodeUtf8Strict(line, "audit event line");
    }

    private void rotateByAgeIfNeeded(final Instant eventTime) throws IOException {
        final Path segmentPath = segmentPath(state.activeSegmentIndex());
        final long currentSize = Files.isRegularFile(segmentPath) ? Files.size(segmentPath) : 0L;
        final Duration age = Duration.between(state.activeSegmentStartedAt(), eventTime);
        if (currentSize > 0L && age.compareTo(configuration.maxSegmentAge()) >= 0) {
            forceSegmentBoundary(segmentPath);
            state = new AuditChainState(
                    state.lastEventSequence(),
                    state.lastEventHash(),
                    Math.addExact(state.activeSegmentIndex(), 1L),
                    0L,
                    eventTime);
        }
    }

    private void forceSegmentBoundary(final Path segmentPath) throws IOException {
        if (configuration.flushPolicy() == AuditFlushPolicy.FORCE_EACH_SEGMENT_OR_BATCH) {
            storageBackend.forceSegment(segmentPath);
        }
    }

    private Path segmentPath(final long segmentIndex) {
        return segmentsDirectory.resolve(segmentId(segmentIndex) + ".jsonl");
    }

    static String segmentId(final long segmentIndex) {
        if (segmentIndex <= 0L || segmentIndex > 999_999L) {
            throw new AuditException("Audit segment index is outside the supported range.");
        }
        final String digits = Long.toString(segmentIndex);
        return "audit-" + "0".repeat(6 - digits.length()) + digits;
    }

    static long segmentIndex(final Path path) {
        final String fileName = path.getFileName().toString();
        if (!fileName.startsWith("audit-") || !fileName.endsWith(".jsonl") || fileName.length() != 18) {
            throw new AuditException("Audit segment filename is invalid.");
        }
        try {
            return Long.parseLong(fileName.substring(6, 12));
        } catch (final NumberFormatException exception) {
            throw new AuditException("Audit segment filename is invalid.", exception);
        }
    }

    static boolean isSegmentFile(final Path path) {
        final String fileName = path.getFileName().toString();
        return fileName.startsWith("audit-") && fileName.endsWith(".jsonl") && fileName.length() == 18;
    }

    static boolean hasAnySegment(final Path segmentsDirectory) throws IOException {
        if (!Files.isDirectory(segmentsDirectory)) {
            return false;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(segmentsDirectory)) {
            for (final Path path : stream) {
                if (isSegmentFile(path)) {
                    return true;
                }
            }
        }
        return false;
    }
}
