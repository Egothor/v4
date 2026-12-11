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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.egothor.server.internal.document.DocumentMutationAuditEvent;
import org.egothor.server.internal.document.DocumentMutationAuditSink;
import org.egothor.server.internal.index.IndexAuditEvent;
import org.egothor.server.internal.index.IndexAuditSink;
import org.egothor.server.internal.index.IndexLifecycleOperation;
import org.egothor.server.internal.search.ServerSearchAuditEvent;
import org.egothor.server.internal.search.ServerSearchAuditSink;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests shared audit store ownership for T10, T11, and T12 audit bridges.
 */
final class AuditBridgeSharedStoreTest {

    private static final Instant NOW = Instant.parse("2026-06-05T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String INDEX_ID = "idx-audit-bridge-shared";

    @TempDir
    private Path temporaryDirectory;

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void lifecycleDocumentAndSearchBridgesSerializeConcurrentAppendsForSamePath() throws Exception {
        final IndexAuditSink lifecycleSink = IndexLifecycleAuditBridge.regulated(temporaryDirectory, CLOCK);
        final DocumentMutationAuditSink documentSink = DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK);
        final ServerSearchAuditSink searchSink = SearchAuditBridge.regulated(temporaryDirectory, CLOCK);
        final ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            final List<Callable<Void>> tasks = List.of(
                    () -> {
                        for (int index = 0; index < 8; index++) {
                            lifecycleSink.record(indexEvent(index));
                        }
                        return null;
                    },
                    () -> {
                        for (int index = 0; index < 8; index++) {
                            documentSink.record(documentEvent(index));
                        }
                        return null;
                    },
                    () -> {
                        for (int index = 0; index < 8; index++) {
                            searchSink.record(searchEvent(index));
                        }
                        return null;
                    });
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
        assertEquals(24L, result.eventCount());
    }

