# Search API contracts and failure decisions

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

The resident kernel has two public search entrances. A structured `SearchRequest` carries a pre-bound query object; a string search parses, binds, and executes a supported query-language subset. The presence of a query class in `kernel-api` does **not** make that class executable through both entrances. In either case, the facade acquires one transient reader snapshot, searches that generation, and releases the snapshot before returning a detached result. The application remains responsible for authorization before exposing results or stored metadata.

## Choose the entrance by the semantics you need

| Requested operation | Resident facade contract by entrance |
| --- | --- |
| Exact term | **Structured:** caller supplies a numeric `FieldTermKey`; no lexicon lookup. **String:** parsing, field resolution, analysis, normalization, and hashing precede exact lookup. |
| Prefix | **Structured:** direct `PrefixQuery` root, or `WildcardQuery` root with an unambiguous single trailing `*` such as `abc*`. **String:** a trailing-prefix atom such as `body:abc*` is bound and expanded through local lexicons. |
| Boolean AND/OR and anchored NOT | **Structured:** a Boolean root is outside the direct resident method's supported roots. **String:** supported subset; every OR branch needs a positive executable anchor. |
| Phrase or ordered proximity | **Structured:** a phrase/proximity root is outside the direct resident method's supported roots. **String:** requires a compatible positional field and authoritative evidence; one retained term can reduce to exact execution. |
| General wildcard, fuzzy, regex, range, match-all, pure-negative root | **Both entrances:** unsupported by the current resident facade. |

For `search(String, int, SearchOptions)`, `topK` replaces the options' window with a first window. Choose `search(String, SearchOptions)` when a later rank window is required. `searchCandidates(String, SearchOptions)` is a separate product-integration entrance: it accepts **only** a first window of at most 1,000, returns physical candidate coordinates without document keys or metadata, and does not authorize them. Use it only with the product's source authorization, generation revalidation, and disclosure checks; it is not an ordinary result-page API.

![The resident search facade pins one manifest generation, parses and binds query strings where needed, executes against that generation, and either returns a detached result or rejects the query with safe diagnostics.](assets/images/search-api-contract-flow.svg){ width="440" style="display: block; margin-inline: auto" }

*Figure 1 — A caller-visible search decision.* The facade pins a manifest generation before invoking query-string parsing and binding; the structured path skips that stage. Both paths share snapshot and liveness boundaries. The diagram does not imply that every malformed barrel is classified as a query-capability failure: persistent corruption and lifecycle failures are distinct errors.

## Bind unscoped terms deliberately

`SearchOptions.defaults()` selects a strict query-string policy with **no default field name**. Thus `alpha beta` needs either explicit field scopes or an explicitly configured default field. To use an unscoped query against `body`, set the options' query-string policy with `QueryStringSearchOptions.strictDefaultField("body")`, select `SearchWindow.first(10)`, and pass those options to the string-search overload. The open kernel's schema must contain a compatible, searchable `body` field. `alpha beta` is an implicit conjunction. A missing or ambiguous field is a binding failure; an unknown term in an otherwise valid field is an ordinary zero-hit result. If the application allows a user to select a field, validate that selection against its own permitted field set before constructing the options. The kernel's schema check does not supply product authorization. The compiled [first-index tutorial](first-index.md) provides the complete construction and reopen pattern.

## Interpret the result without inventing precision

`SearchWindow.of(11, 10)` requests ranks 11 through 20, inclusive. Windows are one-based; the implementation may retain ranking evidence through rank 20 even though it materializes at most ten returned `SearchHit` objects. `SearchWindow` validates a first rank from 1 through 1,000,000, a returned size from 1 through 100,000, and an inclusive end rank no greater than 1,000,000. The `topK` overload accepts only a first-window size within that size bound. These are kernel ranking limits, not recommended interactive page sizes.

Let \(r\) be the first rank and \(n\) the requested count. The internal retention limit is

\[
K = r+n-1,\qquad K\le 10^6.
\]

\[
1\le r\le 10^6,\qquad 1\le n\le 10^5.
\]

A score collector that keeps the best \(K\) candidates needs \(O(K)\) retained coordinates and can require \(O(C\log(K+1))\) offer work for \(C\) scored candidates; the exact work also depends on query shape and posting navigation. Increasing an offset can therefore increase CPU and memory work even if `maxHits` stays at ten. See the [collector trace](scoring-and-cost.md) for a numerical example.

`SearchResult.hits()` is immutable and detached from the reader. A short page does not mean the query failed; inspect `totalHits()` together with `totalHitRelation()`. `EXACT` is an exact count for the executed path. `UNKNOWN` means the reported number is only a lower bound. In particular, do not calculate the last page from a lower bound. Prefix diagnostics can also report `incompleteRecall()` when the caller **explicitly** permitted degraded execution that omitted barrels. A count that is exact for the work actually executed does not prove complete recall over omitted barrels. The normal prefix policy fails closed rather than silently making that omission.

