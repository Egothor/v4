# Phrase and ordered proximity execution

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

A document containing every query term does not necessarily contain the requested phrase. The resident query-string executor first obtains document candidates from barrel-local posting lists, then verifies each surviving candidate against authoritative sorted occurrence positions. Phrase verification uses shifted position streams; ordered proximity uses a bounded left-to-right distance. The query stays within one pinned manifest generation, and both matching and ranked result publication remain subject to `liveDocs`. The direct structured `search(SearchRequest)` method does not execute phrase or proximity roots; use the supported string entrance described in [search API contracts](search-api-contracts.md).

## The binding boundary

The parser recognizes quoted phrases and bracketed two-operand ordered proximity. For example, `body:"alpha beta"` requests an adjacent phrase in field `body`, and `body:[alpha 1 beta]` permits **one intervening position** between the ordered operands. Punctuation is semantic: `[alpha 0 beta]` accepts only adjacency, while reversing the operands changes the predicate. The parser does not resolve field names or analyze text. Binding uses the target field's analyzer descriptor, checks analyzer identity and field capability, hashes retained canonical terms, and records the relative positions emitted by whole-clause analysis.

| Binding outcome | Current resident behavior |
| --- | --- |
| Multi-term phrase | Requires `POSITIONAL_SEARCH`; each retained term gets a separate positional slot, including repeated terms. Analyzer gaps remain in the relative offsets. |
| Two retained proximity terms | Requires `POSITIONAL_SEARCH`; the parsed nonnegative distance is checked against the configured execution maximum. |
| One retained phrase term | Reduces to exact search when `EXACT_TERM_SEARCH` is available. A quoted single literal without whitespace uses its raw UTF-8 bytes under the target analyzer ID and emits `SINGLE_TOKEN_PHRASE_EXACT_LITERAL`; this can differ from ordinary query-term normalization. |
| One retained proximity term after analysis | Reduces to exact search when `EXACT_TERM_SEARCH` is available. This is not a two-term positional match. |
| No retained terms, more than two proximity terms, multiple alternatives, or unsupported position length | Rejected with a bounded query diagnostic rather than guessed positional semantics. |
| Wildcard/prefix syntax inside a phrase or proximity operand | Rejected; query-time expansion is not nested inside these positional clauses. |

The parser's general proximity-distance limit and the positional executor's limit are distinct. The parser can recognize a distance as high as 1,024, while default `PhraseProximityOptions` permits **at most 256** for execution. Thus a syntactically valid bracket expression can fail during binding. A non-positional field also fails at binding; an AND of its terms would be a different query. The [syntax reference](query-language.md) gives operator precedence and strict/recovering parse policy.

## From a posting candidate to position evidence

Within each active barrel, the bound clause opens exact numeric term entries and uses component posting cursors to find candidate `localDocId` values. A phrase candidate must contain all retained component terms in the **same barrel-local document**; the scored path chooses a component with the smallest available term document-frequency estimate as a lead and aligns other component cursors. The Boolean executor checks `liveDocs` and other cheap membership predicates before performing positional work where its plan permits. A positional verifier is created for the active barrel on demand, while a **single query-wide budget** is shared as execution visits barrels serially.

The position cursor can read short inline evidence from a G5 page or follow an owned external reference into `.gdbpos`. The [storage chapter](position-evidence.md) describes the selector bits, record offsets, counts, and corruption checks. A posting's occurrence count alone cannot establish adjacency or order. A nonmatching candidate may consume several decoded positions; a malformed required record or inaccessible referenced artifact fails the query, even if earlier candidates matched.

## Phrase: intersect shifted occurrence streams

For a candidate document \(d\), let \(P_i(d)\) be the ascending set of stored positions of retained term occurrence slot \(i\). Let \(o_i\) be that slot's nonnegative position offset relative to the first retained query term, with \(o_1=0\). A phrase occurrence is a base \(b\) satisfying all slots:

\[
b\in\bigcap_{i=1}^{m}\{p-o_i:p\in P_i(d)\}.
\tag{1}
\]

