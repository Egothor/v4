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
import java.util.Objects;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPositionOverflowPolicy;
import org.egothor.kernel.resident.internal.posting.ResidentDeltaPack7CodecV0;
import org.egothor.kernel.resident.internal.posting.ResidentPositionalRecordSource;

/**
 * Publication-time positional evidence view after applying E1c hard position limits.
 *
 * <p>The plan is computed before writing the primary G5 page and {@code .gdbpos} artifact so the
 * occurrence lane, inline records, and external records all agree on the retained position count.
 * It is a build-side transformation only; persistent readers still fail closed on malformed stored
 * evidence.</p>
 */
final class ResidentPersistentPositionEvidencePlan implements ResidentPositionalRecordSource {

    private final ResidentPositionalRecordSource source;
    private final int[] retainedCounts;
    private final int[] encodedBytes;
    private final boolean lossy;
    private final long truncatedRecordCount;
    private final long truncatedPositionValueCount;

    private ResidentPersistentPositionEvidencePlan(
            final ResidentPositionalRecordSource source,
            final int[] retainedCounts,
            final int[] encodedBytes,
            final boolean lossy,
            final long truncatedRecordCount,
            final long truncatedPositionValueCount) {
        this.source = source;
        this.retainedCounts = retainedCounts;
        this.encodedBytes = encodedBytes;
        this.lossy = lossy;
        this.truncatedRecordCount = truncatedRecordCount;
        this.truncatedPositionValueCount = truncatedPositionValueCount;
    }

