# Recipe: index metadata-only documents

## Purpose

Index documents that rely on searchable text plus `DocumentMetadata`, with no `DocumentKey`, to validate result materialization in isolation from key-based mutation.

## When to use this recipe

Use when you need reproducible materialized search output and do not require keyed delete/update in that flow.

## Public/facade APIs and guidance classes involved

- `IndexMetadataExactCommand`
- `MetadataExactExampleDocuments`
- `PersistentExampleSupport.openAndIndex(...)`
- `SearchHitRenderer`
- public metadata-bearing result model from public/facade search APIs.

## Step-by-step outline

1. Keep fixture input keyless and deterministic.
2. Index metadata-bearing fixtures.
3. Close and reopen the index path.
4. Run exact search for a controlled term.
5. Verify output contains expected metadata payloads and not expected key-based lifecycle markers.

## Command

- `./gradlew --no-daemon :guidance-examples:run --args='index-metadata-exact --index /tmp/guidance-examples-index-metadata'`

## Matching test

- `GuidanceExamplesIndexMetadataExactCommandTest#indexMetadataExactCommandIndexesMetadataOnlyDocsCloseReopenAndSearch`

## Common pitfalls

- assuming absent key values can still be addressed by `deleteByDocumentKey` or `updateByDocumentKey`,
- treating metadata as routing identity,
- asserting on key-like formatting for keyless records.

## What this recipe does not cover

- DocumentKey-driven mutation APIs,
- cleanup policy details,
- parser or ranking behavior.

## Related pages

- [`index-metadata-exact`](../examples/index-metadata-exact.md)
- [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [Recipe: render search results safely](render-search-results.md)
- [Troubleshooting: metadata is not rendered](../troubleshooting/metadata-is-not-rendered.md)
