# Radixor stemming: from lexical evidence to index terms

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Stemming is a retrieval decision

A stemmer maps related surface forms to a shared retrieval representation. That representation need not be a linguistically correct lemma. For example, a rule-based suffix stemmer may intentionally emit a shortened key that is not a dictionary word. A dictionary-derived system instead starts with known word-to-root pairs; it can better reflect a chosen lexicon, but it remains limited by coverage, ambiguity, and the dictionary's own notion of a root. Neither exact root agreement nor token throughput alone proves better search relevance. Recall, precision, ranking, and explainability must be measured on a separate retrieval workload.

Radixor is a dictionary-derived patch-command trie. It moves lexical compilation out of the token hot path: a model is built from word/root evidence, then a compiled trie selects transformation commands at lookup time. EGOTHOR v4 consumes a Radixor model as one stage of a larger analyzer plan. The model-building concept and the EGOTHOR adapter are distinct components; the adapter does not train a dictionary during token processing.

```mermaid
flowchart TB
    subgraph build["Build time: Radixor model"]
      D[Dictionary word/root pairs] --> P[Encode patch commands]
      P --> T[Aggregate commands in frequency trie]
      T --> R[Reduce equivalent structure]
      R --> C[Compile immutable lookup trie]
    end
    subgraph runtime["EGOTHOR analyzer plan and token path"]
      C --> V[Validate model metadata and fingerprint]
      V --> A[Compiled analyzer plan]
      I[Normalized input token] --> F[Trie lookup and patch application]
      A --> F
      F --> E[Original and ranked stem emissions]
    end
```

*Figure 1 — The model and the adapter.* The upper stages describe Radixor's model construction. The lower stages follow the v4 adapter. The diagram omits extraction, tokenization, later filters, and query planning; an analyzer must be configured consistently for indexing and querying.

## From a dictionary pair to a transformation

Let \(w\) be a normalized surface form, \(r\) a dictionary root, and \(c\) a patch command. The training condition is

\[
\operatorname{apply}(c,w)=r.
\]

For a conceptual pair such as `running → run`, the model may store an edit command rather than a second complete copy of `run` for that entry. A trie keyed by input forms shares paths among forms with common prefixes or suffixes, according to its traversal direction. The author's Radixor design aggregates command frequencies in a mutable trie; selected reduction semantics can merge equivalent subtrees, and uniform preferred-command regions can be contracted. The result is compiled, immutable lookup state with ranked values. Contraction is valid only under the result semantics it preserves: a reduction that preserves the first preferred result need not preserve every alternative returned by a multi-result query. This distinction matters because EGOTHOR can request multiple alternatives.

A successful lookup therefore performs three conceptual operations: traverse the input path, select one or more ranked commands, and apply each command to the input characters. An unknown input can fail to yield a command. EGOTHOR's supported fallback emits the original normalized term in that case. A dictionary-derived output should be called a *stem candidate* or retrieval key unless the selected dictionary and evaluation task justify calling it a lemma.

### Complexity of the conceptual model

Let \(m\) be input length in characters, \(h\) the path length actually traversed, \(\Delta\) the largest out-degree along that path, \(A\) the number of selected commands, and \(o_j\) the output length of candidate \(j\). A trie must inspect up to \(h\le m\) input positions. If edges are found by binary search in sorted child arrays, traversal has upper bound \(O(h\log\Delta)\); linear scanning of up to \(\Delta\) edges per node gives \(O(h\Delta)\); direct dense lookup can approach \(O(h)\) with a larger table. These are representation-dependent bounds, **not** a single measured bound for every Radixor node. Applying the selected commands and writing outputs adds at least \(\Omega(\sum_{j=1}^{A}o_j)\) work when all candidate strings are materialized.

For a source dictionary containing \(n\) forms with total character count \(C\), reading the training input alone costs \(\Omega(C)\). A naïve unreduced trie has at most \(C+1\) nodes; semantic reduction may use fewer, while command storage and ranking metadata add space. The precise build-time and compiled-space bounds depend on patch encoding, reduction algorithm, and edge representation. Those details belong to the Radixor library and must be measured or inspected at a named version before numerical memory claims are made.

## The EGOTHOR v4 adapter, step by step

The `kernel-analysis` adapter uses Radixor 2.2.2 and adapter behavior version 1.

