# Dynamization: maintaining a searchable barrel collection

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Why a dynamic index needs more than an inverted file

An inverted file maps a term to occurrences in documents. A single immutable inverted file is simple to search but expensive to replace after every insertion. The *barrel* is EGOTHOR's physical index unit: a published barrel contains a self-consistent set of postings and associated local evidence. A *tanker* presents a collection of active barrels as one searchable index. New documents can be indexed into new barrels while older published barrels remain immutable. A query visits the active barrels and combines their results.

Deletion creates a second problem. A posting can remain physically present after its document is no longer visible. Every query path must check the barrel's `liveDocs` state before returning a hit. Eventually a replacement barrel can be built from live evidence, eliminating obsolete postings. Thus dynamization balances three costs: adding small barrels, searching more barrels, and rewriting data to remove fragmentation or deleted evidence.

```mermaid
flowchart TB
    A[Document additions] --> N[Build new immutable barrel]
    D[Delete or update] --> L[Publish changed liveDocs]
    N --> M[Publish primary manifest generation]
    L --> M
    M --> Q[Readers pin one generation]
    M --> P[Maintenance policy observes metrics]
    P --> R[Plan and validate replacement]
    R --> W[Write replacement barrel]
    W --> C[Publish replacement manifest]
    C --> X[Later safe cleanup]
```

*Figure 1 — Publication and maintenance.* The manifest determines which barrels are active. A reader uses one pinned generation; maintenance creates new evidence and publishes a replacement generation. Cleanup of no-longer-referenced files is a later storage operation, not the logical commit. The diagram omits crash-recovery details and query scoring.

For example, a reader pinned to generation `g1` still sees a document that was live in that generation. A deletion publishes `g2`, which marks the document deleted for new readers while its posting bytes remain in the original barrel. Later maintenance may publish `g3` with a replacement barrel that omits those postings. The old files become eligible for cleanup once they are no longer referenced and their readers have released them.

The [operational strategy guide](dynamization-strategies.md) lists the available planning families, transaction planners, and maintenance triggers.

## A model for reasoning about cost

Let \(B\) be the number of active barrels. For barrel \(b\), let \(M_b\) be its number of assigned local document IDs, \(L_b\) its live-document count, \(D_b=M_b-L_b\) its deleted-document count, and \(S_b\) its physical bytes. Define the live fraction \(\rho_b=L_b/M_b\) when \(M_b>0\). For a query \(q\), let \(p_b(q)\) be the number of posting entries its execution actually examines, \(T_b(q)\) the time spent in barrel \(b\), and \(k\) the requested result count. These quantities depend on the query and layout; \(M_b\) alone does not determine \(T_b(q)\).

A sequential fan-out has the accounting identity

\[
T_{\mathrm{seq}}(q)=T_{\mathrm{dispatch}}(B,q)+\sum_{b=1}^{B}T_b(q)+T_{\mathrm{combine}}(B,k,q).
\]

The equation separates costs rather than asserting a universal asymptotic bound. Exact term lookup uses a deterministic term identity and each barrel's numeric `FieldTermKey` directory; it does not require the global dictionary lookup assumed by some older inverted-file models. Posting traversal, `liveDocs` checks, scoring, and result combination still cost work. If each barrel returns at most \(k\) sorted candidates, a straightforward heap-based merge has an upper bound \(O(Bk\log B)\) time and \(O(B)\) heap state; a particular query executor may use another algorithm or may visit fewer candidates. Producing the final \(k\) hits is not generally constant time.

With unlimited independent workers, no contention, and a final combination step, the critical path is at least

\[
T_{\mathrm{parallel}}(q)\;\ge\;\max_{1\le b\le B}T_b(q)+T_{\mathrm{combine}}(B,k,q).
\]

Real execution also pays scheduling, memory-bandwidth, page-cache, and I/O contention costs. This lower bound does not promise a parallel speedup. More barrels can improve write responsiveness while increasing per-query dispatch and merge work.

### What deleted documents cost

A deletion can change visibility without immediately rewriting all posting payloads. For a postings iterator that examines \(p_b(q)\) entries, checking liveness adds work proportional to the entries examined: \(O(p_b(q))\) checks in the direct model. The number of discarded entries can range from zero to \(p_b(q)\), even at a fixed \(\rho_b\); frequent query terms can be concentrated in deleted documents. The global deletion ratio is therefore a useful maintenance signal, not a sufficient predictor of latency. Rebuilding one barrel with only live documents may reduce its postings and improve locality, at the price of reading source evidence and writing a replacement.

If a replacement consumes input bytes \(S_{\mathrm{in}}\) and writes \(S_{\mathrm{out}}\), the necessary sequential data movement is \(\Omega(S_{\mathrm{in}}+S_{\mathrm{out}})\) bytes for a full read-and-rewrite implementation. CPU and temporary memory depend on the posting layout, codecs, term evidence, and executor. The number of live documents is not a substitute for byte-level I/O accounting.

## A historical geometric strategy, and its limits

Galambos's earlier dynamization model organizes barrels by size classes. An occupied slot \(i\) obeys the historical live-count rule

\[
2^{i-3}<L_i\le 2^i.
\]

