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

package org.egothor.kernel.resident.internal.posting;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentIdentityIndex;
import org.egothor.kernel.resident.internal.identity.ResidentDocumentMetadataIndex;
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
 * JMH source coverage for Gamma G5 live-needed external positional replacement preservation.
 *
 * <p>The benchmark uses deterministic synthetic primary evidence and an on-demand reader factory.
 * It covers source-code attribution only and does not claim production replacement benchmark
 * evidence.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentG5ReplacementPreservationBenchmark {

    /**
     * Measures replacement merge with live-needed external position preservation.
     *
     * @param state deterministic replacement fixture
     * @return replacement checksum
     */
    @Benchmark
    public long mergeExternalPositionalSource(final ReplacementState state) {
        final ResidentPostingEvidenceMergeResult result = ResidentPostingEvidenceMerger.merge(
                state.sources,
                1,
                128,
                ResidentPostingEvidenceMerger.DEFAULT_DECODE_BATCH_SIZE);
        return resultChecksum(result);
    }

    private static long resultChecksum(final ResidentPostingEvidenceMergeResult result) {
        if (!result.hasReplacement()) {
            return result.targetMaxDoc();
        }
        final ResidentEncodedPostingIndex index = result.replacementIndex();
        long checksum = result.targetMaxDoc();
        checksum = (checksum * 31L) + index.termCount();
        checksum = (checksum * 31L) + index.maxDoc();
        checksum = (checksum * 31L) + index.positionalEvidence().positionRecordCount();
        checksum = (checksum * 31L) + index.positionalEvidence().positionValueCount();
        return checksum;
    }

    /**
     * Deterministic replacement fixture for external positional source data.
     */
    @State(Scope.Thread)
    public static class ReplacementState {

        /** Number of source postings represented by the single synthetic term. */
        @Param({"128", "2048"})
        public int postingsPerTerm;

        /** Live-doc density of the source barrel. */
        @Param({"DENSE", "SPARSE", "DELETED_ONLY"})
        public String liveDensity;

        private List<ResidentPostingEvidenceSource> sources;

        /**
         * Builds one source containing POSITION_EXTERNAL primary references.
         */
        @Setup
        public void setup() {
            final int[] starts = new int[] {0, this.postingsPerTerm};
            final int[] localDocIds = new int[this.postingsPerTerm];
            final int[] frequencies = new int[this.postingsPerTerm];
            final int[] positionRecordOffsets = new int[this.postingsPerTerm];
            for (int index = 0; index < this.postingsPerTerm; index++) {
                localDocIds[index] = index;
                frequencies[index] = 2;
                positionRecordOffsets[index] = SyntheticExternalPositionReader.FIRST_OFFSET
                        + (index * SyntheticExternalPositionReader.RECORD_STRIDE);
            }
            final ResidentEncodedPostingIndex postingIndex = externalIndex(
                    this.postingsPerTerm,
                    starts,
                    localDocIds,
                    frequencies,
                    positionRecordOffsets);
            final ResidentPostingEvidenceSource source = new ResidentPostingEvidenceSource(
                    postingIndex,
                    new DensityLiveDocs(this.postingsPerTerm, this.liveDensity),
                    postingIndex.canonicalTermEvidence(),
                    ResidentCanonicalTermEvidenceRequirement.fromCanonicalEvidence(postingIndex.canonicalTermEvidence()),
                    new SyntheticExternalPositionReaderFactory(this.postingsPerTerm));
            this.sources = List.of(source);
        }
    }

    private static ResidentEncodedPostingIndex externalIndex(
            final int maxDoc,
            final int[] starts,
            final int[] localDocIds,
            final int[] frequencies,
            final int[] positionRecordOffsets) {
        return ResidentEncodedPostingIndex.fromG5PersistentEvidence(
                128,
                maxDoc,
                new int[] {2},
                new long[] {0x5000_0001L},
                new long[] {0x6000_0001L},
                new int[] {0},
                new int[] {1},
                new int[] {localDocIds.length},
                new int[] {0},
                new int[] {0},
                new int[] {localDocIds.length},
                new int[] {localDocIds[0]},
                new int[] {localDocIds[localDocIds.length - 1]},
                new int[] {0},
                new int[] {0},
                new byte[0],
                starts,
                localDocIds,
                frequencies,
                positionRecordOffsets,
                ResidentDocumentIdentityIndex.empty(maxDoc),
                ResidentDocumentMetadataIndex.empty(maxDoc),
                ResidentCanonicalTermEvidence.EMPTY);
    }

    private record DensityLiveDocs(int maxDoc, String liveDensity) implements LiveDocsView {

        private DensityLiveDocs {
            if (maxDoc <= 0) {
                throw new IllegalArgumentException("maxDoc must be positive: " + maxDoc);
            }
        }

        @Override
        public boolean isLive(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IllegalArgumentException("localDocId is outside the liveDocs range.");
            }
            if ("DELETED_ONLY".equals(this.liveDensity)) {
                return false;
            }
            return "DENSE".equals(this.liveDensity) || (localDocId & 7) == 0;
        }

        @Override
        public int liveCount() {
            if ("DELETED_ONLY".equals(this.liveDensity)) {
                return 0;
            }
            if ("DENSE".equals(this.liveDensity)) {
                return this.maxDoc;
            }
            return (this.maxDoc + 7) >>> 3;
        }
    }

    private static final class SyntheticExternalPositionReaderFactory
            implements ResidentExternalPositionRecordReaderFactory {

        private final int recordCount;

        private SyntheticExternalPositionReaderFactory(final int recordCount) {
            this.recordCount = recordCount;
        }

        @Override
        public ResidentExternalPositionRecordReader openReader() {
            return new SyntheticExternalPositionReader(this.recordCount);
        }

        @Override
        public ResidentExternalPositionRecordReader openChecksumVerifiedReader() {
            throw new AssertionError("Ordinary replacement benchmark must use on-demand readers.");
        }

        @Override
        public void validateDecodeBufferValues(final int positionCount) {
            if (positionCount != 2) {
                throw new IllegalArgumentException("Synthetic source stores exactly two positions per posting.");
            }
        }

        @Override
        public void validatePrimaryReferences(final ResidentEncodedPostingIndex postingIndex) {
            throw new AssertionError("Ordinary replacement benchmark must not pre-validate all primary references.");
        }
    }

    private static final class SyntheticExternalPositionReader implements ResidentExternalPositionRecordReader {

        static final int FIRST_OFFSET = 128;
        static final int RECORD_STRIDE = 4;

        private final int recordCount;

        private SyntheticExternalPositionReader(final int recordCount) {
            this.recordCount = recordCount;
        }

        @Override
        public ResidentPositionWindowCursor openWindowCursor() {
            throw new UnsupportedOperationException("Replacement benchmark does not use window cursor access.");
        }

        @Override
        public int readPositions(
                final int positionRecordOffset,
                final int expectedPositionCount,
                final int[] destination) {
            if (expectedPositionCount != 2 || destination.length < 2) {
                throw new IllegalArgumentException("Synthetic source requires a two-value destination.");
            }
            final int delta = positionRecordOffset - FIRST_OFFSET;
            if (delta < 0 || delta % RECORD_STRIDE != 0) {
                throw new CorruptBarrelException("Synthetic source position reference is invalid.");
            }
            final int recordIndex = delta / RECORD_STRIDE;
            if (recordIndex < 0 || recordIndex >= this.recordCount) {
                throw new CorruptBarrelException("Synthetic source position reference is outside the source.");
            }
            destination[0] = recordIndex * 2;
            destination[1] = (recordIndex * 2) + 1;
            return 2;
        }

        @Override
        public int readPositions(
                final ResidentTrustedPositionReference reference,
                final int[] destination) {
            return readPositions(reference.positionRecordOffset(), reference.expectedPositionCount(), destination);
        }

        @Override
        public void close() {
            // No resources are owned by this synthetic benchmark reader.
        }
    }
}
