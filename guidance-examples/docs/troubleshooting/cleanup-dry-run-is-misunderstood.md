# Troubleshooting: cleanup dry-run is misunderstood

## Purpose

Clarify common expectations confusion around cleanup dry-run behavior in guidance examples.

## Symptom

- expecting file deletion after dry-run,
- expecting repair or rollback behavior,
- expecting logical active state to be rebuilt by cleanup output.

## Likely causes

- dry-run scope not treated as reporting-only,
- conflating maintenance reporting with committed visibility semantics,
- ignoring pre/post exact search invariance assertion.

## What to inspect first

1. Verify the command used is `cleanup-dry-run` and not a destructive cleanup variant.
2. Confirm the output includes dry-run marker text.
3. Compare exact search output before and after cleanup call.
4. Confirm lifecycle mutation preceding cleanup is committed through reopen checks.

## Related command and test

- command: `cleanup-dry-run`
- test: `GuidanceExamplesCleanupDryRunCommandTest#cleanupDryRunCommandClassifiesCandidatesAndConfirmsReopenState`

## Related concept

- [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Safe bug-report checklist

- exact dry-run output section,
- whether search output is unchanged across baseline and post-cleanup checks,
- candidate summary lines,
- command exit status.

## What not to include

- claiming change signals in search output as proof of cleanup correctness,
- importing private file-system assumptions into the root cause,
- absolute local paths unless explicitly required by the reporter.

## Next step

- If cleanup invariance is correct but output is noisy, use the output hygiene troubleshooting page.