1. An analyzer descriptor selects a bundled-language model or a preloaded immutable model handle and records its model identity and SHA-256 fingerprint. The loader checks the exact supported Radixor and adapter versions, option values, model metadata, and fingerprint while compiling the analyzer plan. A raw binary-file model descriptor is recognized but is not supported by the runtime loader in this version.
2. The token reaching the stage is already normalized by the analyzer. The current adapter converts its canonical UTF-8 bytes to a reusable character buffer. This adapter currently accepts **ASCII tokens only** at this point; a non-ASCII token raises an exception rather than silently changing case or diacritics. This is a material limitation despite Radixor's broader multilingual design.
3. With one configured stem alternative, the stage requests the first normalized Radixor result. The cap applies before accounting for the retained original term. With more than one, it requests up to the configured number of normalized results, applies patch commands, merges duplicate canonical-byte stems, and orders the distinct alternatives. The configured maximum is bounded by the adapter; this is not an unlimited morphological expansion.
4. The workspace emits the original term and, when available, stem alternatives at the same source position. If a candidate equals the original, its count is merged with the original emission. If no stem is returned, the original is emitted alone. Invalid counts or incompatible model metadata fail closed.

The adapter uses reusable token workspace buffers and Radixor visitor methods instead of allocating an output object per token in the hot path. That design limits allocation; it does not make model loading, workspace growth, or downstream indexing free. `RadixorStemFilter`, `RadixorModelLoader`, and `AnalyzerTokenWorkspace` are implementation evidence, not a suggestion that applications should call internal classes directly. Use the supported analyzer descriptor and plan APIs.

### Ambiguity and weights

Let \(W\) be the effective input-token weight. With stem candidates present, the adapter reserves one half of \(W\) for the original term and one half for the selected stem results. Let \(c_j>0\) be each selected stem count and \(C=\sum_j c_j\), including any selected result equal to the original. Candidate \(j\) receives

\[
W_j=\frac{W}{2}\frac{c_j}{C}.
\]

The original receives \(W/2\) plus the shares of any candidates that normalize to the original bytes. Distinct stem candidates receive their proportional shares. This explains why two alternatives are not automatically equal-weight synonyms: their model counts affect term weight. When no command is found, the original receives the whole effective weight. The weighting describes term emission, not a universal ranking score or a proof that a query will match every emitted alternative in every field configuration.

### Adapter work and workspace size

Let \(K\) be the configured candidate cap, \(S\le K\) the number of selected patch commands, \(A\le S\) the number of distinct non-original terms, and \(L\) the maximum canonical term length in bytes. The workspace compares each transformed result with the original and linearly scans its retained alternatives to merge duplicates. This takes at most \(O(S(A+1))\) byte-slice comparisons. It then uses insertion sort on the distinct stems, by decreasing merged count, increasing best Radixor rank, and canonical byte order as a final tie-break. Sorting adds \(O(A^2)\) comparisons. Each byte comparison can inspect up to \(L\) bytes. These bounds cover adapter bookkeeping and leave trie traversal and patch application as separate costs.

The bounded workspace reserves \(O((K+1)L+K)\) array space per worker, apart from the shared trie and sink-owned state. For \(K=4\) and \(L=64\), the alternative byte array reserves 256 bytes. The candidate and final-output byte arrays each reserve 320 bytes because they include room for the original term. Those three arrays account for 896 bytes of array payload, excluding token and character scratch buffers, candidate metadata, and JVM object overhead. The adapter caps \(K\) at 64. Use the configured cap and worker count when budgeting memory.

## Run a controlled model through the public analyzer API

This example uses synthetic counts so each transformation and weight can be checked by hand. It builds a forward trie with three alternatives for `running`: `run` with count 6, the unchanged form with count 2, and `runn` with count 2. These are fixtures for the weighting mechanism. They make no linguistic claim about `runn`. The chosen reduction mode preserves ranked multi-result semantics.

The example compiles two plans against the same immutable model. The first retains one model result and the second can retain up to four. It also builds a replacement with a different count to demonstrate that the same logical resource name is insufficient to identify a model. The tutorial sink copies each borrowed slice into a display string and prints it synchronously. An indexing sink should consume canonical bytes directly without allocating or printing a string per emission.

