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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.junit.jupiter.api.Test;

final class FederatedSearchCoordinatorTest {

    @Test
    void queryRejectsInvalidWindowAndGroupIdentifiers() {
        assertThrows(IllegalArgumentException.class, () -> new FederatedSearchCoordinator.Query(
                "", "alpha", "body", 0, 1, "request", "correlation"));
        assertThrows(IllegalArgumentException.class, () -> new FederatedSearchCoordinator.Query(
                "group", "alpha", "body", -1, 1, "request", "correlation"));
        assertThrows(IllegalArgumentException.class, () -> new FederatedSearchCoordinator.Query(
                "group", "alpha", "body", 0, 0, "request", "correlation"));
        final FederatedSearchCoordinator.Query valid = new FederatedSearchCoordinator.Query(
                "group", "private-query-marker", null, 0, 1, "request", "correlation");
        assertEquals("group", valid.groupId());
        assertTrue(valid.toString().contains("<redacted-query>"));
        assertFalse(valid.toString().contains("private-query-marker"));
    }

    @Test
    void resultExposesWeightedHitWithoutSourceOrTotalCount() {
        final FederatedSearchCoordinator.Hit hit = new FederatedSearchCoordinator.Hit(
                1L, 3.5d, false, null, null);
        final FederatedSearchCoordinator.Result result = new FederatedSearchCoordinator.Result(
                FederatedSearchCoordinator.Status.SUCCESS, "group", "Group", List.of(hit), false);
        assertEquals(3.5d, result.hits().getFirst().score());
        assertEquals(1L, result.hits().getFirst().globalRank());
        assertTrue(result.toString().contains("group"));
        final FederatedSearchCoordinator.Hit sensitive = new FederatedSearchCoordinator.Hit(
                2L, 1.0d, false, null, DocumentMetadata.utf8("private-metadata-marker"));
        assertFalse(sensitive.toString().contains("private-metadata-marker"));
        assertFalse(new FederatedSearchCoordinator.Result(
                FederatedSearchCoordinator.Status.SUCCESS, "group", "Group",
                List.of(sensitive), false).toString().contains("private-metadata-marker"));
        assertThrows(IllegalArgumentException.class,
                () -> new FederatedSearchCoordinator.Hit(0L, 1.0d, false, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new FederatedSearchCoordinator.Hit(1L, Double.NaN, false, null, null));
    }
}
