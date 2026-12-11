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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * T8 bounded redacted audit-read surface.
 */
public final class BoundedAuditReadService {

    private static final int MAX_LIMIT = 100;

    private final Path serverRoot;
    private final AuditJsonCodec codec;

    /**
     * Creates a bounded read service for the canonical audit store.
     *
     * @param serverRoot server root directory
     */
    public BoundedAuditReadService(final Path serverRoot) {
        this.serverRoot = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        this.codec = new AuditJsonCodec();
    }

    /**
     * Reads at most {@code limit} redacted event summaries and verifies the chain.
     *
     * @param limit positive event limit, capped by the T8 bounded-read maximum
     * @return bounded redacted result
     */
    public BoundedAuditReadResult read(final int limit) {
        return read(limit, 0);
    }

    /**
     * Reads one newest-first page of redacted event summaries and verifies the chain.
     *
     * @param limit positive event page size, capped by the T8 bounded-read maximum
     * @param offset non-negative newest-first page offset
     * @return bounded redacted result
     */
    public BoundedAuditReadResult read(final int limit, final int offset) {
        if (limit <= 0 || limit > MAX_LIMIT) {
            throw new AuditException("Audit read limit is outside the supported range.");
        }
        if (offset < 0) {
            throw new AuditException("Audit read offset is outside the supported range.");
        }
        final AuditVerificationResult verification = new AuditLogVerifier().verify(serverRoot);
        final long endExclusive = Math.max(0L, verification.eventCount() - offset);
        final long startInclusive = Math.max(0L, endExclusive - limit);
        final ArrayList<BoundedAuditEventSummary> summaries = new ArrayList<>(limit);
        long eventPosition = 0L;
        try {
            for (final Path segment : segments()) {
                try (BufferedReader reader = Files.newBufferedReader(segment, StandardCharsets.UTF_8)) {
                    String line = reader.readLine();
                    while (line != null && eventPosition < endExclusive) {
                        if (eventPosition >= startInclusive) {
                            final AuditEventRecord record = codec.decodeLine(line);
                            summaries.add(summary(record));
                        }
                        eventPosition++;
                        line = reader.readLine();
                    }
                }
                if (eventPosition >= endExclusive) {
                    break;
                }
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read bounded audit summaries.", exception);
        }
        Collections.reverse(summaries);
        return new BoundedAuditReadResult(
                summaries,
                verification.valid(),
                verification.diagnosticCode(),
                verification.eventCount(),
                verification.segmentCount(),
                limit,
                offset);
    }

    private List<Path> segments() throws IOException {
        final Path segmentsDirectory = serverRoot.resolve("audit").resolve("segments").normalize();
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

    private static BoundedAuditEventSummary summary(final AuditEventRecord record) {
        return new BoundedAuditEventSummary(
                record.eventTime(),
                record.eventType().name(),
                record.requestId(),
                record.correlationId(),
                record.actor(),
                record.outcome().name(),
                record.reasonCode(),
                record.redactionProfile().name());
    }
}
