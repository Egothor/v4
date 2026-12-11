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

package org.egothor.kernel.ingest;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * JMH benchmarks for the low-allocation ingestion compiler and resident barrel assembler.
 *
 * <p>The benchmark is deterministic and intended as a regression guard for throughput and allocation
 * behavior. Allocation-sensitive runs should be executed with JMH profilers such as {@code -prof gc}.</p>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
@State(Scope.Thread)
public class IngestCompilerBenchmark {

    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 7L);

    private DocumentIngestCompiler compiler;
    private DocumentInput document;
    private ResidentBarrelConfig barrelConfig;

    /** Initializes one benchmark worker with a reusable compiler and deterministic document. */
    @Setup
    public void setup() {
        final IngestProfile profile = new IngestProfile(
                512,
                8192,
                16,
                1023,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
        final LatinAsciiFoldVariantProducer producer = new LatinAsciiFoldVariantProducer(900);
        final StaticFieldProjectionPlan plan = new StaticFieldProjectionPlan(List.of(
                new FieldProjection("title", 1, ANALYZER_ID, 100, AcceptAllTokenAdmissionPolicy.INSTANCE, producer),
                new FieldProjection("title", 100, ANALYZER_ID, 100, AcceptAllTokenAdmissionPolicy.INSTANCE, producer),
                new FieldProjection(
                        "body",
                        2,
                        ANALYZER_ID,
                        100,
                        new AsciiStopWordSet(List.of("and", "or", "the")),
                        producer),
                new FieldProjection(
                        "body",
                        100,
                        ANALYZER_ID,
                        100,
                        new AsciiStopWordSet(List.of("and", "or", "the")),
                        producer)));
        this.compiler = DocumentIngestCompiler.create(plan, new Fnv1aTermHashFunction(), profile);
        this.document = DocumentInput.withDocumentMetadata(
                "benchmark-doc",
                List.of(
                        field("title", "Příliš rychlé vyhledávání"),
                        field("body", "The quick brown fox and příliš žluťoučký kůň repeatedly tests barrel ingestion")),
                DocumentMetadata.utf8("benchmark-doc"));
        this.barrelConfig = new ResidentBarrelConfig(128, 8192, 4096);
    }

    /**
     * Measures document compilation throughput and allocation behavior.
     *
     * @return immutable prepared document produced by the compiler
     */
    @Benchmark
    public PreparedIngestDocument compileDocument() {
        return this.compiler.compile(this.document);
    }

    /**
     * Measures compile plus resident-barrel append throughput for a small batch.
     *
     * @return sealed resident barrel assembled from repeated benchmark documents
     */
    @Benchmark
    public ResidentBarrel compileAndAssembleSmallResidentBarrel() {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(this.barrelConfig);
        for (int index = 0; index < 64; index++) {
            assembler.tryAdd(this.compiler.compile(this.document));
        }
        return assembler.seal();
    }

    private static DocumentField field(final String name, final String value) {
        return new DocumentField(name, value.getBytes(StandardCharsets.UTF_8));
    }
}
