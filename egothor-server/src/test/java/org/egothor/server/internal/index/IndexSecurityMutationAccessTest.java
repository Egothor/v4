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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogProfileRefs;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.CatalogTermHashDerivationRef;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class IndexSecurityMutationAccessTest {

    @TempDir
    private Path directory;

    @Test
    void updateIndexValidatesLatestRecordAndPublishesUnderIndexLock() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(index());
        final IndexSecurityMutationAccess access = new IndexSecurityMutationAccess(directory, catalog);
        final AtomicInteger validations = new AtomicInteger();
        final CatalogIndexRecord published = access.updateIndex("idx-secure", current -> {
            assertEquals("Initial", current.displayName());
            validations.incrementAndGet();
        }, current -> new CatalogIndexRecord(current.indexId(), "Updated", current.relativeStoragePath(),
                current.ownerSubjectId(), current.state(), current.offlineReason(), current.configFingerprint(),
                current.security(), current.termHashDerivation(), current.profileRefs(),
                current.pipelineRefs(), current.incarnationId()));
        assertEquals(1, validations.get());
        assertEquals("Updated", published.displayName());
        assertEquals("Updated", catalog.requireIndex("idx-secure").displayName());
    }

    @Test
    void updateIndexCannotPublishWhilePhysicalMutationLeaseIsHeld() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(index());
        final IndexSecurityMutationAccess access = new IndexSecurityMutationAccess(directory, catalog);
        final IndexLocalConfigStore store = new IndexLocalConfigStore(directory);
        try (IndexConfigLock lock = store.acquireLock("idx-secure")) {
            assertNotNull(lock);
            assertThrows(IllegalStateException.class,
                    () -> access.updateIndex("idx-secure", current -> { }, current -> current));
        }
        assertEquals("Initial", catalog.requireIndex("idx-secure").displayName());
    }

    @Test
    void updateIndexRejectsBeforePublicationAndReleasesBothLocks() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        catalog.upsert(index());
        final IndexSecurityMutationAccess access = new IndexSecurityMutationAccess(directory, catalog);
        assertThrows(IllegalStateException.class, () -> access.updateIndex("idx-secure",
                current -> { throw new IllegalStateException("denied"); }, current -> current));
        assertEquals("Initial", catalog.requireIndex("idx-secure").displayName());
        assertEquals("Initial", access.updateIndex("idx-secure", current -> { }, current -> current).displayName());
    }

    @Test
    void withCurrentIndexReadsExactRecordUnderConfigurationAndCatalogLocks() {
        final IndexCatalogRegistry catalog = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord original = catalog.upsert(index());
        final IndexSecurityMutationAccess access = new IndexSecurityMutationAccess(directory, catalog);
        assertEquals(original.incarnationId(), access.withCurrentIndex(
                "idx-secure", CatalogIndexRecord::incarnationId));
        assertThrows(IllegalStateException.class, () -> {
            try (IndexConfigLock held = new IndexLocalConfigStore(directory).acquireLock("idx-secure")) {
                assertNotNull(held);
                access.withCurrentIndex("idx-secure", current -> current.displayName());
            }
        });
        assertThrows(IllegalStateException.class,
                () -> access.withCurrentIndex("idx-secure", current -> {
                    throw new IllegalStateException("admission denied");
                }));
        assertEquals("Initial", access.withCurrentIndex("idx-secure", CatalogIndexRecord::displayName));
    }

    private static CatalogIndexRecord index() {
        return new CatalogIndexRecord("idx-secure", "Initial", "indexes/idx-secure",
                "sub-11111111-1111-1111-1111-111111111111", CatalogIndexState.OPEN, null,
                "sha256:" + "0".repeat(64),
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("PUBLIC", 0, List.of()),
                        new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef("termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }
}
