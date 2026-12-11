# `index-metadata-exact`

## Purpose

Show `GE-INDEX-METADATA-EXACT-001` and confirm that documents with metadata-only payloads are
searchable and materializable after persistence boundary crossing.

## What the reader will learn

- why metadata is hit materialization payload,
- why this example intentionally omits `DocumentKey`,
- how exact search remains stable for keyless documents.

## Prerequisites

- A writable index directory path.
- No external parser input required.
- Existing `GuidanceText` term constants for deterministic query term selection.

## Exact Gradle command

- `./gradlew --no-daemon :guidance-examples:run --args='index-metadata-exact --index /tmp/guidance-examples-metadata-index'`

## Expected stable output

- example id and fixture-set header,
- first-open generation and mutation counters,
- reopen generation and mutation counters,
- hit count and deterministic hit lines that include metadata.

## Walkthrough

1. `GuidanceExamplesMain` routes `index-metadata-exact` through `GuidanceExamplesCli`.
2. `IndexMetadataExactCommand.execute(...)` validates `--index`.
3. `PersistentExampleSupport.indexAndClose` opens/creates the index root and commits deterministic fixtures.
4. `MetadataExactExampleDocuments.mutations()` supplies fixtures with metadata and no key.
5. `PersistentExampleSupport.reopenAndSearch(...)` opens a committed index handle and executes exact query.
6. `SearchHitRenderer.renderExampleOutput(...)` prints metadata-oriented hit output.

## Why no DocumentKey in this example

These fixtures intentionally exclude `DocumentKey` so that the flow can isolate materialization behavior:
results are still meaningful through metadata, while keyed mutation APIs are not available for these records.

This preserves a clear teaching distinction between identity and materialized payload.

## Source code map

- `GuidanceExamplesMain`
- `GuidanceExamplesCli`
- `IndexMetadataExactCommand`
- `MetadataExactExampleDocuments`
- `PersistentExampleSupport`
- `SearchHitRenderer`
- `GuidanceText`

## Matching test

- `GuidanceExamplesIndexMetadataExactCommandTest#indexMetadataExactCommandIndexesMetadataOnlyDocsCloseReopenAndSearch`

## What is intentionally not demonstrated

- no keyed delete/update,
- no cleanup flow,
- no query parser variants.

## Related reading

- [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)
- [Guidance examples source map](../reference/source-map.md)
- [Recipe: index metadata-only documents](../cookbook/index-metadata-only-documents.md)
- [Recipe: run exact search](../cookbook/run-exact-search.md)
- [Recipe: render search results safely](../cookbook/render-search-results.md)
- [Troubleshooting: metadata is not rendered](../troubleshooting/metadata-is-not-rendered.md)
