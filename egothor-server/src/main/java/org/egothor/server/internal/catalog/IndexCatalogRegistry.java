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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.function.Supplier;

/**
 * Internal facade for publishing and resolving product index catalog summaries.
 *
 * <p>The facade keeps T10 index lifecycle code on the public internal catalog model while the
 * canonical catalog store and sequence handling remain package-local to the catalog subsystem.</p>
 */
public final class IndexCatalogRegistry {

    private final ServerCatalogStore store;

    /**
     * Creates a registry backed by {@code <serverRoot>/catalog/catalog.json}.
     *
     * @param serverRoot server root directory
     */
    public IndexCatalogRegistry(final Path serverRoot) {
        this.store = new ServerCatalogStore(Objects.requireNonNull(serverRoot, "serverRoot"));
    }

    /**
     * Initializes the catalog file if necessary and returns the active cataloged indexes.
     *
     * @return sorted immutable index summaries
     */
    public List<CatalogIndexRecord> initializeAndListIndexes() {
        return store.initializeIfAbsent().indexes();
    }

    /**
     * Returns the active cataloged indexes.
     *
     * @return sorted immutable index summaries
     */
    public List<CatalogIndexRecord> listIndexes() {
        return store.load().indexes();
    }

    /**
     * Reads groups and physical summaries from one validated catalog generation.
     * The immutable result is detached from subsequent publications and contains only control-plane data.
     *
     * @return coherent search-planning catalog snapshot
     */
    public SearchCatalogSnapshot searchSnapshot() {
        final ServerCatalog catalog = Files.exists(store.catalogFile())
                ? store.load() : store.initializeIfAbsent();
        return new SearchCatalogSnapshot(catalog.sequence(), catalog.indexes(), catalog.metaIndexes());
    }

    /**
     * Computes a deterministic SHA-256 proof of every canonical persisted field of one index.
     *
     * <p>The proof is used only for detached cache revalidation. It does not expose a persistent
     * format, store a mutable buffer, or replace catalog checksum and T7 authorization checks.</p>
     *
     * @param record immutable physical index catalog record
     * @return fixed-size canonical digest prefixed by {@code sha256:}
     */
    public static String fingerprintForSearch(final CatalogIndexRecord record) {
        return ServerCatalogCodec.fingerprintIndex(Objects.requireNonNull(record, "record"));
    }

    /**
     * Coherent immutable control-plane catalog input for search target selection.
     *
     * @param sequence catalog publication sequence
     * @param indexes physical index summaries
     * @param metaIndexes named read-only group definitions
     */
    public record SearchCatalogSnapshot(
            long sequence,
            List<CatalogIndexRecord> indexes,
            List<CatalogMetaIndexRecord> metaIndexes) {

        /** Creates a detached immutable snapshot. */
        public SearchCatalogSnapshot {
            if (sequence < 0L) {
                throw new IllegalArgumentException("Catalog sequence must be non-negative.");
            }
            indexes = List.copyOf(Objects.requireNonNull(indexes, "indexes"));
            metaIndexes = List.copyOf(Objects.requireNonNull(metaIndexes, "metaIndexes"));
        }
    }

    /**
     * Returns active catalog key-reference metadata.
     *
     * @return sorted immutable key-reference records
     */
    public List<CatalogKeyReferenceRecord> listKeyReferences() {
        return store.initializeIfAbsent().keyReferences();
    }

    /**
     * Resolves an index summary from the active catalog.
     *
     * @param indexId stable index id
     * @return catalog index summary
     */
    public CatalogIndexRecord requireIndex(final String indexId) {
        final String validated = CatalogValidation.validateMachineId(indexId, "indexId");
        for (final CatalogIndexRecord index : store.load().indexes()) {
            if (index.indexId().equals(validated)) {
                return index;
            }
        }
        throw new ServerCatalogFormatException("Catalog index summary is missing.");
    }

    /**
     * Publishes or replaces one index summary in the active catalog.
     *
     * @param indexRecord summary to publish
     * @return stored index summary
     */
    public CatalogIndexRecord upsert(final CatalogIndexRecord indexRecord) {
        Objects.requireNonNull(indexRecord, "indexRecord");
        return store.withTransaction(() -> upsertLocked(indexRecord));
    }

