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

package org.egothor.kernel.resident;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.query.execution.ExecutionBarrel;
import org.egothor.kernel.query.execution.ExecutionPositionAccess;
import org.egothor.kernel.query.execution.ExecutionPositionalSnapshot;
import org.egothor.kernel.query.execution.PrefixExpansionContext;
import org.egothor.kernel.query.execution.PrefixExpansionRequest;
import org.egothor.kernel.query.execution.PrefixExpansionResult;

/**
 * Resident adapter for a pinned reader snapshot exposed through provisional query-execution ports.
 *
 * <p>The adapter owns the supplied {@link ResidentReaderSnapshot} and releases its manifest pin
 * when closed. It is package-private because G7b proves resident feasibility only; it does not add
 * a stable public query-string or execution API.</p>
 */
final class ResidentQueryExecutionSnapshot implements PrefixExpansionContext, ExecutionPositionalSnapshot, AutoCloseable {

    private final Object prefixCapability = new Object();
    private final ResidentReaderSnapshot snapshot;
    private final ResidentQueryExecutionBarrel[] barrels;
    private final ResidentPrefixSearcher prefixSearcher;

    ResidentQueryExecutionSnapshot(final ResidentReaderSnapshot snapshot) {
        this(snapshot, SkipUsagePolicy.ENABLED_AUTO);
    }

    ResidentQueryExecutionSnapshot(final ResidentReaderSnapshot snapshot, final SkipUsagePolicy skipUsagePolicy) {
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.prefixSearcher = new ResidentPrefixSearcher(ResidentExactSearcher.DEFAULT_BATCH_SIZE);
        Objects.requireNonNull(skipUsagePolicy, "skipUsagePolicy");
        final List<BarrelReader> readers = snapshot.readers();
        this.barrels = new ResidentQueryExecutionBarrel[readers.size()];
        for (int index = 0; index < readers.size(); index++) {
            final BarrelReader reader = readers.get(index);
            if (!(reader instanceof ResidentBarrelReader residentReader)) {
                throw new IllegalStateException("Resident execution snapshot encountered a non-resident barrel reader.");
            }
            this.barrels[index] = new ResidentQueryExecutionBarrel(residentReader, skipUsagePolicy);
        }
    }

    @Override
    public int barrelCount() {
        return this.barrels.length;
    }

    @Override
    public ExecutionBarrel barrel(final int index) {
        if (index < 0 || index >= this.barrels.length) {
            throw new IndexOutOfBoundsException("barrel index is outside the execution snapshot range: " + index);
        }
        return this.barrels[index];
    }

    @Override
    public ExecutionPositionAccess openPositionAccess(final int barrelOrdinal) {
        if (barrelOrdinal < 0 || barrelOrdinal >= this.barrels.length) {
            throw new IndexOutOfBoundsException("barrel index is outside the execution snapshot range: " + barrelOrdinal);
        }
        return this.barrels[barrelOrdinal].openPositionAccess(barrelOrdinal);
    }

    @Override
    public boolean acceptsPrefixCoverage(final PrefixExpansionResult result) {
        return result.hasCoverageFrom(this.prefixCapability);
    }

    @Override
    public PrefixExpansionResult expandPrefix(final PrefixExpansionRequest request) {
        Objects.requireNonNull(request, "request");
        return this.prefixSearcher.expandOnly(request, this.snapshot.state(), this.prefixCapability);
    }

    @Override
    public void close() {
        this.snapshot.close();
    }
}
