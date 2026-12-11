# Query strings: syntax, binding, and execution boundaries

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## Three decisions, three kinds of evidence

A query string is not a posting iterator. The standalone parser produces an **immutable syntax tree with source spans**. It knows neither schema nor analyzer. The binding layer resolves field names, checks capabilities, normalizes exact terms and whole phrase/proximity clauses, computes term identities, expands prefixes where requested, and rejects unsupported shapes. The executor then traverses barrel-local postings, checks `liveDocs`, verifies positions when required, scores, and selects a ranked window under one pinned manifest. A `QueryParseStatus.SUCCESS` means syntax was accepted; it does not mean the requested operation is supported on a field or that a result exists.

<div class="eg-tech-diagram" markdown="1">

![Query processing proceeds from bounded syntax parsing to field and analyzer binding, then pinned-barrel execution, and finally ranked detached results. A recovered syntax tree can still be rejected before execution.](assets/images/query-language-stages.svg){ width="100%" }

</div>

*Figure 1 — The authoritative boundaries.* The figure shows the semantic stages; the resident facade actually pins its reader snapshot before invoking the parser and binder. The parser's source spans are Java `char` offsets for diagnostics. Binding is the first point that knows field capabilities and analyzer identity. Execution can perform local-lexicon I/O for prefixes and positional reads for phrases; an AST alone performs neither.

## Grammar that the parser actually recognizes

The table gives **strict parsing** behavior. Terms can contain Unicode alphanumeric characters; ASCII field identifiers also admit leading `_` as verified by parser tests. Operators in this grammar are punctuation, not English words: `a OR b` is parsed as three terms joined by implicit AND, while `a || b` is an OR.

| Input | Parsed structure | Important consequence |
| --- | --- | --- |
| `alpha`, `title:alpha` | Exact term; field scope around one following primary. | `title:alpha beta` scopes only `alpha`; use `title:(alpha beta)` for both. |
| `alpha beta`, `alpha && beta` | AND; whitespace is implicit AND. | AND has higher precedence than OR. |
| `alpha || beta`, `(alpha || beta) gamma` | OR; parentheses alter grouping. | `a || b c` groups as `a || (b c)`. |
| `+alpha`, `-alpha`, `!alpha` | Required or prohibited occurrence node. | Parsing `-alpha` succeeds, but a pure-negative root has no executable positive anchor. |
| `abc*`, `title:abc*` | Trailing-prefix atom. | `*abc`, `a*b`, and `a*b*` are invalid wildcard shapes. General wildcard syntax is not promised. |
| `"alpha beta"` | Phrase atom retaining text and source span. | A one-token quoted phrase remains a phrase in the syntax tree; binding may reduce it to exact search. |
| `[alpha 0 beta]`, `[alpha 3 beta]` | Ordered two-operand proximity atom with nonnegative distance. | Distance 0 denotes adjacency in parser semantics. Multi-term phrase and proximity execution need positional evidence. |

The parser does not perform language normalization inside quotes. A field's analyzer can remove or expand terms later; positional binding must preserve relevant gaps. A term that parses can still fail when its field lacks `EXACT_TERM_SEARCH`, a prefix field lacks acceptable lexicon evidence, a phrase field lacks `POSITIONAL_SEARCH`, or the chosen analyzer and index are incompatible. Prefix and phrase syntax inside a phrase or proximity operand is not a supported nested query feature. The resident facade rejects general wildcard, range, regex, fuzzy, automaton, match-all, pure-negative and complement-root shapes. An API enum or AST node is not evidence that every shape has an executor.

### Why a negative clause needs an anchor

For a finite posting-driven query, the executor starts from positive posting streams. Let \(U\) be the set of all live documents, and \(P_a\subseteq U\) the documents containing term `a`. A pure negative `-a` would require producing \(U\setminus P_a\), which is a potentially corpus-wide complement rather than a bounded posting-driven candidate set. The current executor does not create that list. A query `b -a` can instead enumerate candidates from \(P_b\) and reject members of \(P_a\); this costs at least the positive-candidate traversal plus membership checks. Each OR branch must have its own positive anchor: `b || -a` cannot use `b` to bound the other branch. Negative prefix clauses with degraded expansion are rejected because an omitted expansion could turn a prohibited hit into a disclosed hit.

## Strict parsing, recovery, and execution policy

`QueryStringParser.parse(input)` uses strict defaults. `STRICT` returns `FAILED` on malformed syntax. `RECOVERING` may produce `RECOVERED` with a syntactically valid AST and structured warnings; resource-limit errors still fail. Recoveries are deterministic and bias toward cheap, narrow term conjunctions. For example, the standalone parser can turn unclosed `"a b` into `a AND b`, or split malformed `a*b` into `a AND b`. It never makes a malformed quote into a phrase or a malformed proximity bracket into a proximity operation.

