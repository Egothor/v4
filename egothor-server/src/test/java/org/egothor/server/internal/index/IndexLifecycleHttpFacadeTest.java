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

package org.egothor.server.internal.index;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class IndexLifecycleHttpFacadeTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final Set<IdentityPermission> PERMISSIONS = Set.of(
            IdentityPermission.INDEX_CREATE,
            IdentityPermission.INDEX_MANAGE,
            IdentityPermission.INDEX_CONFIGURE_AUTOSTART,
            IdentityPermission.SECURITY_ADMIN);

    @TempDir
    private Path directory;

    @Test
    void createStandardIndexProducesClosedIndexAndRejectsBadPresetOrDuplicate() {
        final IndexLifecycleHttpFacade facade = facade();
        final IndexLifecycleHttpFacade.IndexLifecycleHttpSummary created = facade.createStandardIndex(
                "idx-http-facade", "HTTP facade", SUBJECT_ID, "STANDARD_PLAIN_TEXT_V1", session());
        assertEquals("CLOSED", created.state());
        assertTrue(Files.isRegularFile(directory.resolve("indexes/idx-http-facade/index-config.json")));
        assertThrows(IndexLifecycleException.class, () -> facade.createStandardIndex(
                "idx-invalid-preset", "Invalid", SUBJECT_ID, "OTHER", session()));
        assertThrows(IndexLifecycleException.class, () -> facade.createStandardIndex(
                "idx-http-facade", "Duplicate", SUBJECT_ID, "STANDARD_PLAIN_TEXT_V1", session()));
    }

    @Test
    void autoStartConfiguredIndexesReportsEmptyAndDisabledWithoutOpening() {
        final IndexLifecycleHttpFacade facade = facade();
        final IndexAutoStartReport empty = facade.autoStartConfiguredIndexes(session(), snapshot());
        assertEquals(0, empty.attempted());
        facade.createStandardIndex("idx-no-autostart", "No auto start", SUBJECT_ID,
                "STANDARD_PLAIN_TEXT_V1", session());
        final IndexAutoStartReport disabled = facade.autoStartConfiguredIndexes(session(), snapshot());
        assertEquals(0, disabled.attempted());
        assertEquals(1, disabled.skippedDisabled());
        assertThrows(NullPointerException.class, () -> facade.autoStartConfiguredIndexes(session(), null));
    }

    private IndexLifecycleHttpFacade facade() {
        return IndexLifecycleHttpFacade.create(
                directory, new IndexAuthorizationService(), IndexAuditSink.noOp(), CLOCK);
    }

    private static SubjectSession session() {
        return new SubjectSession(
                "session-a", SUBJECT_ID, "default", AuthenticationMethod.API_KEY, "api-key-provider",
                NOW.minusSeconds(1L), NOW.plusSeconds(60L), "PUBLIC", 0, List.of(), "ORDINARY", 0,
                List.of("role-a"), List.of(), PERMISSIONS);
    }

    private static IdentityRepositorySnapshot snapshot() {
        final IdentitySubjectRecord subject = new IdentitySubjectRecord(
                SUBJECT_ID, true, "Subject", null, "default", "PUBLIC", 0, List.of(),
                "ORDINARY", 0, List.of("role-a"), List.of(), List.of(), Map.of());
        final IdentityRoleRecord role = new IdentityRoleRecord(
                "role-a", true, "Role", null, List.copyOf(PERMISSIONS));
        return new IdentityRepositorySnapshot(
                "idr-11111111-1111-1111-1111-111111111111", 0L, List.of(subject), List.of(), List.of(role),
                List.of(), List.of(), List.of(), List.of());
    }
}
