# Recipe: run exact search

## Purpose

Run exact-match search for deterministic verification after indexing and persistence boundary transitions.

## When to use this recipe

Use this first when you need stable assertions for seeded fixtures and close/reopen correctness.

## Public/facade APIs and guidance classes involved

- `PersistentExampleSupport.reopenAndSearch...(...)` helper methods
- command implementations with `--index` flow,
- public/facade search API search entry point.
- `SearchHitRenderer` for output shaping.

## Step-by-step outline

1. Build or pick deterministic fixture content in the command’s document helper.
2. Index and close the current index context.
3. Reopen index from the same path.
4. Execute exact search with a fixed known term and assert hit count or key/metadata presence.
5. Include a pre-change and post-change search if the command includes mutation phases.

## Command

- Implemented exact-search examples are:
  - `index-keyed-exact`
  - `index-metadata-exact`
  - `index-docs-corpus`

Example:

- `./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index /tmp/guidance-examples-index'`

`document-key-lifecycle` and `cleanup-dry-run` also use exact checks, but those commands belong to
mutation and cleanup walkthroughs rather than the consolidated exact-search slice.

## Input families

- `index-keyed-exact` uses the small `ge2-keyed-documents-v1` fixture family and renders
  `DocumentKey` values in hits.
- `index-metadata-exact` uses the small `ge2-metadata-documents-v1` fixture family and intentionally
  omits `DocumentKey` values so metadata materialization is visible.
- `index-docs-corpus` indexes source Markdown documentation files as ordinary UTF-8 text and uses
  relative documentation paths as keys.

## Matching test

- command-specific tests linked in each walkthrough, for example:
  - `GuidanceExamplesIndexKeyedExactCommandTest#indexKeyedExactCommandIndexesCloseReopenAndSearch`

## Common pitfalls

- expecting query parser semantics from early exact-search examples,
- interpreting exact search markers as storage internals,
- ignoring that close/reopen is required when validating durability.

## What this recipe does not cover

- query-string, prefix, phrase, or proximity behavior,
- scoring diagnostics,
- analyzer migration behavior,
- production ranking calibration.

## Related pages

- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Troubleshooting: search result is missing](../troubleshooting/search-result-is-missing.md)
- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)

## Architectural and cost posture

This recipe demonstrates durable contract verification, not query engine optimization.

- fixed fixture scale and fixed query expressions are used deliberately to keep regressions reproducible;
- the runtime sequence enforces close/reopen before final assertions to separate in-memory behavior from committed behavior;
- outputs are interpreted as verification evidence, not ranking or capacity guarantees.

Observed runtime profile:

- deterministic serial execution,
- no benchmark claims on allocation or throughput,
- no production concurrency assumptions.