    static ResidentPersistentPositionEvidencePlan from(
            final ResidentPositionalRecordSource source,
            final ResidentG5PositionProfile profile) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(profile, "profile");
        final int recordCount = source.positionRecordCount();
        final int[] retainedCounts = new int[recordCount];
        final int[] encodedBytes = new int[recordCount];
        boolean anyLossy = false;
        long lossyRecords = 0L;
        long lossyValues = 0L;
        for (int recordIndex = 0; recordIndex < recordCount; recordIndex++) {
            final RecordAccounting accounting = accountRecord(source, profile, recordIndex);
            retainedCounts[recordIndex] = accounting.retainedCount;
            encodedBytes[recordIndex] = accounting.encodedBytes;
            if (accounting.retainedCount != source.positionCountAt(recordIndex)) {
                anyLossy = true;
                lossyRecords++;
                lossyValues = Math.addExact(lossyValues, source.positionCountAt(recordIndex) - accounting.retainedCount);
            }
        }
        return new ResidentPersistentPositionEvidencePlan(
                source,
                retainedCounts,
                encodedBytes,
                anyLossy,
                lossyRecords,
                lossyValues);
    }

    boolean lossy() {
        return this.lossy;
    }

    long truncatedRecordCount() {
        return this.truncatedRecordCount;
    }

    long truncatedPositionValueCount() {
        return this.truncatedPositionValueCount;
    }

    int encodedBytesAt(final int recordIndex) {
        return this.encodedBytes[recordIndex];
    }

    @Override
    public boolean hasPositions() {
        return this.source.hasPositions();
    }

    @Override
    public int positionRecordCount() {
        return this.retainedCounts.length;
    }

    @Override
    public int positionValueCount() {
        long total = 0L;
        for (final int count : this.retainedCounts) {
            total = Math.addExact(total, count);
        }
        return Math.toIntExact(total);
    }

    @Override
    public int positionCountAt(final int recordIndex) {
        return this.retainedCounts[recordIndex];
    }

    @Override
    public int positionAt(final int recordIndex, final int positionIndex) {
        if (positionIndex < 0 || positionIndex >= this.retainedCounts[recordIndex]) {
            throw new IndexOutOfBoundsException("position index is outside the retained record range: " + positionIndex);
        }
        return this.source.positionAt(recordIndex, positionIndex);
    }

    int[] retainedCountsCopy() {
        return Arrays.copyOf(this.retainedCounts, this.retainedCounts.length);
    }

    ResidentPositionalRecordSource externalOnlySource(final boolean[] externalRecords) {
        Objects.requireNonNull(externalRecords, "externalRecords");
        if (externalRecords.length != this.retainedCounts.length) {
            throw new IllegalArgumentException("External record selector length must match retained position records.");
        }
        int externalCount = 0;
        long externalValueCount = 0L;
        for (int recordIndex = 0; recordIndex < externalRecords.length; recordIndex++) {
            if (externalRecords[recordIndex]) {
                externalCount++;
                externalValueCount = Math.addExact(externalValueCount, (long) this.retainedCounts[recordIndex]);
            }
        }
        if (externalCount == 0) {
            return EmptySource.INSTANCE;
        }
        final int[] sourceRecordIndexes = new int[externalCount];
        int externalIndex = 0;
        for (int recordIndex = 0; recordIndex < externalRecords.length; recordIndex++) {
            if (externalRecords[recordIndex]) {
                sourceRecordIndexes[externalIndex] = recordIndex;
                externalIndex++;
            }
        }
        return new ExternalOnlySource(this, sourceRecordIndexes, Math.toIntExact(externalValueCount));
    }

    private static RecordAccounting accountRecord(
            final ResidentPositionalRecordSource source,
            final ResidentG5PositionProfile profile,
            final int recordIndex) {
        final int sourceCount = source.positionCountAt(recordIndex);
        int retainedCount = 0;
        int encodedBytes = ResidentDeltaPack7CodecV0.encodedLength(sourceCount);
        int previousPosition = -1;
        while (retainedCount < sourceCount && retainedCount < profile.maxPositionsPerPosting()) {
            final int position = source.positionAt(recordIndex, retainedCount);
            final int nextBytes;
            if (retainedCount == 0) {
                nextBytes = Math.addExact(encodedBytes, ResidentDeltaPack7CodecV0.encodedLength(position));
            } else {
                final int delta = Math.subtractExact(position, previousPosition);
                if (delta <= 0) {
                    throw new IllegalArgumentException("Position records must be strictly increasing.");
                }
                nextBytes = Math.addExact(encodedBytes, ResidentDeltaPack7CodecV0.encodedLength(delta));
            }
            if (nextBytes > profile.maxPositionRecordEncodedBytes()) {
                break;
            }
            encodedBytes = nextBytes;
            previousPosition = position;
            retainedCount++;
        }
        if (retainedCount == 0 && sourceCount > 0) {
            throw new IllegalArgumentException("At least one position must fit the configured position record bounds.");
        }
        if (retainedCount != sourceCount
                && profile.overflowPolicy() == ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS) {
            throw new IllegalArgumentException("Source positional evidence exceeds configured per-posting bounds.");
        }
        final int retainedEncodedBytes = encodedBytesForRetainedRecord(source, recordIndex, retainedCount);
        return new RecordAccounting(retainedCount, retainedEncodedBytes);
    }

    static int encodedBytesForRetainedRecord(
            final ResidentPositionalRecordSource source,
            final int recordIndex,
            final int retainedCount) {
        if (retainedCount <= 0) {
            throw new IllegalArgumentException("retainedCount must be positive: " + retainedCount);
        }
        int bytes = ResidentDeltaPack7CodecV0.encodedLength(retainedCount);
        int previousPosition = -1;
        for (int positionIndex = 0; positionIndex < retainedCount; positionIndex++) {
            final int position = source.positionAt(recordIndex, positionIndex);
            if (positionIndex == 0) {
                bytes = Math.addExact(bytes, ResidentDeltaPack7CodecV0.encodedLength(position));
            } else {
                final int delta = Math.subtractExact(position, previousPosition);
                if (delta <= 0) {
                    throw new IllegalArgumentException("Position records must be strictly increasing.");
                }
                bytes = Math.addExact(bytes, ResidentDeltaPack7CodecV0.encodedLength(delta));
            }
            previousPosition = position;
        }
        return bytes;
    }

    private record RecordAccounting(int retainedCount, int encodedBytes) {
    }

    private enum EmptySource implements ResidentPositionalRecordSource {
        INSTANCE;

        @Override
        public boolean hasPositions() {
            return false;
        }

        @Override
        public int positionRecordCount() {
            return 0;
        }

        @Override
        public int positionValueCount() {
            return 0;
        }

        @Override
        public int positionCountAt(final int recordIndex) {
            throw new IndexOutOfBoundsException("position record index is outside the external record range.");
        }

        @Override
        public int positionAt(final int recordIndex, final int positionIndex) {
            throw new IndexOutOfBoundsException("position record index is outside the external record range.");
        }
    }

    private static final class ExternalOnlySource implements ResidentPositionalRecordSource {

        private final ResidentPersistentPositionEvidencePlan owner;
        private final int[] sourceRecordIndexes;
        private final int positionValueCount;

        private ExternalOnlySource(
                final ResidentPersistentPositionEvidencePlan owner,
                final int[] sourceRecordIndexes,
                final int positionValueCount) {
            this.owner = owner;
            this.sourceRecordIndexes = sourceRecordIndexes;
            this.positionValueCount = positionValueCount;
        }

        @Override
        public boolean hasPositions() {
            return this.sourceRecordIndexes.length > 0;
        }

        @Override
        public int positionRecordCount() {
            return this.sourceRecordIndexes.length;
        }

        @Override
        public int positionValueCount() {
            return this.positionValueCount;
        }

        @Override
        public int positionCountAt(final int recordIndex) {
            return this.owner.positionCountAt(this.sourceRecordIndexes[recordIndex]);
        }

        @Override
        public int positionAt(final int recordIndex, final int positionIndex) {
            return this.owner.positionAt(this.sourceRecordIndexes[recordIndex], positionIndex);
        }
    }
}
