# Fields, analyzers, and query semantics

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

A schema gives each field a stable numeric `FieldId`, an analyzer binding, a statistics profile, and explicit capabilities. `FieldDefinition` has no generic field-type component. The field name is useful to callers, but persisted postings are keyed by numeric field ID and [deterministic term identity](term-identity.md). Analyzer configuration affects normalized term bytes and position evidence; a query must bind to a compatible analyzer. A schema change can therefore be a persistent compatibility change even when a visible field name is unchanged.

## The validation boundary

`SchemaSnapshot(schemaVersion, fields, fieldGroups, analyzers)` is an immutable control-plane value, not a tokenizer instance. Its constructor rejects a negative version, a duplicate analyzer-profile identity, a field whose analyzer ID is not described by **exactly one** profile in the snapshot, and a positional field that does not also declare full-text search. `FieldDefinition` requires a nonblank field name and owns an immutable copy of its capability list. The schema constructor's analyzer validation is an early failure boundary; opening persistent storage also compares the supplied compatibility metadata with the active generation.

```mermaid
flowchart TB
    S[SchemaSnapshot validates field ID, analyzer profile, capabilities, and statistics]
    S --> O[Compatible persistent open options]
    O --> I[Index-time plan emits normalized bytes and positions]
    I --> B[Immutable barrel stores numeric field-term evidence]
    B --> Q[Query binder uses the same schema identity]
    Q --> X[FieldTermKey probes the barrel directory]
```

*Figure 1 — The field declaration connects configuration, indexing, and query binding.* The `AnalyzerProfileDescriptor` identifies a plan; it does not itself execute tokenization. The query binder reads the schema rather than deriving it from the barrel; the arrow from barrel to binder marks the later query phase. A compatible runtime plan must produce the canonical term bytes expected by persisted identity. The diagram omits manifest pinning and `liveDocs`; those remain mandatory at query execution.

The compiled exact example makes this concrete: `body` has field ID `2`; its analyzer descriptor is `guidance-examples-analyzer-v1`; its capability list contains `EXACT_TERM_SEARCH` and `FULL_TEXT_SEARCH`; its field statistics profile is `measuredInt32FieldLength()`. The projection binds `body` to the **same** analyzer ID. The exact query computes its term hash from that identity and UTF-8 bytes for `quick`, then probes `FieldTermKey(2, hash)`. A visible field name is not a replacement for the numeric ID or analyzer binding. See the [reproducible first-index run](first-index.md).

| Capability | Evidence or operation it declares | Design consequence |
| --- | --- | --- |
| `EXACT_TERM_SEARCH` | Deterministic exact term lookup. | Query computes `FieldTermKey`; a global lexicon is unnecessary. |
| `FULL_TEXT_SEARCH` | Analyzed token stream. | Does not alone guarantee positions. |
| `PREFIX_SEARCH` | Term enumeration/expansion. | Needs suitable barrel-local lexicon or equivalent; expansion must be bounded and report degradation. |
| `POSITIONAL_SEARCH` | Authoritative occurrence positions. | Requires full-text capability, adds storage and verification cost, enables phrase/proximity paths only when supported by the selected layout. |
| `SCORING_NORMS` | Field length or related ranking intent. | The actual `FieldStatisticsProfile` defines the persisted statistics contract; a scoring path requiring unavailable evidence must fail closed. |
| `STORED_FIELD` / `DOC_VALUES` | Retrieval or dense value access. | Keep these distinct from term postings and authorization. |
| `WILDCARD_SEARCH` / `RANGE_SEARCH` | Schema intent for enumeration or range. | An enum value is not proof every resident facade exposes a complete executor for the feature. |

`POSITIONAL_SEARCH` is explicit: a tokenized field without it may support exact and Boolean matching but cannot be treated as a phrase field merely because a transient analyzer happened to produce positions. On a positional field, position gaps from removed tokens matter. Phrase matching checks aligned positions, while ordered proximity checks bounded ordered distances. A document-level conjunction is only a candidate filter.

The statistics profile is a separate choice. `FieldStatisticsProfile.measuredInt32FieldLength()` declares a fixed four-byte document-field record and supports a field-length view. `constantLength(c)` declares a positive configured length \(c\), zero bytes of per-document field-length records, and a field-length view with that constant. The latter saves those records only when a constant is semantically correct for the intended scoring model. Field-scope document counts remain distinct from per-document length cells: zero-width cells do **not** imply that every document contains the field. The [scoring chapter](scoring-and-cost.md) identifies which ranking inputs a scorer actually consumes.

