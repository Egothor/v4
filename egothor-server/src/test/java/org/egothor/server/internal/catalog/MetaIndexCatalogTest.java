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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MetaIndexCatalogTest {

    @TempDir
    Path directory;

    @Test
    void rejectsV5AndRoundTripsWeightedGroups() throws IOException {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord physical = registry.upsert(index("phys-a"));
        final CatalogMetaIndexMember weighted = member(physical, "3");
        final CatalogMetaIndexMember defaultWeight = member(physical, "1");
        registry.createMetaIndex(group("meta-g", List.of(weighted)));
        registry.createMetaIndex(group("meta-h", List.of(defaultWeight)));
        final IndexCatalogRegistry reopened = new IndexCatalogRegistry(directory);
        assertEquals(new BigDecimal("3"), reopened.requireMetaIndex("meta-g").members().getFirst().weight());
        assertEquals(BigDecimal.ONE, reopened.requireMetaIndex("meta-h").members().getFirst().weight());
        assertFalse(Files.exists(directory.resolve("indexes").resolve("meta-g")));
        assertFalse(Files.exists(directory.resolve("indexes").resolve("meta-h")));

        final ServerCatalogStore store = new ServerCatalogStore(directory);
        final String valid = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        assertTrue(valid.contains("\"version\":6"));
        Files.writeString(store.catalogFile(), valid.replace("\"version\":6", "\"version\":5"),
                StandardCharsets.UTF_8);
        assertThrows(ServerCatalogFormatException.class, store::load);
        assertThrows(ServerCatalogFormatException.class, store::initializeIfAbsent);
    }

    @Test
    void rejectsInvalidReferencesWeightsAndStaleUpdates() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord physical = registry.upsert(index("phys-a"));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.createMetaIndex(group("meta-unknown", List.of(
                        new CatalogMetaIndexMember("phys-missing", "inc-missing", BigDecimal.ONE)))));
        assertThrows(ServerCatalogFormatException.class,
                () -> group("meta-duplicate", List.of(member(physical, "1"), member(physical, "2"))));
        assertThrows(ServerCatalogFormatException.class,
                () -> member(physical, "0"));
        assertThrows(ServerCatalogFormatException.class,
                () -> member(physical, "1.0000001"));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.createMetaIndex(group("phys-a", List.of())));
        final CatalogMetaIndexRecord created = registry.createMetaIndex(group("meta-g", List.of(member(physical, "1"))));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.upsert(index("meta-g")));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.updateMetaIndex("meta-g", 1L, current -> current.withMembers(List.of())));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.updateMetaIndex("meta-g", created.revision(), current ->
                        current.withMembers(List.of(new CatalogMetaIndexMember(
                                "meta-g", current.incarnationId(), BigDecimal.ONE)))));
    }

    @Test
    void interruptedPublicationKeepsLastValidGroup() throws IOException {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord physical = registry.upsert(index("phys-a"));
        final CatalogMetaIndexRecord created = registry.createMetaIndex(
                group("meta-g", List.of(member(physical, "1"))));
        final ServerCatalogStore store = new ServerCatalogStore(directory);
        final String valid = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        Files.writeString(store.catalogFile().resolveSibling("catalog-interrupted.tmp"),
                "{\"partial\":true", StandardCharsets.UTF_8);
        final CatalogMetaIndexRecord reopened = new IndexCatalogRegistry(directory).requireMetaIndex("meta-g");
        assertEquals(created, reopened);
        assertEquals(valid, Files.readString(store.catalogFile(), StandardCharsets.UTF_8));
        final ServerCatalog beforeAmbiguousForce = store.load();
        final ServerCatalogStore failingForce = new ServerCatalogStore(directory,
                path -> { throw new IOException("Synthetic directory sync failure."); });
        final CatalogMetaIndexRecord nextGroup = created.withMembers(created.members());
        assertThrows(UncheckedIOException.class,
                () -> failingForce.store(beforeAmbiguousForce.withMetaIndex(nextGroup)));
        assertEquals(nextGroup, store.load().metaIndexes().getFirst());
        assertEquals(beforeAmbiguousForce.sequence() + 1L, store.load().sequence());
        assertThrows(ServerCatalogFormatException.class,
                () -> store.store(beforeAmbiguousForce.withMetaIndex(nextGroup)));
        final String published = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        Files.writeString(store.catalogFile(), published.replace("\"weight\":\"1\"", "\"weight\":\"2\""),
                StandardCharsets.UTF_8);
        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    @Test
    void recreatedIndexCannotInheritMembership() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord original = registry.upsert(index("phys-a"));
        registry.createMetaIndex(group("meta-g", List.of(member(original, "1"))));
        assertThrows(ServerCatalogFormatException.class, () -> registry.removeIndex("phys-a"));
        assertEquals(original.incarnationId(), registry.requireIndex("phys-a").incarnationId());
        registry.removeMetaIndex("meta-g", 0L);
        registry.removeIndex("phys-a");
        final CatalogIndexRecord recreated = registry.upsert(index("phys-a"));
        assertNotEquals(original.incarnationId(), recreated.incarnationId());
        assertTrue(registry.listMetaIndexes().isEmpty());
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.createMetaIndex(group("meta-stale", List.of(member(original, "1")))));
    }

    @Test
    // Two controlled writers are the behavior under test; the executor is closed in this method.
    @SuppressWarnings("PMD.DoNotUseThreads")
    void concurrentCatalogWritersPreserveBothGroupsAndRejectSameId() throws Exception {
        final IndexCatalogRegistry first = new IndexCatalogRegistry(directory);
        final IndexCatalogRegistry second = new IndexCatalogRegistry(directory);
        final CyclicBarrier firstStart = new CyclicBarrier(2);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            final Future<Boolean> firstCreate = pool.submit(createAfterBarrier(first, "meta-a", firstStart));
            final Future<Boolean> secondCreate = pool.submit(createAfterBarrier(second, "meta-b", firstStart));
            assertTrue(firstCreate.get());
            assertTrue(secondCreate.get());
            assertEquals(2, new IndexCatalogRegistry(directory).listMetaIndexes().size());

            final CyclicBarrier sameIdStart = new CyclicBarrier(2);
            final Future<Boolean> firstSameId = pool.submit(createAfterBarrier(first, "meta-c", sameIdStart));
            final Future<Boolean> secondSameId = pool.submit(createAfterBarrier(second, "meta-c", sameIdStart));
            assertNotEquals(firstSameId.get(), secondSameId.get());
            assertEquals(3, new IndexCatalogRegistry(directory).listMetaIndexes().size());
        }
    }

    private static Callable<Boolean> createAfterBarrier(
            final IndexCatalogRegistry registry,
            final String id,
            final CyclicBarrier barrier) {
        return () -> {
            barrier.await();
            try {
                registry.createMetaIndex(group(id, List.of()));
                return true;
            } catch (final ServerCatalogFormatException exception) {
                return false;
            }
        };
    }

    private static CatalogMetaIndexRecord group(
            final String id,
            final List<CatalogMetaIndexMember> members) {
        return new CatalogMetaIndexRecord(
                id, "inc-proposed", "sub-owner", "Safe group", "", 0L, 1, members);
    }

    private static CatalogMetaIndexMember member(final CatalogIndexRecord index, final String weight) {
        return new CatalogMetaIndexMember(index.indexId(), index.incarnationId(), new BigDecimal(weight));
    }

    private static CatalogIndexRecord index(final String indexId) {
        return CatalogIndexRecord.closedDefault(
                indexId, "Safe index", "sub-owner",
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("public", 0, List.of()),
                        new CatalogIntegrityDescriptor("ordinary", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef(
                        "termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"), List.of());
    }
}
