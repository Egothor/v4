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

package org.egothor.server.internal.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.time.Instant;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.junit.jupiter.api.Test;

final class FederatedCandidateCacheTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void oneEntryPerStableBrowserBindingWithAbsoluteTtl() {
        final FederatedCandidateCache<String> cache = cache();
        final SearchBrowserBinding browser = binding("browser-a", NOW.plusSeconds(600));
        final String first = cache.admit(browser, "unresolved-a", 128, NOW).orElseThrow();
        assertEquals("unresolved-a", cache.lookup(first, browser, NOW.plusSeconds(119)).orElseThrow());
        final String second = cache.admit(browser, "unresolved-b", 256, NOW.plusSeconds(1)).orElseThrow();
        assertFalse(cache.lookup(first, browser, NOW.plusSeconds(1)).isPresent());
        assertEquals("unresolved-b", cache.lookup(second, browser, NOW.plusSeconds(120)).orElseThrow());
        assertFalse(cache.lookup(second, browser, NOW.plusSeconds(121)).isPresent());
        assertEquals(0, cache.size());
        assertEquals(0L, cache.retainedBytes());
    }

    @Test
    void wrongBindingAndOversizeEntryCannotReadOrEnterCache() {
        final FederatedCandidateCache<String> cache = cache();
        final SearchBrowserBinding browser = binding("browser-a", NOW.plusSeconds(600));
        final SearchBrowserBinding other = binding("browser-b", NOW.plusSeconds(600));
        assertFalse(cache.admit(browser, "oversize", FederatedCandidateCache.MAX_ENTRY_BYTES + 1,
                NOW).isPresent());
        final String token = cache.admit(browser, "unresolved", 1024, NOW).orElseThrow();
        assertFalse(cache.lookup(token, other, NOW).isPresent());
        assertTrue(cache.current(token, browser, NOW));
        cache.invalidateToken(token, other);
        assertTrue(cache.current(token, browser, NOW));
        cache.invalidateBinding(browser);
        assertFalse(cache.current(token, browser, NOW));
    }

    @Test
    void fullCacheEvictsOldestAndRespectsSessionExpiry() {
        final FederatedCandidateCache<String> cache = cache();
        final SearchBrowserBinding firstBinding = binding("browser-0", NOW.plusSeconds(600));
        final String first = cache.admit(firstBinding, "first", 1024, NOW).orElseThrow();
        for (int position = 1; position <= FederatedCandidateCache.MAX_ENTRIES; position++) {
            cache.admit(binding("browser-" + position, NOW.plusSeconds(600)), "entry", 1024, NOW)
                    .orElseThrow();
        }
        assertEquals(FederatedCandidateCache.MAX_ENTRIES, cache.size());
        assertEquals(1024L * FederatedCandidateCache.MAX_ENTRIES, cache.retainedBytes());
        assertFalse(cache.current(first, firstBinding, NOW));
        final SearchBrowserBinding shortSession = binding("browser-short", NOW.plusSeconds(10));
        final String shortToken = cache.admit(shortSession, "short", 1024, NOW).orElseThrow();
        assertFalse(cache.current(shortToken, shortSession, NOW.plusSeconds(10)));
    }

    @Test
    void replacementRotatesTokenWithoutExtendingOriginalExpiry() {
        final FederatedCandidateCache<String> cache = cache();
        final SearchBrowserBinding browser = binding("browser-rotate", NOW.plusSeconds(600));
        final String original = cache.admit(browser, "first", 1024, NOW).orElseThrow();
        final String replacement = cache.replace(original, browser, "larger", 2048,
                NOW.plusSeconds(119)).orElseThrow();
        assertFalse(cache.lookup(original, browser, NOW.plusSeconds(119)).isPresent());
        assertEquals("larger", cache.lookup(replacement, browser, NOW.plusSeconds(119)).orElseThrow());
        assertEquals(2048L, cache.retainedBytes());
        assertFalse(cache.lookup(replacement, browser, NOW.plusSeconds(120)).isPresent());
        assertFalse(cache.replace(original, browser, "stale", 128, NOW.plusSeconds(120)).isPresent());
        cache.admit(browser, "again", 128, NOW.plusSeconds(121)).orElseThrow();
        cache.clear();
        assertEquals(0, cache.size());
        assertEquals(0L, cache.retainedBytes());
    }

    private static FederatedCandidateCache<String> cache() {
        return new FederatedCandidateCache<>(new SecureRandom(new byte[] {1, 2, 3, 4}));
    }

    private static SearchBrowserBinding binding(final String handle, final Instant expiresAt) {
        return new SearchBrowserBinding(handle, "subject-a", expiresAt);
    }
}
