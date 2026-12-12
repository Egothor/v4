# Query execution and persistent lifecycle

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## From text to a posting cursor

Suppose `bank` matches two documents in one barrel, an immutable part of the index. The posting list for the term contains both local IDs. If a reader opens an index generation that marks one of those documents as deleted, its search returns only the other document. A reader still using the earlier generation sees both.

A query term is analyzed under the field's declared analyzer identity. The kernel computes deterministic persistent term identity from analyzer identity and normalized bytes, then forms a `FieldTermKey` with the field ID. An exact lookup uses each barrel's numeric posting dictionary. The term's original spelling is not required as a global term-ordinal lookup key. Prefix expansion is different: it needs enumeration and therefore may use barrel-local lexicons and their I/O. Phrase and proximity queries require authoritative position evidence on a positional field. The system must not silently treat an unsupported positional path as an exact-term success.

```mermaid
flowchart TB
    Q[Query string or structured request] --> S[Pin manifest generation]
    S --> A[Parse and bind string if supplied]
    A --> F[Fan out to active barrels]
    F --> D[Numeric term directory lookup]
    D --> P[Decode owned posting slices]
    P --> L[Filter through liveDocs]
    L --> V[Verify positions if required]
    V --> R[Score and combine bounded results]
    R --> H[Detached result with logical identity]
```

*Figure 1 — A logical query path.* Actual Boolean, prefix, phrase, and scoring paths differ; the diagram shows the common safety boundaries. The resident facade pins the manifest before string parsing and binding; the structured path skips those stages. `liveDocs` precedes returning a hit. The diagram omits server authorization, which belongs above the library.

## The two public search entrances

The resident facade exposes two related entrances with different binding responsibilities. Both use a pinned snapshot and return detached `SearchResult` values, but they are not interchangeable syntactic front ends.

| Entrance | Input already decided by caller | Execution and rejection boundary |
| --- | --- | --- |
| `search(SearchRequest)` | A structured `Query`, `SearchWindow`, and `SearchOptions`. An exact root already contains a numeric `FieldTermKey`; a direct `PrefixQuery` contains a normalized prefix. | The direct resident path supports exact roots, prefix roots, and the unambiguous single trailing-wildcard form translated to prefix. Other direct roots, including Boolean roots, are not promised by this method and fail with `UnsupportedQueryException`. Prefix expansion and posting traversal use the same snapshot. |
| `search(String, SearchOptions)` | A query string and parse, expansion, scoring, diagnostics, and one-based window options. | The parser produces syntax, the binder resolves fields and analyzer normalization, and the query executor handles its supported exact/Boolean/prefix/phrase/proximity subset. An accepted parse can still fail binding or execution; pure-negative and unsupported query shapes fail closed. |
| `search(String, int, SearchOptions)` | A string with a first-window hit count. | This convenience overload replaces the options' window with `SearchWindow.first(topK)` before invoking the string path. Use the `SearchOptions` overload for a later window. |

The structured exact request is useful when the application has already selected a field and computed its term identity. The string path is useful when the caller needs field-name binding and grammar. In both paths, a `SearchResult` contains an immutable returned hit list, a total-hit relation, and diagnostics. The direct facade currently reports exact total hits for executed posting paths; an explicitly degraded prefix path can still have **incomplete full-snapshot recall**, which diagnostics must disclose. A count being exact for the work actually executed does not prove that omitted barrels were searched. The query-string path materializes document keys or metadata only **after** ranked selection, while its internal collector works with physical coordinates and scores.

Let \(B\) be active barrels, \(P(q)\) postings visited for query \(q\), \(V(q)\) positional values checked, and \(k\) requested hits. The work is at least \(\Omega(P(q)+V(q))\) for a traversal that actually reads those values; dispatch and result combination add costs dependent on \(B\) and \(k\). A universal `O(log N)` search bound would be misleading because term frequency and query structure dominate. Working memory is controlled by cursors, bounded windows, and top-\(k\) collectors rather than necessarily materializing every hit. Compare measured paths under identical analysis and scoring options.

## Snapshot consistency

A published barrel is immutable. A manifest generation names the active barrel set and associated live state. Readers pin a generation, so a query and its materialization use consistent evidence while a writer prepares a new generation. The writer validates its base generation and publishes a new manifest only after required files are ready. Storage cleanup follows publication and reader safety; cleanup is not the logical commit. This distinction matters after a crash: a new process opens the published generation, not whichever temporary file happens to be present in a directory.