    @Test
    void twoDocumentBridgeInstancesForSamePathShareHashChainState() throws IOException {
        final DocumentMutationAuditSink first = DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK);
        final DocumentMutationAuditSink second = DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK);
        final ServerSearchAuditSink search = SearchAuditBridge.regulated(temporaryDirectory, CLOCK);

        first.record(documentEvent(1));
        second.record(documentEvent(2));
        search.record(searchEvent(3));

        final AuditVerificationResult result = new AuditLogVerifier().verify(temporaryDirectory);
        assertTrue(result.valid());
        assertEquals(3L, result.eventCount());
        final String segment = Files.readString(
                temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);
        assertTrue(segment.contains("req-search-bridge-shared-3"));
        assertTrue(segment.contains("corr-search-bridge-shared-3"));
    }

    @Test
    void searchBridgeRedactsInjectedSensitivePayloadFields() throws IOException {
        final ServerSearchAuditSink search = SearchAuditBridge.regulated(temporaryDirectory, CLOCK);

        search.record(new ServerSearchAuditEvent(
                NOW,
                "req-search-bridge-redaction",
                "corr-search-bridge-redaction",
                SUBJECT_ID,
                INDEX_ID,
                "SEARCH",
                "FAILURE",
                "QUERY_INVALID",
                Map.of(
                        "rawQuery", "alpha beta",
                        "documentKey", "customer-123",
                        "filePath", "/var/lib/egothor/private.txt",
                        "metadataValue", "raw metadata",
                        "fieldValue", "raw field",
                        "termHash", "unsafe-term-hash",
                        "queryMode", "QUERY_STRING")));

        final AuditVerificationResult result = new AuditLogVerifier().verify(temporaryDirectory);
        final String segment = Files.readString(
                temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);
        assertTrue(result.valid());
        assertFalse(segment.contains("alpha beta"));
        assertFalse(segment.contains("customer-123"));
        assertFalse(segment.contains("/var/lib/egothor/private.txt"));
        assertFalse(segment.contains("raw metadata"));
        assertFalse(segment.contains("raw field"));
        assertFalse(segment.contains("unsafe-term-hash"));
        assertTrue(segment.contains("<redacted-query>"));
        assertTrue(segment.contains("<redacted-path>"));
        assertTrue(segment.contains("<redacted>"));
    }

    @Test
    void searchBridgeRedactsUnsafeValuesUnderSafePayloadKeys() throws IOException {
        final ServerSearchAuditSink search = SearchAuditBridge.regulated(temporaryDirectory, CLOCK);

        search.record(new ServerSearchAuditEvent(
                NOW,
                "req-search-bridge-safe-value",
                "corr-search-bridge-safe-value",
                SUBJECT_ID,
                INDEX_ID,
                "SEARCH",
                "FAILURE",
                "QUERY_INVALID",
                Map.of(
                        "status", "alpha beta",
                        "reason", "/var/lib/egothor/private.txt",
                        "authorization", "customer-123 raw key",
                        "queryMode", "QUERY_STRING",
                        "hitCountKind", "REPORTED")));

        final AuditVerificationResult result = new AuditLogVerifier().verify(temporaryDirectory);
        final String segment = Files.readString(
                temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);
        assertTrue(result.valid());
        assertFalse(segment.contains("alpha beta"));
        assertFalse(segment.contains("/var/lib/egothor/private.txt"));
        assertFalse(segment.contains("customer-123 raw key"));
        assertTrue(segment.contains("QUERY_STRING"));
        assertTrue(segment.contains("REPORTED"));
        assertTrue(segment.contains("<redacted>"));
    }

    @Test
    void deleteByQueryBridgeRedactsInjectedPayloadFields() throws IOException {
        final DocumentMutationAuditSink sink = DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK);

        sink.record(new DocumentMutationAuditEvent(
                NOW,
                "req-delete-query-redaction",
                "corr-delete-query-redaction",
                SUBJECT_ID,
                INDEX_ID,
                "DELETE_DOCUMENTS_BY_QUERY",
                "FAILURE",
                "QUERY_INVALID",
                Map.of(
                        "rawQuery", "alpha beta",
                        "documentKey", "customer-123",
                        "filePath", "/var/lib/egothor/private.txt",
                        "metadataValue", "raw metadata",
                        "fieldValue", "raw field",
                        "status", "CUSTOMER-123",
                        "reason", "PRIVATE.PATH",
                        "authorization", "DOC-KEY-123",
                        "auditWarnings", "SECRET.VALUE")));

        final AuditVerificationResult result = new AuditLogVerifier().verify(temporaryDirectory);
        final String segment = Files.readString(
                temporaryDirectory.resolve("audit").resolve("segments").resolve("audit-000001.jsonl"),
                StandardCharsets.UTF_8);
        assertTrue(result.valid());
        assertTrue(segment.contains("\"eventType\":\"DELETE_BY_QUERY\""));
        assertFalse(segment.contains("alpha beta"));
        assertFalse(segment.contains("customer-123"));
        assertFalse(segment.contains("/var/lib/egothor/private.txt"));
        assertFalse(segment.contains("raw metadata"));
        assertFalse(segment.contains("raw field"));
        assertFalse(segment.contains("CUSTOMER-123"));
        assertFalse(segment.contains("PRIVATE.PATH"));
        assertFalse(segment.contains("DOC-KEY-123"));
        assertFalse(segment.contains("SECRET.VALUE"));
        assertTrue(segment.contains("<redacted-query>"));
        assertTrue(segment.contains("<redacted-path>"));
        assertTrue(segment.contains("<redacted>"));
    }

    @Test
    void sharedStoreCanBeRemovedForServerRootLifecycle() {
        final DocumentMutationAuditSink first = DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK);
        first.record(documentEvent(1));

        AuditLogStoreRegistry.removeShared(temporaryDirectory);
        final DocumentMutationAuditSink second = DocumentMutationAuditBridge.regulated(temporaryDirectory, CLOCK);
        second.record(documentEvent(2));

        final AuditVerificationResult result = new AuditLogVerifier().verify(temporaryDirectory);
        assertTrue(result.valid());
        assertEquals(2L, result.eventCount());
        assertTrue(AuditLogStoreRegistry.sharedStoreCount() > 0);
    }

    @Test
    void differentAuditPathsRemainIndependent() {
        final Path firstRoot = temporaryDirectory.resolve("first");
        final Path secondRoot = temporaryDirectory.resolve("second");
        final DocumentMutationAuditSink first = DocumentMutationAuditBridge.regulated(firstRoot, CLOCK);
        final DocumentMutationAuditSink second = DocumentMutationAuditBridge.regulated(secondRoot, CLOCK);

        first.record(documentEvent(1));
        second.record(documentEvent(2));

        final AuditVerificationResult firstResult = new AuditLogVerifier().verify(firstRoot);
        final AuditVerificationResult secondResult = new AuditLogVerifier().verify(secondRoot);
        assertTrue(firstResult.valid());
        assertTrue(secondResult.valid());
        assertEquals(1L, firstResult.eventCount());
        assertEquals(1L, secondResult.eventCount());
    }

    private static IndexAuditEvent indexEvent(final int sequence) {
        return new IndexAuditEvent(
                NOW,
                IndexLifecycleOperation.OPEN,
                SUBJECT_ID,
                INDEX_ID,
                "SUCCESS",
                "TEST_" + sequence,
                Map.of("configFingerprint", "sha256:" + "0".repeat(64)));
    }

    private static DocumentMutationAuditEvent documentEvent(final int sequence) {
        return new DocumentMutationAuditEvent(
                NOW,
                "req-bridge-shared-" + sequence,
                "corr-bridge-shared-" + sequence,
                SUBJECT_ID,
                INDEX_ID,
                "PUT_DOCUMENTS_BULK",
                "SUCCESS",
                "TEST_" + sequence,
                Map.of("itemCount", "1"));
    }

    private static ServerSearchAuditEvent searchEvent(final int sequence) {
        return new ServerSearchAuditEvent(
                NOW,
                "req-search-bridge-shared-" + sequence,
                "corr-search-bridge-shared-" + sequence,
                SUBJECT_ID,
                INDEX_ID,
                "SEARCH",
                "SUCCESS",
                "TEST_" + sequence,
                Map.of("query", "<redacted-query>"));
    }
}
