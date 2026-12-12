# Ranking, top-K, and a cost model

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Define the evidence and the population

For one field and one manifest snapshot, let \(N\) be the number of **physical** documents in the field statistics view, \(df_t\) the physical document frequency of term \(t\), \(f_{t,d}>0\) its occurrence count in document \(d\), \(L_d>0\) the field length in that document, and \(\overline L>0\) the physical-population average field length. The ranked-search statistics sum compatible barrel-local physical evidence; deletes do **not** immediately recompute \(N\), \(df_t\), or \(\overline L\). Query execution still filters every hit through the snapshot's `liveDocs`. A barrel-local posting count is not automatically a snapshot-wide \(df_t\). The executor prepares term and field contexts from required evidence; a missing required length/statistics view fails the relevant scoring path rather than silently fabricating a score.

For the implemented TF-IDF model, the term contribution is

\[
\operatorname{score}_{\mathrm{TF\text{-}IDF}}(t,d)
=\bigl(1+\ln f_{t,d}\bigr)\ln\!\left(\frac{N}{df_t}\right).
\tag{1}
\]

The logarithms are natural. This is the code's formula, not a claim that every definition called “TF-IDF” has the same smoothing, normalization, or aggregation. The term's document field length is not used by this scalar formula. A zero or negative occurrence count is invalid input; a term absent from the field is not scored as if \(df_t=0\).

For the implemented BM25 option, with parameters \(k_1\) and \(b\) from `ScoringOptions`, first define the document-length factor and the term's inverse document frequency:

\[
K_d=k_1\left(1-b+b\frac{L_d}{\overline L}\right),
\qquad
\operatorname{IDF}_{\mathrm{BM25}}(t)
=\ln\!\left(\frac{N-df_t+0.5}{df_t+0.5}\right).
\]

The per-term score is then

\[
\operatorname{score}_{\mathrm{BM25}}(t,d)
=\operatorname{IDF}_{\mathrm{BM25}}(t)
\frac{f_{t,d}(k_1+1)}{f_{t,d}+K_d}.
\tag{2}
\]

The code precomputes the invariant factors \(k_1+1\), \(k_1(1-b)\), and \(k_1b/\overline L\) for a prepared term scorer. It then uses the document's frequency and length in the denominator. This IDF may be negative for a very common term; documentation and tests must not assume nonnegative scores. BM25 needs positive field length and a valid average. `BOOLEAN_FILTER` is a separate filter model, not an alternative BM25 normalization.

The default BM25 parameters are \(k_1=1.2\) and \(b=0.75\). The implemented inverse document frequency uses the displayed logarithm directly: it is neither clamped to zero nor replaced by `log1p`. The optional TF-IDF formula is unnormalized. BM25F, cosine normalization, and Java Vector API scoring are separate future choices, not implicit variants of these formulas.

### A worked scalar example

Take one physical field population with \(N=100\), \(df_t=10\), \(f_{t,d}=3\), \(L_d=120\), and \(\overline L=100\). Equations (1) and (2) give:

\[
\operatorname{score}_{\mathrm{TF\text{-}IDF}}
=(1+\ln 3)\ln 10\approx4.8322,
\]

\[
\operatorname{IDF}_{\mathrm{BM25}}
=\ln(90.5/10.5)\approx2.1540.
\]

\[
K_d=1.2(0.25+0.75\cdot1.2)=1.38,
\qquad
\operatorname{score}_{\mathrm{BM25}}
=2.1540\frac{3(2.2)}{3+1.38}\approx3.2457.
\]

These are explanatory calculations, not a measured query output. If some documents are merely marked deleted, the physical \(N\), \(df_t\), and average remain the same for this generation while deleted hits are excluded. After an evidence-preserving replacement, statistics are recomputed from emitted live documents; scores and ordering may change even if the visible document set and query are unchanged. This is a material consequence of [dynamization](dynamization-strategies.md), not a violation of result-set preservation.

### From two terms to a ranked result window

Consider an **illustrative** ten-document physical field population with \(df_a=2\) and \(df_b=8\), and a scored query `a || b` under TF-IDF. The table shows three matching, live documents. Five further live documents contain only `b` once each, so each scores \(\ln1.25\approx0.2231\); the remaining two contain neither term. This completes the stated population and document frequencies. The displayed contributions use Equation (1), and an OR scores only branches that actually match the document. In the actual query-string grammar, `||` is disjunction; spelling out the English word `OR` would search for that word.

