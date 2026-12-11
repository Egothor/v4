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

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Steady-state internal benchmarks for the resident Pack7 delta codec v0.
 *
 * <p>The generated values are deterministic. The {@code small-biased} distribution models local
 * document-id deltas and frequencies for which Pack7 is intended. The {@code mixed} and
 * {@code boundary} distributions exercise wider scalar values and codec boundaries; they are not
 * evidence that Pack7 is appropriate for high-entropy directory metadata. Malformed payload methods
 * measure explicit rejection and exception construction cost, not normal decode cost.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPack7CodecBenchmark {

    /**
     * Measures Pack7 unsigned integer encode throughput into a preallocated byte array.
     *
     * @param state deterministic codec fixture
     * @return encoded byte position and checksum to prevent dead-code elimination
     */
    @Benchmark
    public long encodeUnsignedValues(final CodecState state) {
        int position = 0;
        long checksum = 0L;
        for (int value : state.values) {
            position = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                    value,
                    state.encodeScratch,
                    position,
                    state.encodeScratch.length);
            checksum += position;
        }
        return checksum + position;
    }

    /**
     * Measures Pack7 unsigned integer decode throughput from a prebuilt payload.
     *
     * @param state deterministic codec fixture
     * @return decoded value checksum
     */
    @Benchmark
    public long decodeUnsignedValues(final CodecState state) {
        int position = 0;
        long checksum = 0L;
        while (position < state.encoded.length) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    state.encoded,
                    position,
                    state.encoded.length);
            checksum += ResidentDeltaPack7CodecV0.decodedValue(decoded);
            position = ResidentDeltaPack7CodecV0.nextOffset(decoded);
        }
        return checksum;
    }

    /**
     * Measures decode cost for canonical Pack7 boundary values.
     *
     * @param state deterministic codec fixture
     * @return decoded boundary checksum
     */
    @Benchmark
    public long decodeBoundaryValues(final CodecState state) {
        int position = 0;
        long checksum = 0L;
        while (position < state.boundaryEncoded.length) {
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    state.boundaryEncoded,
                    position,
                    state.boundaryEncoded.length);
            checksum += ResidentDeltaPack7CodecV0.decodedValue(decoded);
            position = ResidentDeltaPack7CodecV0.nextOffset(decoded);
        }
        return checksum;
    }

    /**
     * Measures malformed Pack7 rejection cost, including exception allocation.
     *
     * @param state deterministic codec fixture
     * @return rejection checksum
     */
    @Benchmark
    public int rejectMalformedPayloads(final CodecState state) {
        try {
            ResidentDeltaPack7CodecV0.readUnsignedInt(state.malformedPayload, 0, state.malformedPayload.length);
            return -1;
        } catch (IllegalArgumentException exception) {
            return exception.getClass().getName().length() + state.malformedPayload.length;
        }
    }

    /**
     * Measures decoding a Pack7 posting slice into caller-owned primitive buffers.
     *
     * @param state deterministic codec fixture
     * @return decoded posting checksum
     */
    @Benchmark
    public long decodePostingSliceIntoReusableBuffers(final CodecState state) {
        int docPosition = 0;
        int frequencyPosition = state.docPayloadLength;
        int previousLocalDocId = -1;
        int decodedInBatch = 0;
        long checksum = 0L;
        for (int postingIndex = 0; postingIndex < state.postingCount; postingIndex++) {
            final long decodedDoc = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    state.postingSlicePayload,
                    docPosition,
                    state.docPayloadLength);
            final int docValue = ResidentDeltaPack7CodecV0.decodedValue(decodedDoc);
            docPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedDoc);
            final int localDocId = postingIndex == 0 ? docValue : previousLocalDocId + docValue;
            previousLocalDocId = localDocId;

            final long decodedFrequency = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    state.postingSlicePayload,
                    frequencyPosition,
                    state.postingSlicePayload.length);
            frequencyPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedFrequency);
            state.localDocIds[decodedInBatch] = localDocId;
            state.frequencies[decodedInBatch] = ResidentDeltaPack7CodecV0.decodedValue(decodedFrequency);
            decodedInBatch++;
            if (decodedInBatch == state.localDocIds.length) {
                checksum = ResidentEncodedBenchmarkData.accumulate(
                        checksum,
                        state.localDocIds,
                        state.frequencies,
                        decodedInBatch);
                decodedInBatch = 0;
            }
        }
        if (decodedInBatch > 0) {
            checksum = ResidentEncodedBenchmarkData.accumulate(
                    checksum,
                    state.localDocIds,
                    state.frequencies,
                    decodedInBatch);
        }
        return checksum;
    }

    /**
     * Benchmark state for Pack7 codec methods.
     */
    @State(Scope.Thread)
    public static class CodecState {

        /** Deterministic value distribution. */
        @Param({"SMALL_BIASED", "MIXED", "BOUNDARY"})
        public String valueDistribution;

        /** Number of unsigned values encoded and decoded by the scalar codec methods. */
        @Param({"256", "4096"})
        public int valueCount;

        /** Malformed payload variant used by rejection benchmarks. */
        @Param({"TRUNCATED", "NON_CANONICAL", "OVERFLOW", "UNTERMINATED"})
        public String malformedPayloadKind;

        /** Reusable posting decode batch size. */
        @Param({"32", "128"})
        public int decodeBatchSize;

        private int[] values;
        private byte[] encoded;
        private byte[] encodeScratch;
        private byte[] boundaryEncoded;
        private byte[] malformedPayload;
        private byte[] postingSlicePayload;
        private int docPayloadLength;
        private int postingCount;
        private int[] localDocIds;
        private int[] frequencies;

        /** Generates deterministic codec fixtures once per parameter set. */
        @Setup(Level.Trial)
        public void setup() {
            this.values = values(this.valueDistribution, this.valueCount);
            this.encoded = encode(this.values);
            this.encodeScratch = new byte[this.encoded.length];
            this.boundaryEncoded = encode(boundaryValues());
            this.malformedPayload = malformed(this.malformedPayloadKind);
            this.postingCount = this.valueCount;
            final EncodedPostingSlice postingSlice = postingSlice(this.postingCount);
            this.postingSlicePayload = postingSlice.payload;
            this.docPayloadLength = postingSlice.docPayloadLength;
            this.localDocIds = new int[this.decodeBatchSize];
            this.frequencies = new int[this.decodeBatchSize];
        }

        private static int[] values(final String distribution, final int count) {
            final int[] generated = new int[count];
            for (int index = 0; index < count; index++) {
                generated[index] = switch (distribution) {
                    case "SMALL_BIASED" -> 1 + (index & 15);
                    case "MIXED" -> (index & 7) == 0 ? 16_384 + (index * 31) : 1 + (index & 63);
                    case "BOUNDARY" -> boundaryValues()[index % boundaryValues().length];
                    default -> throw new IllegalArgumentException("Unsupported valueDistribution: " + distribution);
                };
            }
            return generated;
        }

        private static int[] boundaryValues() {
            return new int[] {0, 1, 2, 126, 127, 128, 129, 16_383, 16_384, Integer.MAX_VALUE};
        }

        private static byte[] encode(final int[] values) {
            int byteCount = 0;
            for (int value : values) {
                byteCount += ResidentDeltaPack7CodecV0.encodedLength(value);
            }
            final byte[] encodedValues = new byte[byteCount];
            int position = 0;
            for (int value : values) {
                position = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                        value,
                        encodedValues,
                        position,
                        encodedValues.length);
            }
            return encodedValues;
        }

        private static byte[] malformed(final String kind) {
            return switch (kind) {
                case "TRUNCATED" -> new byte[] {(byte) 0x80};
                case "NON_CANONICAL" -> new byte[] {(byte) 0x80, 0x00};
                case "OVERFLOW" -> new byte[] {
                        (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x08};
                case "UNTERMINATED" -> new byte[] {
                        (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80};
                default -> throw new IllegalArgumentException("Unsupported malformedPayloadKind: " + kind);
            };
        }

        private static EncodedPostingSlice postingSlice(final int postingCount) {
            int docBytes = 0;
            int frequencyBytes = 0;
            for (int index = 0; index < postingCount; index++) {
                docBytes += ResidentDeltaPack7CodecV0.encodedLength(index == 0 ? 0 : 1 + (index & 7));
                frequencyBytes += ResidentDeltaPack7CodecV0.encodedLength(1 + (index & 3));
            }
            final byte[] payload = new byte[docBytes + frequencyBytes];
            int docPosition = 0;
            int frequencyPosition = docBytes;
            for (int index = 0; index < postingCount; index++) {
                docPosition = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                        index == 0 ? 0 : 1 + (index & 7),
                        payload,
                        docPosition,
                        docBytes);
                frequencyPosition = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                        1 + (index & 3),
                        payload,
                        frequencyPosition,
                        payload.length);
            }
            return new EncodedPostingSlice(payload, docBytes);
        }
    }

    private record EncodedPostingSlice(byte[] payload, int docPayloadLength) {
    }
}