The lower threshold motivates repair after deletions: a barrel with too few live documents for its slot is rewritten or merged. An insertion can carry through occupied slots, as in a geometric merge scheme. The paper describes marking obsolete documents, repairing underfilled slots, merging new content, and committing the replacement slot array. This is a useful teaching construction because it exposes how a size invariant trades rewrite work against the number of searchable components. It is **not** an invariant of every EGOTHOR v4 barrel or maintenance policy. The v4 architecture treats fill and deletion ratios as strategy inputs, not kernel law.

For an idealized \(a\)-ary level scheme, assume each level contains at most \(a-1\) components, level capacities grow by factor \(a>1\), every merge rewrites all input bytes once, and inserted data has comparable byte density. With \(N\) inserted units, the number of levels is \(O(\log_a N)\). A unit can be rewritten at most once per level, giving \(O(\log_a N)\) *amortized rewrite participations per inserted unit* and \(O(N\log_a N)\) total rewritten units over the insertion sequence. This is a model-derived bound, not a bound for arbitrary v4 workloads: updates, deletion-triggered compaction, variable-sized documents, compatibility partitions, and bounded maintenance can change it.

The earlier article also gives tanker-size and query-time theorems under its own slot and search-cost assumptions. They should not be read as v4 throughput guarantees. In particular, result combination, scheduling, and term lookup have different implementations and costs. Its simulation figures are historical research evidence, not current product benchmarks.

## What the v4 resident implementation actually does

The resident kernel exposes immutable published barrels, manifest generations, pinned reader snapshots, query fan-out, `liveDocs` filtering, and delete-plus-add update semantics. Its internal dynamization planner reads a manifest state and proposes replacement work; it does not mutate published barrels in place. The implementation contains several read-only planning families, including a bounded `GALAMBOS1998` variant, plus a small candidate heuristic that can prefer a high-deletion barrel for compaction or select merge candidates under barrel pressure. These classes are internal implementation facilities, not a public strategy API or a promise that every named plan will run automatically.

Automatic lifecycle maintenance is opt-in in the current resident implementation. When enabled for a qualifying mutation, a bounded synchronous maintenance pass can publish one additional generation after the primary mutation generation. A replacement must validate its base generation and source evidence before publication. In persistent mode, the durable manifest publication determines the visible barrel set; old generation data remains available to pinned readers until it can be safely reclaimed. A policy can decline to reorganize, so an effective mutation does not imply immediate compaction.

| Question | Historical model | EGOTHOR v4 contract or implementation |
| --- | --- | --- |
| How are components selected? | Power-of-two slots with an eighth-full lower bound. | Strategy-neutral barrel metrics; bounded internal planners select candidates. No universal size-class invariant. |
| How does a query find a term? | Dictionary lookup followed by inverted-list access. | Deterministic term identity and numeric per-barrel exact lookup; optional lexicons serve enumeration features. |
| What happens on delete? | Mark the document and repair an underfilled slot. | Publish changed `liveDocs`; maintenance may later rebuild or merge. Every query path filters non-live documents. |
| What commits a replacement? | Swap the tanker's component array. | Publish a new manifest generation; readers pin a generation. Physical cleanup is separate. |
| Is parallel speedup guaranteed? | An idealized multi-thread bound is discussed. | No product-wide bound or speedup claim without a measured workload and executor configuration. |

## Correctness argument for replacement publication

A replacement operation must preserve the observable live set. Let \(U\) be the union of live documents in the selected source barrels and \(R\) the live documents represented by their replacement. The required semantic condition is \(R=U\), with each retained physical document represented once in the new active set and with postings for non-live sources excluded. The plan must also retain all unselected active barrels. Before publication, a reader pinned to generation \(g\) sees the old set; after publication, a new reader sees generation \(g+1\). Neither reader may observe a partially rewritten barrel. This argument depends on validation and atomic visibility at the manifest boundary; it does not imply that physical files are deleted at publication time.

For updates, delete-plus-add changes the live set and the replacement document together at the transaction boundary. A reader must not combine the old document's visibility from one generation with the new document's postings from another. The same pinned-generation rule is essential for search results, metadata materialization, and maintenance.

## Compare dynamization policies

Use at least four workload dimensions: arrival rate and document-size distribution; delete/update fraction; query term frequency and top-\(k\); and memory/page-cache budget. Report \(B\), \(\rho_b\), bytes rewritten per ingested byte, query postings examined, query latency distribution, maintenance latency, and retained generations. A dry-run planner can compare candidate plans, but its estimated costs are not measured runtime evidence. Compare policies under the same corpus and query trace, include warm/cold cache cases, and state whether maintenance time is charged to writes.

**Evidence boundary.** The conceptual size-class derivation comes from Galambos's older dynamization manuscript. Current-behavior claims above were checked against `ResidentTankerKernel`, `ResidentMinimalDynamizationStrategy`, `ResidentDynamizationCandidateSet`, `ResidentReadOnlyDynamizationPlanner`, the bounded Galambos planner, and the v4 architecture invariants.

**Further reading:** K. Mehlhorn and M. H. Overmars, “Optimal Dynamization of Decomposable Searching Problems,” *Information Processing Letters* 12 (1981), 93–98; L. Galambos, “Dynamization in IR Systems,” *Intelligent Information Processing and Web Mining*, IIPWM 2004. The first provides the general decomposable-searching context; the second describes the historical barrel-size construction, whose assumptions must be kept separate from v4 behavior.
