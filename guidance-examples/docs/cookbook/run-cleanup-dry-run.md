# Recipe: run cleanup dry-run

## Purpose

Run cleanup inspection in dry-run mode and confirm logical search behavior remains unchanged.

## When to use this recipe

Use this when you need maintenance visibility without committing file-system-level deletion and want to classify candidate classes first.

## Public/facade APIs and guidance classes involved

- `CleanupDryRunCommand`
- `CleanupDryRunExampleDocuments`
- `CleanupResultRenderer`
- `PersistentExampleSupport` lifecycle helpers
- public `cleanup` options exercised in dry-run mode.

## Step-by-step outline

1. Index keyed fixtures and perform deterministic keyed lifecycle mutation.
2. Close and reopen index state.
3. Run exact search baseline checks (before maintenance).
4. Execute cleanup in dry-run mode and capture candidate reporting.
5. Run exact search again and compare visible logical state.
6. Assert baseline and post-cleanup result equivalence at the command output level.

## Command

- `./gradlew --no-daemon :guidance-examples:run --args='cleanup-dry-run --index /tmp/guidance-examples-cleanup'`

## Matching test

- `GuidanceExamplesCleanupDryRunCommandTest#cleanupDryRunCommandClassifiesCandidatesAndConfirmsReopenState`

## Common pitfalls

- interpreting dry-run as deletion or repair,
- expecting active-state reconstruction from directory content,
- using cleanup output as proof of ranking or correctness of prior operations.

## What this recipe does not cover

- delete-mode cleanup,
- storage accounting output,
- production maintenance automation policies.

## Related pages

- [`cleanup-dry-run`](../examples/cleanup-dry-run.md)
- [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)
- [Troubleshooting: cleanup dry-run is misunderstood](../troubleshooting/cleanup-dry-run-is-misunderstood.md)

## Architectural and cost posture

This recipe validates maintenance visibility only:

- cleanup candidates are discovered for operator inspection;
- no committed storage layout changes are made in dry-run mode;
- query semantics are re-run to prove logical visibility remains stable.

Performance interpretation:

- execution is bounded by the command-local fixture size;
- cleanup candidate output is documentation-grade, not an SLO signal;
- no parallel cleanup assertions are implied by this recipe.
