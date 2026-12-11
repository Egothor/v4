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

package org.egothor.kernel.resident.internal.persistence;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5DocIdPageCodec;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * JMH source coverage for completed Gamma G5 primary page and lane surfaces.
 *
 * <p>The benchmark covers writer-side page materialization, delta-only versus adaptive Epsilon E1b
 * doc-id codec profiles, non-positional versus external positional page structure, and
 * position-reference lane traversal. It is source coverage only and does not claim production
 * benchmark evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentG5PrimaryPageLaneBenchmark {

    /**
     * Measures construction of a POSITION_NONE G5 primary layout from encoded posting evidence.
     *
     * @param state deterministic primary-layout fixture
     * @return layout metadata checksum
     */
    @Benchmark
    public long buildPositionNoneLayout(final PrimaryState state) {
        final ResidentPersistentG5PrimaryLayout layout =
                ResidentPersistentG5PrimaryLayout.fromPostingIndex(state.postingIndex);
        return layoutChecksum(layout);
    }

    /**
     * Measures construction with all stable Epsilon E1b document-id codecs available.
     *
     * @param state deterministic primary-layout fixture
     * @return layout metadata checksum
     */
    @Benchmark
    public long buildAdaptiveDocIdCodecLayout(final PrimaryState state) {
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                state.postingIndex,
                ResidentG5DocIdCodecProfile.defaults());
        return layoutChecksum(layout);
    }

    /**
     * Measures construction with bitmap as the only enabled document-id codec.
     *
     * @param state deterministic primary-layout fixture
     * @return layout metadata checksum
     */
    @Benchmark
    public long buildBitmapOnlyDocIdCodecLayout(final PrimaryState state) {
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                state.postingIndex,
                ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_BITMAP));
        return layoutChecksum(layout);
    }

    /**
     * Measures construction with delta and contiguous codecs enabled but bitmap disabled.
     *
     * @param state deterministic primary-layout fixture
     * @return layout metadata checksum
     */
    @Benchmark
    public long buildDeltaContiguousDocIdCodecLayout(final PrimaryState state) {
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                state.postingIndex,
                ResidentG5DocIdCodecProfile.of(EnumSet.of(
                        ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7,
                        ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL)));
        return layoutChecksum(layout);
    }

    /**
     * Measures construction of a POSITION_EXTERNAL G5 primary layout with writer-derived
     * references.
     *
     * @param state deterministic primary-layout fixture
     * @return layout metadata checksum
     */
    @Benchmark
    public long buildPositionExternalLayout(final PrimaryState state) {
        final ResidentPersistentG5PrimaryLayout layout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                state.postingIndex,
                state.positionalTerms,
                state.positionReferences);
        return layoutChecksum(layout);
    }

    /**
     * Measures decode/traversal of the primary position-reference lanes.
     *
     * @param state deterministic primary-layout fixture
     * @return decoded lane checksum
     */
    @Benchmark
    public long scanPositionReferenceLanes(final PrimaryState state) {
        long checksum = 0L;
        for (int pageIndex = 0; pageIndex < state.positionExternalLayout.logicalPageCount(); pageIndex++) {
            final ResidentPersistentG5PrimaryLayout.PositionReferenceCursor cursor =
                    state.positionExternalLayout.openPositionReferenceCursor(pageIndex);
            while (cursor.next()) {
                checksum = (checksum * 31L) + cursor.localDocId();
                checksum = (checksum * 31L) + cursor.occurrenceCount();
                checksum = (checksum * 31L) + cursor.positionRecordOffset();
            }
        }
        return checksum;
    }

    /**
     * Measures writer-derived primary/reference validation without reading {@code .gdbpos}.
     *
     * @param state deterministic primary-layout fixture
     * @return reference metadata checksum
     */
    @Benchmark
    public long validateWriterDerivedPositionReferences(final PrimaryState state) {
        state.positionExternalLayout.validatePositionReferences(state.positionReferences);
        return state.positionReferenceChecksum;
    }

    private static long layoutChecksum(final ResidentPersistentG5PrimaryLayout layout) {
        long checksum = layout.logicalPageCount();
        for (int pageIndex = 0; pageIndex < layout.logicalPageCount(); pageIndex++) {
            checksum = (checksum * 31L) + layout.pagePositionModes[pageIndex];
            checksum = (checksum * 31L) + layout.pageDocIdCodecIds[pageIndex];
            checksum = (checksum * 31L) + layout.pagePostingCounts[pageIndex];
            checksum = (checksum * 31L) + layout.pageDocLaneLengths[pageIndex];
            checksum = (checksum * 31L) + layout.pageValueLaneLengths[pageIndex];
            checksum = (checksum * 31L) + layout.pagePositionReferenceLaneLengths[pageIndex];
        }
        return checksum;
    }

    /**
     * Deterministic G5 primary page and lane fixture.
     */
    @State(Scope.Thread)
    public static class PrimaryState {

        /** Number of posting terms in the encoded source index. */
        @Param({"8", "64"})
        public int termCount;

        /** Number of local documents in the encoded source index. */
        @Param({"128", "1024"})
        public int maxDoc;

        /** Per-document term repetition count. */
        @Param({"1", "3"})
        public int repeatCount;

        private ResidentEncodedPostingIndex postingIndex;
        private boolean[] positionalTerms;
        private ResidentPersistentG5PositionReferenceSource positionReferences;
        private ResidentPersistentG5PrimaryLayout positionExternalLayout;
        private long positionReferenceChecksum;

        /**
         * Builds the encoded source index and reusable POSITION_EXTERNAL layout.
         */
        @Setup
        public void setup() {
            this.postingIndex = ResidentPersistentInternalBenchmarkData.encodedIndex(
                    this.termCount,
                    this.maxDoc,
                    this.repeatCount);
            this.positionalTerms = new boolean[this.postingIndex.termCount()];
            Arrays.fill(this.positionalTerms, true);
            this.positionReferences = syntheticPositionReferences(this.postingIndex.evidenceFrequenciesCopy());
            this.positionExternalLayout = ResidentPersistentG5PrimaryLayout.fromPostingIndex(
                    this.postingIndex,
                    this.positionalTerms,
                    this.positionReferences);
            this.positionReferenceChecksum = checksumReferences(this.positionReferences);
        }

        private static ResidentPersistentG5PositionReferenceSource syntheticPositionReferences(
                final int[] occurrenceCounts) {
            final int[] recordOffsets = new int[occurrenceCounts.length];
            final int[] positionCounts = Arrays.copyOf(occurrenceCounts, occurrenceCounts.length);
            int offset = ResidentPersistentPositionsArtifact.HEADER_BYTES;
            for (int index = 0; index < positionCounts.length; index++) {
                recordOffsets[index] = offset;
                offset = Math.addExact(offset, Math.max(2, positionCounts[index] + 1));
            }
            return ResidentPersistentG5PositionReferenceSource.fromRecordStarts(recordOffsets, positionCounts);
        }

        private static long checksumReferences(final ResidentPersistentG5PositionReferenceSource references) {
            long checksum = references.recordCount();
            for (int index = 0; index < references.recordCount(); index++) {
                checksum = (checksum * 31L) + references.recordOffsetAt(index);
                checksum = (checksum * 31L) + references.positionCountAt(index);
            }
            return checksum;
        }
    }
}