Equation (1) is the implemented predicate: `PhraseProximityVerifier` gives each slot a negative shift \(-o_i\), then aligns the transformed sorted streams. Equal transformed values prove one base. The verifier chooses the slot with the fewest recorded positions as the lead; this reduces attempted bases when one component is rare, without changing the relation. In existence mode it stops at the first proof. In count mode it advances the lead past the proved base and counts every distinct matching base. It does not count all combinations of equivalent term occurrences as separate phrase hits.

Consider the **illustrative position fixture** `"a b a"` with offsets \((0,1,2)\), positions \(P_a=\{0,2,4\}\), and \(P_b=\{1,3\}\). The two `a` slots open independent cursors over the same term's record. Their transformed streams are \(\{0,2,4\}\) and \(\{-2,0,2\}\); the `b` stream becomes \(\{0,2\}\). Their intersection is \(\{0,2\}\), so the phrase has **two** occurrences, at bases 0 and 2. Deduplicating the repeated `a` query slots by term hash would incorrectly turn this into a two-term test. The verifier tests each slot independently while reusing bounded primitive position windows.

For a three-term phrase with a removed middle stopword, binding may retain offsets \((0,2)\). A document with the two surviving terms at positions 5 and 6 does **not** satisfy that phrase; positions 5 and 7 do. Whether a particular analyzer removes a token is profile-specific. The significant rule is that binding preserves the emitted positional gap instead of renumbering surviving terms as adjacent.

### Why the alignment is correct

Each transformed slot stream is ascending because stored positions are ascending and its shift is constant. If all current transformed positions equal \(b\), Equation (1) holds. Otherwise at least one stream is below the current target; advancing it cannot remove a possible common value below that target, because another stream has already passed it. The lead or another stream moves forward on each unsuccessful comparison. Exhausting any required stream proves that no later common base exists. Independent cursors are necessary when the same term appears at multiple phrase offsets.

Let \(v_i\) be the number of position values examined from slot \(i\) in this candidate and \(m\) the retained term count **for one phrase clause**. A conservative comparison bound is \(O(m\sum_i v_i)\), with \(O(m)\) cursor state and \(O(mW)\) primitive window cells for window size \(W\) in that clause. A scored query can retain continuation windows for several positional clauses: if their slot counts are \(m_j\) and the largest is \(m_{\max}\), the window storage is bounded by \(O(W(m_{\max}+\sum_j m_j))\) during serial barrel execution, plus cursor and binding state. The policy caps a phrase at 16 terms and all retained positional terms in a query at 64; the state is not multiplied by the number of barrels visited. Because \(m\) is bounded, the per-clause comparison bound is linear in examined positions for a fixed configured limit. This counts logical comparisons, not bytes or filesystem reads: an external record can require sidecar I/O, and a cursor seek can decode intervening values even when it returns one position. The query-wide decoded-position budget charges the values actually decoded.

## Ordered proximity: count qualifying left anchors

For left and right occurrence streams \(L(d)\) and \(R(d)\), the parsed distance \(q\) is the maximum number of **intervening positions**. A candidate matches when some \(\ell\in L(d)\) and \(r\in R(d)\) satisfy

\[
0<r-\ell\le q+1.
\tag{2}
\]

The verifier walks the two sorted streams monotonically. If the right position is at or before the left, it advances the right stream beyond the left. If the gap exceeds \(q+1\), it advances the left stream to the earliest position that could reach that right value. A qualifying pair proves membership. Count mode advances the **left** stream after a proof, so one left position contributes at most one occurrence even when several right positions lie inside its window.

For an illustrative candidate let \(L=\{1,4,8\}\) and \(R=\{3,5,6,9\}\). With `q = 1`, anchors 1→3, 4→5, and 8→9 qualify, giving a count of **three**. The right position 6 also falls within the window after left position 4, but does not add another count for that anchor. With `q = 0`, only 4→5 and 8→9 remain: the count is **two**. A reversed `[right 1 left]` query evaluates a different left/right relation. The figure below shows these exact streams; it is an explanatory fixture, not a captured index dump.

