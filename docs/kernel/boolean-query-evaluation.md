# Boolean evaluation across immutable barrels

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## Why does document 8 disappear?

Consider `(A OR B) AND C AND NOT D` in one barrel, an immutable part of the index. Each term has a posting list containing the local IDs of matching documents. Here is the logical set trace for barrel 1 of the [two-barrel example](#mixed-boolean-queries-and-negative-filters).

| Step | Local IDs remaining |
| --- | --- |
| `A OR B` collects IDs from either list. | 1, 2, 4, 8 |
| `AND C` keeps only IDs also in `C`. | 2, 4, 8 |
| `AND NOT D` excludes ID 2. | 4, 8 |
| The generation's live-document check excludes deleted ID 8. | 4 |

The hit is `(barrel 1, local ID 4)`. A local ID 4 in another barrel would identify a different document. The table traces set membership. The executor can check liveness earlier, as described below.

A manifest snapshot contains \(B\) active barrels. Each barrel \(b\) has its own ascending `localDocId` domain, term directory, immutable posting evidence, and snapshot-specific `liveDocs` state. An exact atom binds a numeric field-term key in **each** barrel; no operation intersects `localDocId` values from different barrels. The final result identifies both the barrel and its local document coordinate until later materialization.

```mermaid
flowchart TD
    Q[Parsed and bound query] --> S[Pinned manifest snapshot]
    S --> B1[Barrel 1: bind terms, choose candidate streams]
    S --> B2[Barrel 2: bind terms, choose candidate streams]
    B1 --> F1[Local Boolean and positional verification]
    B2 --> F2[Local Boolean and positional verification]
    F1 --> L[Snapshot liveDocs filter]
    F2 --> L
    L --> C[Ordered page or bounded score collector]
    C --> M[Materialize selected identities and metadata]
```

*Figure 1 — Query execution partitions by barrel.* The diagram omits prefix enumeration, which must finish before an expanded prefix atom can bind exact term identities. Server access control is a separate product-layer decision before a protected query and at disclosure.

## The cursor contract and its physical meaning

`ExecutionPostingCursor` exposes `next()`, `advanceTo(target)`, the current local ID and frequency. `advanceTo` returns the first unskipped ID at or above `target`, never moves backward, and reports exhaustion with `NO_MORE_DOCS`. That is a **semantic** contract: a resident array cursor can binary-search an ID range, while a G5 cursor with an enabled skip directory can avoid opening pages whose last ID is below the target. A skip entry identifies where evidence may be found; it is not proof that the target belongs to the posting list. The [skip-directory chapter](skip-directory.md) explains the page navigation and its bounded number of levels.

The immutable posting list can still contain IDs deleted in a later manifest generation. The executor opens a forward `ascendingLiveDocs()` predicate for the current barrel traversal and checks it before counting or scoring a returned candidate. A physical posting frequency is also not a live document-frequency statistic. Treat the dictionary's \(df_b(t)\) as planning evidence that may overestimate live matches after deletes.

## Conjunction: align required streams

For distinct exact required terms \(t_1,\ldots,t_m\), the ranked search path uses a specialized `ExactAndCursorSet`. It checks that all terms bind to nonempty barrel-local entries, orders cursors by recorded term document frequency, and repeatedly aligns them. If a cursor lands beyond the current target, its ID becomes the new target and alignment restarts; if any cursor is exhausted, that barrel contributes no more hits. The order is a heuristic based on physical cardinality and deterministic tie handling, not a proof of minimum query cost.

```text
align(target):
    repeat:
        aligned = true
        for cursor in navigation order:
            id = cursor.advanceTo(target)
            if id == END: return END
            if id > target:
                target = id
                aligned = false
                break
    until aligned
    return target
```

The invariant at the top of each iteration is that no required cursor can return a smaller ID than its current position. When all cursors return `target`, every required posting list contains it. If a cursor jumps to \(d>\text{target}\), no ID below \(d\) can be in *all* lists, so restarting at \(d\) cannot discard a valid conjunction hit. Cursor monotonicity and a strictly increased target on each restart establish progress. The executor then applies `liveDocs` and computes the requested score. `BOOLEAN_FILTER` uses the general membership-only path rather than this scored fast path, so this is not a claim that every AND request takes identical code.

For two lists of lengths \(p_1,p_2\), sequential alignment performs \(O(p_1+p_2)\) cursor progress in the no-skip model; for \(m\) lists the analogous conservative posting-progress bound is \(O(\sum_{j=1}^{m}p_j)\), plus \(O(m\log m)\) ordering and \(O(m)\) cursor state. An `advanceTo` can jump over many postings with directory/skip work, so **decoded** postings may be lower than that bound. The cost of the jump itself and its page I/O must be counted separately. In the worst overlap pattern, a broad conjunction still visits a linear amount of evidence.

## Disjunction: a barrel-local union

`BooleanDisjunction` forms an ascending union of positive child streams. It keeps primitive packed `(docId, childOrdinal)` heads in a min-heap. All children at the minimum ID are identified as contributors; that ID is returned only once. Contributors remain parked until the consumer requests a later ID. This is important for scoring: every matching branch can contribute to one document's score in its original operand order, even though the document appears only once in the union.

For \(m\) children, \(P=\sum_j p_j\) cursor advances, and \(U\) distinct union IDs, an ordinary heap merge requires \(O(P\log m)\) heap work and \(O(m)\) heads, in addition to the costs of each underlying `advanceTo`. The implementation also has a dense-contributor path: when the number of contributors reaches `max(4, ceil(m/2))`, it refreshes all child heads for the next target and rebuilds the heap. If that path is taken \(D\) times, include \(O(Dm)\) head visits and rebuild work. Since \(D\le U\), this is bounded but should be measured on dense OR workloads; the code does not promise that the heap-only formula describes every union step. A complete OR enumeration cannot skip a valid member merely because a later AND might reject it; when nested under a restrictive AND, the lazy union's `advance(target)` can instead jump its children to the requested target.

## Mixed Boolean queries and negative filters

For `(A OR B) AND C AND NOT D`, the positive OR supplies an ascending stream, the conjunction synchronizes it with `C`, and `D` is a membership filter. There is no global complement posting list. An expression with no positive anchor, or an OR branch whose only possible evidence is a negative complement, is rejected under the supported grammar. This is a deliberate execution boundary, not a statement that Boolean algebra lacks a set complement.

The scorer for general conjunctions sorts positive operands first by estimated cardinality, then by per-candidate work, then by original operand order. It aligns positive streams using `advanceCandidate`, checks cheap document membership for required and prohibited clauses, and delays positional verification until document-level predicates pass. If several positional clauses remain, it orders their verification by estimated cost. A failed positional record or exhausted verification budget returns a closed failure status rather than silently treating a document-level AND as a phrase match.

| Barrel | `A` | `B` | `C` | `D` | Live IDs | Visible result |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 1, 4, 8 | 2, 4 | 2, 4, 8 | 2 | 1, 2, 4 | `(1, 4)` |
| 2 | 1, 3 | 2 | 1, 2 | empty | 1, 2, 3 | `(2, 1)`, `(2, 2)` |

*Worked trace — `(A OR B) AND C AND NOT D`.* The [opening trace](#why-does-document-8-disappear) works through barrel 1. In barrel 2 the positive intersection leaves `{1,2}` and both remain. The ordered pairs in the final column are `(barrel, localDocId)`; local ID 1 in barrel 2 cannot be compared with local ID 1 in barrel 1 as one global address. This is a mathematical fixture for explanation, not a captured CLI output.

## Match, count, score, and materialize are distinct operations

The query-string executor visits each active barrel under one snapshot, obtains a candidate, checks `liveDocs`, verifies the Boolean/positional predicate, then either appends a requested ordered-window hit or offers a score to a bounded collector. `BOOLEAN_FILTER` does not prepare relevance statistics; matching hits have score `+0.0` and only hits in the requested window are materialized as result objects, although total matching hits are still counted. A score-aware path prepares the model once, uses primitive per-candidate state, retains bounded top hits, and materializes selected identities after ranking. Missing statistics can fail a BM25/TF-IDF request while the same set query remains valid in filter mode.

Let \(C\) be candidate IDs visited after posting navigation, \(V\) the total positional values inspected, \(m\) the number of clauses, \(K\) the number of ranks retained for the requested window, and \(B\) the number of barrels. A useful phase decomposition is

\[
T_{\mathrm{query}} = T_{\mathrm{bind}}(B,m) + T_{\mathrm{navigate}} + T_{\mathrm{predicate}} + T_{\mathrm{positions}} + T_{\mathrm{collect}}(C,K) + T_{\mathrm{materialize}},
\qquad T_{\mathrm{predicate}}\in O(Cm),\quad T_{\mathrm{positions}}\in O(V).
\]

The \(O(Cm)\) predicate bound is a conservative upper accounting for checking all clauses on each candidate; early rejection and aligned streams can do less. A heap-based scored collector can incur \(O(C\log K)\) accepted-offer work and \(O(K)\) retained coordinates; a membership-only ordered window avoids score preparation and top-score heap work. A deep result window can require traversing and counting many matches even if it returns few. For I/O, report term-directory probes, posting pages opened, bytes decoded, skip records consulted, position records read, and selected metadata reads separately. G5 may be eagerly decoded into resident primitive arrays on the default open path, so compact on-disk bytes do **not** imply proportionally compact heap use or that every query decodes compressed pages on demand.

The equation separates phases; it is not a measured latency prediction. A rare exact term may be dominated by per-barrel binding. A frequent OR may be dominated by union and live filtering. A phrase with many false document candidates may be dominated by \(V\). The [scoring reference](scoring-and-cost.md) gives the implemented score formulas; the [capacity guide](performance-methodology.md) shows how to account for these phases when comparing configurations.

**Implementation trail:** `ExactBooleanExecutor.executeG9`, `ExactAndCursorSet`, `BoundExactBooleanQuery.G9AndScorer/G9OrScorer`, `BooleanDisjunction`, `ExecutionPostingCursor`, `ExecutionBarrel`, `PhraseProximityVerifier`, `QueryStringExactExecutorTest`, `BooleanPhraseProximityScaffoldTest`, and the resident cursor implementations.
