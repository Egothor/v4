# Prefix search: why an optional lexicon is needed

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

An exact term query already has normalized bytes. It combines the field ID and deterministic term hash and probes a barrel's numeric posting dictionary. A prefix such as `bio*` names a **set of unknown full terms**. Hashing only `bio` cannot reveal hashes of `biology`, `biome`, and `biopsy`; enumeration is necessary. EGOTHOR therefore permits a barrel-local ordered lexicon when a field supports prefix search, without making a global lexicon part of exact-query correctness.

## The search path

```mermaid
flowchart LR
 Q["PrefixQuery(field, prefix)"] --> N["Normalize with field analyzer"]
 N --> L["Seek prefix in each active barrel-local lexicon"]
 L --> M["Merge globally equal normalized terms"]
 M --> S["Apply COMPLETE, FIRST_N, or GLOBAL_IDF_TOP_N"]
 S --> H["Compute FieldTermKey for accepted terms"]
 H --> P["Execute exact posting paths; enforce liveDocs"]
```

The field must declare prefix capability, and the query must use the compatible analyzer. A local lexicon is ordered by canonical normalized term bytes and can `seekCeiling` to the first candidate; iteration stops once terms leave the prefix interval. The lexicon is an enumeration aid, **not** the authoritative posting source. Accepted terms still resolve through the numeric field-term dictionary. A barrel with no matching term can be skipped, but a required lexicon that is missing or corrupt cannot silently be treated as an empty vocabulary under the default fail-closed policy.

Persistent lexicon ownership matters. A mandatory manifest-referenced `.gdblx` is part of the declared barrel capability; a lazy owner-bound lexicon can be materialized from validated canonical term evidence retained in the `.gdbb` barrel. Exact-only barrels need neither artifact. A lexicon cannot be inferred by scanning arbitrary files in the storage directory, and lazy rebuild does not change primary posting evidence. The [G5 region map](g5-file-format.md) shows where optional canonical term evidence sits.

## Three public expansion strategies

| Strategy | Selection rule | Semantics and cost |
| --- | --- | --- |
| `COMPLETE` | Accept every unique matching term up to the hard implementation limit. | Complete only if all required lexicons are usable and the hard limit is not exceeded. |
| `FIRST_N` | Accept the first \(N\) globally unique terms in deterministic ordered enumeration. | Bounded candidate set; suffix terms beyond \(N\) are intentionally pruned. |
| `GLOBAL_IDF_TOP_N` | Keep \(N\) terms with the **smallest summed physical posting count** across the pinned snapshot. | Selectivity-like pruning using a bounded heap; not a computation of live-document IDF. |

`PrefixExpansionOptions.defaults()` requests complete, fail-closed expansion with safe aggregate diagnostics and no accepted-term byte disclosure. Bounded strategies require a positive requested limit counted over globally unique terms, not over per-barrel occurrences or posting hits. A hard expansion cap still protects even a nominally complete request. The search result's expansion status and diagnostics tell the caller whether recall is complete, intentionally pruned, or degraded.

The `GLOBAL_IDF_TOP_N` name describes an IDF-like priority, but the implementation deliberately compares **integer physical posting counts**. For candidate term \(t\) and active barrels \(b\), let \(df_b^{\mathrm{phys}}(t)\) be the barrel's posting count, including postings whose documents may be deleted. Its priority is

\[
  C(t)=\sum_b df_b^{\mathrm{phys}}(t).
\]

Smaller \(C(t)\) is better. Equal counts are resolved by unsigned lexicographic canonical term bytes, then unsigned hash words. The method does not compute \(\log(N/df)\) from the live corpus and should not be described as exact global IDF. The selected term's posting execution still filters `liveDocs`; physical counts affect *selection*, not visibility. This distinction can matter after many deletions.

### A worked expansion

Suppose two barrels enumerate `biome`, `biology`, `biopsy` and `biology`, `biotech` for prefix `bio`. The unique term set is four terms, not five, because `biology` appears in both barrels. `FIRST_N(2)` retains `biology` and `biome` in canonical unsigned byte order. If the physical posting totals for `biome`, `biology`, `biopsy`, and `biotech` are 12, 90, 4, and 30 respectively, `GLOBAL_IDF_TOP_N(2)` retains `biopsy` and `biome`. `COMPLETE` retains all four if within the hard cap. The example is illustrative; real ordering depends on normalized UTF-8 bytes and the analyzer, not locale collation.

## Complexity and bounded memory

Let \(B\) be active barrels, \(m_b\) matching local lexicon entries in barrel \(b\), and \(M=\sum_b m_b\). Each ordered lexicon seek has its implementation-specific cost; after seeking, scanning matching entries is \(O(M)\). A k-way heap merge over \(B\) cursors costs \(O(M\log B)\) comparisons and \(O(B)\) cursor/heap state before accepted-term retention. `GLOBAL_IDF_TOP_N` additionally maintains at most \(N\) candidates, adding up to \(O(M\log N)\) selector work and \(O(N)\) retained term state; its term bytes are retained only for selected candidates. Exact posting execution after selection has its own cost \(O(\sum_{t\in A}p_t)\) for visited postings \(p_t\). A small \(N\) bounds accepted terms, **not** the lexicon scan needed to compare all candidates.

The implementation has distinct complete and ordered-pruning paths. The complexity expression describes the ordered merge used by bounded strategies; it is not a claim that `COMPLETE` always uses a k-way heap. For large prefixes, lexicon I/O and cursor advancement can dominate even if only a few final hits are returned.

## Failure, disclosure, and scoring

Missing capability, unavailable/corrupt required lexicon, hard-limit overflow, unsupported wildcard shape, and unresolved collision ambiguity fail closed by default. A caller may explicitly choose `ALLOW_OMIT_UNAVAILABLE_BARRELS` **only for lexicon-source failures classified as degradable at query time**; then the result must be marked incomplete in safe diagnostics. It does not relax missing field capability, hard-limit overflow, unsupported syntax, strict collision ambiguity, or corruption of a mandatory manifest-referenced lexicon. Omission changes recall and is not an ordinary zero-hit result. Accepted normalized terms are vocabulary evidence and are hidden by default. A hash-only disclosure setting does not imply that raw normalized bytes are returned.

Expanded terms may score independently or have their frequencies merged as one logical prefix clause. Those modes differ under TF-IDF and BM25 because document frequency and BM25's term-frequency normalization are nonlinear. A caller comparing ranking must name the scoring mode as well as the expansion strategy. Prefixes inside phrase/proximity syntax and general wildcard automata remain outside this specific prefix contract unless a separately documented path supports them.

**Evidence trail:** `PrefixExpansionOptions`, `PrefixExpansionStrategy`, `ResidentPrefixSearcher`, `ResidentPrefixExpansionPlanner`, local lexicon readers/materializer, and prefix expansion tests.
