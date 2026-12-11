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

import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.query.execution.ExecutionPostingCursor;
import org.egothor.kernel.query.execution.ExecutionPositionAccess;
import org.egothor.kernel.query.execution.ExecutionPositionCursor;
import org.egothor.kernel.query.execution.ExecutionPositionStatus;
import org.egothor.kernel.query.execution.ExecutionPositionWindow;

/**
 * Resident adapter for the provisional Gamma G8 positional execution port.
 *
 * <p>The adapter is in a non-exported resident package. It maps storage-neutral primitive
 * position requests to resident RAM positional evidence or trusted G5 {@code POSITION_EXTERNAL}
 * references. Persistent record offsets and {@link ResidentTrustedPositionReference} instances
 * remain resident-internal.</p>
 */
public final class ResidentExecutionPositionAccess implements ExecutionPositionAccess {

    private final int barrelOrdinal;
    private final ResidentEncodedPostingIndex postingIndex;
    private final ResidentSealedPositionalEvidence positionalEvidence;
    private final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory;
    private ResidentExternalPositionRecordReader externalPositionRecordReader;
    private boolean closed;

    /**
     * Creates position access over one resident execution barrel.
     *
     * @param barrelOrdinal zero-based execution snapshot barrel ordinal
     * @param postingIndex resident posting index for the barrel
     * @param externalPositionRecordReaderFactory optional reopened persistent position reader
     *        factory
     * @throws NullPointerException if {@code postingIndex} is {@code null}
     * @throws IllegalArgumentException if {@code barrelOrdinal} is negative
     */
    public ResidentExecutionPositionAccess(
            final int barrelOrdinal,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentExternalPositionRecordReaderFactory externalPositionRecordReaderFactory) {
        if (barrelOrdinal < 0) {
            throw new IllegalArgumentException("barrelOrdinal must be non-negative: " + barrelOrdinal);
        }
        this.barrelOrdinal = barrelOrdinal;
        this.postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        this.positionalEvidence = postingIndex.positionalEvidence();
        this.externalPositionRecordReaderFactory = externalPositionRecordReaderFactory;
    }

    @Override
    public int barrelOrdinal() {
        return this.barrelOrdinal;
    }

    @Override
    public ExecutionPositionCursor openCursor() {
        ensureOpen();
        return new ResidentExecutionPositionCursor(this);
    }