The resident query-string facade defaults to **strict execution**. Recovered execution must be enabled explicitly in `QueryStringSearchOptions`, and even then the executor rejects recovered invalid wildcard shapes, malformed phrase/proximity-like forms, and unsupported constructs. In particular, a recovered parser AST for `a*b` is **not** permission to execute `a AND b` in the resident search path: binding reports an unsupported shape. This guard prevents a typo from silently changing the meaning of a search, even though a standalone parser can offer a recoverable AST for editing assistance.

| Failure stage | Example | Public interpretation |
| --- | --- | --- |
| Parse | `"a b` under strict mode. | Failed syntax with source-span diagnostics; no executable root. |
| Parse resource bound | More than configured query length or AST nodes. | Failed even in recovering mode; do not retry without a deliberate new budget. |
| Recovered-shape guard | `a*b` under enabled recovery. | AST may exist, but resident execution rejects unsafe semantic reinterpretation. |
| Binding | `title:"a b"` on a non-positional field. | Syntax valid; field capability insufficient for a multi-term phrase. |
| Expansion | `abc*` when required lexicon is unavailable or hard expansion limit is reached. | Fail closed or explicitly reported degraded behavior according to prefix options. |
| Execution | Missing/corrupt required positional evidence. | Fail safely; do not return document-level AND hits as phrase hits. |

## Default parser limits and cost accounting

`QueryParseOptions` bounds one operation. Limits below count Java UTF-16 `char` units where the API says length; a supplementary Unicode character may occupy two units. They are **parser** limits, distinct from query binding's expansion, field, candidate, window, and positional budgets.

| Bound | Strict default |
| --- | ---: |
| Input query length | 4,096 `char` units |
| Parenthesis nesting | 32 |
| AST nodes | 512 |
| Retained diagnostics | 64 |
| Exact/prefix/field token length | 128 `char` units |
| Quoted phrase content | 512 `char` units |
| Alphanumeric runs in one phrase | 64 |
| Proximity distance | 1,024 |
| One proximity operand | 128 `char` units |

Let \(L\) be input length, \(N\) produced AST nodes, \(D\) parenthesis depth, and \(G\) diagnostics retained. Reading the input has lower bound \(\Omega(L)\) for a complete parse; retaining the tree and diagnostics costs \(\Omega(N+G)\) object state. The configured limits bound \(L,N,D,G\) for one parse; they do not bound how many searches an application may submit. The hand-written parser's primary scan advances through source offsets and creates bounded immutable AST nodes, but a single universal \(\Theta(L)\) promise for every malformed recovery path is not established by this chapter. Execution cost is separate: an exact clause traverses the selected postings; a prefix may enumerate \(E\) accepted terms and visit \(\sum_{i=1}^{E} P_i\) postings; a positional clause can inspect additional occurrence records even when few final documents match. Ranked collection depends on the requested one-based window end, not just returned hit count. See [query execution](query-and-lifecycle.md) and [scoring](scoring-and-cost.md) for the corresponding cost terms.

## Execute a fixed query-string example

From the repository root, choose an unused `build/` path. The supported example fixes the query to `alpha beta`, which the parser treats as AND, indexes three fixture documents, closes the writer, reopens the index, and searches:

```console
$ ./gradlew -q :guidance-examples:run --args='search-query --index build/docs-query-language-v2'
search-query: example-id=GE-SEARCH-QUERY-001
search-query: query-kind=query-string
search-query: scoring-model=BM25
search-query: phase=first-open
search-query: first-open-generation=1
search-query: first-open-added-documents=3
search-query: phase=reopen-open
search-query: reopen-generation=1
search-query: query-expression=alpha beta
search-query: total-hits=2
search-query: result-count=2
search-query: query-diagnostic-count=0
search-query: prefix-diagnostic-count=0
```

*Observed and abridged output. Exit status `0`.* The complete output names the two fixture keys and their BM25 scores. Scores in this small corpus are negative because the current BM25 IDF is not clamped; this is a valid mathematical outcome, not a failed query. Do not copy fixture scores into an application acceptance threshold. The command has no general `--query` input; use the public `ResidentTankerKernel.search(String,SearchOptions)` API for application-supplied strings, and inspect its result diagnostics or `UnsupportedQueryException` on rejection.

**Implementation trail:** `QueryStringParserEngine`, `QueryParseOptions`, `QueryStringParserTest`, `QueryStringExactExecutor`, `QueryStringSearchOptions`, `ResidentTankerKernel.search(String,SearchOptions)`, and `SearchExampleCommand`. The parser builds the syntax tree, the binder resolves terms and fields, and the executor evaluates the query.