```java title="TraceRadixor.java"
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.analysis.RadixorModelHandle;
import org.egothor.kernel.analysis.RadixorModelRegistry;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;
import org.egothor.stemmer.CaseProcessingMode;
import org.egothor.stemmer.DiacriticProcessingMode;
import org.egothor.stemmer.FrequencyTrie;
import org.egothor.stemmer.PatchCommandEncoder;
import org.egothor.stemmer.ReductionMode;
import org.egothor.stemmer.ReductionSettings;
import org.egothor.stemmer.WordTraversalDirection;

/** Runs independent, single-threaded analyzer traces with an in-memory model. */
public final class TraceRadixor {
    private static final String SURFACE = "running";
    private static final ReductionMode REDUCTION =
            ReductionMode.MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS;

    private TraceRadixor() {
    }

    /**
     * Prints synthetic patch commands, term emissions and model compatibility checks.
     *
     * @param arguments unused command-line arguments
     */
    public static void main(final String[] arguments) {
        final PatchCommandEncoder encoder = PatchCommandEncoder.builder()
                .traversalDirection(WordTraversalDirection.FORWARD).build();
        for (String root : List.of("run", "running", "runn")) {
            final String patch = encoder.encode(SURFACE, root);
            if (!root.equals(encoder.applyWithConfiguredDirection(SURFACE, patch))) {
                throw new IllegalStateException("The generated patch does not recover the fixture root.");
            }
            System.out.printf("%s -> %s: %s%n", SURFACE, root, patch);
        }

        final RadixorModelHandle original = model(encoder, 6);
        final RadixorModelRegistry registry = RadixorModelRegistry.create(0);
        registry.registerPreloadedModel(original);
        System.out.println("candidate cap: 1");
        trace(registry, descriptor(original, 1));
        System.out.println("candidate cap: 4");
        final AnalyzerProfileDescriptor bounded = descriptor(original, 4);
        trace(registry, bounded);

        final RadixorModelHandle replacement = model(encoder, 7);
        final AnalyzerProfileDescriptor replacementDescriptor = descriptor(replacement, 4);
        if (original.modelFingerprint().equals(replacement.modelFingerprint())
                || bounded.analyzerId().equals(replacementDescriptor.analyzerId())) {
            throw new IllegalStateException("The changed model must have a distinct identity.");
        }
        System.out.println("changed model fingerprint and analyzer ID");
        try {
            CompiledAnalyzerPlan.compile(replacementDescriptor, registry);
            throw new IllegalStateException("The replacement model was not registered.");
        } catch (IllegalArgumentException expected) {
            System.out.println("replacement descriptor rejected by original-only registry");
        }
    }

    private static RadixorModelHandle model(final PatchCommandEncoder encoder, final int runCount) {
        final FrequencyTrie.Builder<String> builder = new FrequencyTrie.Builder<>(
                String[]::new, ReductionSettings.withDefaults(REDUCTION),
                WordTraversalDirection.FORWARD, CaseProcessingMode.LOWERCASE_WITH_LOCALE_ROOT,
                DiacriticProcessingMode.AS_IS);
        builder.put(SURFACE, encoder.encode(SURFACE, "run"), runCount);
        builder.put(SURFACE, encoder.encode(SURFACE, SURFACE), 2);
        builder.put(SURFACE, encoder.encode(SURFACE, "runn"), 2);
        return RadixorModelHandle.preloadTrie(AnalyzerLanguage.ENGLISH, "fixture-running",
                "tutorial/radixor/running", REDUCTION.name(), builder.build());
    }

    private static AnalyzerProfileDescriptor descriptor(
            final RadixorModelHandle model, final int maxAlternatives) {
        return new AnalyzerProfileDescriptor(
                "tutorial-radixor",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES, "64",
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY, "delimiter",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY, "delimiter",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY, "delimiter")),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        model.toTokenFilterDescriptor("1", maxAlternatives)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static void trace(
            final RadixorModelRegistry registry, final AnalyzerProfileDescriptor descriptor) {
        final CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor, registry);
        final WeightedTokenSink display = (fieldId, analyzerId, position, positionLength,
                bytes, offset, length, kind, zone, weight, ordinal, alternativeIndex, alternativeCount) ->
                System.out.printf(Locale.ROOT, "%d %s %s %.3f %d/%d%n",
                        position, new String(bytes, offset, length, StandardCharsets.UTF_8),
                        kind, weight, alternativeIndex + 1, alternativeCount);
        final byte[] input = "Running cedar".getBytes(StandardCharsets.UTF_8);
        final int positions = plan.analyzeToSink(7, input, 0, input.length,
                TokenZoneKind.FIELD_VALUE, 1.0F, plan.newWorkspace(), display);
        System.out.println("positions consumed: " + positions);
    }
}
```