![Two positional examples: an overlapping repeated-term phrase has bases zero and two, while ordered proximity with one intervening position accepts three distinct left anchors and does not double count an extra right position.](assets/images/phrase-proximity-position-traces.svg){ width="440" style="display: block; margin-inline: auto" }

*Figure 1 — Matching is about relative positions, not just shared document IDs.* The top trace uses two independent `a` slots. The bottom trace shows the three qualifying left anchors for distance 1; the extra right value at 6 does not create another occurrence for left value 4. The diagram abstracts away G5 encoding and barrel identity; those remain necessary to locate and validate the position records.

For one candidate with \(v_L\) left and \(v_R\) right values examined, monotone two-stream verification has \(O(v_L+v_R)\) cursor progress and \(O(W)\) reusable position-window state per stream, apart from the cursor's underlying seek/decode and I/O costs. A Cartesian product of all left/right pairs is unnecessary. For many false document-level candidates, the sum of these position costs may dominate posting intersection even when the final result set is small.

## Existence, occurrence count, and score are separate work

The Boolean predicate needs only an existence proof. A scored phrase/proximity clause can additionally need its **complete verified occurrence count** as virtual-term frequency. Ranked search saves the verifier's position windows after the first proof and can resume the same traversal to count occurrences for scoring; it does not have to repeat the initial position scan. A Boolean-filter query avoids this count and relevance-statistics preparation. If a budget is exhausted while completing the count, the scored query fails closed rather than returning a score based on a truncated frequency.

The virtual pattern's document frequency is **estimated**, not read from a materialized phrase posting list. With physical field document count \(N\) and positive component document frequencies \(df_i\le N\), define the product-of-marginals factor \(q\), its lower-bounded intermediate value \(u\), and the final capped estimate as

\[
q=\prod_{i=1}^{m}\frac{df_i}{N}.
\]

\[
u=\max(1,Nq).
\]

\[
\widehat{df}_{\mathrm{pattern}}
=\min\!\left(u,\min_i df_i\right).
\tag{3}
\]

Because each validated \(df_i\le N\), the final minimum also caps the estimate at \(N\). The formula is a scoring heuristic; it assumes no measured co-occurrence distribution and does **not** decide which documents match. For example, \(N=3\) and two components with \(df_1=df_2=2\) produce \(\widehat{df}=4/3\), while actual adjacent-phrase frequency can differ. The exact positional verifier decides membership and occurrence count. Physical statistics can include documents now marked deleted until a replacement recomputes them; `liveDocs` still excludes those documents from results. See [ranking and cost](scoring-and-cost.md) for the BM25 and TF-IDF formulas applied after preparation.

## Resource ceilings and fail-closed outcomes

`PhraseProximityOptions.defaults()` supplies the following query-local limits. They are **soft limits at their current hard maxima**, except for the reusable window, whose default is smaller than its hard maximum. Applications may tighten them. The verified-candidate and decoded-position counters are shared across the full query, including successive barrels, rather than reset for each barrel.

| Resource | Current default | Meaning |
| --- | ---: | --- |
| Phrase/proximity clauses | 16 | Maximum positional clauses in one bound query. |
| Retained positional terms across query | 64 | Sum after analysis, including repeated slots. |
| Retained terms in one phrase | 16 | Upper bound on phrase slot count. |
| Candidates verified positionally | 65,536 | Query-wide candidate budget. |
| Decoded positions | 262,144 | Query-wide decoded-value budget. |
| Proximity distance | 256 | Maximum accepted `q` during binding. |
| Retained positional diagnostics | 64 | Bounded error/warning records. |
| Reusable position-window size | 128 | Primitive values per full slot window; hard maximum 1,024. |

