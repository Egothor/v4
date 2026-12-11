# Search Examples

## Purpose

Demonstrate the runnable search commands over one deterministic fixture set.

## Command

Run each command with a separate temporary index path:

```bash
./gradlew --no-daemon :guidance-examples:run --args='search-query --index <path>'
./gradlew --no-daemon :guidance-examples:run --args='search-prefix --index <path>'
./gradlew --no-daemon :guidance-examples:run --args='search-phrase --index <path>'
./gradlew --no-daemon :guidance-examples:run --args='search-proximity --index <path>'
./gradlew --no-daemon :guidance-examples:run --args='search-scoring --index <path>'
./gradlew --no-daemon :guidance-examples:run --args='search-failure-diagnostics --index <path>'
```

## What this example demonstrates

- `search-query` runs the fixed query-string expression `alpha beta`.
- `search-prefix` runs the fixed direct prefix query `guid`.
- `search-phrase` runs the fixed phrase expression `"alpha beta"`.
- `search-proximity` runs the fixed bounded ordered proximity expression `[alpha 1 beta]`.
- `search-scoring` applies explicit public BM25 scoring options and prints public hit scores.
- `search-failure-diagnostics` captures safe public diagnostics for the unsupported expression
  `alpha*beta`.

All six commands index `ge5-search-documents-v1`, close the persistent index, reopen it, and then
execute the fixed query or diagnostic probe.

## Expected output shape

The output includes:

- `example-id=GE-SEARCH-*`,
- `fixture-set=ge5-search-documents-v1`,
- `query-kind=...`,
- `query-expression=...`,
- hit counts or `failure-status=failed-closed`,
- public keys and metadata for matching synthetic documents,
- `output-status=demonstration-only-not-production-evidence`.

Scores are public `SearchHit.score` values for the fixed fixture. They are not production ranking
evidence.

## Source code map

- `SearchExampleCommand` owns command dispatch for the six fixed search commands.
- `SearchExampleDocuments` defines the deterministic synthetic fixture corpus.
- `PersistentExampleSupport` opens the persistent index with public query-string, prefix, positional,
  and scoring configuration.
- `SearchHitRenderer` prints stable command output.

## Architectural and performance boundaries

This page is an operator-level verification suite:

- each command exercises fixed query shapes and fixed fixture input;
- the examples validate stable marker-driven output across close/reopen boundaries;
- fixture-size and command order control determinism, not production query diversity.

Performance expectations:

- no live concurrency model is presented,
- no throughput thresholds or latency budgets are claimed,
- no allocator/codec planner tuning claims are derived from this page.

## Matching test

`GuidanceExamplesSearchCommandTest` covers all six commands, expected result counts, diagnostic
markers, safe output, and malformed argument handling.

## Step-by-step flow

1. Create or open the supplied index path.
2. Index the fixed `ge5-search-documents-v1` fixtures.
3. Commit and close the index.
4. Reopen the index through the public resident facade.
5. Execute the fixed query or failure-diagnostic probe.
6. Render deterministic output using only public result and diagnostic APIs.

## Not covered

- arbitrary user query input,
- a production search shell,
- general wildcard, range, fuzzy, regex, unordered proximity, or span syntax,
- mutation examples,
- cleanup or storage-report examples,
- broader failure diagnostics,
- production benchmark, production qualification, release-readiness, or capacity-planning evidence.

## Related reading

- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)
- [Command reference](../reference/command-reference.md)
- [Example catalog reference](../reference/example-catalog.md)