| Change to a live schema | Query/build consequence | Safe treatment |
| --- | --- | --- |
| Rename `body` while retaining ID and analyzer | A text query referring to the old name may fail binding even when numeric postings remain. | Treat name changes as application and query-language migrations; verify open compatibility rather than assuming byte-level identity suffices. |
| Reassign field ID `2` to another meaning | Exact numeric keys collide in the application schema namespace. | Use a new index generation/migration with explicit compatibility review; do not reinterpret existing postings. |
| Change tokenizer, filter order, or model fingerprint | Canonical term bytes or analyzer ID can change. | Reindex under the new compatible descriptor; test both indexing and query normalization. |
| Add `POSITIONAL_SEARCH` to a non-positional field | Old barrels lack authoritative positions. | Plan a rebuild or documented migration; do not infer missing positions from term frequency. |
| Choose a different field statistics profile | Record width and scoring semantics can change. | Treat as persistent compatibility work and verify scorer evidence requirements. |

## Query shapes and cost

An exact term query hashes the normalized term, probes each active barrel's numeric directory, and traverses matching posting slices. A conjunction can advance sorted posting cursors to common document IDs; a disjunction must combine candidates from its terms. A prefix requires enumeration and can expand into many exact terms. Let \(B\) be active barrels, \(P_i\) postings visited for clause \(i\), and \(E\) accepted prefix expansions. A basic upper accounting for a fully enumerated prefix path includes dictionary enumeration plus \(O(\sum_{i=1}^{E}P_i)\) posting traversal, before scoring and collection. This is not a universal bound for every skip strategy or degraded expansion policy. The [posting layout](posting-layout.md) determines decode and I/O granularity.
The [prefix enumeration chapter](prefix-enumeration.md) gives the implemented complete and bounded strategies, failure semantics, and a cost derivation for the optional barrel-local lexicons.

The public parser and executor support exact, Boolean, prefix, phrase, proximity, and scored paths on documented fixtures. A `WildcardQuery` or `TermRangeQuery` value type in `kernel-api` should not be mistaken for proof of a universally available resident execution path. Verify method-specific status and Javadoc. The [query-string reference](query-language.md) gives the implemented grammar, precedence, strict/recovering boundary, parser budgets, and executable-shape checks. Never silently convert an unsupported expression into a broad exact term or match-all query.

## Result windows are one-based in the kernel

`SearchWindow(firstRankInclusive,maxHits)` is a **one-based** ranked window. `SearchWindow.first(10)` requests ranks 1–10; `SearchWindow.of(11,10)` requests ranks 11–20. The constructor accepts first rank and hit count at least 1, each within its published maximum, and rejects a final rank beyond 1,000,000. Its maximum returned-hit count is 100,000, but an application or server can impose a smaller budget. A later window may require retention of all ranked evidence up to its ending rank. Thus asking for ranks 999,991–1,000,000 can be much more expensive than asking for the first 10 even though both return 10 hits.

The backend HTTP search API uses zero-based `offset` and `limit`, so a Java client translating a server request must make the convention explicit: \(\text{firstRankInclusive}=\text{offset}+1\). Do not apply that conversion twice. Rank order and tie behavior come from the chosen query/scoring options and stable result contract; do not infer them from physical barrel order.

## Worked positional example

Suppose one document's analyzed positions are `alpha@2`, `beta@3`, `gamma@5`. The phrase `alpha beta` can match at base position 2 because its offsets are 0 and 1. The phrase `beta gamma` with adjacent offsets fails because positions 3 and 5 differ by 2. A proximity request with a suitable gap allowance may match; the exact relation depends on its ordered/slop options. If an analyzer removed a stopword between two source words and preserved a position gap, the phrase verifier must respect that gap. This example explains the rule, not a particular query-string grammar.

For application acceptance, create a tiny deterministic corpus with both matching and near-miss positions, reopen it, query under the same analyzer identity, and assert the result status and document keys. Also test a positional query against a field lacking `POSITIONAL_SEARCH` and a prefix expansion limit reached on a large local lexicon. These tests protect semantics that a plain exact-term smoke cannot cover.

**Evidence trail:** schema and query API types, `ResidentTankerKernel` method Javadoc, parser/executor tests, guidance examples for phrase/proximity/prefix, and the current persistent positional tests.