`NO_MATCH` and `CANDIDATE_DOES_NOT_HAVE_TERM` are ordinary negative candidate outcomes. An absent, corrupt, malformed, or unreadable **required** positional record is not an ordinary negative result; neither is `VERIFIED_CANDIDATE_LIMIT_EXCEEDED` or `DECODED_POSITION_LIMIT_EXCEEDED`. The Boolean executor maps these to a failure, and the query-string facade throws `UnsupportedQueryException` with safe diagnostic codes such as `POSITIONAL_EVIDENCE_UNAVAILABLE`, `POSITIONAL_EVIDENCE_MALFORMED`, `POSITION_LIMIT_EXCEEDED`, or `CANDIDATE_VERIFICATION_LIMIT_EXCEEDED`. It does not return earlier matches as a partial page. Narrow the query or deliberately change a bounded policy after investigating the workload; do not make a phrase look successful by falling back to document-level AND.

## Run the shipped phrase and proximity examples

From the repository root, use two unused directories under ignored `build/`. Both commands create three synthetic documents, publish generation 1, close, reopen, and query the reopened index. The first fixture contains adjacent `alpha beta`; the second contains `alpha gamma beta`. Both commands exited with status 0 and produced the output shown below.

```console
$ ./gradlew -q :guidance-examples:run --args='search-phrase --index build/docs-phrase-example'
search-phrase: phase=reopen-open
search-phrase: reopen-generation=1
search-phrase: query-expression="alpha beta"
search-phrase: total-hits=1
search-phrase: result-count=1
search-phrase: query-diagnostic-count=1
search-phrase-hit[0]: score=0.16705408466316643, key=search:alpha-beta, metadata-format=1, metadata=fixture=ge5-search-v1;doc=alpha-beta

$ ./gradlew -q :guidance-examples:run --args='search-proximity --index build/docs-proximity-example'
search-proximity: phase=reopen-open
search-proximity: reopen-generation=1
search-proximity: query-expression=[alpha 1 beta]
search-proximity: total-hits=2
search-proximity: result-count=2
search-proximity: query-diagnostic-count=1
search-proximity-hit[0]: score=0.16705408466316643, key=search:alpha-beta, metadata-format=1, metadata=fixture=ge5-search-v1;doc=alpha-beta
search-proximity-hit[1]: score=0.15441974212561604, key=search:alpha-gap-beta, metadata-format=1, metadata=fixture=ge5-search-v1;doc=alpha-gap-beta
```

*Observed, abridged output.* The commands print a diagnostic **count**, not its code; a Java caller should inspect `SearchResult.diagnostics()` before describing a particular warning. The displayed BM25 scores belong only to this fixture and scoring configuration. The CLI has fixed query expressions; it is not an arbitrary-query command. Choose a new index path on a repeated run because the example owns its fixture root. These examples demonstrate the adjacent-versus-one-gap distinction and reopen behavior, not production latency or corpus-wide relevance quality.

The [paired positional-layout rehearsal](g5-position-mode-planner.md#publish-the-same-phrases-with-two-position-profiles) also runs the same phrase and proximity queries after compact reopen of two separately built roots. It associates equivalent hit sets with the observed inline and external bytes for a term with both short and long position records.

## What to measure for a positional workload

The [paired positional-query measurements](measured-positional-queries.md) report results for the same query shapes across position layouts, and archive the complete JMH run.

Separate the number of posting candidates, candidates rejected by `liveDocs`, candidates entering position verification, values decoded, inline versus external position-record reads, verified occurrence counts, scorer preparation, and collector offers. A rare phrase may spend most of its time binding and probing barrels; a common-term phrase with many false positional candidates may spend most of its time decoding positions. Short inline records can reduce external-reference work, but G5 grouping alone does not promise one physical I/O or a speed advantage on every storage device. The [configuration comparison guide](performance-methodology.md) shows how to keep those counts comparable across settings.

**Implementation trail:** `QueryStringExactExecutor.bindPhrase/bindProximity`, `ResidentPhraseProximityNormalizer`, `BoundPhraseProximityClause`, `ExactBooleanExecutor`, `PhraseProximityVerifier`, `PhraseProximityExecutionContext`, `PreparedPhraseProximityScorer`, `PhraseProximityVerifierTest`, `BooleanPhraseProximityScaffoldTest`, and `guidance-examples` search fixtures.
