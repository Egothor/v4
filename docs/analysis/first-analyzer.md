# Run a plain-text analyzer

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Tutorial</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## Build the executable plan

The example takes `The Bank-42` and prints each term with its position and weight. The current checkout produces the following output.

```text
0 the 1.0
1 bank 1.0
2 42 1.0
source positions consumed: 3
```

In a variant with a stoplist that removes `the`, the sink would emit only `bank` and `42`, still at positions 1 and 2. The analyzer would still consume three source positions. If you append another value of the same field, advance its position base by three.

An `AnalyzerProfileDescriptor` is deterministic configuration, not the tokenizer itself. The executable `CompiledAnalyzerPlan` validates its supported subset and resolves its stages once. The plan is immutable and can be shared across threads. Each concurrent worker needs its own `AnalyzerWorkspace` and sink; the workspace is mutable and the analyzer clears its runtime state for each call.

Run the example with Java 25. It uses only the built-in plain-text tokenizer and lowercase filter. Its four tokenizer options are required by the current runtime. The 64-byte maximum applies to **one normalized UTF-8 token**, not an entire field value. The punctuation policies split apostrophes, hyphens, and underscores.

```java title="AnalyzeText.java"
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.analysis.AnalyzerWorkspace;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;

public final class AnalyzeText {
    public static void main(String[] args) {
        Map<String, String> tokenizerOptions = Map.of(
                CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES, "64",
                CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY, "delimiter",
                CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY, "delimiter",
                CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY, "delimiter");
        AnalyzerProfileDescriptor descriptor = new AnalyzerProfileDescriptor(
                "tutorial-plain-lowercase",
                FormatTokenizerDescriptor.plainText("1", tokenizerOptions),
                List.of(TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED)),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
        CompiledAnalyzerPlan plan = CompiledAnalyzerPlan.compile(descriptor);
        AnalyzerWorkspace workspace = plan.newWorkspace();

        // This diagnostic sink converts bytes to strings for display. A production
        // indexing sink should consume the supplied byte slice directly.
        WeightedTokenSink display = (fieldId, analyzerId, position, positionLength,
                bytes, offset, length, termKind, zoneKind, weight,
                sourceOrdinal, alternativeIndex, alternativeCount) -> {
            String term = new String(bytes, offset, length, StandardCharsets.UTF_8);
            System.out.println(position + " " + term + " " + weight);
        };

        byte[] source = "The Bank-42".getBytes(StandardCharsets.UTF_8);
        int consumed = plan.analyzeToSink(
                7, source, 0, source.length, TokenZoneKind.FIELD_VALUE,
                1.0f, workspace, display);
        System.out.println("source positions consumed: " + consumed);
    }
}
```

For a **repository-local source check**, save the listing as `build/docs-analysis-example/AnalyzeText.java` and run the following from the repository root. The JMH jar is a convenient assembled **test classpath**, not a dependency artifact to ship with an application. This checkout produced the shown `0.1.0` basename; inspect `kernel-resident/build/libs/` if the version changes.

```bash
./gradlew --no-daemon -q :kernel-resident:jmhJar
mkdir -p build/docs-analysis-example
javac -cp kernel-resident/build/libs/kernel-resident-0.1.0-jmh.jar \
  -d build/docs-analysis-example build/docs-analysis-example/AnalyzeText.java
java -cp build/docs-analysis-example:kernel-resident/build/libs/kernel-resident-0.1.0-jmh.jar \
  AnalyzeText
```

The `:` classpath separator is for Unix-like systems; use `;` on Windows. In a consuming Gradle application, declare the API and analysis modules and let Gradle resolve Radixor transitively; putting only the two EGOTHOR jars on a manual classpath is insufficient for runtime workspace creation.

