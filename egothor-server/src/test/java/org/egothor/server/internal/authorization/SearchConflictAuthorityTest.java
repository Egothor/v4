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

package org.egothor.server.internal.authorization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

final class SearchConflictAuthorityTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final Instant EXPIRY = Instant.parse("2030-01-01T01:00:00Z");

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads") // A two-thread barrier proves atomic first-access reservation.
    void serializesDirectAndFederatedFirstAccess() throws Exception {
        final SearchConflictAuthority authority = new SearchConflictAuthority(2);
        final SearchBrowserBinding browser = binding("one");
        final CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            final Future<SearchConflictAuthority.Selection> direct = executor.submit(() -> {
                start.await();
                return authority.selectAndReserve(browser, List.of(protectedTarget("X", "Alfa")), NOW,
                        (candidate, at) -> true);
            });
            final Future<SearchConflictAuthority.Selection> federation = executor.submit(() -> {
                start.await();
                return authority.selectAndReserve(browser, List.of(protectedTarget("Y", "Beta")), NOW,
                        (candidate, at) -> true);
            });
            start.countDown();
            final int granted = direct.get().targetIds().size() + federation.get().targetIds().size();
            assertEquals(1, granted);
        }
        final SearchConflictAuthority fresh = new SearchConflictAuthority(2);
        assertEquals(List.of("A"), fresh.selectAndReserve(browser,
                List.of(protectedTarget("X", "Alfa"), protectedTarget("Y", "Beta"), openTarget("A")),
                NOW, (candidate, at) -> true).targetIds());
    }

    @Test
    void preservesAssignmentAcrossRefreshFailureAndCapacityPressure() {
        final SearchConflictAuthority authority = new SearchConflictAuthority(1);
        final SearchBrowserBinding first = binding("one");
        final SearchBrowserBinding second = binding("two");
        assertEquals(List.of("X"), authority.selectAndReserve(first,
                List.of(protectedTarget("X", "Alfa")), NOW, (candidate, at) -> true).targetIds());
        final SearchConflictAuthority.Selection pressure = authority.selectAndReserve(second,
                List.of(protectedTarget("Y", "Beta"), openTarget("A")), NOW,
                (candidate, at) -> true);
        assertTrue(pressure.authorityDenied());
        assertEquals(List.of("A"), pressure.targetIds());
        assertThrows(IllegalStateException.class, () -> authority.selectAndReserve(first,
                List.of(protectedTarget("X", "Alfa")), NOW, (candidate, at) -> {
                    throw new IllegalStateException("authority unavailable");
                }));
        assertEquals(List.of(), authority.selectAndReserve(first,
                List.of(protectedTarget("Y", "Beta")), NOW, (candidate, at) -> true).targetIds());

        final SearchConflictAuthority classes = new SearchConflictAuthority(1);
        for (int index = 0; index < 64; index++) {
            final String name = "class-" + index;
            assertEquals(List.of(name), classes.selectAndReserve(first,
                    List.of(new SearchConflictAuthority.Candidate(name, name, "Alfa")), NOW,
                    (candidate, at) -> true).targetIds());
        }
        final SearchConflictAuthority.Selection overflow = classes.selectAndReserve(first,
                List.of(new SearchConflictAuthority.Candidate("overflow", "class-overflow", "Alfa")), NOW,
                (candidate, at) -> true);
        assertTrue(overflow.authorityDenied());
        assertEquals(List.of(), overflow.targetIds());
        assertEquals(List.of("class-0"), classes.selectAndReserve(first,
                List.of(new SearchConflictAuthority.Candidate("class-0", "class-0", "Alfa")), NOW,
                (candidate, at) -> true).targetIds());
    }

    @Test
    void failsClosedWithoutTrustedBinding() {
        assertThrows(IllegalArgumentException.class, () -> new SearchConflictAuthority(0));
        assertThrows(IllegalArgumentException.class,
                () -> new SearchConflictAuthority(SearchConflictAuthority.DEFAULT_MAX_BINDINGS + 1));
        final SearchConflictAuthority authority = new SearchConflictAuthority(1);
        final SearchConflictAuthority.Candidate protectedCandidate = protectedTarget("X", "Alfa");
        final SearchConflictAuthority.Candidate openCandidate = openTarget("A");
        assertTrue(protectedCandidate.protectedTarget());
        assertFalse(openCandidate.protectedTarget());
        assertEquals(List.of("A"), authority.selectAndReserve(null,
                List.of(protectedCandidate, openCandidate), NOW, (candidate, at) -> true).targetIds());
        final SearchConflictAuthority.Selection rejected = authority.selectAndReserve(binding("one"),
                List.of(protectedCandidate, openCandidate), NOW, (candidate, at) -> false);
        assertTrue(rejected.authorityDenied());
        assertEquals(List.of(), rejected.targetIds());
        assertThrows(IllegalArgumentException.class,
                () -> new SearchConflictAuthority.Candidate("X", "class", null));
    }

    @Test
    void appliesApprovedRestartAndLogoutScope() {
        final SearchConflictAuthority authority = new SearchConflictAuthority(1);
        final SearchBrowserBinding browser = binding("one");
        assertEquals(List.of("X"), authority.selectAndReserve(browser,
                List.of(protectedTarget("X", "Alfa")), NOW, (candidate, at) -> true).targetIds());
        final SearchConflictAuthority.Snapshot assigned = authority.snapshot(browser, NOW,
                (candidate, at) -> true);
        assertTrue(assigned.bindingValid());
        assertEquals(1L, assigned.revision());
        assertEquals("Alfa", assigned.groups().get("industry"));
        assertEquals(0L, authority.snapshot(null, NOW, (candidate, at) -> true).revision());
        assertEquals(List.of(), authority.selectAndReserve(browser,
                List.of(protectedTarget("Y", "Beta")), NOW, (candidate, at) -> true).targetIds());
        authority.invalidate(browser);
        authority.invalidate(browser);
        assertFalse(authority.snapshot(browser, NOW, (candidate, at) -> false).bindingValid());
        assertEquals(List.of(), authority.selectAndReserve(browser,
                List.of(protectedTarget("Y", "Beta")), NOW, (candidate, at) -> false).targetIds());
        final SearchBrowserBinding replacement = binding("replacement");
        assertEquals(List.of("Y"), authority.selectAndReserve(replacement,
                List.of(protectedTarget("Y", "Beta")), NOW, (candidate, at) -> true).targetIds());
        assertEquals(List.of(), authority.selectAndReserve(browser,
                List.of(protectedTarget("Y", "Beta")), EXPIRY, (candidate, at) -> true).targetIds());
        assertEquals(List.of(), new SearchConflictAuthority(1).selectAndReserve(browser,
                List.of(protectedTarget("Y", "Beta")), NOW, (candidate, at) -> false).targetIds());
    }

    @Test
    void protectedMetadataCannotBypassSearchAssignment() {
        final SearchConflictAuthority authority = new SearchConflictAuthority(1);
        final SearchBrowserBinding browser = binding("one");
        authority.selectAndReserve(browser, List.of(protectedTarget("search-X", "Alfa")), NOW,
                (candidate, at) -> true);
        assertEquals(List.of("metadata-X", "A"), authority.selectAndReserve(browser,
                List.of(protectedTarget("metadata-X", "Alfa"), protectedTarget("metadata-Y", "Beta"),
                        openTarget("A")), NOW, (candidate, at) -> true).targetIds());
    }

    private static SearchBrowserBinding binding(final String suffix) {
        return new SearchBrowserBinding("bss-" + suffix, "subject", EXPIRY);
    }

    private static SearchConflictAuthority.Candidate protectedTarget(final String targetId, final String group) {
        return new SearchConflictAuthority.Candidate(targetId, "industry", group);
    }

    private static SearchConflictAuthority.Candidate openTarget(final String targetId) {
        return new SearchConflictAuthority.Candidate(targetId, null, null);
    }
}
