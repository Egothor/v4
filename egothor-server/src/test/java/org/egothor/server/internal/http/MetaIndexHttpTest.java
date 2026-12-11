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

package org.egothor.server.internal.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.egothor.server.internal.search.ServerSearchAuditEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Checks the public metaindex HTTP boundary using independent persistent server fixtures. */
final class MetaIndexHttpTest {

    @TempDir
    private Path directory;

    @Test
    void searchReturnsWeightedPageThroughPublicRoute() throws IOException {
        final List<Double> reopenedScores = HttpTransportServiceTest.runReopenedMetaIndexProbe(
                directory.resolve("weighted"));
        assertEquals(2, reopenedScores.size());
        assertTrue(reopenedScores.getFirst() > reopenedScores.getLast());
    }

    @Test
    void hiddenMemberCannotAffectVisibleResponseOrMintToken() throws IOException {
        final HttpTransportServiceTest.HiddenDataEvidence first = HttpTransportServiceTest.runHiddenDataProbe(
                directory.resolve("first"), "secretAlpha", "privateAlpha");
        final HttpTransportServiceTest.HiddenDataEvidence second = HttpTransportServiceTest.runHiddenDataProbe(
                directory.resolve("second"), "secretBeta", "privateBeta");
        assertNotEquals(first.hiddenConfigFingerprint(), second.hiddenConfigFingerprint());
        assertEquals(first.visibleBody(), second.visibleBody());
    }

    @Test
    void parallelFanoutRespectsWholeHttpDeadline() throws Exception {
        final String failure = HttpTransportServiceTest.runParallelDeadlineProbe(
                directory.resolve("parallel-deadline"));
        assertTrue(failure.contains("SEARCH_FAILED"));
        assertFalse(failure.contains("hits"));
    }

    @Test
    void deniedAndUnknownGroupsAreIndistinguishable() throws IOException {
        final HttpTransportServiceTest.HiddenDataEvidence evidence = HttpTransportServiceTest.runHiddenDataProbe(
                directory.resolve("denied"), "secretDenied", "privateDenied");
        assertEquals(evidence.unknownBody(), evidence.deniedBody());
    }

    @Test
    void failsWithoutPartialDisclosureOnSelectedMemberFailure() throws IOException {
        final String failure = HttpTransportServiceTest.runSelectedFailureProbe(
                directory.resolve("selected-failure"));
        assertTrue(failure.contains("\"code\":\"SEARCH_FAILED\""));
        assertFalse(failure.contains("\"hits\""));
        assertFalse(failure.contains("idx-second"));
    }

    @Test
    void respectsAuditScopeAndBudget() throws IOException {
        final List<ServerSearchAuditEvent> events = HttpTransportServiceTest.runMetaAuditProbe(
                directory.resolve("audit"));
        assertTrue(events.size() >= 2);
        for (final ServerSearchAuditEvent event : events) {
            assertTrue(event.indexId().startsWith("meta-"));
            assertTrue(event.payload().isEmpty());
            assertFalse(event.toString().contains("idx-live"));
            assertFalse(event.toString().contains("idx-second"));
            assertFalse(event.toString().contains("alive"));
        }
    }

    @Test
    void openApiDescribesReadOnlyTargets() throws IOException {
        try (InputStream resource = MetaIndexHttpTest.class.getResourceAsStream(
                "/openapi/egothor-t16-openapi.yaml")) {
            assertNotNull(resource);
            final String specification = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            final int targetsStart = specification.indexOf("  /v1/search-targets:\n");
            final int searchStart = specification.indexOf("  /v1/search:\n");
            final int nextStart = specification.indexOf("  /v1/indexes:\n", searchStart);
            assertTrue(targetsStart >= 0 && searchStart > targetsStart && nextStart > searchStart);
            final String targets = specification.substring(targetsStart, searchStart);
            final String search = specification.substring(searchStart, nextStart);
            assertTrue(targets.contains("    get:\n"));
            assertFalse(targets.contains("    post:\n"));
            assertFalse(targets.contains("    put:\n"));
            assertTrue(search.contains("    post:\n"));
            assertTrue(search.contains("MetaIndexSearchRequest"));
            assertTrue(search.contains("MetaIndexSearchResponse"));
            assertFalse(search.contains("    put:\n"));
        }
    }
}