    @Override
    public void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        if (this.externalPositionRecordReader != null) {
            this.externalPositionRecordReader.close();
        }
    }

    private ResidentPositionWindowCursor openExternalWindowCursor() {
        ensureOpen();
        if (this.externalPositionRecordReaderFactory == null) {
            throw new IllegalStateException("Position access does not own external position records.");
        }
        if (this.externalPositionRecordReader == null) {
            this.externalPositionRecordReader = this.externalPositionRecordReaderFactory.openReader();
        }
        return this.externalPositionRecordReader.openWindowCursor();
    }

    private void ensureOpen() {
        if (this.closed) {
            throw new IllegalStateException("Position access has been closed.");
        }
    }

    private static final class ResidentExecutionPositionCursor implements ExecutionPositionCursor {

        private final ResidentExecutionPositionAccess access;
        private final ResidentTrustedPositionReference trustedReference = new ResidentTrustedPositionReference();
        private final ResidentG5SkipExecutionPostingCursor compactPostingCursor;
        private ExecutionPositionStatus status = ExecutionPositionStatus.EXHAUSTED;
        private ResidentPositionWindowCursor externalCursor;
        private ResidentPositionWindow bridgedWindow;
        private int boundField = -1;
        private long boundHigh;
        private long boundLow;
        private ExecutionPostingCursor nonPositionalPosting;
        private boolean boundRam;
        private int boundTerm;
        private int rangeStart;
        private int rangeEnd;
        private int candidateOrdinal;
        private int previousTarget;
        private int ramPostingGroupIndex = -1;
        private int ramNextPositionIndex;
        private int ramDecodedPositionCount;
        private int[] probeOrdinals;
        private int[] probeValues;
        private int probedLevels;
        private int inlinePayloadOffset = -1;
        private int inlineCursorOffset;
        private int inlineDecodedPositionCount;
        private int inlinePreviousPosition = -1;
        private int totalPositionCount;
        private int positionShift;

        private ResidentExecutionPositionCursor(final ResidentExecutionPositionAccess access) {
            this.access = access;
            this.compactPostingCursor = access.postingIndex.compactG5Evidence()
                    ? access.postingIndex.compactPositionCursor() : null;
        }

        @Override
        public ExecutionPositionStatus reset(
                final int barrelOrdinal,
                final int fieldId,
                final long termHashHigh,
                final long termHashLow,
                final int localDocId,
                final int positionShift,
                final int maxDecodedPositions) {
            this.access.ensureOpen();
            validateResetArguments(barrelOrdinal, fieldId, localDocId, maxDecodedPositions);
            clearState();
            if (barrelOrdinal != this.access.barrelOrdinal) {
                this.status = ExecutionPositionStatus.SNAPSHOT_MISMATCH;
                return this.status;
            }
            bind(fieldId, termHashHigh, termHashLow);
            if (!this.boundRam && this.compactPostingCursor != null) {
                return resetCompact(localDocId, positionShift, maxDecodedPositions);
            }
            if (!this.boundRam && !this.access.postingIndex.g5PrimaryLayout()) {
                if (this.boundTerm < 0) {
                    this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                } else {
                    if (this.previousTarget < 0 || localDocId < this.previousTarget) {
                        this.nonPositionalPosting = this.access.postingIndex.executionCursorAtTermIndex(this.boundTerm);
                    }
                    this.previousTarget = localDocId;
                    this.status = this.nonPositionalPosting.advanceTo(localDocId) == localDocId
                            ? ExecutionPositionStatus.NO_POSITION_EVIDENCE : ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                }
                return this.status;
            }
            final int evidenceIndex = findCandidate(localDocId);
            if (evidenceIndex < 0) {
                this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                return this.status;
            }
            if (this.boundRam) {
                return resetRam(positionShift, maxDecodedPositions, evidenceIndex);
            }
            if (this.access.postingIndex.hasInlinePositionRecordAt(evidenceIndex)) {
                final int occurrenceCount = this.access.postingIndex.evidenceFrequencyAt(evidenceIndex);
                if (occurrenceCount > maxDecodedPositions) {
                    this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
                    return this.status;
                }
                return resetInline(
                        positionShift,
                        this.access.postingIndex.inlinePositionRecordOffsetAt(evidenceIndex),
                        occurrenceCount);
            }
            final int positionRecordOffset = this.access.postingIndex.externalPositionRecordOffsetAt(evidenceIndex);
            if (positionRecordOffset < 0) {
                this.status = ExecutionPositionStatus.NO_POSITION_EVIDENCE;
                return this.status;
            }
            final int occurrenceCount = this.access.postingIndex.evidenceFrequencyAt(evidenceIndex);
            if (occurrenceCount > maxDecodedPositions) {
                this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
                return this.status;
            }
            if (this.access.externalPositionRecordReaderFactory == null) {
                this.status = ExecutionPositionStatus.MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE;
                return this.status;
            }
            return resetExternal(positionShift, positionRecordOffset, occurrenceCount);
        }

        private void bind(final int field, final long high, final long low) {
            if (this.boundField == field && this.boundHigh == high && this.boundLow == low) {
                return;
            }
            final ResidentSealedPositionalEvidence ram = this.access.positionalEvidence;
            final int ramTerm = ram.termCount() == 0 ? -1 : ram.lookupTermIndex(field, high, low);
            final boolean useRam = ramTerm >= 0;
            final int term;
            final int start;
            final int end;
            if (useRam) {
                term = ramTerm;
                start = ram.postingGroupStart(term);
                end = ram.postingGroupEnd(term);
            } else {
                final ResidentEncodedPostingIndex index = this.access.postingIndex;
                term = index.lookupTermIndex(field, high, low);
                start = term < 0 ? 0 : index.evidenceStart(term);
                end = term < 0 ? 0 : index.evidenceStart(term + 1);
            }
            // Publish the key only after its owning directory has supplied the complete binding.
            this.boundField = field;
            this.boundHigh = high;
            this.boundLow = low;
            this.boundRam = useRam;
            this.boundTerm = term;
            this.rangeStart = start;
            this.rangeEnd = end;
            this.candidateOrdinal = this.rangeStart;
            this.previousTarget = -1;
        }

        /** Keeps the lower bound for misses as well as hits so adjacent targets take constant work. */
        private int findCandidate(final int target) {
            int low = target < this.previousTarget ? this.rangeStart : this.candidateOrdinal;
            this.previousTarget = target;
            long stride = 1;
            int high = low;
            while (high < this.rangeEnd && documentAt(high) < target) {
                low = high + 1;
                high = (int) Math.min(this.rangeEnd, high + stride);
                stride <<= 1;
            }
            while (low < high) {
                final int middle = (low + high) >>> 1;
                if (documentAt(middle) < target) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            this.candidateOrdinal = low;
            return low < this.rangeEnd && documentAt(low) == target ? low : -1;
        }

        private int documentAt(final int ordinal) {
            return this.boundRam ? this.access.positionalEvidence.postingLocalDocId(ordinal)
                    : this.access.postingIndex.eagerDocumentAt(ordinal);
        }

        private ExecutionPositionStatus resetCompact(
                final int localDocId,
                final int positionShift,
                final int maxDecodedPositions) {
            if (!this.access.postingIndex.positionCompactCursor(
                    this.compactPostingCursor, this.boundTerm, localDocId)) {
                this.status = ExecutionPositionStatus.CANDIDATE_DOES_NOT_HAVE_TERM;
                return this.status;
            }
            final int marker = this.compactPostingCursor.positionMarker();
            if (marker == -1) {
                this.status = ExecutionPositionStatus.NO_POSITION_EVIDENCE;
                return this.status;
            }
            final int frequency = this.compactPostingCursor.frequency();
            if (frequency > maxDecodedPositions) {
                this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
                return this.status;
            }
            if (marker < -1) {
                return resetInline(positionShift,
                        this.access.postingIndex.inlinePositionOffsetFromMarker(marker), frequency);
            }
            if (this.access.externalPositionRecordReaderFactory == null) {
                this.status = ExecutionPositionStatus.MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE;
                return this.status;
            }
            return resetExternal(positionShift, marker, frequency);
        }

        @Override
        public int fillNext(final ExecutionPositionWindow window) {
            Objects.requireNonNull(window, "window");
            this.access.ensureOpen();
            if (this.status != ExecutionPositionStatus.SUCCESS) {
                return 0;
            }
            if (this.ramPostingGroupIndex >= 0) {
                return fillRam(window, false, 0);
            }
            if (this.inlinePayloadOffset >= 0) {
                return fillInline(window, false, 0);
            }
            return fillExternal(window, false, 0);
        }

        @Override
        public int advanceTo(final int transformedTarget, final ExecutionPositionWindow window) {
            Objects.requireNonNull(window, "window");
            this.access.ensureOpen();
            if (this.status != ExecutionPositionStatus.SUCCESS) {
                return 0;
            }
            if (this.ramPostingGroupIndex >= 0) {
                return fillRam(window, true, transformedTarget);
            }
            if (this.inlinePayloadOffset >= 0) {
                return fillInline(window, true, transformedTarget);
            }
            return fillExternal(window, true, transformedTarget);
        }

        @Override
        public ExecutionPositionStatus status() {
            return this.status;
        }

        private static void validateResetArguments(
                final int barrelOrdinal,
                final int fieldId,
                final int localDocId,
                final int maxDecodedPositions) {
            if (barrelOrdinal < 0) {
                throw new IllegalArgumentException("barrelOrdinal must be non-negative: " + barrelOrdinal);
            }
            if (fieldId < 0) {
                throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
            }
            if (localDocId < 0) {
                throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
            }
            if (maxDecodedPositions <= 0) {
                throw new IllegalArgumentException("maxDecodedPositions must be positive: " + maxDecodedPositions);
            }
        }

        private ExecutionPositionStatus resetRam(
                final int positionShift,
                final int maxDecodedPositions,
                final int ramGroupIndex) {
            final int count = this.access.positionalEvidence.postingPositionCount(ramGroupIndex);
            if (count > maxDecodedPositions) {
                this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
                return this.status;
            }
            this.ramPostingGroupIndex = ramGroupIndex;
            this.ramNextPositionIndex = 0;
            this.probedLevels = 0;
            this.ramDecodedPositionCount = 0;
            this.totalPositionCount = count;
            this.positionShift = positionShift;
            this.status = ExecutionPositionStatus.SUCCESS;
            return this.status;
        }

        private ExecutionPositionStatus resetExternal(
                final int positionShift,
                final int positionRecordOffset,
                final int occurrenceCount) {
            try {
                if (this.externalCursor == null) {
                    this.externalCursor = this.access.openExternalWindowCursor();
                    this.bridgedWindow = new ResidentPositionWindow();
                }
                this.trustedReference.resetFromPrimary(positionRecordOffset, occurrenceCount);
                this.externalCursor.reset(this.trustedReference, positionShift);
                this.bridgedWindow.resetForRecord(positionShift, occurrenceCount);
                this.totalPositionCount = occurrenceCount;
                this.positionShift = positionShift;
                this.status = ExecutionPositionStatus.SUCCESS;
                return this.status;
            } catch (final CorruptBarrelException exception) {
                this.status = ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD;
                return this.status;
            } catch (final IllegalStateException exception) {
                this.status = ExecutionPositionStatus.MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE;
                return this.status;
            }
        }

        private ExecutionPositionStatus resetInline(
                final int positionShift,
                final int inlineOffset,
                final int occurrenceCount) {
            try {
                final byte[] payload = this.access.postingIndex.payloadUnsafe();
                final long decodedCount = ResidentDeltaPack7CodecV0.readUnsignedInt(payload, inlineOffset, payload.length);
                final int positionCount = ResidentDeltaPack7CodecV0.decodedValue(decodedCount);
                if (positionCount != occurrenceCount) {
                    this.status = ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD;
                    return this.status;
                }
                this.inlinePayloadOffset = inlineOffset;
                this.inlineCursorOffset = ResidentDeltaPack7CodecV0.nextOffset(decodedCount);
                this.inlineDecodedPositionCount = 0;
                this.inlinePreviousPosition = -1;
                this.totalPositionCount = occurrenceCount;
                this.positionShift = positionShift;
                this.status = ExecutionPositionStatus.SUCCESS;
                return this.status;
            } catch (final IllegalArgumentException | IndexOutOfBoundsException exception) {
                this.status = ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD;
                return this.status;
            }
        }

        @Override
        public boolean supportsBudgetedSeek() {
            return this.ramPostingGroupIndex >= 0;
        }

        @Override
        public int advanceWithinBudget(final int target, final ExecutionPositionWindow window, final int remaining) {
            this.access.ensureOpen();
            Objects.requireNonNull(window, "window");
            if (!supportsBudgetedSeek()) {
                throw new UnsupportedOperationException("Only a RAM position record supports bounded seeks.");
            }
            if (remaining < 0) {
                throw new IllegalArgumentException("The read allowance must be non-negative.");
            }
            if (this.status != ExecutionPositionStatus.SUCCESS) {
                return 0;
            }
            final int limit = this.ramDecodedPositionCount + Math.min(remaining,
                    this.totalPositionCount - this.ramDecodedPositionCount);
            return readRam(window, true, target, limit);
        }

        private int fillRam(final ExecutionPositionWindow window, final boolean advance, final int target) {
            return readRam(window, advance, target, this.totalPositionCount);
        }

        private int readRam(final ExecutionPositionWindow window, final boolean seek, final int target, final int limit) {
            if (seek && !seekRam((long) target - this.positionShift, limit)) {
                return publishRam(window, 0, limit);
            }
            final int capacity = Math.min(window.positions().length, this.totalPositionCount - this.ramNextPositionIndex);
            int filled = 0;
            while (filled < capacity && this.probedLevels != 0) {
                final int ordinal = this.ramNextPositionIndex;
                final int raw = readProbe(ordinal, limit);
                if (raw < 0) {
                    break;
                }
                this.probedLevels &= ~(1 << Integer.numberOfTrailingZeros(ordinal + 1));
                window.positions()[filled] = raw;
                filled++;
                this.ramNextPositionIndex++;
            }
            if (filled < capacity && this.probedLevels == 0) {
                final int count = Math.min(capacity - filled, limit - this.ramDecodedPositionCount);
                this.access.positionalEvidence.copyPostingPositions(this.ramPostingGroupIndex,
                        this.ramNextPositionIndex, window.positions(), filled, count);
                this.ramNextPositionIndex += count;
                this.ramDecodedPositionCount += count;
                filled += count;
            }
            return publishRam(window, filled, limit);
        }

        private int publishRam(final ExecutionPositionWindow window, final int count, final int limit) {
            final boolean exhausted = this.ramNextPositionIndex == this.totalPositionCount;
            window.replaceState(count, this.positionShift, this.totalPositionCount, this.ramDecodedPositionCount, exhausted);
            if (exhausted) {
                this.status = ExecutionPositionStatus.EXHAUSTED;
            } else if (count == 0 && this.ramDecodedPositionCount == limit) {
                this.status = ExecutionPositionStatus.RESOURCE_LIMIT_EXCEEDED;
            }
            return count;
        }

        /** Gallops over aligned power-of-two intervals, then bisects the first containing the target. */
        private boolean seekRam(final long target, final int limit) {
            int stride = 1;
            while (this.ramNextPositionIndex < this.totalPositionCount) {
                final int start = this.ramNextPositionIndex;
                final int remaining = this.totalPositionCount - start;
                int width = Math.min(stride, Integer.highestOneBit(remaining));
                if (start != 0) {
                    width = Math.min(width, Integer.lowestOneBit(start));
                }
                int end = start + width;
                final int last = readProbe(end - 1, limit);
                if (last < 0) {
                    return false;
                }
                if (last >= target) {
                    while (width > 1) {
                        width >>>= 1;
                        final int middle = end - width;
                        final int value = readProbe(middle - 1, limit);
                        if (value < 0) {
                            return false;
                        }
                        if (value >= target) {
                            end = middle;
                        }
                    }
                    this.ramNextPositionIndex = end - 1;
                    return true;
                }
                this.ramNextPositionIndex = end;
                if (stride <= (1 << 29)) {
                    stride <<= 1;
                }
            }
            return true;
        }

        /** An aligned interval can leave at most one unread endpoint of each level ahead of the lower bound. */
        private int readProbe(final int ordinal, final int limit) {
            final int level = Integer.numberOfTrailingZeros(ordinal + 1);
            final int bit = 1 << level;
            if ((this.probedLevels & bit) != 0 && this.probeOrdinals[level] == ordinal) {
                return this.probeValues[level];
            }
            if (this.ramDecodedPositionCount == limit) {
                return -1;
            }
            if (this.probeOrdinals == null) {
                this.probeOrdinals = new int[Integer.SIZE];
                this.probeValues = new int[Integer.SIZE];
            }
            final int value = this.access.positionalEvidence.postingPositionAt(this.ramPostingGroupIndex, ordinal);
            this.ramDecodedPositionCount++;
            this.probeOrdinals[level] = ordinal;
            this.probeValues[level] = value;
            this.probedLevels |= bit;
            return value;
        }

        private int fillExternal(
                final ExecutionPositionWindow window,
                final boolean advance,
                final int transformedTarget) {
            final ResidentPositionWindow residentWindow = this.bridgedWindow;
            residentWindow.borrow(window.positions());
            try {
                final int filled;
                if (advance) {
                    filled = this.externalCursor.advanceTo(transformedTarget, residentWindow);
                } else {
                    filled = this.externalCursor.fillNext(residentWindow);
                }
                window.replaceState(
                        residentWindow.count(),
                        residentWindow.shift(),
                        residentWindow.totalPositionCount(),
                        residentWindow.decodedPositionCount(),
                        residentWindow.exhausted());
                if (residentWindow.exhausted()) {
                    this.status = ExecutionPositionStatus.EXHAUSTED;
                }
                return filled;
            } catch (final CorruptBarrelException exception) {
                window.replaceState(0, this.positionShift, this.totalPositionCount,
                        residentWindow.decodedPositionCount(), true);
                this.status = ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD;
                return 0;
            } finally {
                residentWindow.release();
            }
        }

        private int fillInline(
                final ExecutionPositionWindow window,
                final boolean advance,
                final int transformedTarget) {
            try {
                final int[] positions = window.positions();
                int filled = 0;
                if (advance) {
                    while (this.inlineDecodedPositionCount < this.totalPositionCount) {
                        final int raw = readNextInlinePosition();
                        if ((long) raw + (long) this.positionShift >= (long) transformedTarget) {
                            positions[filled] = raw;
                            filled++;
                            break;
                        }
                    }
                }
                while (filled < positions.length && this.inlineDecodedPositionCount < this.totalPositionCount) {
                    positions[filled] = readNextInlinePosition();
                    filled++;
                }
                final boolean exhausted = this.inlineDecodedPositionCount == this.totalPositionCount;
                window.replaceState(
                        filled,
                        this.positionShift,
                        this.totalPositionCount,
                        this.inlineDecodedPositionCount,
                        exhausted);
                if (exhausted) {
                    this.status = ExecutionPositionStatus.EXHAUSTED;
                }
                return filled;
            } catch (final IllegalArgumentException | IndexOutOfBoundsException | ArithmeticException exception) {
                window.replaceState(0, this.positionShift, this.totalPositionCount, this.inlineDecodedPositionCount, true);
                this.status = ExecutionPositionStatus.MALFORMED_ACCESSED_RECORD;
                return 0;
            }
        }

        private int readNextInlinePosition() {
            final byte[] payload = this.access.postingIndex.payloadUnsafe();
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    payload,
                    this.inlineCursorOffset,
                    payload.length);
            final int value = ResidentDeltaPack7CodecV0.decodedValue(decoded);
            final int position;
            if (this.inlineDecodedPositionCount == 0) {
                position = value;
            } else {
                if (value <= 0) {
                    throw new IllegalArgumentException("Inline position delta must be positive.");
                }
                position = Math.addExact(this.inlinePreviousPosition, value);
            }
            if (position <= this.inlinePreviousPosition) {
                throw new IllegalArgumentException("Inline positions must be strictly increasing.");
            }
            this.inlineCursorOffset = ResidentDeltaPack7CodecV0.nextOffset(decoded);
            this.inlinePreviousPosition = position;
            this.inlineDecodedPositionCount++;
            return position;
        }

        private void clearState() {
            this.ramPostingGroupIndex = -1;
            this.ramNextPositionIndex = 0;
            this.probedLevels = 0;
            this.ramDecodedPositionCount = 0;
            this.inlinePayloadOffset = -1;
            this.inlineCursorOffset = 0;
            this.inlineDecodedPositionCount = 0;
            this.inlinePreviousPosition = -1;
            this.totalPositionCount = 0;
            this.positionShift = 0;
            this.status = ExecutionPositionStatus.EXHAUSTED;
        }
    }
}