    private CatalogIndexRecord upsertLocked(final CatalogIndexRecord indexRecord) {
        final ServerCatalog active = store.initializeIfAbsent();
        final ServerCatalog stored = store.store(active.withIndex(indexRecord));
        for (final CatalogIndexRecord index : stored.indexes()) {
            if (index.indexId().equals(indexRecord.indexId())) {
                return index;
            }
        }
        throw new ServerCatalogFormatException("Catalog index summary was not published.");
    }

    /**
     * Publishes or replaces one catalog key-reference record.
     *
     * @param keyReferenceRecord key-reference metadata to publish
     * @return stored key-reference metadata
     */
    public CatalogKeyReferenceRecord upsertKeyReference(final CatalogKeyReferenceRecord keyReferenceRecord) {
        Objects.requireNonNull(keyReferenceRecord, "keyReferenceRecord");
        return store.withTransaction(() -> {
        final ServerCatalog active = store.initializeIfAbsent();
        final ServerCatalog stored = store.store(active.withKeyReference(keyReferenceRecord));
        return requireKeyReference(stored, keyReferenceRecord.keyReferenceId());
        });
    }

    /**
     * Publishes one catalog key-reference record only when the key id is not already present.
     *
     * @param keyReferenceRecord key-reference metadata to publish
     * @return stored key-reference metadata
     * @throws ServerCatalogFormatException if the key-reference id already exists
     */
    public CatalogKeyReferenceRecord createKeyReferenceIfAbsent(final CatalogKeyReferenceRecord keyReferenceRecord) {
        Objects.requireNonNull(keyReferenceRecord, "keyReferenceRecord");
        return store.withTransaction(() -> {
        final ServerCatalog active = store.initializeIfAbsent();
        if (containsKeyReference(active, keyReferenceRecord.keyReferenceId())) {
            throw new ServerCatalogFormatException("Catalog key reference already exists.");
        }
        final ServerCatalog stored = store.store(active.withKeyReference(keyReferenceRecord));
        return requireKeyReference(stored, keyReferenceRecord.keyReferenceId());
        });
    }

    /**
     * Returns whether the active catalog contains a key-reference id.
     *
     * @param keyReferenceId stable key-reference id
     * @return {@code true} when the id is already cataloged
     */
    public boolean keyReferenceExists(final String keyReferenceId) {
        final String validated = CatalogValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        return containsKeyReference(store.initializeIfAbsent(), validated);
    }

    /**
     * Publishes one deterministic mutation of an existing key-reference record.
     *
     * @param keyReferenceId stable key-reference id
     * @param mutation mutation to apply
     * @return stored key-reference metadata
     */
    public CatalogKeyReferenceRecord updateKeyReference(
            final String keyReferenceId,
            final UnaryOperator<CatalogKeyReferenceRecord> mutation) {
        final String validated = CatalogValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        final UnaryOperator<CatalogKeyReferenceRecord> operation = Objects.requireNonNull(mutation, "mutation");
        return store.withTransaction(() -> {
        final ServerCatalog active = store.initializeIfAbsent();
        final CatalogKeyReferenceRecord current = requireKeyReference(active, validated);
        final CatalogKeyReferenceRecord replacement = operation.apply(current);
        if (!validated.equals(replacement.keyReferenceId())) {
            throw new ServerCatalogFormatException("Catalog key-reference mutation must preserve keyReferenceId.");
        }
        final ServerCatalog stored = store.store(active.withKeyReference(replacement));
        return requireKeyReference(stored, validated);
        });
    }

    /**
     * Removes an unused key-reference record from the catalog.
     *
     * @param keyReferenceId stable key-reference id
     */
    public void removeKeyReference(final String keyReferenceId) {
        final String validated = CatalogValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        store.withTransaction(() -> {
        final ServerCatalog active = store.initializeIfAbsent();
        if (!keyUsageReferences(validated).isEmpty()) {
            throw new ServerCatalogFormatException("Catalog key reference is in use.");
        }
        store.store(active.withoutKeyReference(validated));
        return null;
        });
    }

    /**
     * Removes an index summary from the active catalog.
     *
     * <p>This operation is used by whole-index lifecycle deletion after authorization, audit, runtime
     * handle closure, and provider-owned storage destruction have already succeeded. Removing an
     * index also removes catalog key-usage references that were derived from that index record.</p>
     *
     * @param indexId stable index id
     */
    public void removeIndex(final String indexId) {
        final String validated = CatalogValidation.validateMachineId(indexId, "indexId");
        store.withTransaction(() -> {
        final ServerCatalog active = store.initializeIfAbsent();
        store.store(active.withoutIndex(validated));
        return null;
        });
    }

