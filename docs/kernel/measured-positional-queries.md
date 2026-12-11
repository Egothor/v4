# Choose a G5 position-storage profile

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Configuration guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

The [byte-level rehearsal](g5-position-mode-planner.md#publish-the-same-phrases-with-two-position-profiles) verifies result equivalence across two position layouts. This benchmark uses the same three document patterns to measure a complete **public kernel call** after persistent reopen. It holds the logical corpus, analyzer, query, result limit, and open representation constant within each profile comparison. The writer setting is `ResidentPersistentOpenOptions.withG5PositionProfile(...)`, with either `ResidentG5PositionProfile.defaults()` or `ResidentG5PositionProfile.externalOnly()`.

This setting is available to applications that embed the Java kernel. It applies to newly written barrels. Existing barrels retain their encoded layouts on reopen.

Start with the default mixed profile when the workload frequently verifies phrases or ordered proximity and has many short position records. Those records can stay with the posting slice. Use external-only placement when all encoded position values must reside in `.gdbpos`. Posting frequencies and position references still reside in `.gdbb`. Compare both on a representative corpus if either storage footprint or query cost is a deciding factor. The [positional-mode planner](g5-position-mode-planner.md) explains the writer's selection rules.

## Corpus and expected work

Each new index contains one active barrel with 192 live documents. The buffered writer inserts the following patterns in a repeating three-document cycle, with 64 documents per pattern. Both query terms appear in every document.

| Body pattern | Exact phrase `"alpha beta"` | Ordered proximity `[alpha 1 beta]` |
| --- | --- | --- |
| `alpha beta` | Match | Match |
| `alpha x beta` | No match | Match |
| 17 consecutive `alpha` tokens, then `beta` | Match | Match |
| Total | 128 documents | 192 documents |

The intersection of the document lists for `alpha` and `beta` contains 192 candidates for either query. The position predicate is what separates their match sets. The setup runs the query once with room for all matches and checks every returned identity against the known fixture. The timed search requests the first 10 ranked hits and checks the total and the returned hit count.

The `alpha` list contains 128 short records and 64 long ones. The `beta` list has 192 short records. The mixed writer can keep the short records in the position lane, while each 17-position record for `alpha` exceeds the default threshold of 16. The `x` postings contribute to file sizes and do not participate in the two queries.

## What the timer includes

| Phase | Boundary |
| --- | --- |
| Trial setup | Build and publish the index, close the writer, validate and reopen the same root in `compactG5PostingEvidence` mode, and verify all expected hit identities. |
| Timed call | Pin a reader snapshot, parse and bind the query string, traverse postings, verify positions, score and collect, construct a public result, and check its counts. |
| Trial teardown | Close the reopened kernel. The temporary, synthetic files are retained for independent inspection. |

Inline records are decoded from compact G5 payload bytes. When an external record is needed, the position adapter opens the barrel's sidecar reader lazily within the operation and reuses it for subsequent external requests on that barrel. Slot cursors can reuse their input buffer during that query. The timed call includes this sidecar access path. The same corpus is repeatedly queried after warmup, with uncontrolled OS and device cache state. The run did not measure physical device I/O separately.

## Compare the published layouts

The six roots per profile had the same layout across the two query shapes and three forks. The comparison covers the primary barrel and its authoritative positions artifact. Manifests, live-document files, and optional acceleration structures are outside the byte totals.

| Evidence | Optimized mixed | External only |
| --- | ---: | ---: |
| `alpha` records inline / external | 128 / 64 | 0 / 192 |
| `beta` records inline / external | 192 / 0 | 0 / 192 |
| `x` records inline / external | 64 / 0 | 0 / 64 |
| Position lanes in `.gdbb` | 1,080 B | 451 B |
| `.gdbb` file | 8,706 B | 8,077 B |
| `.gdbpos` records / position values | 64 / 1,088 | 448 / 1,472 |
| `.gdbpos` file | 1,312 B | 2,080 B |
| Combined size | 10,018 B | 10,157 B |

The mixed layout moves 384 two-byte records out of the sidecar, saving 768 bytes there. It spends 629 additional bytes in the primary position lanes. The net change is a reduction of 139 bytes across the two files. See the [positional-mode planner](g5-position-mode-planner.md) for a contrasting worked case where mixed storage increases that total.

## Observed query time and allocation

For this corpus, mixed storage reduced mean query time by **8.0%** for the phrase and **7.7%** for proximity, each relative to the same query on external-only storage. Allocation fell by roughly 8.4 kB per query for both shapes. The [archived JMH JSON](assets/data/jmh-g5-positional-query.json) contains the scores, uncertainties, and per-iteration observations.

| Query | Writer profile | JMH average · μs per query | Allocated bytes per query |
| --- | --- | ---: | ---: |
| Phrase | Mixed | 34.004 ± 0.549 | 32,803 |
| Phrase | External | 36.966 ± 0.341 | 41,168 |
| Proximity | Mixed | 32.597 ± 0.464 | 33,459 |
| Proximity | External | 35.305 ± 0.454 | 41,891 |

![Mean complete-query time for phrase and one-gap proximity under the two writer profiles. Mixed measured 34.004 and 32.597 microseconds. External-only measured 36.966 and 35.305 microseconds.](assets/images/measured-g5-positional-queries.svg)

*Figure 1. Average execution time per public kernel call. The table gives the JMH score errors. The figure's bars start at zero.*

The allocation difference is consistent with the mixed `beta` slot needing no external window cursor. With external-only storage, the `beta` slot can allocate a reader buffer of 8,192 bytes during the operation. The GC profiler measures aggregate allocations and cannot isolate that buffer's contribution or identify which work produced the measured timing difference.

The run reports averages and allocation per operation. The JSON percentiles describe iteration averages. Request-level tail latency, cold storage reads, server transport, concurrency, and alternate distributions of term frequency or live documents require separate measurements. The two query shapes have different match sets and verification rules, so compare the **same shape across layouts** when interpreting placement effects.

## Reproduce the benchmark

From the repository root, create `build/docs-g5-query-jmh/src/` and save the two listings below as `build/docs-g5-query-jmh/src/G5PositionalQueryBenchmark.java` and `build/docs-g5-query-jmh/init.gradle`. The init script adds the sample to the existing JMH source set for this build invocation. The fixture uses exported kernel APIs and the repository's JMH plugin.

??? example "Complete JMH fixture"

    ```java title="G5PositionalQueryBenchmark.java"
    package org.egothor.docs.kernel;

    import java.io.IOException;
    import java.nio.charset.StandardCharsets;
    import java.nio.file.Files;
    import java.nio.file.Path;
    import java.util.ArrayList;
    import java.util.HashSet;
    import java.util.Set;
    import org.egothor.kernel.api.indexing.DocumentMutation;
    import java.util.List;
    import java.util.Map;
    import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
    import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
    import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
    import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
    import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
    import org.egothor.kernel.api.doc.DocumentMetadata;
    import org.egothor.kernel.api.indexing.AddDocument;
    import org.egothor.kernel.api.indexing.DocumentField;
    import org.egothor.kernel.api.indexing.DocumentInput;
    import org.egothor.kernel.api.manifest.ReaderSnapshot;
    import org.egothor.kernel.api.query.QueryStringSearchOptions;
    import org.egothor.kernel.api.query.SearchHit;
    import org.egothor.kernel.api.query.SearchOptions;
    import org.egothor.kernel.api.query.SearchResult;
    import org.egothor.kernel.api.schema.FieldCapability;
    import org.egothor.kernel.api.schema.FieldDefinition;
    import org.egothor.kernel.api.schema.FieldId;
    import org.egothor.kernel.api.schema.FieldStatisticsProfile;
    import org.egothor.kernel.api.schema.SchemaSnapshot;
    import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
    import org.egothor.kernel.ingest.FieldProjection;
    import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
    import org.egothor.kernel.ingest.IdentityVariantProducer;
    import org.egothor.kernel.ingest.IngestProfile;
    import org.egothor.kernel.ingest.ResidentBarrelConfig;
    import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
    import org.egothor.kernel.resident.ResidentG5PositionProfile;
    import org.egothor.kernel.resident.ResidentPersistentOpenOptions;
    import org.egothor.kernel.resident.ResidentTankerKernel;
    import org.egothor.kernel.resident.ResidentTankerKernelBuilder;

    import org.openjdk.jmh.annotations.Benchmark;
    import org.openjdk.jmh.annotations.Level;
    import org.openjdk.jmh.annotations.Param;
    import org.openjdk.jmh.annotations.Scope;
    import org.openjdk.jmh.annotations.Setup;
    import org.openjdk.jmh.annotations.State;
    import org.openjdk.jmh.annotations.TearDown;

    /** Measures one caller querying a fixed, reopened G5 corpus in each trial. */
    public class G5PositionalQueryBenchmark {
        private static final String FIELD = "body";
        private static final int FIELD_ID = 2;
        private static final int DOCUMENTS = 192;
        private static final int TOP_K = 10;

        private static final List<String> BODIES = List.of(
                "alpha beta", "alpha x beta", "alpha ".repeat(17) + "beta");

        /**
         * Executes a public query-string search and checks the total and returned hit counts.
         *
         * @param state caller-owned reopened index and query
         * @return the result consumed by JMH
         */
        @Benchmark
        public SearchResult search(final QueryState state) {
            final SearchResult result = state.kernel.search(state.query, TOP_K, state.searchOptions);
            if (result.totalHits() != state.expectedHits || result.hits().size() != TOP_K) {
                throw new IllegalStateException("The measured query returned an unexpected hit count.");
            }
            return result;
        }

        /** Owns one kernel and one temporary index for each single-threaded trial. */
        @State(Scope.Thread)
        public static class QueryState {
            /** Position profile used at publication. */
            @Param({"mixed", "external"})
            public String profile;

            /** Query shape under measurement. */
            @Param({"phrase", "proximity"})
            public String shape;

            private ResidentTankerKernel kernel;
            private SearchOptions searchOptions;
            private String query;
            private int expectedHits;

            /**
             * Publishes the fixture, reopens it compactly, and checks all expected hit identities.
             *
             * @throws IOException if the fixture cannot be published or opened
             */
            @Setup(Level.Trial)
            public void setUp() throws IOException {
                this.query = switch (this.shape) {
                    case "phrase" -> "\"alpha beta\"";
                    case "proximity" -> "[alpha 1 beta]";
                    default -> throw new IllegalArgumentException("Unknown query shape.");
                };
                final ResidentG5PositionProfile layout = switch (this.profile) {
                    case "mixed" -> ResidentG5PositionProfile.defaults();
                    case "external" -> ResidentG5PositionProfile.externalOnly();
                    default -> throw new IllegalArgumentException("Unknown position profile.");
                };
                this.searchOptions = SearchOptions.defaults()
                        .withQueryStringOptions(QueryStringSearchOptions.strictDefaultField(FIELD));

                final List<DocumentMutation> mutations = new ArrayList<>(DOCUMENTS);
                final Set<String> expected = new HashSet<>();
                for (int ordinal = 0; ordinal < DOCUMENTS; ordinal++) {
                    final int kind = ordinal % BODIES.size();
                    final String label = "doc-" + ordinal;
                    mutations.add(new AddDocument(document(label, BODIES.get(kind))));
                    if ("proximity".equals(this.shape) || kind != 1) {
                        expected.add(label);
                    }
                }
                this.expectedHits = expected.size();

                final Path root = Files.createTempDirectory("g5-positional-query-" + this.profile + "-");
                final ResidentPersistentOpenOptions options = options().withG5PositionProfile(layout);
                try (ResidentTankerKernel writer = ResidentTankerKernelBuilder.persistent(root, options)
                        .withAddMutationBuffering(true).build()) {
                    final long added = writer.applyMutations(mutations).addedDocuments();
                    if (added != DOCUMENTS || writer.commit() != 1L) {
                        throw new IllegalStateException("Unexpected fixture publication.");
                    }
                }

                this.kernel = ResidentTankerKernel.openPersistent(root, options.withCompactG5PostingEvidence(true));
                try (ReaderSnapshot snapshot = this.kernel.acquireReaderSnapshot()) {
                    if (snapshot.manifestSnapshot().activeBarrels().size() != 1) {
                        throw new IllegalStateException("Expected one active barrel.");
                    }
                }
                final SearchResult all = this.kernel.search(this.query, DOCUMENTS, this.searchOptions);
                if (all.totalHits() != this.expectedHits || all.hits().size() != this.expectedHits) {
                    throw new IllegalStateException("Unexpected setup hit count.");
                }
                for (SearchHit hit : all.hits()) {
                    if (!expected.remove(hit.metadata().utf8Text())) {
                        throw new IllegalStateException("Unexpected or duplicate setup hit.");
                    }
                }
                if (!expected.isEmpty()) {
                    throw new IllegalStateException("Missing expected setup hits.");
                }
            }

            /** Closes the kernel, retaining the synthetic artifact for inspection. */
            @TearDown(Level.Trial)
            public void tearDown() {
                if (this.kernel != null) {
                    this.kernel.close();
                }
            }
        }

        private static ResidentPersistentOpenOptions options() {
            final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                    "g5-positional-query-jmh",
                    FormatTokenizerDescriptor.plainText("1", Map.of(
                            CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES, "64",
                            CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY, "delimiter",
                            CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY, "delimiter",
                            CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY, "delimiter")),
                    List.of(), AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                    AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
            final SchemaSnapshot schema = new SchemaSnapshot(
                    1L, List.of(new FieldDefinition(new FieldId(FIELD_ID), FIELD, analyzer.analyzerId(),
                            List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH,
                                    FieldCapability.POSITIONAL_SEARCH),
                            FieldStatisticsProfile.measuredInt32FieldLength())), List.of(), List.of(analyzer));
            final StaticFieldProjectionPlan projection = new StaticFieldProjectionPlan(List.of(
                    new FieldProjection(FIELD, FIELD_ID, analyzer.analyzerId(), 0,
                            AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE)));
            return ResidentPersistentOpenOptions.derivedDefaults(
                    projection, new Fnv1aTermHashFunction(), IngestProfile.defaultProfile(),
                    new ResidentBarrelConfig(256, 4096, 64), schema,
                    "fnv1a-default", 0, "fnv1a-default", "g5-positional-query-jmh-v1");
        }

        private static DocumentInput document(final String label, final String text) {
            return DocumentInput.withDocumentMetadata(label,
                    List.of(new DocumentField(FIELD, text.getBytes(StandardCharsets.UTF_8))),
                    DocumentMetadata.utf8(label));
        }

    }
    ```

??? example "Gradle init script"

    ```groovy title="init.gradle"
    gradle.projectsEvaluated {
        def resident = gradle.rootProject.findProject(':kernel-resident')
        if (resident != null) {
            resident.sourceSets.jmh.java.srcDir(
                gradle.rootProject.file('build/docs-g5-query-jmh/src')
            )
        }
    }
    ```

```bash
set -e
./gradlew --no-daemon -q -I build/docs-g5-query-jmh/init.gradle :kernel-resident:jmhJar
mkdir -p build/tmp/jmh
jmh_jar=kernel-resident/build/libs/kernel-resident-0.1.0-jmh.jar
java -Djava.io.tmpdir=build/tmp/jmh -jar "$jmh_jar" \
  'org.egothor.docs.kernel.G5PositionalQueryBenchmark.search' \
  -p profile=mixed,external -p shape=phrase,proximity \
  -wi 2 -i 4 -w 1s -r 1s -f 3 -t 1 -bm avgt -tu us \
  -jvmArgsAppend '-Xms512m -Xmx512m -XX:+UseG1GC' \
  -prof gc -foe true -rf json -rff build/docs-jmh-g5-positional-query.json
```

The measured host used Linux x86-64 on an AMD Ryzen 5 8600G and Btrfs, with OpenJDK 25.0.5.1 and JMH 1.37. The run used one caller, three forks per combination, two 1-second warmup iterations and four 1-second measurement iterations per fork. The JVMs used a 512 MiB fixed heap and G1. CPU affinity, clock frequency, and global cache state were uncontrolled.

To verify the layout after running the comparison, look for the retained roots under `build/tmp/jmh/g5-positional-query-<profile>-*`. For each root, read the position lengths and selector bytes from its `.gdbb` barrel, then the record and position counts at offsets 80 and 88 in the `.gdbpos` header. The [byte-inspection walkthrough](g5-position-mode-planner.md#build-query-and-inspect-the-fixture) explains those fields.

**Evidence trail** · The runnable fixture above, its retained G5 artifacts, the archived JMH results, `ResidentExecutionPositionAccess`, and `ResidentPersistentPositionsArtifact.RandomPayloadReader`.