From the repository root, create the scratch directory with `mkdir -p build/docs-radixor`. Save the listing as `build/docs-radixor/TraceRadixor.java` and run the following with JDK 25. The repository's assembled JMH jar supplies a local classpath for the example. Applications should resolve the library modules and their dependencies through their normal build.

```bash
./gradlew --no-daemon -q :kernel-resident:jmhJar
classes=build/docs-radixor
jar=kernel-resident/build/libs/kernel-resident-0.1.0-jmh.jar
javac -cp "$jar" -d "$classes" "$classes/TraceRadixor.java"
java -cp "$classes:$jar" TraceRadixor
```

Observed output:

```console
running -> run: -bDc-aDa
running -> running: Na
running -> runn: -bDa-aDa-aDa
candidate cap: 1
0 running ORIGINAL 0.500 1/2
0 run STEM 0.500 2/2
1 cedar ORIGINAL 1.000 1/1
positions consumed: 2
candidate cap: 4
0 running ORIGINAL 0.600 1/3
0 run STEM 0.300 2/3
0 runn STEM 0.100 3/3
1 cedar ORIGINAL 1.000 1/1
positions consumed: 2
changed model fingerprint and analyzer ID
replacement descriptor rejected by original-only registry
```

The columns in each emission are source position, canonical term, term kind, effective weight, and one-based display ordinal over total emissions at that position. The API's `alternativeIndex` is zero-based. Lowercasing maps `Running` to `running` before lookup. Position 1 has one emission because `cedar` has no matching command in this fixture.

### Read the forward patch

Each displayed instruction is a pair consisting of an opcode and an argument. For the skip (`-`) and delete (`D`) instructions shown here, `a`, `b`, and `c` encode counts 1, 2, and 3. `Na` is the identity command. For `-bDc-aDa`, the cursor starts at offset 0 in a mutable view of the word. Slots are numbered from zero in the **current** buffer after each edit.

| Instruction | Operation | Buffer afterward | Next cursor |
| --- | --- | --- | ---: |
| `-b` | Keep `ru`, advancing over two characters. | `running` | 2 |
| `Dc` | Remove the next three characters, `nni`. | `rung` | 2 |
| `-a` | Keep the remaining `n`. | `rung` | 3 |
| `Da` | Remove `g`. | `run` | 3 |

The deletion leaves the cursor on the next surviving character, or at the buffer end. The encoder can choose among tied edit sequences. Read the actual command to explain the edits and use its traversal direction when applying it.

For the cap of one, the selected model result is `run`, so it gets the entire stem share of (0.5). For the cap of four, all three commands contribute. The count sum is (6+2+2=10). The identity result contributes (0.5(2/10)=0.1) back to the original, so the weights sum to (0.6+0.3+0.1=1). Both plans consume two source positions. Counting emissions as positions would place the next field value at different offsets under the two plans.

## Reproducibility and failure boundaries

The model fingerprint is part of analyzer identity: a different compiled trie can produce different terms even when a language label is unchanged. Indexing and querying must use compatible analyzer behavior and model identity. A mismatch must fail before silently searching under a different term transformation. Case and diacritic policy also matter: the current adapter requires GDBS-side lowercase canonicalization compatible with its ASCII input restriction and Radixor metadata declaring `AS_IS` diacritics. A model's presence does not imply that every language or token can be processed by this adapter version.

The model source must be bounded and verified before plan publication. The loader limits model-resource size and checks the fingerprint; it does not treat an arbitrary local binary path as a supported deployable model. Stemming changes which terms are indexed, so changing a model requires an explicit compatibility and reindexing decision. Errors should be shown as model/configuration failures, not converted into guessed stems.

### Check the chosen query entrance

The public analyzer can emit a graph of same-position alternatives. The built-in resident string-query binders accept narrower shapes. This table describes their current source-checked contracts, independently of the analyzer trace above.

