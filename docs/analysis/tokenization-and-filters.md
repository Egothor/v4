# Plain-text tokenization and filter execution

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## Compile once, process many values

`AnalyzerProfileDescriptor` is immutable configuration. `CompiledAnalyzerPlan.compile` resolves one `PLAIN_TEXT` tokenizer and a descriptor-ordered chain drawn from `LOWERCASE`, `STOPLIST`, and at most one `RADIXOR_STEM` filter. It checks component behavior version `1`, the required tokenizer options, the root Unicode policy `STABLE_ROOT_UNICODE`, and weight policy `PRESERVE_DECLARED_WEIGHTS`. It loads and fingerprints stoplist resources and resolves immutable Radixor model state **at compile time**. Unsupported tokenizer/filter kinds or options fail before token emission. The plan is immutable and thread-safe; a caller-created `AnalyzerWorkspace` is reusable but mutable and must not be shared concurrently. `WeightedTokenSink` receives workspace-owned byte slices valid only until the next token or return; a retaining sink must copy them during its callback.

```mermaid
sequenceDiagram
    participant Config as Descriptor and resources
    participant Plan as Compiled plan
    participant Work as Caller-owned workspace
    participant Sink as Weighted token sink
    Config->>Plan: compile and validate behavior + fingerprints
    Plan-->>Work: newWorkspace()
    Work->>Plan: analyzeToSink(field, UTF-8 slice, weight)
    Plan->>Plan: tokenize and apply ordered filters
    Plan-->>Sink: field, analyzer ID, bytes, position, weight
    Plan-->>Work: consumed source-position count
```

*Figure 1 — Setup and hot path have different ownership.* Registry lookup, stoplist loading and descriptor option parsing occur during compilation. Token processing uses the resolved tokenizer and filter array. A sink exception propagates; the analysis call does not promise to undo earlier sink emissions.

## Exact tokenizer behavior

The tokenizer scans the supplied **UTF-8 byte slice directly**, decoding Unicode code points and rejecting malformed, overlong, surrogate or out-of-range sequences. Letters and digits begin or extend a token; combining marks attach only to an already-open token. Apostrophes (`'` and `’`) can be retained when they occur between letters. Hyphens and several Unicode dash variants can be retained between alphanumeric characters. Underscore is either a delimiter or a token character. All other characters separate tokens. These decisions come from four required, explicit tokenizer options:

| Option | Accepted values | Effect |
| --- | --- | --- |
| `maxTokenUtf8Bytes` | Positive decimal integer. | Maximum bytes in one emitted normalized token; exceeding it fails analysis rather than truncating. |
| `apostrophePolicy` | `delimiter`, `internal_between_letters`. | Retain apostrophe only when a letter precedes and follows it. |
| `hyphenPolicy` | `delimiter`, `internal_between_alnum`. | Retain a recognized hyphen/dash only between alphanumeric code points. |
| `underscorePolicy` | `delimiter`, `token`. | Split or retain `_` in a token. |

A combining mark at the beginning of a value does not create its own token. A retained internal punctuation character becomes part of the canonical token bytes. The tokenizer's lowercase filter applies `Character.toLowerCase(int)` to code points: this is locale independent but **not** full Unicode case folding, language-specific expansion, or NFC/NFKC normalization. For example, a schema that depends on a language-specific casing rule needs a different explicitly supported analyzer path; setting a language name does not make this filter implement one. `RADIXOR_STEM` requires a preceding lowercase filter and currently rejects non-ASCII input at its adapter boundary; see [Radixor](radixor.md) for model and weighting details.

The input byte offset in a malformed-UTF-8 error locates the first rejected byte. A long valid prefix may already have emitted tokens before an invalid later byte is encountered. The caller must treat the whole field's analysis as failed and avoid publishing a partial document; a sink is not a transaction boundary.

## Positions survive filtering

The tokenizer numbers **source tokens** from zero. Each lexical token consumes one position before downstream filters decide whether to emit it. A stoplist filter discards a token without compacting the positions of later tokens. Alternatives produced by Radixor retain their source token's position and together count as one consumed source position. The `analyzeToSink` return value is the exclusive end position of the source-token stream, including discarded stopwords; a value containing only delimiters returns zero. This count lets a caller advance a base position when concatenating repeated values in a field without guessing from the last emitted token.

<div class="eg-tech-diagram" markdown="1">

![Five source tokens alpha, the, beta, and, gamma occupy positions zero through four; stoplist removal suppresses the and and while surviving tokens retain positions zero, two and four.](assets/images/stopword-position-trace.svg){ width="100%" }