| Document | \(f_{a,d}\) | \(f_{b,d}\) | Contribution from `a` | Contribution from `b` | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| \(d_1\) | 2 | 1 | \((1+\ln2)\ln5\approx2.7250\) | \(\ln1.25\approx0.2231\) | \(2.9482\) |
| \(d_2\) | 1 | 4 | \(\ln5\approx1.6094\) | \((1+\ln4)\ln1.25\approx0.5325\) | \(2.1419\) |
| \(d_3\) | 0 | 4 | absent | \(\approx0.5325\) | \(0.5325\) |

The first three ranks of the complete illustrative corpus are \(d_1,d_2,d_3\). For `a && b`, \(d_3\) is rejected by the predicate before ranking even though its `b` contribution exists. For `a -b`, no document in this corpus matches; the implicit AND joins the positive term and prohibited clause, and the prohibited branch contributes neither a positive match nor a score. A duplicate logical term in a supported Boolean tree can affect logical score multiplicity; the executor shares its physical cursor where possible and restores logical operand order for accumulation rather than assuming that a repeated spelling is a new posting list.

For a one-based request starting at rank 2 and returning at most one hit, the scorer must still retain enough candidates to identify the **second-best** hit. In this example a top-2 heap retains \(d_1,d_2\), final ordering discards rank 1 for the requested window, and the caller receives \(d_2\). The collector has been offered **eight** accepted scored hits, retains two physical coordinates, and materializes one returned result. The number of returned result objects therefore cannot be used as the number of matches or the number of scored candidates.

```mermaid
flowchart LR
  P["Posting union<br/>candidate IDs"] --> L["liveDocs and query predicate"]
  L --> S["term contributions<br/>sum matching branches"]
  S --> H["top-2 primitive heap<br/>physical coordinates"]
  H --> W["rank-2 window<br/>one selected hit"]
  W --> M["materialize key and metadata<br/>while snapshot is pinned"]
```

*Figure 1 — Candidate enumeration, scoring, heap retention, window slicing, and materialization have different counts and ownership.* A zero-retention collector can still count accepted offers; a `NaN` score is dropped and counted separately. The heap orders equal scores by manifest barrel order, barrel ID, barrel generation, then local document ID; these physical tie-breaks make this collector deterministic. Other search paths may order ties differently.

```mermaid
flowchart LR
    M[Manifest-pinned field and term statistics] --> P[Prepare scorer once per term/context]
    P --> C[Decode live posting batches]
    C --> S[Compute scalar or batch scores]
    S --> K[Bounded top-K retention]
    K --> R[Detach ordered results]
```

*Figure 2 — The preparation boundary keeps statistics, options, and dispatch outside the per-hit loop.* The diagram omits Boolean combination and positional verification; those can increase candidate work before a score is offered.

## Why batch scoring matters

The public scoring contracts include `ScoreBatch` and `TopKCollector.offerBatch`. A scorer can consume primitive frequency and length arrays and write a primitive score array, avoiding one heap object per posting. The current prepared scorer has a scalar fallback and a batch loop; a vector-friendly interface is an optimization boundary, not a promise that a Java Vector API implementation is active for every runtime or query. Result objects are materialized only for retained hits. Plugin resolution belongs to setup/control plane, never a registry lookup inside the posting/scoring hot loop.

If \(C\) candidate postings are visited, plain scalar scoring requires \(O(C)\) arithmetic and input reads; batching changes constants and allocation, not that asymptotic bound. A bounded top-\(k\) collector needs at most \(O(k)\) retained hit state (plus reusable batch and query workspaces). The `ScoreAwareTopNCollector` uses parallel primitive arrays organized as a **worst-hit-at-root heap**. Each accepted offer takes \(O(\log k)\) comparisons after the heap fills; over \(C\) offered candidates this gives \(O(C\log k)\) time and \(O(k)\) retained coordinates. Final extraction takes \(O(k\log k)\). `NaN` scores are dropped and counted; finite negative and zero scores are valid; infinities are counted separately. Equal scores prefer lower manifest barrel order, then lower barrel ID, barrel generation, and local document ID. Materialization of keys and metadata occurs after selection while the corresponding snapshot remains pinned. Other execution paths have their own collectors, so this exact tie tuple is not a universal promise for every API.

The full query has additional work: \(B\) active-barrel dispatches, dictionary lookups, \(P(q)\) posting decodes, \(V(q)\) positions examined, and output of at most \(k\) retained hits. A useful accounting expression is

\[
T(q)=T_{\mathrm{snapshot}}+T_{\mathrm{dispatch}}(B)
+T_{\mathrm{dictionary}}+T_{\mathrm{decode}}(P(q))
+T_{\mathrm{verify}}(V(q))+T_{\mathrm{score}}(C)+T_{\mathrm{collect}}(C,k).
\tag{3}
\]

