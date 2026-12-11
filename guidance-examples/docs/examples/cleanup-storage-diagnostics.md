# Cleanup, storage visibility, and diagnostics

## Purpose

Show cleanup execution, storage visibility, and aggregate operator diagnostics through public
Guidance Examples command output.

The page covers:

- `GE-CLEANUP-EXECUTE-001`,
- `GE-STORAGE-REPORT-001`,
- `GE-OPERATOR-DIAGNOSTICS-001`.

## What the reader will learn

- how delete-mode cleanup is invoked as explicit maintenance,
- how storage visibility is rendered from the public cleanup result,
- how aggregate diagnostics are rendered from the public resident diagnostics snapshot,
- why these outputs are programmer documentation only.

## Prerequisites

- A writable scratch index directory path that is empty or does not yet exist.
- No production data.

## Gradle command

- `./gradlew --no-daemon :guidance-examples:run --args='cleanup-execute --index /tmp/guidance-examples-cleanup-execute-index'`
- `./gradlew --no-daemon :guidance-examples:run --args='storage-report --index /tmp/guidance-examples-storage-report-index'`
- `./gradlew --no-daemon :guidance-examples:run --args='diagnostics --index /tmp/guidance-examples-diagnostics-index'`

## Expected stable output

`cleanup-execute` prints:

- deterministic lifecycle counters,
- delete-mode cleanup result counters,
- deleted candidate count,
- exact-search verification before and after cleanup.

`storage-report` prints:

- retained generation and retained file counts,
- obsolete candidate count,
- unknown and suspicious unknown counters,
- warning and retry counters,
- retained and deleted byte counters from the public cleanup dry-run result.

`diagnostics` prints:

- persistent lifecycle marker,
- manifest generation and aggregate live/deleted document counts,
- aggregate query flags,
- aggregate storage counters,
- diagnostic message count.

## Walkthrough

1. `GuidanceExamplesCli` dispatches to `CleanupExecuteCommand`, `StorageReportCommand`, or
   `DiagnosticsCommand`.
2. `CleanupExampleSupport.performLifecycleMutations(...)` creates deterministic cleanup candidates
   with public document-key lifecycle APIs.
3. The cleanup and visibility commands reject non-empty existing roots so delete-mode cleanup stays limited to
   example-owned scratch data.
4. `cleanup-execute` calls public delete-mode cleanup and then repeats exact-search verification.
5. `storage-report` calls public dry-run cleanup and renders only public result counters.
6. `diagnostics` calls the public diagnostics snapshot method and renders aggregate fields only.

## Maintenance boundary

Cleanup remains explicit maintenance.
It is not commit, repair, rollback, active-state discovery, or filesystem validation.

`storage-report` is a small example report over public cleanup result fields.
It is not storage-overhead evidence, capacity-planning proof, or storage/cache portability evidence.

`diagnostics` is aggregate operator-facing programmer documentation.
It is not production qualification evidence or fsck proof.

## Source code map

- `GuidanceExamplesMain`
- `GuidanceExamplesCli`
- `CleanupExecuteCommand`
- `StorageReportCommand`
- `DiagnosticsCommand`
- `CleanupExampleSupport`
- `CleanupDryRunExampleDocuments`
- `PersistentExampleSupport`
- `CleanupResultRenderer`
- `SearchHitRenderer`
- `GuidanceText`

## Matching test

- `GuidanceExamplesCleanupDryRunCommandTest#cleanupExecuteCommandDeletesEligibleCandidatesAndPreservesLogicalSearchState`
- `GuidanceExamplesCleanupDryRunCommandTest#storageReportCommandRendersPublicCleanupVisibilityWithoutProductionClaims`
- `GuidanceExamplesCleanupDryRunCommandTest#diagnosticsCommandRendersPublicAggregateSnapshotWithoutPhysicalIdentity`

## What is intentionally not demonstrated

- no broader failure workflow,
- no bug-report-template command,
- no direct persistent-file parsing,
- no stable physical document identity,
- no production cleanup, storage, diagnostics, or filesystem validation tooling.

## Related reading

- [`cleanup-dry-run`](cleanup-dry-run.md)
- [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)
- [Logical state and storage surfaces](../concepts/logical-state-and-storage-surfaces.md)
- [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)
- [Command reference](../reference/command-reference.md)
- [Public API boundaries for guidance examples](../reference/public-api-boundaries.md)
