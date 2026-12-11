# Character-set evidence and text admission

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

A charset candidate tracker is useful when a producer receives bytes with incomplete or conflicting encoding information. It is **not** a decoder, a source parser, or a policy that silently changes an index's analyzer identity. The component examines raw bytes before character decoding and reports viable candidates, heuristic scores, ambiguity, and bounded diagnostics. The caller still owns the byte source, any replay buffer, the selected charset, malformed-input handling, and whether the resulting text may enter an index.

<div class="eg-tech-diagram" markdown="1">

![Raw bytes pass through candidate evidence and a separate caller or route decision; accepted text is decoded, extracted, analyzed and published, while rejected text receives a bounded diagnostic.](assets/images/charset-admission.svg){ width="100%" }

</div>

*Figure 1 — Evidence is evaluated before text is admitted.* Detection never grants permission to replace a declared charset or retry a parser without an explicit route policy. The final analyzer must be the one selected for the target field at both index and query time.

## The reusable tracker contract

`TextCharsetDetectionProfile.defaults()` orders six candidates: UTF-8, windows-1250, IBM852, ISO-8859-2, windows-1252, and ISO-8859-1. The profile constructs bounded JDK single-byte lookup tables once; a tracker then updates a primitive active mask and scores while accepting bytes one at a time, from an array range, or from the remaining interval of a `ByteBuffer`. The buffer overload reads by absolute index and does **not** advance the caller's position. A tracker instance is mutable and belongs to one producer attempt; it is not thread-safe. Snapshots are immutable.

Call `snapshot()` for a partial stream and `finish()` at end of input. An incomplete UTF-8 sequence can remain provisionally active in a partial snapshot, then be eliminated by `finish()` if no final continuation arrives. `finish()` is idempotent and forbids later `accept(...)` calls. `bestCandidate()` is empty when there is no unique active best candidate. Scores are deterministic **heuristics**, not probabilities or confidence percentages; profile order breaks ranking ties for display, while the ambiguity flag still prevents a tie from becoming a unique selection.

The following byte cases are established by `TextCharsetCandidateTrackerTest`. They are tracker outcomes, not backend upload decisions:

| Raw evidence | Partial/final observation | Consequence for a caller |
| --- | --- | --- |
| ASCII `plain ascii text\n` | UTF-8 and several single-byte candidates remain active; `ambiguous=true`, `bestCandidate` empty. | Preserve the route's declared/default charset policy; ASCII does not identify a unique source encoding. |
| UTF-8 bytes for the test's Central-European sentence | After `finish()`, UTF-8 remains active and is the unique best candidate for that fixture. | A caller may choose UTF-8 under its own policy, then must still decode and validate the resulting text. |
| windows-1250 bytes for the same sentence | Invalid UTF-8 is eliminated and windows-1250 is the unique best candidate for that fixture. | This library evidence does not mean a UTF-8-only server route will accept those bytes. |
| `c3 28` | UTF-8 is eliminated; an `INVALID_UTF8_SEQUENCE` diagnostic is retained. | Do not decode as UTF-8 with silent replacement or infer that the best surviving single-byte candidate is authoritative. |
| `e2 82` at the end of a chunk | A partial snapshot keeps UTF-8 viable; `finish()` eliminates it with `INCOMPLETE_UTF8_SEQUENCE`. | Wait for end-of-input before making a final validity decision. |

The byte sequence `c3 28` starts a two-byte UTF-8 character with `c3` but supplies `28` instead of a continuation byte. The sequence `e2 82` starts a three-byte character and ends one byte early. These examples show why chunk boundaries and end-of-input are different events. A single-byte candidate's survival says only that those bytes can be decoded under that candidate's table; semantic language plausibility and source declarations remain separate questions.

### A small library use pattern

```java
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.Charset;
import org.egothor.kernel.analysis.text.TextCharsetCandidate;
import org.egothor.kernel.analysis.text.TextCharsetCandidateTracker;
import org.egothor.kernel.analysis.text.TextCharsetDetectionSnapshot;

byte[] sourceBytes = obtainBoundedSourceBytes();
TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
tracker.accept(sourceBytes, 0, sourceBytes.length);
TextCharsetDetectionSnapshot evidence = tracker.finish();

if (evidence.ambiguous() || evidence.bestCandidate().isEmpty()) {
    throw new IllegalArgumentException("Source charset requires an explicit policy decision.");
}
TextCharsetCandidate selected = evidence.bestCandidate().orElseThrow();
Charset charset = selected.charset();
String decoded = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(sourceBytes)).toString();
```

*Integration fragment, not a standalone Java file:* `obtainBoundedSourceBytes()` represents the caller's own source and byte limit; decoding may throw `CharacterCodingException`. A production caller must reconcile BOM, declared charset, route policy, trust level, and the target analyzer before this branch. An explicit single-candidate profile can make ASCII input unambiguous by configuration alone; that is a chosen policy, not stronger evidence from the bytes.

### Execute a charset decision on synthetic bytes

The downloadable [Java example](examples/CharsetEvidenceExample.java) and [repository-local Gradle runner](examples/charset-evidence.init.gradle) compile against the public text-analysis module. The example uses the same fixed Central-European sentence as the tracker's tests. It checks evidence separately from an **explicit** caller decision to decode the known fixture as windows-1250:

```console
$ ./gradlew -q \
    -I docs/analysis/examples/charset-evidence.init.gradle \
    :kernel-analysis-text:docsRunCharsetExample
ASCII ambiguous=true best=<none>
Legacy UTF-8-active=false best=WINDOWS_1250
Strict UTF-8 admission=rejected
Caller-selected decode matches source=true
```

