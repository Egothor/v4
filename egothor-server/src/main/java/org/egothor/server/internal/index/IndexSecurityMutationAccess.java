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

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;

/**
 * Serializes a physical index's catalog security publication with its data-plane mutations.
 *
 * <p>The per-index configuration lock is acquired before the catalog transaction. This is the
 * same lock order used by lifecycle and document mutations. The current record is validated inside
 * the catalog transaction, after both locks have been acquired. No kernel is opened by this access.
 * The instance owns no long-lived file handle and is safe for concurrent calls.</p>
 */
public final class IndexSecurityMutationAccess {

    private final IndexLocalConfigStore store;
    private final IndexCatalogRegistry catalog;

    /**
     * Creates a security-publication access for one server root.
     *
     * @param serverRoot root shared with the lifecycle and document services
     * @param catalog current physical index catalog
     */
    public IndexSecurityMutationAccess(final Path serverRoot, final IndexCatalogRegistry catalog) {
        this.store = new IndexLocalConfigStore(Objects.requireNonNull(serverRoot, "serverRoot"));
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    /**
     * Validates and publishes one security mutation under the physical and catalog locks.
     *
     * <p>The validator must reject unauthorized current records and may emit the required durable
     * precommit audit. A validator failure publishes nothing. It must not acquire another per-index
     * lock or retain the supplied catalog record.</p>
     *
     * @param indexId physical index identifier
     * @param beforePublish validation of the latest catalog record
     * @param mutation deterministic replacement of that record
     * @return the published catalog record
     */
    public CatalogIndexRecord updateIndex(
            final String indexId,
            final Consumer<CatalogIndexRecord> beforePublish,
            final UnaryOperator<CatalogIndexRecord> mutation) {
        Objects.requireNonNull(beforePublish, "beforePublish");
        Objects.requireNonNull(mutation, "mutation");
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            return catalog.updateIndex(indexId, current -> {
                beforePublish.accept(current);
                return mutation.apply(current);
            });
        }
    }

    /**
     * Inspects the current physical catalog record while holding the same lock order as a
     * security publication. This is a short control-plane admission boundary; the supplied
     * action must not open a kernel or retain the record for later unchecked use.
     *
     * @param indexId physical index identifier
     * @param action admission decision over the current record
     * @param <T> decision type
     * @return the action result
     */
    public <T> T withCurrentIndex(
            final String indexId,
            final Function<CatalogIndexRecord, T> action) {
        Objects.requireNonNull(action, "action");
        try (IndexConfigLock lock = store.acquireLock(indexId)) {
            Objects.requireNonNull(lock, "lock");
            return catalog.withExclusiveNamespace(() -> action.apply(catalog.requireIndex(indexId)));
        }
    }
}