    /**
     * Returns safe catalog usage references for a key-reference id.
     *
     * @param keyReferenceId stable key-reference id
     * @return safe usage references
     */
    public List<CatalogKeyUsageReference> keyUsageReferences(final String keyReferenceId) {
        final String validated = CatalogValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        final ServerCatalog active = store.initializeIfAbsent();
        final ArrayList<CatalogKeyUsageReference> usages = new ArrayList<>();
        for (final CatalogIndexRecord index : active.indexes()) {
            if (index.termHashDerivation().keyDependent()
                    && validated.equals(index.termHashDerivation().keyReferenceId())) {
                usages.add(new CatalogKeyUsageReference(index.indexId(), "TERM_HASH_DERIVATION"));
            }
        }
        return List.copyOf(usages);
    }

    /**
     * Publishes one deterministic mutation of an existing index summary.
     *
     * <p>The active catalog is loaded once, the requested index record is resolved from that active
     * snapshot, and the caller-supplied mutation is stored through the catalog store's normal
     * sequence-checked atomic replacement path. The mutation function must be deterministic and must
     * not retain mutable state from the supplied record.</p>
     *
     * @param indexId stable index id
     * @param mutation mutation to apply to the active index summary
     * @return stored index summary after publication
     */
    public CatalogIndexRecord updateIndex(
            final String indexId,
            final UnaryOperator<CatalogIndexRecord> mutation) {
        final String validated = CatalogValidation.validateMachineId(indexId, "indexId");
        final UnaryOperator<CatalogIndexRecord> operation = Objects.requireNonNull(mutation, "mutation");
        return store.withTransaction(() -> updateIndexLocked(validated, operation));
    }

    private CatalogIndexRecord updateIndexLocked(
            final String validated,
            final UnaryOperator<CatalogIndexRecord> operation) {
        final ServerCatalog active = store.initializeIfAbsent();
        CatalogIndexRecord current = null;
        for (final CatalogIndexRecord index : active.indexes()) {
            if (index.indexId().equals(validated)) {
                current = index;
                break;
            }
        }
        if (current == null) {
            throw new ServerCatalogFormatException("Catalog index summary is missing.");
        }
        final CatalogIndexRecord replacement = operation.apply(current);
        if (!validated.equals(replacement.indexId())) {
            throw new ServerCatalogFormatException("Catalog index mutation must preserve indexId.");
        }
        final ServerCatalog stored = store.store(active.withIndex(replacement));
        for (final CatalogIndexRecord index : stored.indexes()) {
            if (index.indexId().equals(validated)) {
                return index;
            }
        }
        throw new ServerCatalogFormatException("Catalog index summary was not published.");
    }

    /**
     * Holds the cross-process catalog transaction through a bounded namespace-sensitive lifecycle
     * operation. Callers must acquire any per-index configuration lock first.
     *
     * @param action lifecycle operation performed under the catalog transaction
     * @param <T> result type
     * @return operation result
     */
    public <T> T withExclusiveNamespace(final Supplier<T> action) {
        return store.withTransaction(action);
    }

    /**
     * Returns one immutable catalog snapshot of all metaindex definitions.
     *
     * @return sorted immutable group definitions
     */
    public List<CatalogMetaIndexRecord> listMetaIndexes() {
        return store.initializeIfAbsent().metaIndexes();
    }

    /**
     * Resolves one metaindex definition from the active catalog.
     *
     * @param metaIndexId group machine ID
     * @return active group definition
     * @throws ServerCatalogFormatException if no such group exists
     */
    public CatalogMetaIndexRecord requireMetaIndex(final String metaIndexId) {
        final String validated = CatalogValidation.validateMachineId(metaIndexId, "metaIndexId");
        return requireMetaIndex(store.initializeIfAbsent(), validated);
    }

    /**
     * Creates a new read-only group under a fresh incarnation, provided its machine ID is unused.
     * This operation never creates a kernel directory.
     *
     * @param proposed validated group definition with revision zero
     * @return published group definition
     */
    public CatalogMetaIndexRecord createMetaIndex(final CatalogMetaIndexRecord proposed) {
        return createMetaIndex(proposed, () -> { });
    }

