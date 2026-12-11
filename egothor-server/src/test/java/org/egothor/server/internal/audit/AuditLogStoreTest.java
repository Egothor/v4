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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for T8 local audit segment storage and verification.
 */
final class AuditLogStoreTest {

    private static final Instant BASE_TIME = Instant.parse("2026-06-04T12:00:00Z");
    private static final AuditContext CONTEXT = AuditContext.fixed("req-test-0001", "corr-test-0001");

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies first and repeated append create a valid chained log.
     */
    @Test
    void appendEventsAndVerifyChain() throws IOException {
        final AuditLogStore store = AuditLogStore.open(configuration(temporaryDirectory, BASE_TIME, 4096L));

        assertTrue(store.append(event("START", BASE_TIME)).appended());
        assertTrue(store.append(event("STOP", BASE_TIME.plusSeconds(1L))).appended());

        final Path segment = store.segmentsDirectory().resolve("audit-000001.jsonl");
        final List<String> lines = Files.readAllLines(segment, StandardCharsets.UTF_8);
        assertEquals(2, lines.size());
        final AuditJsonCodec codec = new AuditJsonCodec();
        final AuditEventRecord first = codec.decodeLine(lines.get(0));
        final AuditEventRecord second = codec.decodeLine(lines.get(1));
        assertEquals(AuditValidation.GENESIS_HASH, first.previousEventHash());
        assertEquals(first.eventHash(), second.previousEventHash());
        assertTrue(new AuditLogVerifier().verify(temporaryDirectory).valid());
    }

    /**
     * Verifies segment rotation by size chains the next segment from the previous segment tail.
     */
    @Test
    void rotationBySizeChainsAcrossSegments() throws IOException {
        final AuditLogStore store = AuditLogStore.open(configuration(temporaryDirectory, BASE_TIME, 1200L));

        store.append(eventWithPayload("ONE", BASE_TIME, "x".repeat(350)));
        store.append(eventWithPayload("TWO", BASE_TIME.plusSeconds(1L), "x".repeat(350)));
        store.append(eventWithPayload("THREE", BASE_TIME.plusSeconds(2L), "x".repeat(350)));

        final Path firstSegment = store.segmentsDirectory().resolve("audit-000001.jsonl");
        final Path secondSegment = store.segmentsDirectory().resolve("audit-000002.jsonl");
        assertTrue(Files.isRegularFile(firstSegment));
        assertTrue(Files.isRegularFile(secondSegment));
        final AuditJsonCodec codec = new AuditJsonCodec();
        final List<String> firstLines = Files.readAllLines(firstSegment, StandardCharsets.UTF_8);
        final List<String> secondLines = Files.readAllLines(secondSegment, StandardCharsets.UTF_8);
        final AuditEventRecord lastFirst = codec.decodeLine(firstLines.get(firstLines.size() - 1));
        final AuditEventRecord firstSecond = codec.decodeLine(secondLines.get(0));
        assertEquals(lastFirst.eventHash(), firstSecond.previousEventHash());
        assertTrue(new AuditLogVerifier().verify(temporaryDirectory).valid());
    }

    /**
     * Verifies segment rotation by age is deterministic.
     */
    @Test
    void rotationByTimeCreatesNextSegment() {
        final AuditLogStore store = AuditLogStore.open(configuration(
                temporaryDirectory,
                BASE_TIME,
                4096L,
                Duration.ofSeconds(5L),
                AuditFailurePolicy.FAIL_CLOSED));

        store.append(event("ONE", BASE_TIME));
        store.append(event("TWO", BASE_TIME.plusSeconds(6L)));

        assertTrue(Files.isRegularFile(store.segmentsDirectory().resolve("audit-000001.jsonl")));
        assertTrue(Files.isRegularFile(store.segmentsDirectory().resolve("audit-000002.jsonl")));
        assertTrue(new AuditLogVerifier().verify(temporaryDirectory).valid());
    }

    /**
     * Verifies temporary files are ignored as active segments.
     */
    @Test
    void tempFilesIgnoredAsActiveSegments() throws IOException {
        final AuditLogStore store = AuditLogStore.open(configuration(temporaryDirectory, BASE_TIME, 4096L));
        Files.writeString(store.segmentsDirectory().resolve("audit-000999.tmp"), "ignored", StandardCharsets.UTF_8);
        store.append(event("START", BASE_TIME));

        final AuditVerificationResult result = new AuditLogVerifier().verify(temporaryDirectory);
        assertTrue(result.valid());
        assertEquals(1L, result.segmentCount());
    }