This output was observed on the current checkout. The sample fails if strict UTF-8 unexpectedly accepts the legacy bytes. It prints no source text. `WINDOWS_1250` is the tracker's best candidate **for this fixture**; the subsequent decoder choice is a deliberate caller policy, not an automatic instruction emitted by the tracker. To submit that text to a UTF-8-only backend route, a caller would have to encode the validated Unicode text as UTF-8 and follow the route's supported upload contract. This first sample does not upload or index anything; the following bridge verifies conversion and a separate index/reopen path.

### Convert, index, reopen, and query a synthetic legacy source

The second [Java example](examples/LegacyTextToIndexInput.java) constructs a fixed windows-1250 source containing `structured` and Czech text. It checks tracker evidence, **explicitly** selects the windows-1250 decoder because the synthetic source's encoding is known, validates a UTF-8 round trip, and writes the converted text to a new UTF-8 TSV file for the bounded `index-user-data` teaching command. It does not infer a production charset policy from the candidate score.

Run from the repository root with a fresh example index:

```console
$ mkdir -p build
$ demo_root="$(mktemp -d build/docs-legacy-XXXXXX)"
$ ./gradlew -q \
    -I docs/analysis/examples/charset-evidence.init.gradle \
    :kernel-analysis-text:docsRunLegacyBridge \
    --args="../$demo_root/input.tsv"
legacy-utf8-active=false
evidence-best=WINDOWS_1250
selected-decoder=WINDOWS_1250
utf8-roundtrip=true
guidance-records=1
$ ./gradlew -q :guidance-examples:run \
    --args="index-user-data --index ../$demo_root/index --input ../$demo_root/input.tsv"
index-user-data: first-open-added-documents=1
index-user-data: reopen-generation=1
index-user-data: query-term=structured
index-user-data: exact-hits=1
index-user-data: result-count=1
```

The displayed `index-user-data` lines are the relevant subset of the observed output. The bridge writes the converted Unicode text as UTF-8; the teaching command loads it into a public `DocumentInput`, publishes an index, closes it, reopens it, and finds the ASCII term `structured` from the converted source. This verifies byte conversion and persistence for this synthetic path. It does **not** exercise the backend HTTP upload route or prove that a Czech diacritic-bearing query has an analyzer-compatible match. Those require separate route and analyzer evidence.

## What the actual entry points do

The library tracker is **not** automatically attached to every ingest path. The current backend `DocumentSourceStreamingWriter` accepts lightweight `text/plain`, Markdown, and HTML media types only with no parameters or a single `charset=utf-8` parameter. Its lightweight byte-to-text step uses a UTF-8 decoder configured with `CodingErrorAction.REPORT` for malformed and unmappable input. A windows-1250 document that the tracker could identify does not thereby become valid `text/plain` input for this route. The local indexer's direct-directory mode is also narrower than the general library: it reads supported `text/plain` files as UTF-8 before indexing and offers only its documented direct analyzers. Sending a different charset requires an explicit supported conversion or another deliberately configured integration path.

The standalone HTML markup extractor has a different byte-input contract. It tracks candidate evidence, considers UTF-8 BOM, an external hint, and a declared charset, and may re-decode under its configured conflict policy. Its default config prefers a declaration and permits bounded degraded handling; `strictDefaults()` selects fail-closed malformed-input handling. An HTML extractor result must therefore be interpreted under **its own** configuration. A backend route that first applies strict UTF-8 admission does not inherit every standalone HTML charset-restart behavior merely because both components exist in the repository. The detailed HTML field and conflict examples belong in the next extraction chapter.

| Boundary | Charset decision | Malformed-byte consequence |
| --- | --- | --- |
| `TextCharsetCandidateTracker` | Reports viable candidates and scores; selects no route policy. | Diagnostic and candidate elimination, potentially no active candidate. |
| Standalone `HtmlMarkupExtractor` byte input | BOM, hint, declaration, configured conflict policy and candidate evidence. | Strict failure or bounded degraded decode according to HTML config. |
| Backend lightweight raw-source writer | UTF-8 admission for accepted lightweight media types. | Strict UTF-8 decode failure; no automatic legacy-charset fallback. |
| Local indexer direct `text/plain` | UTF-8 read before the direct analyzer. | Invalid UTF-8 prevents a successful direct read/index operation. |

## Cost and capacity

Let \(B\) be observed bytes and \(C\le64\) configured candidates. Tracker setup builds a single-byte table of up to \(256C\) entries. Updating candidates costs \(O(BC)\) scalar work in the current implementation, with no allocation per byte. Tracker state is \(O(C+D)\), where \(D\) is the configured retained-diagnostic limit; the default is 32 and the API maximum is 1,024. Creating a snapshot ranks candidates using a bounded quadratic selection, costing \(O(C^2+D)\) work while retaining \(O(C+D)\) result state. Repeated snapshots after every byte would add avoidable work; take them at meaningful producer checkpoints and at finalization. These bounds describe the tracker, not the parser, source buffering, charset decoder, analyzer, or index writer. The array-backed integration fragment retains \(O(B)\) source bytes and a decoded string; a streaming producer can make a different ownership choice.

**Implementation trail:** `TextCharsetCandidateTracker`, `TextCharsetDetectionProfile`, `TextCharsetDetectionSnapshot`, `TextCharsetCandidateTrackerTest`, `HtmlMarkupExtractor`, `HtmlMarkupExtractionConfig`, `DocumentSourceStreamingWriter`, and `LocalIndexerCli`. The test cases support the listed byte outcomes; the integration fragment's byte source and policy branch must be implemented by the embedding application.
