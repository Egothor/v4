# `index-keyed-exact`

## Purpose

Show `GE-INDEX-KEYED-EXACT-001` as the minimal full persistence proof:
create/open index, index deterministic keyed documents, close/reopen, exact search, verify stable hits.

## What the reader will learn

- how keyed documents are represented for deterministic updates and targeting,
- why close/reopen is part of the demonstration,
- what exact search output means at guidance level.

## Prerequisites

- A writable index directory path.
- No external data ingestion.
- Public `org.egothor.kernel.resident` APIs available through module dependencies.

## Exact Gradle command

- `./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index /tmp/guidance-examples-index'`

## Expected stable output

- command and example id headers,
- first-open and reopen generation counters,
- mutation counters for first mutation phase,
- deterministic hit count,
- hit line order as emitted by stable renderer.

## Walkthrough

1. `GuidanceExamplesMain` routes through `GuidanceExamplesCli`.
2. `IndexKeyedExactCommand.execute(...)` validates `--index`.
3. `PersistentExampleSupport.indexAndClose` opens/creates the index root and commits deterministic mutations.
4. `KeyedExactExampleDocuments.mutations()` provides deterministic keyed fixtures.
5. `PersistentExampleSupport.reopenAndSearch(...)` opens the committed index and executes exact search for one controlled term.
6. `SearchHitRenderer.renderExampleOutput(...)` prints public hit materialization.

## Why this command was chosen first

This command proves the minimal persistence lifecycle and deterministic exact retrieval without mutation complexity.
Once close/reopen correctness is visible with exact queries, mutation and cleanup examples can build safely on the same pattern.

## Source code map

- `GuidanceExamplesMain`
- `GuidanceExamplesCli`
- `IndexKeyedExactCommand`
- `KeyedExactExampleDocuments`
- `PersistentExampleSupport`
- `SearchHitRenderer`
- `GuidanceText`

## Matching test

- `GuidanceExamplesIndexKeyedExactCommandTest#indexKeyedExactCommandIndexesCloseReopenAndSearch`

## What is intentionally not demonstrated

- no query-string/prefix/phrase/proximity APIs,
- no delete/update flow,
- no cleanup file deletion.

## Related reading

- [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md)
- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)
- [Guidance examples source map](../reference/source-map.md)
- [Recipe: index keyed documents](../cookbook/index-keyed-documents.md)
- [Recipe: run exact search](../cookbook/run-exact-search.md)
- [Recipe: render search results safely](../cookbook/render-search-results.md)
- [Troubleshooting: search result is missing](../troubleshooting/search-result-is-missing.md)