`ResidentTankerKernel.search(...)` acquires a transient reader snapshot in a try-with-resources block and closes it before returning. A caller that needs a longer consistent read can call `acquireReaderSnapshot()` and follow its ownership contract. State replacement retires the old manifest state; a pinned reader holds the resources needed for its observed generation. The returned `SearchResult` owns no cursor or snapshot lease, so its immutable hits can be inspected after the transient snapshot closes. A later request can observe a different generation and different live-document state; two separate `search(...)` calls are not automatically one transaction.

Delete is query-style fan-out over active barrels and changes live/deleted state. Update is delete plus add. Every query path must filter through `liveDocs`; merely omitting a result at the final display layer would be insufficient because scoring, counts, or metadata could already leak stale evidence. A replacement barrel can remap surviving source-local IDs; logical document keys remain the application's correlation mechanism, not a central physical routing map.

## Correctness conditions for positional queries

For a phrase with analyzed terms \(t_1,\ldots,t_m\) and relative offsets \(o_1,\ldots,o_m\), a candidate document matches only when there exists a base position \(p\) such that each term has an occurrence at \(p+o_i\). Stopword gaps are represented in offsets and cannot simply be compressed away. Ordered proximity imposes an order and bound on selected positions. The executor first identifies candidate documents by posting evidence, then opens the necessary position records and verifies the relation. Missing or corrupt authoritative positions must fail safely; an AND of document-level term matches is not a phrase match.

For one candidate document, a merge-style comparison of sorted position streams can be linear in the total positions examined, \(O(\sum_i v_i)\), with reusable bounded windows. In adversarial cases, many document-level candidates pass the term filter but fail positional verification late. A query benchmark must therefore report both candidate counts and position values read.

### A position-level trace

Suppose binding retains terms `red` and `fox` at relative offsets \((0,2)\), as can happen when an intervening query token is removed but its position gap is preserved. These are **bound offsets** in an illustrative query, not an assertion about every analyzer's stopword policy. For one document, let the stored positions be `red = [5, 12]` and `fox = [7, 13]`.

| Base proposed by `red` | Required `fox` position | Present? | Phrase result |
| ---: | ---: | --- | --- |
| 5 | 7 | Yes | One occurrence. |
| 12 | 14 | No; `fox` is at 13 | No occurrence at this base. |

The document-level intersection alone would admit this document without distinguishing one valid phrase occurrence from the false second alignment. A phrase-occurrence count used by a supported ranked clause is one here, because the verifier counts qualifying **base positions**. If the bound offsets were instead \((0,1)\), `red` at 12 and `fox` at 13 would become the match; changing offsets changes the query predicate even though the posting lists are identical.

For the implementation's shifted-stream alignment, repeated-term slots, counted ordered proximity, and shared verification budgets, continue with [phrase and ordered proximity execution](phrase-and-proximity-execution.md).

Ordered two-term proximity uses a separate rule. With left position \(p_L\), right position \(p_R\), and configured nonnegative distance \(d\) interpreted as allowed **intervening positions**, it accepts \(0<p_R-p_L\le d+1\). Thus `red` at 5 and `fox` at 7 match when \(d\ge1\), while `red` at 12 and `fox` at 13 match already at \(d=0\). Reversing the term order is a different predicate. The count mode records at most one occurrence for each qualifying **left anchor**, even if several right positions lie inside its window. The verifier obtains these values from position cursors under query resource budgets; a budget-exhausted or corrupt-evidence status is not a successful match.

## Exact conjunction as aligned posting cursors

The exact-term conjunction fast path uses one ascending cursor per distinct required term. Each cursor offers `advanceTo(target)`, returning the first local document ID at or after the target, or an end marker. The executor repeatedly asks each cursor to reach the current target. If one cursor lands later, that ID becomes the next target and alignment restarts; if all land on the same ID, the document is a candidate. The relevant implementation is `ExactBooleanExecutor.ExactAndCursorSet.advanceTo`.

```text
target := 0
repeat:
    for each cursor c in navigation order:
        d := c.advanceTo(target)
        if d = END: return END
        if d > target:
            target := d
            restart alignment
    return target  // all required terms have this local ID
```

For example, let the two posting lists be \([2,5,9,14]\) and \([1,5,7,14]\). The first cursor lands at 2; the second advances to 5, so the first cursor advances again to 5. The first aligned candidate is 5. Repeating from 6 yields 14. A live-docs check is then required **before** the candidate is counted or scored. A candidate at local ID 5 that is deleted must disappear even though it remains in both immutable posting lists.

