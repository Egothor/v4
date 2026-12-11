# Search and result materialization

## Purpose

Describe search entry points used by guidance examples and how result materialization is interpreted.

## Result flow diagram

```mermaid
flowchart TD
    A[Exact search request] --> B[Public facade search API]
    B --> C[SearchHit result list]
    C --> D[Render key when key is present]
    C --> E[Render DocumentMetadata when present]
    C --> F[Render score/diagnostics when exposed by API]
    D --> G[Copyable deterministic test assertions]
    E --> G
    F --> G
    G --> H[Command output markers for integration checks]
```

This diagram intentionally models the public contract used by examples, not an internal index format.

## What the reader will learn

- why exact search is used in early examples,
- what a public hit record means at integration level,
- how to read score, metadata, and diagnostics from example output,
- what is not promised by these example lines.

## Exact search rationale

Early examples use exact search because it has deterministic term matching behavior and maps cleanly to
small, reproducible fixtures.

It remains the baseline for lifecycle examples. Search commands add fixed query-string,
prefix, phrase, proximity, scoring, and failed-query diagnostic examples over a small synthetic
fixture set.

## What exact search demonstrates vs. what it does not

- It demonstrates that an index can return deterministic matches after close/reopen.
- It demonstrates stable hit materialization for keyed and metadata flows.
- It demonstrates the same exact-search pattern over the source documentation corpus.
- It does not define query parser behavior, full-text ranking policy, or production-scale quality.
- It is not a benchmark statement.

## Output interpretation

Each example prints deterministic markers such as:

- `example-id`
- `generation`, `mutation` counters,
- `hits`
- hit lines with `score`, `key` or `metadata`.

These are **programming guide anchors**, not storage-format internals.

Treat the printed markers as test fixtures for verification and reproduction:

- verify command success/failure,
- verify expected key/content presence,
- verify post-reopen invariance of logical state.

## Score and diagnostics

Where public APIs expose score or diagnostics, they are rendered in a stable textual form for copy/paste in tests.
No hidden performance interpretation should be inferred from these example lines.

## Query Variants

The search commands are:

- `search-query`
- `search-prefix`
- `search-phrase`
- `search-proximity`
- `search-scoring`
- `search-failure-diagnostics`

They use fixed expressions and public/facade APIs. They do not accept arbitrary query text and do
not claim support for general wildcard, range, fuzzy, regex, unordered proximity, or span syntax.

## Related examples

- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [`index-metadata-exact`](../examples/index-metadata-exact.md)
- [Index the guidance documentation corpus](../examples/index-docs-corpus.md)
- [Search Examples](../examples/search-examples.md)
- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [`cleanup-dry-run`](../examples/cleanup-dry-run.md)

- [Guidance examples data model overview](data-model-overview.md)
- [Identity, evidence, and result materialization](identity-vs-evidence-vs-materialization.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Limitations

- no arbitrary query shell,
- no general parser-family coverage beyond the fixed search commands,
- no analyzer internals exposed here.

## Next reading

- Review example walkthroughs for fixture-level exact term choices:
  - [`index-keyed-exact`](../examples/index-keyed-exact.md)
  - [`index-metadata-exact`](../examples/index-metadata-exact.md)
  - [Index the guidance documentation corpus](../examples/index-docs-corpus.md)
  - [Search Examples](../examples/search-examples.md)
- [DocumentKey mutations](document-key-mutations.md)
- [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)
- Recipe pages:
  - [Recipe: run exact search](../cookbook/run-exact-search.md)
  - [Recipe: render search results safely](../cookbook/render-search-results.md)
- Troubleshooting:
  - [Troubleshooting: search result is missing](../troubleshooting/search-result-is-missing.md)

### Token positions in quoted phrases

Quoted phrases use the index analyzer's relative token positions. For example, when the
analyzer removes `the`, the phrase `"alpha the beta"` requires `beta` two token positions
after `alpha`. The removed middle token's identity is unavailable if the field omitted
it. The phrase `"alpha beta"` requires adjacent positions. Membership and occurrence counts
use these same offsets. This supersedes the earlier G8 behavior that compacted retained
query terms to consecutive positions.