Equation (3) is a decomposition, not an implementation-wide closed-form worst-case bound. For an exact rare term, dictionary and dispatch overhead may dominate. For a common term, decode, scoring, and collection dominate. For a phrase with many false candidates, positional verification can dominate. Cold storage can change the I/O term by orders of magnitude without changing the CPU asymptotics. Therefore report candidate counts, decoded bytes, position values, pages read, allocations, and tail latency alongside wall-clock time.

## SIMD readiness and Java Vector API adoption

The current Java 25 build uses **no explicit Java Vector API scoring module**. The [JDK 25 Vector API module](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.incubator.vector/module-summary.html) is named `jdk.incubator.vector`; it is still an incubating, non-finalized API. Keeping it out of the mandatory production dependency path avoids making an evolving API a prerequisite for a reusable library or a deployment in a regulated environment. This is a dependency and qualification decision, **not** evidence that the present implementation is slow. The JVM may optimize ordinary scalar loops, including possible machine-level vector instructions, but the project does not claim or depend on a particular JIT outcome.

The implemented scoring preparation separates term and field statistics from per-hit work. `PreparedTermScorer.scoreBatch` accepts primitive frequency and field-length arrays and writes a primitive score array; its current BM25 and TF-IDF batch methods loop over scalar score calls. Some query executors also invoke the scalar scorer per candidate. Thus **batch-capable contracts and buffers exist**, while an explicit Vector API scoring implementation and a measured speedup do not. The public `CpuProfile.vectorEnabled` value is a control-plane assumption; it does not activate a Vector API scorer in the current repository. The scalar path is the current portable reference and must remain a correctness fallback if an optional vector path is added.

```mermaid
flowchart LR
    G["Validated G5 lanes<br/>doc IDs · counts · positions"] --> D["Decode required evidence<br/>and fill primitive buffers"]
    D --> S["Current scalar scoring<br/>BM25 or TF-IDF"]
    D -. optional future path .-> V["Vector API scoring<br/>after stabilization and qualification"]
    S --> K["Same score and top-K contracts"]
    V -. equivalent output .-> K
    classDef current fill:#e7f2fa,stroke:#3677a3,color:#183d59
    classDef future fill:#f4edfb,stroke:#9373b5,color:#51386f
    class G,D,S,K current
    class V future
```

*Figure 3 — A possible implementation boundary.* The dashed path is **not implemented**. Vectorizing calculations over already decoded primitive values could preserve the existing G5 bytes. A new persisted codec would instead require an explicit format and compatibility decision.

G5's separate document, occurrence-count, and position lanes make selective access and primitive batch construction possible. Contiguous-ID and bitmap operations are candidates for word- or vector-oriented processing. The [G5 codec reference](g5-file-format.md#the-three-g5-document-id-codecs) defines Pack7's variable-length bytes and lane validation.

For example, suppose a decoder sees `DOC [3 bytes left] | FREQ [5 bytes] | POS [8 or more bytes]`. A 16-byte load from the current offset fits in the page buffer, but only its first three bytes belong to the document-ID lane. The decoder must enforce that three-byte limit when recognizing Pack7 values and reconstructing document IDs.

Scanning or decoding compressed Pack7 bytes with vectors is one possible optimization. Vector scoring over already decoded primitive arrays is a separate choice and leaves the stored bytes unchanged. Both need measurements on representative batch sizes and query workloads.

An optional Vector API path should be considered only after the API is finalized for the supported Java baseline **and** representative benchmarks show a benefit. Qualification must compare it with the scalar reference for valid and malformed evidence, supported CPU/JDK combinations, BM25 and TF-IDF edge cases, accumulation order, score classification, and ranking ties. Measure throughput, p95/p99 latency, allocation, CPU use, and fallback behavior across sparse and dense terms, short and long batches, and phrase-heavy and ranked workloads. SIMD changes constant factors; it does not remove posting traversal, position verification, or the \(O(C\log k)\) top-\(k\) cost.

## Measure responsibly

When comparing settings, use the same query shapes, corpus, and runtime for both configurations. Separate exact search, positional verification, and ranked collection because a setting can affect one phase more than another. The [configuration and capacity guide](performance-methodology.md) explains how to account for storage bytes, allocation, retained memory, and query work.

**Implementation trail:** `PreparedTermScorer`, `PreparedVirtualScorer`, `ScoringOptions`, `ScoreBatch`, `TopKCollector`, field-statistics evidence types, and query-execution tests. Equations (1) and (2) describe the current scalar code; callers should confirm their chosen query path's combination and tie-order semantics in the public API.
