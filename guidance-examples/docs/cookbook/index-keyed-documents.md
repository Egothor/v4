# Recipe: index keyed documents

## Purpose

Index deterministic documents with explicit `DocumentKey` values so lifecycle operations can target specific records.

## When to use this recipe

Use when your integration needs stable external identity for delete/update/add-or-update operations
and exact post-reopen verification.

## Public/facade APIs and guidance classes involved

- `IndexKeyedExactCommand`
- `KeyedExactExampleDocuments`
- `PersistentExampleSupport.openAndIndex(...)`
- `SearchHitRenderer.render...`
- public `DocumentKey` types in public/facade ingestion/search modules.

## Step-by-step outline

1. Use a deterministic key set from fixture values.
2. Build and apply a mutation batch in `KeyedExactExampleDocuments`.
3. Index the mutations through public command helpers.
4. Close and reopen the index path.
5. Run exact search for known term(s) and assert expected result markers.

## Command

- `./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index /tmp/guidance-examples-index-keyed'`

## Matching test

- `GuidanceExamplesIndexKeyedExactCommandTest#indexKeyedExactCommandIndexesCloseReopenAndSearch`

## Common pitfalls

- assuming `DocumentKey` is optional for delete/update/add-or-update flows,
- asserting hit order without checking the command-specific rendering order,
- using mutable fixture data that changes between runs.

## What this recipe does not cover

- metadata-only document flow,
- keyless materialization,
- cleanup dry-run interpretation.

## Related pages

- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [Recipe: delete, update, and add-or-update by DocumentKey](delete-and-update-by-document-key.md)
- [Troubleshooting: DocumentKey mutation does not match](../troubleshooting/document-key-mutation-does-not-match.md)