    /**
     * Verifies synchronized append can safely serialize several same-process callers.
     */
    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void appendConcurrencySerializedInProcess() throws Exception {
        final AuditLogStore store = AuditLogStore.open(configuration(temporaryDirectory, BASE_TIME, 12000L));
        final ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            final List<Callable<Void>> tasks = List.of(
                    appendTask(store, 0),
                    appendTask(store, 1),
                    appendTask(store, 2),
                    appendTask(store, 3),
                    appendTask(store, 4),
                    appendTask(store, 5),
                    appendTask(store, 6),
                    appendTask(store, 7));
            final List<Future<Void>> futures = executor.invokeAll(tasks);
            for (final Future<Void> future : futures) {
                future.get();
            }
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5L, TimeUnit.SECONDS);
        }

        final AuditVerificationResult result = new AuditLogVerifier().verify(temporaryDirectory);
        assertTrue(result.valid());
        assertEquals(8L, result.eventCount());
    }

    /**
     * Verifies disabled and failure policies have explicit behavior.
     */
    @Test
    void disabledFailClosedAndBestEffortPolicies() {
        final AuditLogConfiguration disabled = configuration(
                temporaryDirectory.resolve("disabled"),
                BASE_TIME,
                4096L,
                Duration.ofMinutes(1L),
                AuditFailurePolicy.DISABLED);
        final AuditLogStore disabledStore = AuditLogStore.open(disabled);
        assertTrue(disabledStore.append(event("NOOP", BASE_TIME)).disabled());

        final AuditLogStore failClosed = AuditLogStore.open(
                configuration(
                        temporaryDirectory.resolve("fail-closed"),
                        BASE_TIME,
                        4096L,
                        Duration.ofMinutes(1L),
                        AuditFailurePolicy.FAIL_CLOSED),
                new FailingStorageBackend());
        assertThrows(AuditException.class, () -> failClosed.append(event("FAIL", BASE_TIME)));

        final AuditLogStore bestEffort = AuditLogStore.open(
                configuration(
                        temporaryDirectory.resolve("best-effort"),
                        BASE_TIME,
                        4096L,
                        Duration.ofMinutes(1L),
                        AuditFailurePolicy.BEST_EFFORT),
                new FailingStorageBackend());
        assertEquals("BEST_EFFORT_APPEND_FAILED", bestEffort.append(event("FAIL", BASE_TIME)).diagnosticCode());
    }

    /**
     * Verifies tamper attempts are detected by verifier checks.
     */
    @Test
    void verifierDetectsTamperCases() throws IOException {
        assertTamperFails(lines -> lines.set(0, lines.get(0).replace("START", "ALTERED")));
        assertTamperFails(lines -> lines.remove(0));
        assertTamperFails(lines -> {
            final String first = lines.get(0);
            lines.set(0, lines.get(1));
            lines.set(1, first);
        });
        assertTamperFails(lines -> lines.set(1, lines.get(1).replace(
                "\"previousEventHash\":\"",
                "\"previousEventHash\":\"ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff")));
        assertTamperFails(lines -> lines.set(1, lines.get(1).replace(
                "\"eventHash\":\"",
                "\"eventHash\":\"ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff")));
    }

    /**
     * Verifies semantically equivalent but non-canonical JSON rewrites fail verification.
     */
    @Test
    void verifierRejectsNonCanonicalJsonLines() throws IOException {
        assertTamperFails(lines -> lines.set(0, swapHashFieldOrder(lines.get(0))));
        assertTwoFieldPayloadTamperFails(lines -> lines.set(0, swapPayloadFieldOrder(lines.get(0))));
        assertTamperFails(lines -> lines.set(0, lines.get(0).replace("START", "ST\\u0041RT")));

        final Path root = Files.createTempDirectory(temporaryDirectory, "canonical");
        final AuditLogStore store = AuditLogStore.open(configuration(root, BASE_TIME, 4096L));
        store.append(eventWithTwoPayloadFields("START", BASE_TIME));
        assertTrue(new AuditLogVerifier().verify(root).valid());
    }

    /**
     * Verifies audit text accepts only valid Unicode scalar values.
     */
    @Test
    void unicodeScalarValidationRejectsMalformedText() throws IOException {
        assertThrows(AuditException.class, () -> eventWithPayload("BAD", BASE_TIME, "\uD800"));
        assertThrows(AuditException.class, () -> eventWithPayload("BAD", BASE_TIME, "\uDC00"));
        assertThrows(AuditException.class, () -> eventWithPayload("BAD", BASE_TIME, "control\u0001"));
        assertThrows(AuditException.class, () -> new AuditJsonCodec().decodeLine(
                "{\"payload\":\"\\uD800\"}"));
        assertThrows(AuditException.class, () -> new AuditJsonCodec().decodeLine(
                "{\"payload\":\"\\uDC00\"}"));

        final AuditLogStore store = AuditLogStore.open(configuration(temporaryDirectory, BASE_TIME, 4096L));
        store.append(eventWithPayload("UNICODE", BASE_TIME, "rocket-\uD83D\uDE80"));
        final Path segment = store.segmentsDirectory().resolve("audit-000001.jsonl");
        final List<String> lines = Files.readAllLines(segment, StandardCharsets.UTF_8);
        final AuditEventRecord record = new AuditJsonCodec().decodeLine(lines.get(0));
        assertEquals("rocket-\uD83D\uDE80", record.payload().get("payload"));
        assertTrue(new AuditLogVerifier().verify(temporaryDirectory).valid());
    }

    /**
     * Verifies invalid, truncated, and oversized lines fail controlled verification.
     */
    @Test
    void verifierRejectsInvalidTruncatedAndOversizedLines() throws IOException {
        final AuditLogStore store = AuditLogStore.open(configuration(temporaryDirectory, BASE_TIME, 4096L));
        store.append(event("START", BASE_TIME));
        final Path segment = store.segmentsDirectory().resolve("audit-000001.jsonl");
        Files.writeString(segment, "{invalid-json}\n", StandardCharsets.UTF_8);
        assertFalse(new AuditLogVerifier().verify(temporaryDirectory).valid());

        final Path secondRoot = temporaryDirectory.resolve("truncated");
        final AuditLogStore secondStore = AuditLogStore.open(configuration(secondRoot, BASE_TIME, 4096L));
        secondStore.append(event("START", BASE_TIME));
        Files.writeString(secondStore.segmentsDirectory().resolve("audit-000001.jsonl"), "", StandardCharsets.UTF_8);
        assertFalse(new AuditLogVerifier().verify(secondRoot).valid());

        final Path thirdRoot = temporaryDirectory.resolve("oversized");
        final AuditLogStore thirdStore = AuditLogStore.open(configuration(thirdRoot, BASE_TIME, 4096L));
        thirdStore.append(event("START", BASE_TIME));
        Files.writeString(
                thirdStore.segmentsDirectory().resolve("audit-000001.jsonl"),
                "x".repeat(AuditValidation.MAX_LINE_BYTES + 1),
                StandardCharsets.UTF_8);
        assertFalse(new AuditLogVerifier().verify(thirdRoot).valid());
    }

    /**
     * Verifies verifier rejects oversized segments and excessive event counts before unbounded reads.
     */
    @Test
    void verifierRejectsOversizedSegmentsAndTooManyEvents() throws IOException {
        final Path oversizedRoot = temporaryDirectory.resolve("oversized-segment");
        final Path segments = oversizedRoot.resolve("audit").resolve("segments");
        Files.createDirectories(segments);
        Files.writeString(
                segments.resolve("audit-000001.jsonl"),
                "x".repeat(256),
                StandardCharsets.UTF_8);
        assertFalse(new AuditLogVerifier(64L, 10L).verify(oversizedRoot).valid());

        final Path tooManyRoot = temporaryDirectory.resolve("too-many-events");
        final AuditLogStore store = AuditLogStore.open(configuration(tooManyRoot, BASE_TIME, 4096L));
        store.append(event("ONE", BASE_TIME));
        store.append(event("TWO", BASE_TIME.plusSeconds(1L)));
        assertFalse(new AuditLogVerifier(AuditValidation.MAX_VERIFICATION_SEGMENT_BYTES, 1L)
                .verify(tooManyRoot)
                .valid());
    }

    /**
     * Verifies segment-or-batch force is invoked only at deterministic segment boundaries.
     */
    @Test
    void segmentOrBatchFlushForcesAtRotationBoundary() {
        final RecordingStorageBackend backend = new RecordingStorageBackend();
        final AuditLogStore store = AuditLogStore.open(
                new AuditLogConfiguration(
                        temporaryDirectory,
                        4096L,
                        Duration.ofSeconds(1L),
                        AuditFailurePolicy.FAIL_CLOSED,
                        AuditFlushPolicy.FORCE_EACH_SEGMENT_OR_BATCH,
                        AuditRedactionProfile.REGULATED,
                        AuditSigningMode.NONE,
                        null,
                        Clock.fixed(BASE_TIME, ZoneOffset.UTC)),
                backend);

        store.append(eventWithPayload("ONE", BASE_TIME, "x".repeat(350)));
        assertEquals(0, backend.forceCount);
        store.append(eventWithPayload("TWO", BASE_TIME.plusSeconds(2L), "x".repeat(350)));
        assertEquals(1, backend.forceCount);
    }

    /**
     * Verifies segment-or-batch force is invoked when segment size triggers rotation.
     */
    @Test
    void segmentOrBatchFlushForcesAtSizeRotationBoundary() {
        final RecordingStorageBackend backend = new RecordingStorageBackend();
        final AuditLogStore store = AuditLogStore.open(
                new AuditLogConfiguration(
                        temporaryDirectory.resolve("size-force"),
                        1200L,
                        Duration.ofMinutes(1L),
                        AuditFailurePolicy.FAIL_CLOSED,
                        AuditFlushPolicy.FORCE_EACH_SEGMENT_OR_BATCH,
                        AuditRedactionProfile.REGULATED,
                        AuditSigningMode.NONE,
                        null,
                        Clock.fixed(BASE_TIME, ZoneOffset.UTC)),
                backend);

        store.append(eventWithPayload("ONE", BASE_TIME, "x".repeat(350)));
        assertEquals(0, backend.forceCount);
        int eventNumber = 2;
        while (backend.forceCount == 0 && eventNumber <= 8) {
            store.append(eventWithPayload("EVENT" + eventNumber, BASE_TIME, "x".repeat(350)));
            eventNumber++;
        }
        assertEquals(1, backend.forceCount);
    }

    private void assertTamperFails(final Tamper tamper) throws IOException {
        final Path root = Files.createTempDirectory(temporaryDirectory, "tamper");
        final AuditLogStore store = AuditLogStore.open(configuration(root, BASE_TIME, 4096L));
        store.append(event("START", BASE_TIME));
        store.append(event("STOP", BASE_TIME.plusSeconds(1L)));
        final Path segment = store.segmentsDirectory().resolve("audit-000001.jsonl");
        final ArrayList<String> lines = new ArrayList<>(Files.readAllLines(segment, StandardCharsets.UTF_8));
        tamper.apply(lines);
        Files.write(segment, lines, StandardCharsets.UTF_8);

        assertFalse(new AuditLogVerifier().verify(root).valid());
    }

    private void assertTwoFieldPayloadTamperFails(final Tamper tamper) throws IOException {
        final Path root = Files.createTempDirectory(temporaryDirectory, "tamper-payload");
        final AuditLogStore store = AuditLogStore.open(configuration(root, BASE_TIME, 4096L));
        store.append(eventWithTwoPayloadFields("START", BASE_TIME));
        final Path segment = store.segmentsDirectory().resolve("audit-000001.jsonl");
        final ArrayList<String> lines = new ArrayList<>(Files.readAllLines(segment, StandardCharsets.UTF_8));
        tamper.apply(lines);
        Files.write(segment, lines, StandardCharsets.UTF_8);

        assertFalse(new AuditLogVerifier().verify(root).valid());
    }

    private static AuditEventData event(final String action, final Instant eventTime) {
        return new AuditEventData(
                eventTime,
                AuditEventType.SERVER_LIFECYCLE,
                CONTEXT.requestId(),
                CONTEXT.correlationId(),
                "server",
                "server",
                action,
                AuditOutcome.SUCCESS,
                "OK",
                AuditRedactionProfile.REGULATED,
                Map.of("action", action));
    }

    private static AuditEventData eventWithPayload(
            final String action,
            final Instant eventTime,
            final String payloadValue) {
        return new AuditEventData(
                eventTime,
                AuditEventType.SERVER_LIFECYCLE,
                CONTEXT.requestId(),
                CONTEXT.correlationId(),
                "server",
                "server",
                action,
                AuditOutcome.SUCCESS,
                "OK",
                AuditRedactionProfile.REGULATED,
                Map.of("payload", payloadValue));
    }

    private static AuditEventData eventWithTwoPayloadFields(final String action, final Instant eventTime) {
        return new AuditEventData(
                eventTime,
                AuditEventType.SERVER_LIFECYCLE,
                CONTEXT.requestId(),
                CONTEXT.correlationId(),
                "server",
                "server",
                action,
                AuditOutcome.SUCCESS,
                "OK",
                AuditRedactionProfile.REGULATED,
                Map.of("alpha", "one", "omega", "two"));
    }

    private static String swapHashFieldOrder(final String line) {
        final int previousStart = line.indexOf(",\"previousEventHash\":\"");
        final int eventStart = line.indexOf(",\"eventHash\":\"");
        final String prefix = line.substring(0, previousStart);
        final String previousField = line.substring(previousStart, eventStart);
        final String eventField = line.substring(eventStart, line.length() - 1);
        return prefix + eventField + previousField + '}';
    }

    private static String swapPayloadFieldOrder(final String line) {
        return line.replace(
                "\"payload\":{\"alpha\":\"one\",\"omega\":\"two\"}",
                "\"payload\":{\"omega\":\"two\",\"alpha\":\"one\"}");
    }

    private static Callable<Void> appendTask(final AuditLogStore store, final int value) {
        return () -> {
            store.append(event("EVENT" + value, BASE_TIME.plusSeconds(value)));
            return null;
        };
    }

    private static AuditLogConfiguration configuration(
            final Path root,
            final Instant now,
            final long maxSegmentBytes) {
        return configuration(root, now, maxSegmentBytes, Duration.ofMinutes(1L), AuditFailurePolicy.FAIL_CLOSED);
    }

    private static AuditLogConfiguration configuration(
            final Path root,
            final Instant now,
            final long maxSegmentBytes,
            final Duration maxSegmentAge,
            final AuditFailurePolicy failurePolicy) {
        return new AuditLogConfiguration(
                root,
                maxSegmentBytes,
                maxSegmentAge,
                failurePolicy,
                AuditFlushPolicy.OS_BUFFERED,
                AuditRedactionProfile.REGULATED,
                AuditSigningMode.NONE,
                null,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private interface Tamper {
        void apply(List<String> lines);
    }

    private static final class FailingStorageBackend implements AuditStorageBackend {

        @Override
        public void appendLine(
                final Path segmentPath,
                final byte[] bytes,
                final AuditFlushPolicy flushPolicy) throws IOException {
            throw new IOException("synthetic failure");
        }

        @Override
        public void writeState(
                final Path statePath,
                final String stateJson,
                final AuditFlushPolicy flushPolicy) throws IOException {
            throw new IOException("synthetic failure");
        }

        @Override
        public void forceSegment(final Path segmentPath) throws IOException {
            throw new IOException("synthetic failure");
        }
    }

    private static final class RecordingStorageBackend implements AuditStorageBackend {

        private int forceCount;

        @Override
        public void appendLine(
                final Path segmentPath,
                final byte[] bytes,
                final AuditFlushPolicy flushPolicy) throws IOException {
            Files.createDirectories(segmentPath.getParent());
            Files.write(segmentPath, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }

        @Override
        public void writeState(
                final Path statePath,
                final String stateJson,
                final AuditFlushPolicy flushPolicy) throws IOException {
            Files.createDirectories(statePath.getParent());
            Files.write(statePath, AuditValidation.encodeUtf8Strict(stateJson, "test audit state"));
        }

        @Override
        public void forceSegment(final Path segmentPath) {
            forceCount++;
        }
    }
}
