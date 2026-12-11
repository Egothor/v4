# `document-key-lifecycle`

## Purpose

Show `GE-DOCUMENT-KEY-LIFECYCLE-001` and demonstrate external-visible lifecycle operations:
delete by key, update by key, add-or-update by key, close/reopen, and exact-search confirmation.

## What the reader will learn

- how `DocumentKey` is used for deterministic delete/update/add-or-update,
- why update is represented as delete plus add,
- how add-or-update replaces an existing keyed document and adds a missing keyed document,
- how logical state is validated after persistence boundary.

## Prerequisites

- A writable index directory path.
- Existing keyed fixture values and deterministic search terms.

## Exact Gradle command

- `./gradlew --no-daemon :guidance-examples:run --args='document-key-lifecycle --index /tmp/guidance-examples-document-key-lifecycle-index'`

## Expected stable output

- first-open mutation counters,
- delete-by-key counters,
- update-by-key counters,
- add-or-update counters for one replacement and one missing-key addition,
- reopen phase verification for terms that should:
  - disappear (deleted),
  - appear via replacement,
  - disappear after add-or-update replacement,
  - appear after add-or-update replacement,
  - appear after add-or-update missing-key addition,
  - remain unaffected.

## Walkthrough

1. `GuidanceExamplesCli` dispatches to `DocumentKeyLifecycleCommand`.
2. `DocumentKeyLifecycleCommand.execute(...)` validates `--index`.
3. `DocumentKeyLifecycleExampleDocuments.seededMutations()` provides deterministic keyed fixtures.
4. `DocumentKeyLifecycleCommand.runLifecycle(...)` applies the seeded baseline mutations, then runs
   `kernel.deleteByDocumentKey(...)`, `kernel.updateByDocumentKey(...)`, and
   `kernel.addOrUpdateDocumentsByDocumentKey(...)` in one committed session.
5. `PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(...)` runs exact checks for:
   - deleted term,
   - updated term,
   - retained term,
   - add-or-update original term,
   - add-or-update replacement term,
   - add-or-update added term.
6. `SearchHitRenderer.renderSearchPhaseOutput(...)` prints deterministic hit lines.

## Lifecycle semantics explained

`deleteByDocumentKey` changes logical visibility of the keyed document.
`updateByDocumentKey` is performed as delete plus add, rather than in-place posting rewrites.
`addOrUpdateDocumentsByDocumentKey` is shown with one existing key and one missing key: the existing
key clears old live content and adds replacement content, while the missing key is added as a new
keyed document.
The example does not assert internal storage page behavior; it validates logical search state only.

## Source code map

- `GuidanceExamplesMain`
- `GuidanceExamplesCli`
- `DocumentKeyLifecycleCommand`
- `DocumentKeyLifecycleExampleDocuments`
- `PersistentExampleSupport`
- `SearchHitRenderer`
- `GuidanceText`

## Matching test

- `GuidanceExamplesDocumentKeyLifecycleCommandTest#documentKeyLifecycleCommandDeletesAndUpdatesByDocumentKeyAndReopens`

## What is intentionally not demonstrated

- no cleanup file deletion,
- no query-string/prefix/phrase/proximity,
- no standalone production mutation tooling,
- no storage accounting report.

## Related reading

- [DocumentKey mutations](../concepts/document-key-mutations.md)
- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)
- [Guidance examples source map](../reference/source-map.md)
- [Recipe: delete, update, and add-or-update by DocumentKey](../cookbook/delete-and-update-by-document-key.md)
- [Troubleshooting: DocumentKey mutation does not match](../troubleshooting/document-key-mutation-does-not-match.md)
