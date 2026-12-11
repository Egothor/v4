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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.List;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class IndexCatalogRegistryTest {

    @TempDir
    Path directory;

    @Test
    void keyReferenceLifecycleAndDuplicateBoundary() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogKeyReferenceRecord initial = key("key-alpha");
        assertFalse(registry.keyReferenceExists("key-alpha"));
        assertEquals(initial, registry.createKeyReferenceIfAbsent(initial));
        assertTrue(registry.keyReferenceExists("key-alpha"));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.createKeyReferenceIfAbsent(initial));
        final CatalogKeyReferenceRecord changed = registry.updateKeyReference(
                "key-alpha", record -> keyWithAlgorithm(record.keyReferenceId(), "sha256"));
        assertEquals("sha256", changed.algorithmId());
        registry.removeKeyReference("key-alpha");
        assertFalse(registry.keyReferenceExists("key-alpha"));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.updateKeyReference("key-alpha", record -> record));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.removeKeyReference("key-alpha"));
    }

    @Test
    void indexRemovalPreservesOtherIndexAndRejectsMissing() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        registry.upsert(index("phys-a"));
        registry.upsert(index("phys-b"));
        registry.removeIndex("phys-a");
        assertFalse(registry.containsIndex("phys-a"));
        assertTrue(registry.containsIndex("phys-b"));
        assertThrows(ServerCatalogFormatException.class, () -> registry.removeIndex("phys-a"));
    }

    @Test
    void withExclusiveNamespaceAllowsNestedSameRootAndPropagatesFailure() {
        final IndexCatalogRegistry first = new IndexCatalogRegistry(directory);
        final IndexCatalogRegistry second = new IndexCatalogRegistry(directory);
        final String result = first.withExclusiveNamespace(() -> {
            second.upsert(index("phys-a"));
            return second.requireIndex("phys-a").indexId();
        });
        assertEquals("phys-a", result);
        assertThrows(IllegalStateException.class,
                () -> first.withExclusiveNamespace(() -> {
                    throw new IllegalStateException("Synthetic transaction failure.");
                }));
        assertTrue(second.containsIndex("phys-a"));
    }

    @Test
    void metaindexLifecyclePreservesPhysicalMembershipAndRevision() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        assertTrue(registry.listMetaIndexes().isEmpty());
        assertFalse(registry.containsMetaIndex("meta-a"));
        final CatalogIndexRecord physical = registry.upsert(index("phys-a"));
        registry.upsert(index("phys-b"));
        final CatalogMetaIndexMember member = new CatalogMetaIndexMember(
                "phys-a", physical.incarnationId(), BigDecimal.ONE);
        final CatalogMetaIndexRecord created = registry.createMetaIndex(group("meta-a", List.of(member)));
        assertTrue(registry.containsMetaIndex("meta-a"));
        assertEquals(1, registry.listMetaIndexes().size());
        assertEquals(created, registry.requireMetaIndex("meta-a"));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.requireUnreferencedIndexForDeletion("phys-a"));
        registry.requireUnreferencedIndexForDeletion("phys-b");
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.createMetaIndex(group("phys-a", List.of())));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.createMetaIndex(group("meta-a", List.of())));

        final CatalogMetaIndexRecord weighted = registry.updateMetaIndex(
                "meta-a", 0L,
                current -> current.withMembers(List.of(new CatalogMetaIndexMember(
                        "phys-a", physical.incarnationId(), new BigDecimal("3")))));
        assertEquals(1L, weighted.revision());
        assertEquals(new BigDecimal("3"), weighted.members().getFirst().weight());
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.updateMetaIndex("meta-a", 0L, current -> current.withMembers(List.of())));
        assertThrows(ServerCatalogFormatException.class, () -> registry.removeMetaIndex("meta-a", 0L));
        registry.removeMetaIndex("meta-a", 1L);
        assertFalse(registry.containsMetaIndex("meta-a"));
        assertTrue(registry.containsIndex("phys-a"));
        assertThrows(ServerCatalogFormatException.class, () -> registry.requireMetaIndex("meta-a"));
        registry.requireUnreferencedIndexForDeletion("phys-a");
    }

    @Test
    void staleGroupIncarnationCannotUpdateOrDeleteRecreatedDefinition() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogMetaIndexRecord first = registry.createMetaIndex(group("meta-a", List.of()));
        registry.removeMetaIndex("meta-a", first.revision(), first.incarnationId());
        final CatalogMetaIndexRecord replacement = registry.createMetaIndex(group("meta-a", List.of()));
        assertNotEquals(first.incarnationId(), replacement.incarnationId());
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.updateMetaIndex("meta-a", first.revision(), first.incarnationId(),
                        current -> current.withMembers(List.of())));
        assertThrows(ServerCatalogFormatException.class,
                () -> registry.removeMetaIndex("meta-a", first.revision(), first.incarnationId()));
        assertEquals(replacement, registry.requireMetaIndex("meta-a"));
    }

    @Test
    void searchSnapshotKeepsOneCatalogGenerationAcrossSubsequentEdits() throws java.io.IOException {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final IndexCatalogRegistry.SearchCatalogSnapshot empty = registry.searchSnapshot();
        assertTrue(empty.indexes().isEmpty());
        assertTrue(empty.metaIndexes().isEmpty());
        registry.upsert(index("phys-a"));
        final CatalogMetaIndexRecord group = registry.createMetaIndex(group("meta-a", List.of()));
        final IndexCatalogRegistry.SearchCatalogSnapshot populated = registry.searchSnapshot();
        assertTrue(populated.sequence() > empty.sequence());
        assertEquals(List.of("phys-a"), populated.indexes().stream().map(CatalogIndexRecord::indexId).toList());
        assertEquals(List.of(group), populated.metaIndexes());
        registry.removeMetaIndex("meta-a", group.revision(), group.incarnationId());
        assertEquals(List.of(group), populated.metaIndexes());
        assertTrue(registry.searchSnapshot().metaIndexes().isEmpty());
        final Path corruptRoot = directory.resolve("corrupt-server");
        Files.createDirectories(corruptRoot.resolve("catalog"));
        Files.writeString(corruptRoot.resolve("catalog/catalog.json"), "not a catalog", StandardCharsets.UTF_8);
        assertThrows(ServerCatalogFormatException.class,
                () -> new IndexCatalogRegistry(corruptRoot).searchSnapshot());
    }

    @Test
    void canonicalIndexFingerprintTracksEveryPersistedRecordChange() {
        final CatalogIndexRecord first = index("phys-a");
        final String fingerprint = IndexCatalogRegistry.fingerprintForSearch(first);
        assertEquals(fingerprint, IndexCatalogRegistry.fingerprintForSearch(index("phys-a")));
        assertTrue(fingerprint.startsWith("sha256:"));
        assertEquals(71, fingerprint.length());
        final CatalogIndexRecord renamed = new CatalogIndexRecord(
                first.indexId(), "Another safe index", first.relativeStoragePath(),
                first.ownerSubjectId(), first.state(), first.offlineReason(),
                first.configFingerprint(), first.security(), first.termHashDerivation(),
                first.profileRefs(), first.pipelineRefs(), first.incarnationId());
        assertNotEquals(fingerprint, IndexCatalogRegistry.fingerprintForSearch(renamed));
        assertEquals(71, IndexCatalogRegistry.fingerprintForSearch(index("a".repeat(64))).length());
        assertThrows(NullPointerException.class, () -> IndexCatalogRegistry.fingerprintForSearch(null));
    }

    private static CatalogMetaIndexRecord group(
            final String id,
            final List<CatalogMetaIndexMember> members) {
        return new CatalogMetaIndexRecord(
                id, "inc-proposed", "sub-owner", "Safe group", "", 0L, 1, members);
    }

    private static CatalogIndexRecord index(final String indexId) {
        return CatalogIndexRecord.closedDefault(
                indexId,
                "Safe index",
                "sub-owner",
                new CatalogSecurityDescriptor(
                        new CatalogConfidentialityDescriptor("public", 0, List.of()),
                        new CatalogIntegrityDescriptor("ordinary", 0, false, List.of()),
                        new CatalogConflictDescriptor("none", "none"),
                        IndexAuthorizationDescriptor.denyByDefault()),
                new CatalogTermHashDerivationRef(
                        "termhash-v1", "DEFAULT_UNKEYED", 1, "INDEX", null, true),
                new CatalogProfileRefs("AUDIT_DISABLED", "STANDARD", "DEFAULT"),
                List.of());
    }

    private static CatalogKeyReferenceRecord key(final String id) {
        return new CatalogKeyReferenceRecord(
                id, "memory:" + id, KeyReferenceKind.TEST_IN_MEMORY,
                KeyReferenceScope.INDEX, KeyVerificationMethod.NONE, null,
                KeyAccessModel.STABLE_PRIMARY_SECRET);
    }

    private static CatalogKeyReferenceRecord keyWithAlgorithm(final String id, final String algorithm) {
        return new CatalogKeyReferenceRecord(
                id, "memory:" + id, KeyReferenceKind.TEST_IN_MEMORY,
                KeyReferenceScope.INDEX, KeyVerificationMethod.NONE, null,
                KeyAccessModel.STABLE_PRIMARY_SECRET, null,
                CatalogKeyReferenceState.UNASSIGNED, algorithm, null);
    }
}