| Entrance | Handling of alternatives |
| --- | --- |
| Exact atom in a string query | Requires one canonical emission. An original plus a distinct stem produces `MULTIPLE_NORMALIZED_TERMS`. |
| Prefix atom in a string query | Requires one supported canonical prefix. Multiple emitted alternatives produce `MULTIPLE_NORMALIZED_TERMS`. |
| Analyzed phrase or proximity in a string query | Requires one unit-length emission at each retained position. A multi-alternative position produces `PHRASE_PROXIMITY_MULTIPLE_ALTERNATIVES`. |
| Structured exact query | Receives a field-term key from the caller. An application can derive it from a chosen canonical emission using the indexed field's analyzer ID and configured term hash. See the [resident lifecycle example](../kernel/resident-lifecycle-example.md). |

A cap of one still permits an original plus a distinct stem, as the trace shows. A quoted single literal without whitespace follows an [exact-literal path](../kernel/phrase-and-proximity-execution.md). For example, `"running"` uses the literal UTF-8 bytes for `running` under the target analyzer ID. The binder reports `SINGLE_TOKEN_PHRASE_EXACT_LITERAL` and bypasses lowercase and stemming for that literal.

For analyzed atoms, the resident string-query binders compile from the stored descriptor using default model resolution. An unresolvable model produces `ANALYZER_COMPATIBILITY_FAILURE` before the binder can inspect emission cardinality. A descriptor that needs a caller-preloaded handle therefore requires the explicit registry overload of `CompiledAnalyzerPlan.compile` in the application-owned analysis path. The listing exercises that overload. The table describes the resident string-query contracts by source inspection.

## Evaluating a stemmer fairly

Three evaluations answer different questions:

| Measure | What it establishes | What it cannot establish |
| --- | --- | --- |
| Exact dictionary-root agreement | Agreement with a named lexicon on a named set of word/root pairs. | Retrieval relevance or linguistic correctness outside that lexicon. |
| Token-path throughput | Cost of a defined lookup/API/pipeline under a reproducible corpus and environment. | End-to-end indexing or query latency across different integration paths. |
| Retrieval evaluation | Effect on recall, precision, ranking, and error cases for queries and judged documents. | Generalization to all corpora, languages, and security profiles. |

For root agreement, report both all-token accuracy and accuracy restricted to changed forms. Let \(P\) be the evaluation pairs and \(P_{\Delta}=\{(w,r)\in P:w\ne r\}\). For a stemmer \(f\), define

\[
\operatorname{Exact}(f,P)=\frac{|\{(w,r)\in P:f(w)=r\}|}{|P|},\qquad
\operatorname{ChangedExact}(f,P)=\frac{|\{(w,r)\in P_{\Delta}:f(w)=r\}|}{|P_{\Delta}|}.
\]

The latter is undefined if \(P_{\Delta}\) is empty. Also report root preservation, out-of-vocabulary behavior, model bytes, and per-language coverage. The Radixor manuscript's benchmark tables use dictionary-derived gold labels and direct or filter-specific call paths; those numbers must not be presented as an EGOTHOR v4 end-to-end benchmark without matching pipeline work, corpus, and measurement environment. Its discussion of rule-based, light, Krovetz-style, and dictionary-backed baselines is valuable for selecting controls; a future EGOTHOR benchmark should compare equivalent tasks and disclose any different normalization or multi-output semantics.

**Evidence boundary.** The model-construction explanation and evaluation taxonomy were synthesized from the author's earlier Radixor manuscript and checked for compatibility with the current dependency interface. The adapter behavior, ASCII restriction, weighting, fallback, model validation, and candidate processing were checked against `RadixorModelLoader`, `RadixorStemFilter`, `AnalyzerTokenWorkspace`, analyzer descriptors, and their tests. The manuscript's speed and accuracy figures are deliberately omitted because they are not current kernel integration evidence.

For the broader Radixor research program, see L. Galambos, “From Lexical Transformation to Reproducible Retrieval.” For a classic rule-based approach, see M. F. Porter, “An Algorithm for Suffix Stripping,” *Program* 14(3) (1980), 130–137. The adapter behavior described in this chapter is grounded in the EGOTHOR implementation and examples above. [Radixor publication](https://doi.org/10.13140/RG.2.2.24253.63209)