Because cursor positions only move forward and every restart advances at least one cursor, no posting can be consumed twice by this straightforward alignment loop. If \(p_i\) entries of list \(i\) are actually traversed, the number of cursor advances is \(O(\sum_i p_i)\) and the additional cursor state is \(O(m)\) for \(m\) required terms. A skip directory can reduce decoded work for large jumps; this simple bound does not promise that every query scans all lists. It also does not include per-barrel dictionary lookup, position verification, or result collection.

The general Boolean path obtains candidates from **positive** posting streams, evaluates negative clauses as membership filters, and can verify phrase/proximity components through an explicit positional context. It does not construct a global complement list or execute a full-scan pure-negative query. This matters for both cost and semantics: a query with no positive anchor has no bounded posting-driven candidate set. Prefix clauses require accepted expansion identities before this stage; unsupported or degraded expansion is reported through result status rather than silently pretending to be complete exact matching.

## Physical candidates for a protected caller

The public resident facade also has a **bounded candidate-evidence path** for a caller that must authorize and materialize results in a separate product layer. `searchCandidates(String, SearchOptions)` accepts only a **first** result window of at most 1,000 candidates. It executes against a pinned snapshot but returns detached physical coordinates and scores **without reading document keys or metadata**. The returned candidate source and manifest generation identify the exact snapshot that produced those coordinates; they are not application-visible document identities.

`validateCandidateSnapshot(source, generation)` pins a short snapshot and rejects a different kernel instance or a changed manifest generation. `materializeCandidates(references, includeKeyPresence, includeKey, includeMetadata)` accepts at most 1,000 references, checks source, generation, barrel coordinates, and liveness against one newly pinned snapshot, then materializes only requested key/metadata projections. A stale or malformed reference fails the entire batch. The caller must independently authorize the physical source and the actual disclosure of key/metadata; neither method implements Bell–LaPadula, Biba, or document-object permissions.

```mermaid
sequenceDiagram
    participant Product as Authorizing caller
    participant Kernel as Resident kernel
    Product->>Kernel: searchCandidates(query, first window ≤ 1000)
    Kernel-->>Product: detached physical candidates + source/generation
    Product->>Product: authorize source and select display references
    Product->>Kernel: validateCandidateSnapshot(source, generation)
    Product->>Kernel: materializeCandidates(selected references, projection flags)
    Kernel-->>Product: immutable selected key/metadata payloads
    Product->>Product: reauthorize at response disclosure boundary
```

*Figure 2 — Candidate search separates ranking evidence from result payload disclosure.* Candidate coordinates are valid only for their exact source and generation. The product layer performs its own authorization before materialization and again before disclosure; the kernel validates identity, generation, range, and liveness, not business access policy. This is a specialized API for protected composition, not a general way to persist physical document IDs or bypass ordinary `SearchResult` semantics.

## Scoring and result windows after matching

The executor has a membership-only path and supported score-aware paths. It visits active barrels from one pinned snapshot, checks liveness, verifies match predicates, then offers scored physical hits to a bounded collector. For a requested one-based `SearchWindow(firstRankInclusive,maxHits)`, the ending rank can force retention of more candidates than `maxHits` alone suggests; [field and query semantics](schema-and-queries.md) gives the rank conventions. A score-aware collector retains primitive hit coordinates during ranking and materializes result objects only after selection. Ties and ordering are part of the selected result contract; callers should not infer them from barrel file order.

For \(C\) candidate IDs, \(m\) clauses, and \(k\) retained hits, an unoptimized predicate evaluation can cost \(O(Cm)\) membership checks; posting alignment and early rejection can do less. Bounded collection uses state proportional to the requested retained rank budget, not necessarily to all \(C\) matches. Positional false positives can make \(V(q)\), the number of positions read for verification, dominate this work even when the final hit count is small. A benchmark should report candidate IDs, live rejects, position values inspected, collector offers, and returned hits separately.

## Query feature and evidence boundary

The public example CLI exercises exact, query-string, prefix, phrase, proximity, and scored paths on deterministic fixtures. It does not imply support for arbitrary wildcard, fuzzy, regex, range, or span grammar. The current resident facade documents explicit degraded prefix behavior where a bounded expansion cannot supply complete evidence; callers must inspect that result rather than infer exact completeness. Public Javadoc and tests are authoritative for a particular method's capabilities, resource ownership, failure cases, and query syntax.

**Implementation trail:** `ResidentTankerKernel`, public query API types, query-parser and query-execution modules, persistent reopen tests, and `guidance-examples` search commands. Architecture invariants provide the intended boundary; only executable code and tests establish current behavior.