</div>

*Figure 2 — Position gap preservation.* The source `alpha the beta and gamma` with the test stoplist and lowercase filter consumes five source positions and emits `alpha@0`, `beta@2`, `gamma@4`. A phrase verifier must not silently turn the gap into adjacency. The diagram is based on `CompiledAnalyzerPlanTest.stopwordRemovalPreservesPositionGapsAndMonotonicity`.

A second test demonstrates filter order. With `LOWERCASE → STOPLIST`, input `The Bank` emits only `bank` because lowercase `the` is in the basic stoplist. With `STOPLIST → LOWERCASE`, it emits `the` and `bank`: uppercase `The` did not match the lowercase stoplist before casing. Both descriptors have different full 32-byte `AnalyzerId` values even if a particular input happens to produce the same terms. Duplicate supported filters also remain descriptor-visible. Changing order, stoplist content, tokenizer punctuation policy or Radixor model changes term-space identity and requires an index compatibility/rebuild decision; query-time normalization must target the indexed field's analyzer identity.

## Stoplist construction and lookup

One classpath resource contains one stopword per line. The loader trims leading and trailing code units recognized by Java `Character.isWhitespace(char)` (which does not include every Unicode space character, such as U+00A0), ignores blank lines and lines whose first character after that trimming is `#`, rejects control characters, decodes UTF-8 strictly, sorts unique entries by unsigned byte order, and fingerprints their canonical content with SHA-256. The resource must be relative to its owning class/module; missing resources and descriptor-fingerprint mismatches fail compilation. Current hard bounds are **1,048,576 resource bytes**, **65,536 parsed entries**, and **256 UTF-8 bytes per entry**. These bounds apply to resource loading; the tokenizer's own maximum is a separate configured value.

`StoplistTable` stores canonical bytes in one arena and probes a power-of-two, open-addressed table with a target load factor of 0.60. Its hash is FNV-1a 64-bit folded to 32 bits; candidate bytes are compared after hash and length checks. For a token of length \(m\) and \(S\) stopwords, hashing costs \(\Theta(m)\). Under a non-adversarial distribution and load below 0.60, the expected number of probes is constant; a collision-heavy adversarial case can examine \(O(S)\) occupied slots and compare candidate bytes. Thus expected lookup work is \(O(m)\) under the stated distribution, while a conservative worst-case bound is \(O(m+Sm)\). The table is an analyzer implementation detail, **not** a cryptographic security boundary. Its memory is \(O(S+M)\), where \(M\) is the sum of canonical stopword byte lengths.

## End-to-end work and memory accounting

Let \(b\) be input UTF-8 bytes, \(t\) source tokens, \(f\) compiled filters, \(a_i\) the retained alternatives for token \(i\), and \(o_{ij}\) the bytes emitted for alternative \(j\) of token \(i\). The tokenizer must inspect \(\Theta(b)\) input bytes, apart from a malformed-input early exit. Invoking a simple filter chain adds up to \(O(tf)\) filter dispatches before any Radixor candidate branching. Emitting output has an unavoidable lower bound

\[
\Omega\!\left(\sum_{i=1}^{t}\sum_{j=1}^{a_i} o_{ij}\right)
\]

when a sink copies every term. The [Radixor work model](radixor.md#adapter-work-and-workspace-size) accounts for selected commands, including duplicates, separately from distinct terms and the retained original. These are separate costs from extractor parsing, term hashing, posting construction and disk publication. A practical benchmark should report source bytes, source tokens, emitted alternatives, token-length distribution, stoplist hit rate, model size, allocation rate and sink work rather than a single “tokens per second” number without its workload.

Reusable workspace capacity is tied to the configured token maximum and Radixor alternative bound, while the compiled plan retains immutable stoplist/model state. The sink may allocate or retain bytes according to its own contract. Since `maxTokenUtf8Bytes` is required to be positive but is not a universal small fixed constant, an integrator must choose a realistic bound for untrusted input. Do not equate “no per-token object allocation in the tokenizer” with constant memory for an arbitrarily large field or with zero allocation in downstream indexing.

**Implementation trail:** `CompiledAnalyzerPlan`, `PlainTextTokenizer`, `AnalyzerPipeline`, `LowercaseFilter`, `StoplistResourceLoader`, `StoplistTable`, `AnalyzerWorkspace`, and `CompiledAnalyzerPlanTest`. The analyzer identity derives from the full configuration descriptor.