    /**
     * Creates a definition after a required prepublication action within the catalog transaction.
     * The action runs only after namespace validation and may abort publication by throwing.
     *
     * @param proposed validated group definition with revision zero
     * @param precommit required action, such as durable audit recording
     * @return published group definition
     */
    public CatalogMetaIndexRecord createMetaIndex(
            final CatalogMetaIndexRecord proposed,
            final Runnable precommit) {
        Objects.requireNonNull(proposed, "proposed");
        Objects.requireNonNull(precommit, "precommit");
        return store.withTransaction(() -> {
            final ServerCatalog active = store.initializeIfAbsent();
            if (proposed.revision() != 0L || containsMetaIndex(active, proposed.metaIndexId())
                    || containsIndex(active, proposed.metaIndexId())) {
                throw new ServerCatalogFormatException("Metaindex ID is unavailable.");
            }
            final CatalogMetaIndexRecord created = new CatalogMetaIndexRecord(
                    proposed.metaIndexId(), "inc-" + UUID.randomUUID(), proposed.ownerSubjectId(),
                    proposed.displayName(), proposed.description(), 0L, proposed.prefetchPages(),
                    proposed.members());
            precommit.run();
            return requireMetaIndex(store.store(active.withMetaIndex(created)), created.metaIndexId());
        });
    }

    /**
     * Applies one expected-revision group edit within a catalog transaction.
     *
     * @param metaIndexId group machine ID
     * @param expectedRevision caller's current group revision
     * @param mutation deterministic replacement producer
     * @return published replacement
     */
    public CatalogMetaIndexRecord updateMetaIndex(
            final String metaIndexId,
            final long expectedRevision,
            final UnaryOperator<CatalogMetaIndexRecord> mutation) {
        return updateMetaIndex(
                metaIndexId, expectedRevision, requireMetaIndex(metaIndexId).incarnationId(), mutation);
    }

    /**
     * Applies one expected-revision edit to the exact group incarnation observed by a caller.
     *
     * @param metaIndexId group machine ID
     * @param expectedRevision caller's current group revision
     * @param expectedIncarnation immutable group incarnation observed by the caller
     * @param mutation deterministic replacement producer
     * @return published replacement
     */
    public CatalogMetaIndexRecord updateMetaIndex(
            final String metaIndexId,
            final long expectedRevision,
            final String expectedIncarnation,
            final UnaryOperator<CatalogMetaIndexRecord> mutation) {
        final String validated = CatalogValidation.validateMachineId(metaIndexId, "metaIndexId");
        final String incarnation = CatalogValidation.validateReference(expectedIncarnation, "expectedIncarnation");
        final UnaryOperator<CatalogMetaIndexRecord> operation = Objects.requireNonNull(mutation, "mutation");
        return store.withTransaction(() -> {
            final ServerCatalog active = store.initializeIfAbsent();
            final CatalogMetaIndexRecord current = requireMetaIndex(active, validated);
            if (current.revision() != expectedRevision || !current.incarnationId().equals(incarnation)) {
                throw new ServerCatalogFormatException("Metaindex revision is stale.");
            }
            final CatalogMetaIndexRecord replacement = Objects.requireNonNull(operation.apply(current), "replacement");
            if (!replacement.metaIndexId().equals(validated)
                    || !replacement.incarnationId().equals(current.incarnationId())
                    || !replacement.ownerSubjectId().equals(current.ownerSubjectId())
                    || replacement.revision() != Math.addExact(expectedRevision, 1L)) {
                throw new ServerCatalogFormatException("Metaindex mutation changed immutable identity or revision.");
            }
            return requireMetaIndex(store.store(active.withMetaIndex(replacement)), validated);
        });
    }

    /**
     * Removes only a group definition at the expected revision. Physical indexes remain cataloged.
     *
     * @param metaIndexId group machine ID
     * @param expectedRevision caller's current group revision
     */
    public void removeMetaIndex(final String metaIndexId, final long expectedRevision) {
        removeMetaIndex(metaIndexId, expectedRevision, requireMetaIndex(metaIndexId).incarnationId());
    }

    /**
     * Removes only the expected group incarnation and revision, preventing delete/recreate ABA.
     *
     * @param metaIndexId group machine ID
     * @param expectedRevision caller's current group revision
     * @param expectedIncarnation immutable group incarnation observed by the caller
     */
    public void removeMetaIndex(
            final String metaIndexId,
            final long expectedRevision,
            final String expectedIncarnation) {
        removeMetaIndex(metaIndexId, expectedRevision, expectedIncarnation, current -> { });
    }

