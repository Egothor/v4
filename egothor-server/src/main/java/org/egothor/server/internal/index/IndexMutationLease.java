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

import java.util.Objects;
import org.egothor.kernel.resident.ResidentTankerKernel;
import org.egothor.server.internal.catalog.CatalogIndexRecord;

/**
 * Per-index mutation lease that pins the T10 lifecycle/configuration lock while T11 mutates.
 *
 * <p>The lease is server-internal. It exposes only the catalog record, a redacted index-local
 * configuration view, and the already-open public resident kernel handle. It does not open an
 * index on demand and it does not expose kernel or resident internals.</p>
 */
public final class IndexMutationLease implements AutoCloseable {

    private final IndexConfigLock lock;
    private final IndexRuntimeHandleLease handleLease;
    private final IndexMutationConfigView config;
    private final CatalogIndexRecord catalogRecord;
    private final ResidentTankerKernel kernel;

    IndexMutationLease(
            final IndexConfigLock lock,
            final IndexRuntimeHandleLease handleLease,
            final IndexMutationConfigView config,
            final CatalogIndexRecord catalogRecord,
            final ResidentTankerKernel kernel) {
        this.lock = Objects.requireNonNull(lock, "lock");
        this.handleLease = handleLease;
        this.config = Objects.requireNonNull(config, "config");
        this.catalogRecord = Objects.requireNonNull(catalogRecord, "catalogRecord");
        this.kernel = kernel;
    }

    /**
     * Returns the mutation configuration view.
     *
     * @return mutation configuration view
     */
    public IndexMutationConfigView config() {
        return config;
    }

    /**
     * Returns the catalog index record used for T7 authorization.
     *
     * @return catalog index record
     */
    public CatalogIndexRecord catalogRecord() {
        return catalogRecord;
    }

    /**
     * Returns the already-open resident public kernel handle, or {@code null} when no T10 runtime
     * handle is open for the index.
     *
     * @return resident public kernel handle, or {@code null}
     */
    public ResidentTankerKernel kernel() {
        return kernel;
    }

    @Override
    @SuppressWarnings("PMD.UseTryWithResources")
    public void close() {
        try {
            if (handleLease != null) {
                handleLease.close();
            }
        } finally {
            lock.close();
        }
    }
}
