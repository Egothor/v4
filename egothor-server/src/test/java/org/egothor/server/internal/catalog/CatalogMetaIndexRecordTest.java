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

package org.egothor.server.internal.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class CatalogMetaIndexRecordTest {

    @Test
    void withMembersAdvancesRevisionAndSortsDetachedList() {
        final CatalogMetaIndexRecord original = record(List.of());
        final ArrayList<CatalogMetaIndexMember> mutable = new ArrayList<>();
        mutable.add(member("phys-b"));
        mutable.add(member("phys-a"));
        final CatalogMetaIndexRecord changed = original.withMembers(mutable);
        mutable.clear();
        assertEquals(0L, original.revision());
        assertEquals(1L, changed.revision());
        assertEquals(List.of("phys-a", "phys-b"),
                changed.members().stream().map(CatalogMetaIndexMember::indexId).toList());
    }

    @Test
    void withMembersAcceptsLimitAndRejectsOverflow() {
        final ArrayList<CatalogMetaIndexMember> members = new ArrayList<>();
        for (int position = 0; position < 64; position++) {
            members.add(member("phys-" + position));
        }
        assertEquals(64, record(List.of()).withMembers(members).members().size());
        members.add(member("phys-extra"));
        assertThrows(ServerCatalogFormatException.class, () -> record(List.of()).withMembers(members));
        final CatalogMetaIndexRecord maxRevision = new CatalogMetaIndexRecord(
                "meta-a", "inc-meta", "sub-owner", "Safe name", "", Long.MAX_VALUE, 1, List.of());
        assertThrows(ArithmeticException.class, () -> maxRevision.withMembers(List.of()));
    }

    @Test
    void rejectsDuplicateMemberAndInvalidPrefetch() {
        assertThrows(ServerCatalogFormatException.class,
                () -> record(List.of(member("phys-a"), member("phys-a"))));
        assertThrows(ServerCatalogFormatException.class,
                () -> new CatalogMetaIndexRecord(
                        "meta-a", "inc-meta", "sub-owner", "Safe name", "", 0L, 11, List.of()));
    }

    @Test
    void diagnosticTextRedactsOwnerDescriptionAndMembers() {
        final String text = new CatalogMetaIndexRecord(
                "meta-a", "inc-meta", "sub-secret", "Safe name", "Hidden description",
                0L, 1, List.of(member("phys-secret"))).toString();
        assertFalse(text.contains("sub-secret"));
        assertFalse(text.contains("Hidden description"));
        assertFalse(text.contains("phys-secret"));
    }

    private static CatalogMetaIndexRecord record(final List<CatalogMetaIndexMember> members) {
        return new CatalogMetaIndexRecord(
                "meta-a", "inc-meta", "sub-owner", "Safe name", "", 0L, 1, members);
    }

    private static CatalogMetaIndexMember member(final String indexId) {
        return new CatalogMetaIndexMember(indexId, "inc-physical", BigDecimal.ONE);
    }
}
