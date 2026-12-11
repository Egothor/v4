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

package org.egothor.kernel.analysis.text;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * JMH source coverage for byte-oriented charset candidate tracking.
 *
 * <p>These benchmarks cover tracker update, chunk-boundary UTF-8 validation, candidate mask checks,
 * and snapshot creation. They are source coverage for future performance analysis only and are not
 * production benchmark evidence, release-readiness evidence, or production qualification claims.</p>
 */
@State(Scope.Thread)
public class TextCharsetCandidateTrackerBenchmark {

    /**
     * Input shape used by update and snapshot benchmarks.
     */
    @Param({"ascii", "utf8CentralEuropean", "windows1250", "cp852", "iso88592", "splitUtf8"})
    public String inputShape;

    private TextCharsetDetectionProfile profile;
    private byte[] input;
    private byte[][] chunks;
    private TextCharsetCandidateMask mask;

    /**
     * Initializes deterministic fixtures and the immutable detection profile.
     */
    @Setup(Level.Trial)
    public void setUp() {
        this.profile = TextCharsetDetectionProfile.defaults();
        this.input = inputForShape(this.inputShape);
        this.chunks = chunksForShape(this.inputShape, this.input);
        this.mask = this.profile.initialMask();
    }

    /**
     * Measures tracking of one complete byte array.
     *
     * @param blackhole JMH blackhole receiving the final snapshot
     */
    @Benchmark
    public void trackByteArray(final Blackhole blackhole) {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(this.profile);
        tracker.accept(this.input, 0, this.input.length);
        blackhole.consume(tracker.finish());
    }

    /**
     * Measures tracking with deterministic chunks, including split UTF-8 sequences for the
     * {@code splitUtf8} fixture.
     *
     * @param blackhole JMH blackhole receiving the final snapshot
     */
    @Benchmark
    public void trackChunkedInput(final Blackhole blackhole) {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(this.profile);
        for (byte[] chunk : this.chunks) {
            tracker.accept(chunk, 0, chunk.length);
        }
        blackhole.consume(tracker.finish());
    }

    /**
     * Measures candidate mask membership checks.
     *
     * @param blackhole JMH blackhole receiving membership results
     */
    @Benchmark
    public void candidateMaskChecks(final Blackhole blackhole) {
        blackhole.consume(this.mask.contains(TextCharsetCandidate.UTF_8));
        blackhole.consume(this.mask.contains(TextCharsetCandidate.WINDOWS_1250));
        blackhole.consume(this.mask.contains(TextCharsetCandidate.IBM852));
        blackhole.consume(this.mask.contains(TextCharsetCandidate.ISO_8859_2));
        blackhole.consume(this.mask.contains(TextCharsetCandidate.WINDOWS_1252));
        blackhole.consume(this.mask.contains(TextCharsetCandidate.ISO_8859_1));
        blackhole.consume(this.mask.count());
    }

    /**
     * Measures snapshot creation after input has already been accepted.
     *
     * @param blackhole JMH blackhole receiving the snapshot
     */
    @Benchmark
    public void snapshotCreation(final Blackhole blackhole) {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker(this.profile);
        tracker.accept(this.input, 0, this.input.length);
        blackhole.consume(tracker.snapshot());
    }

    private static byte[] inputForShape(final String shape) {
        final String text = "Prilis zlutoucky kun upel dabelske ody. "
                + "Příliš žluťoučký kůň úpěl ďábelské ódy.";
        return switch (shape) {
            case "ascii" -> asciiFixture().getBytes(StandardCharsets.US_ASCII);
            case "utf8CentralEuropean", "splitUtf8" -> text.getBytes(StandardCharsets.UTF_8);
            case "windows1250" -> text.getBytes(Charset.forName("windows-1250"));
            case "cp852" -> text.getBytes(Charset.forName("IBM852"));
            case "iso88592" -> text.getBytes(Charset.forName("ISO-8859-2"));
            default -> throw new IllegalArgumentException("Unsupported inputShape: " + shape);
        };
    }

    private static byte[][] chunksForShape(final String shape, final byte[] input) {
        if ("splitUtf8".equals(shape)) {
            return splitAtSmallBoundaries(input);
        }
        final int chunkSize = 32;
        final int chunkCount = (input.length + chunkSize - 1) / chunkSize;
        final byte[][] chunks = new byte[chunkCount][];
        for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
            final int offset = chunkIndex * chunkSize;
            final int length = Math.min(chunkSize, input.length - offset);
            chunks[chunkIndex] = new byte[length];
            System.arraycopy(input, offset, chunks[chunkIndex], 0, length);
        }
        return chunks;
    }

    private static byte[][] splitAtSmallBoundaries(final byte[] input) {
        final int chunkCount = (input.length + 1) / 2;
        final byte[][] chunks = new byte[chunkCount][];
        for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
            final int offset = chunkIndex * 2;
            final int length = Math.min(2, input.length - offset);
            chunks[chunkIndex] = new byte[length];
            System.arraycopy(input, offset, chunks[chunkIndex], 0, length);
        }
        return chunks;
    }

    private static String asciiFixture() {
        final StringBuilder builder = new StringBuilder(4_096);
        for (int index = 0; index < 96; index++) {
            builder.append("ASCII paragraph ").append(index)
                    .append(" with tags like html head meta charset and body text.\n");
        }
        return builder.toString();
    }
}
