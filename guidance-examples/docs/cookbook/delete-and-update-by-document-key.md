# Recipe: delete, update, and add-or-update by DocumentKey

## Purpose

Exercise deterministic lifecycle operations where key-based visibility changes must be validated through exact search.

## When to use this recipe

Use when your integration needs to prove:

- logical delete through API-level key targeting,
- replacement by key using public update flow,
- replacement or insertion using public add-or-update flow,
- post-reopen invariants for visibility.

## Public/facade APIs and guidance classes involved

- `DocumentKeyLifecycleCommand`
- `DocumentKeyLifecycleExampleDocuments`
- `PersistentExampleSupport` mutation and search methods
- key-based mutation APIs in public kernel entry points
- `SearchHitRenderer`

## Step-by-step outline

1. Index baseline deterministic keyed documents with predictable keys.
2. Close and reopen the index path.
3. Run `deleteByDocumentKey` against the target key.
4. Run `updateByDocumentKey` with replacement content.
5. Run `addOrUpdateDocumentsByDocumentKey` with one existing key and one missing key.
6. Close and reopen again to assert persisted logical state.
7. Run exact searches for:
   - deleted terms (must be absent),
   - replacement terms (must be present),
   - add-or-update old terms (must be absent),
   - add-or-update replacement terms (must be present),
   - add-or-update added terms (must be present),
   - untouched terms (must remain).

## Command

- `./gradlew --no-daemon :guidance-examples:run --args='document-key-lifecycle --index /tmp/guidance-examples-lifecycle'`

## Matching test

- `GuidanceExamplesDocumentKeyLifecycleCommandTest#documentKeyLifecycleCommandDeletesAndUpdatesByDocumentKeyAndReopens`

## Common pitfalls

- using metadata-only documents in key mutation paths,
- validating only one lifecycle boundary and skipping reopen,
- expecting add-or-update missing keys to behave like missing-key update failures,
- expecting physical posting changes as immediate proof.

## What this recipe does not cover

- delete-mode cleanup,
- full storage accounting,
- prefix/proximity/fuzzy behavior.

## Related pages

- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)
- [Troubleshooting: DocumentKey mutation does not match](../troubleshooting/document-key-mutation-does-not-match.md)
