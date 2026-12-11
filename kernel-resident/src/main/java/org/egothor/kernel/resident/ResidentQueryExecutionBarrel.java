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

import java.util.Objects;
import java.util.function.IntPredicate;
import org.egothor.kernel.resident.internal.persistence.ResidentAscendingLiveDocs;
import org.egothor.kernel.api.query.SkipUsagePolicy;
import org.egothor.kernel.query.execution.ExecutionBarrel;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionFieldLengthView;
import org.egothor.kernel.query.execution.ExecutionHitSink;
import org.egothor.kernel.query.execution.ExecutionPositionAccess;
import org.egothor.kernel.query.execution.ExecutionScoringBarrelStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringStatistics;
import org.egothor.kernel.query.execution.ExecutionTermEntry;

/**
 * Resident adapter for the provisional Gamma G7 execution barrel port.
 *
 * <p>The adapter is package-private so resident can prove the query-execution substrate without
 * exposing a stable public resident query runtime API. It delegates bound exact term entries,
 * liveDocs, and scoped scoring statistics to an immutable {@link ResidentBarrelReader}.</p>
 */
final class ResidentQueryExecutionBarrel implements ExecutionBarrel {

    private final ResidentBarrelReader reader;
    private final ExecutionScoringStatistics scoringStatistics;
    private final SkipUsagePolicy skipUsagePolicy;

    ResidentQueryExecutionBarrel(final ResidentBarrelReader reader) {
        this(reader, SkipUsagePolicy.ENABLED_AUTO);
    }

    ResidentQueryExecutionBarrel(final ResidentBarrelReader reader, final SkipUsagePolicy skipUsagePolicy) {
        this.reader = Objects.requireNonNull(reader, "reader");
        this.skipUsagePolicy = Objects.requireNonNull(skipUsagePolicy, "skipUsagePolicy");
        this.scoringStatistics = new ResidentExecutionScoringStatistics(this.reader);
    }

    @Override
    public long barrelId() {
        return this.reader.barrelId();
    }

    @Override
    public long barrelGeneration() {
        return this.reader.barrelGeneration();
    }

    @Override
    public int maxDoc() {
        return this.reader.maxDoc();
    }

    @Override
    public ExecutionTermEntry bindExactTerm(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        return this.reader.bindExecutionTerm(fieldId, termHashHigh, termHashLow, this.skipUsagePolicy);
    }

    @Override
    public boolean isLive(final int localDocId) {
        checkLocalDocId(localDocId);
        return this.reader.liveDocs().isLive(localDocId);
    }

    @Override
    public IntPredicate ascendingLiveDocs() {
        return ResidentAscendingLiveDocs.open(this.reader.liveDocs());
    }

    @Override
    public ExecutionScoringStatistics scoringStatistics() {
        return this.scoringStatistics;
    }

    @Override
    public void materializeLocalHit(final int localDocId, final ExecutionHitSink sink) {
        Objects.requireNonNull(sink, "sink");
        checkLocalDocId(localDocId);
        sink.accept(barrelId(), barrelGeneration(), localDocId);
    }

    ExecutionPositionAccess openPositionAccess(final int barrelOrdinal) {
        return this.reader.openPositionAccess(barrelOrdinal);
    }

    private void checkLocalDocId(final int localDocId) {
        if (localDocId < 0 || localDocId >= maxDoc()) {
            throw new IndexOutOfBoundsException("localDocId is outside the barrel document range: " + localDocId);
        }
    }

    private static final class ResidentExecutionScoringStatistics implements ExecutionScoringStatistics {

        private final ResidentBarrelReader reader;

        private ResidentExecutionScoringStatistics(final ResidentBarrelReader reader) {
            this.reader = reader;
        }

        @Override
        public ExecutionScoringBarrelStatistics barrelStatistics() {
            return this.reader.scoringBarrelStatistics();
        }

        @Override
        public ExecutionScoringFieldStatistics fieldStatistics(final int fieldId) {
            return this.reader.scoringFieldStatistics(fieldId);
        }

        @Override
        public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
            return this.reader.documentFieldStatistics(fieldId);
        }

        @Override
        public long termDocumentFrequency(
                final int fieldId,
                final long termHashHigh,
                final long termHashLow) {
            return this.reader.termDocumentFrequency(fieldId, termHashHigh, termHashLow);
        }

        @Override
        public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
            return this.reader.bindFieldLengthView(fieldId, target);
        }
    }
}