    /**
     * Removes an exact group revision after an authorized prepublication action in the transaction.
     *
     * @param metaIndexId group machine ID
     * @param expectedRevision caller's current group revision
     * @param expectedIncarnation immutable group incarnation observed by the caller
     * @param precommit authorization and required audit action on the validated current definition
     */
    public void removeMetaIndex(
            final String metaIndexId,
            final long expectedRevision,
            final String expectedIncarnation,
            final java.util.function.Consumer<CatalogMetaIndexRecord> precommit) {
        final String validated = CatalogValidation.validateMachineId(metaIndexId, "metaIndexId");
        final String incarnation = CatalogValidation.validateReference(expectedIncarnation, "expectedIncarnation");
        Objects.requireNonNull(precommit, "precommit");
        store.withTransaction(() -> {
            final ServerCatalog active = store.initializeIfAbsent();
            final CatalogMetaIndexRecord current = requireMetaIndex(active, validated);
            if (current.revision() != expectedRevision || !current.incarnationId().equals(incarnation)) {
                throw new ServerCatalogFormatException("Metaindex revision is stale.");
            }
            precommit.accept(current);
            store.store(active.withoutMetaIndex(validated));
            return null;
        });
    }

    /**
     * Rejects physical deletion while any metaindex definition references the same index ID.
     * The caller must hold {@link #withExclusiveNamespace(Supplier)} through the subsequent
     * publication of the physical delete-in-progress state.
     *
     * @param indexId physical index machine ID
     */
    public void requireUnreferencedIndexForDeletion(final String indexId) {
        final String validated = CatalogValidation.validateMachineId(indexId, "indexId");
        for (final CatalogMetaIndexRecord group : store.initializeIfAbsent().metaIndexes()) {
            for (final CatalogMetaIndexMember member : group.members()) {
                if (member.indexId().equals(validated)) {
                    throw new ServerCatalogFormatException("Physical index is still referenced by a metaindex.");
                }
            }
        }
    }

    /**
     * Returns whether a metaindex definition currently uses a machine ID.
     *
     * @param metaIndexId machine ID to inspect
     * @return {@code true} when a group currently has that ID
     */
    public boolean containsMetaIndex(final String metaIndexId) {
        final String validated = CatalogValidation.validateMachineId(metaIndexId, "metaIndexId");
        return containsMetaIndex(store.initializeIfAbsent(), validated);
    }

    private static CatalogMetaIndexRecord requireMetaIndex(final ServerCatalog catalog, final String id) {
        for (final CatalogMetaIndexRecord group : catalog.metaIndexes()) {
            if (group.metaIndexId().equals(id)) {
                return group;
            }
        }
        throw new ServerCatalogFormatException("Metaindex definition is missing.");
    }

    private static boolean containsMetaIndex(final ServerCatalog catalog, final String id) {
        for (final CatalogMetaIndexRecord group : catalog.metaIndexes()) {
            if (group.metaIndexId().equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIndex(final ServerCatalog catalog, final String id) {
        for (final CatalogIndexRecord index : catalog.indexes()) {
            if (index.indexId().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns whether the catalog contains an index summary.
     *
     * @param indexId stable index id
     * @return {@code true} if the catalog contains the index
     */
    public boolean containsIndex(final String indexId) {
        final String validated = CatalogValidation.validateMachineId(indexId, "indexId");
        final ArrayList<CatalogIndexRecord> indexes = new ArrayList<>(store.initializeIfAbsent().indexes());
        for (final CatalogIndexRecord index : indexes) {
            if (index.indexId().equals(validated)) {
                return true;
            }
        }
        return false;
    }

    private static CatalogKeyReferenceRecord requireKeyReference(
            final ServerCatalog catalog,
            final String keyReferenceId) {
        for (final CatalogKeyReferenceRecord keyReference : catalog.keyReferences()) {
            if (keyReference.keyReferenceId().equals(keyReferenceId)) {
                return keyReference;
            }
        }
        throw new ServerCatalogFormatException("Catalog key reference is missing.");
    }

    private static boolean containsKeyReference(final ServerCatalog catalog, final String keyReferenceId) {
        for (final CatalogKeyReferenceRecord existing : catalog.keyReferences()) {
            if (existing.keyReferenceId().equals(keyReferenceId)) {
                return true;
            }
        }
        return false;
    }
}
