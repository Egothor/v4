# `cleanup-dry-run`

## Purpose

Show `GE-CLEANUP-DRY-RUN-001` and confirm cleanup behavior is maintenance-only while
logical search state remains unchanged in dry-run mode.

## What the reader will learn

- how to run maintenance without file deletion,
- how to preserve logical correctness checks around maintenance,
- where cleanup assertions are placed in an executable example flow.

## Prerequisites

- A writable index directory path.
- Baseline deterministic keyed fixtures.

## Exact Gradle command

- `./gradlew --no-daemon :guidance-examples:run --args='cleanup-dry-run --index /tmp/guidance-examples-cleanup-dry-run-index'`

## Expected stable output

- first-open, delete, and update lifecycle counters,
- cleanup mode header with dry-run marker,
- deterministic candidate summary,
- pre-cleanup and post-cleanup exact-search confirmation lines.

## Walkthrough

1. `GuidanceExamplesCli` dispatches to `CleanupDryRunCommand`.
2. `CleanupDryRunCommand.execute(...)` validates `--index`.
3. `CleanupDryRunExampleDocuments.seededMutations()` seeds deterministic fixtures.
4. `CleanupExampleSupport.performLifecycleMutations(...)` applies baseline mutations, then
   `kernel.deleteByDocumentKey(...)` and `kernel.updateByDocumentKey(...)`.
5. `PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(...)` runs exact checks before cleanup.
6. `CleanupExampleSupport.performCleanup(...)` calls `kernel.cleanupPersistentStorage(...)`
   through dry-run options.
7. `PersistentExampleSupport.reopenAndSearchWithDocumentKeyLifecycle(...)` runs exact checks again after maintenance.
8. `CleanupResultRenderer.renderCleanupSummary(...)` and `SearchHitRenderer.renderSearchPhaseOutput(...)`
   print deterministic result lines.

## Why this is a maintenance example

Cleanup does not alter logical visibility directly.
It is not repair, rollback, or active-state discovery.
The command proves this by repeating exact checks before and after maintenance and asserting no
search-state drift.

## Source code map

- `GuidanceExamplesMain`
- `GuidanceExamplesCli`
- `CleanupDryRunCommand`
- `CleanupExampleSupport`
- `CleanupDryRunExampleDocuments`
- `PersistentExampleSupport`
- `CleanupResultRenderer`
- `SearchHitRenderer`
- `GuidanceText`

## Matching test

- `GuidanceExamplesCleanupDryRunCommandTest#cleanupDryRunCommandClassifiesCandidatesAndConfirmsReopenState`

## What is intentionally not demonstrated

- no query-string/prefix/phrase/proximity query variants.
- no production cleanup, storage-report, diagnostics, or filesystem validation tooling.

## Related reading

- [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)
- [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)
- [Cleanup, storage visibility, and diagnostics](cleanup-storage-diagnostics.md)
- [Guidance examples source map](../reference/source-map.md)
- [Recipe: run cleanup dry-run](../cookbook/run-cleanup-dry-run.md)
- [Troubleshooting: cleanup dry-run is misunderstood](../troubleshooting/cleanup-dry-run-is-misunderstood.md)