## Failure and diagnostic decision table

| Observable outcome | Example cause | Caller action |
| --- | --- | --- |
| `IllegalArgumentException` while constructing `SearchWindow`, or for invalid `topK` | Zero/oversized count or end rank beyond 1,000,000. | Correct the application's pagination request; do not retry unchanged. |
| `UnsupportedQueryException` with `PARSER_FAILURE` or `UNSUPPORTED_QUERY_SHAPE` | Broken syntax or an AST shape outside the executable subset. | Return a query error. Use `exception.diagnostics()` for bounded code and source span; do not convert the failure to zero hits. |
| `UnsupportedQueryException` with `MISSING_DEFAULT_FIELD`, `UNKNOWN_FIELD`, or `FIELD_CAPABILITY_MISMATCH` | Binding cannot select a field or the field cannot perform that operation. | Correct field configuration or query scope. For a phrase, choose a field indexed with positions; document-level AND is not a substitute. |
| `UnsupportedQueryException` with `PURE_NEGATIVE_UNSUPPORTED` or `OR_BRANCH_WITHOUT_POSITIVE_ANCHOR` | No posting-driven positive candidate set. | Require a positive anchor in the root and in every OR branch. |
| `UnsupportedQueryException` during prefix expansion | Required local lexicon unavailable or hard unique-term limit reached. | Inspect prefix diagnostics and query policy. Narrow the prefix or repair required evidence; a hard limit is not lifted by accepting partial hits. |
| `UnsupportedQueryException` with `POSITIONAL_EVIDENCE_*`, `POSITION_LIMIT_EXCEEDED`, or `CANDIDATE_VERIFICATION_LIMIT_EXCEEDED` | Position records missing/malformed or a configured verification budget exhausted. | Treat the phrase/proximity operation as failed. Investigate evidence or deliberately revise the budget; do not return unverified candidates. |
| `UnsupportedQueryException` with a scoring-evidence failure code such as `SCORING_TERM_STATISTICS_UNAVAILABLE` | Selected scoring contract lacks required statistics or receives invalid values. | Inspect index/scoring configuration; an explicitly chosen filter query may have different evidence needs, but do not change scoring mode silently. |
| `IllegalStateException` after closure | Caller uses a closed resident kernel. | Fix kernel lifecycle and request coordination. |

The table groups diagnostic **codes**, not exception subclasses. `UnsupportedQueryException.diagnostics()` may be empty; retain the exception type and safe message as a fallback. A query diagnostic supplies a stable code, severity, a half-open Java `String` character span `[startOffset,endOffset)`, and a bounded message of at most 512 characters. Offsets are for the submitted query, not for document text. Prefix diagnostics are a separate list. Neither list is permission to expose the raw query, stored fields, source documents, or secrets in a product log.

The fail-closed query-string implementation returns no public hits when parsing, binding, expansion, verification, or required scoring evidence fails. It throws `UnsupportedQueryException` with the safe diagnostics from that failure. A successful result can still carry observational diagnostics, including a deliberate prefix degradation warning or a nonfatal scoring diagnostic such as `SCORING_RESULT_NON_FINITE`. Applications should inspect both `result.diagnostics().queryDiagnostics()` and `result.diagnostics().prefixExpansions()` when they advertise completeness or score provenance.

### A safe application handling pattern

1. On a successful call, inspect every returned prefix diagnostic's `incompleteRecall()` before presenting a completeness claim. Apply the application's authorization and presentation rules before disclosing hits.
2. On `UnsupportedQueryException`, inspect its immutable `diagnostics()` value and report a safe query error with no hits. An empty diagnostic list is possible; use the exception category as the fallback.
3. Keep malformed pagination, closed-kernel use, and persistent corruption on their own handling paths. Do not turn them into an empty successful result.

The product must decide how to authorize a query and redact a diagnostic for its audience. Do not retry the same rejected request in a permissive mode automatically. Parser recovery and degraded prefix execution are explicit policies with different semantics; neither is an error-recovery shortcut for a regulated client.

**Implementation trail:** `ResidentTankerKernel.search` overloads and `searchCandidates`, `SearchOptions`, `QueryStringSearchOptions`, `SearchWindow`, `SearchResult`, `SearchDiagnostics`, `SearchQueryDiagnostic`, `UnsupportedQueryException`, `QueryStringExactExecutor`, and the resident prefix path. The [syntax chapter](query-language.md) gives the parser grammar; [Boolean evaluation](boolean-query-evaluation.md) gives posting work; [prefix enumeration](prefix-enumeration.md) gives expansion limits and degraded-policy details.