`fieldId=7` is an example numeric field identity; applications must bind the same field and analyzer identity at index and query time. The sink receives the full `AnalyzerId`, token kind, zone, source ordinal, and same-position alternative metadata as well as the displayed fields. The example ignores those extra values only to keep the console trace short. It is an inspection tool, **not** a production sink: allocating a `String` and printing for every token would violate the ingestion hot-path allocation and I/O contract.

## Why the return value is not the emission count

`analyzeToSink` returns the number of **source token positions consumed** in the value. In the example, three lexical tokens consume positions 0, 1, and 2. A stoplist may remove a token while leaving its position consumed; a stemmer may emit several alternatives at one position while counting that source token only once. Therefore a caller combining repeated field values must advance its own position base by the returned count, not by the number of sink calls. The [position-gap diagram](tokenization-and-filters.md#positions-survive-filtering) gives a five-token stoplist example.

The sink's canonical byte slice is owned by the analyzer workspace and is valid only during the callback. A sink that queues terms, stores them for later, or dispatches asynchronously must copy the exact slice or transfer ownership under a documented contract before returning. The source UTF-8 array remains caller-owned and is not retained by this call. A sink exception propagates, and earlier emissions are not rolled back; the application must avoid publishing a partial document after an analysis failure.

```mermaid
sequenceDiagram
    participant App as Ingest worker
    participant Plan as Shared compiled plan
    participant Work as Worker workspace
    participant Sink as Worker sink
    App->>Plan: compile descriptor once at setup
    Plan-->>App: immutable plan and AnalyzerId
    App->>Work: create one workspace per concurrent worker
    App->>Plan: analyzeToSink(field, UTF-8 slice, workspace, sink)
    Plan->>Work: clear and reuse token buffers
    loop each emitted term
      Plan->>Sink: borrowed canonical byte slice + position
      Sink-->>Plan: copy now if retaining bytes
    end
    Plan-->>App: source positions consumed
```

*Figure 1 — Plan, workspace, and sink ownership.* The sequence is a lifecycle illustration; it does not prescribe one application-level ingestion queue or thread pool.

## Identity, compatibility, and failures

The descriptor's `AnalyzerId` is the SHA-256 digest of its canonical encoding. The encoding includes tokenizer kind/version/options, ordered filters and their options, Unicode and weight policies, and model/resource fingerprints where present. The human-readable descriptor **name is excluded**. Two descriptions with different display names but identical canonical configuration have the same identity; the same display name with a different filter order or stoplist content does not. Persist the effective configuration needed to rebuild the index, and bind queries to the indexed field's analyzer identity before computing term hashes. A new term-producing configuration needs an explicit compatibility and reindexing decision.

| Failure boundary | Current behavior | Application action |
| --- | --- | --- |
| Unsupported tokenizer, filter, Unicode policy, behavior version, or missing option | Plan compilation rejects configuration before token processing. | Correct the descriptor; do not silently substitute a different analyzer. |
| Missing or fingerprint-mismatched stoplist/model | Compilation fails while resolving the declared resource. | Restore the intended resource and verify its identity; rebuild if the model intentionally changed. |
| Malformed UTF-8 or normalized token exceeding configured maximum | Analysis fails; a valid prefix may already have reached the sink. | Reject or retry the whole field/document under an explicit policy; never publish prefix-only evidence as complete. |
| Sink callback failure | Exception propagates with no emission rollback. | Discard the document's unpublished staging state and diagnose the sink. |

This first analyzer does not perform source-file decoding, markup/document extraction, barrel publication, or search authorization. The [format reference](formats.md) covers extraction boundaries; the [indexing chapter](../kernel/indexing-and-mutations.md) covers how accepted term evidence enters immutable barrels.

**Implementation trail:** `AnalyzerProfileDescriptor`, `CompiledAnalyzerPlan`, `AnalyzerWorkspace`, `WeightedTokenSink`, and `CompiledAnalyzerPlanTest`; the example's console output is checked against the current compiled classes. The public Java API and module build determine dependency coordinates for a consuming application; this chapter's shown source is an executable API example, not a published Maven-coordinate claim.
