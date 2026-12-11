# Choosing cleanup usage in guidance examples

## Purpose

Help you decide when to run cleanup dry-run, delete-mode cleanup, storage visibility, or aggregate
diagnostics in Guidance Examples.

## What the reader will learn

- when cleanup dry-run is useful,
- when delete-mode cleanup is useful in the example suite,
- when storage visibility and aggregate diagnostics are useful,
- when cleanup is a maintenance action,
- what cleanup is not,
- how dry-run fits into correctness checks.

## When cleanup-dry-run is useful

Use cleanup-dry-run when you have produced obsolete artifacts through mutations and want to verify
maintenance classification without altering committed logical state.

In this slice, this is used after delete/update lifecycle steps to validate command wiring and
reporting.

## When cleanup-execute is useful

Use `cleanup-execute` when you need to see the public delete-mode cleanup result on a deterministic
scratch index.
The command repeats exact-search checks before and after cleanup so the maintenance boundary remains
visible.

## When storage-report and diagnostics are useful

Use `storage-report` when you want bounded storage visibility from the public cleanup result.
Use `diagnostics` when you want aggregate public resident diagnostics for the same deterministic
fixture flow.

## What cleanup is (and is not)

Cleanup in these examples is explicit maintenance, not:

- commit,
- repair,
- rollback,
- active-state discovery from directory contents.

It is not a replacement for logical state validation.

## Why dry-run should not change search

Dry-run output is expected to report candidate classes only.
The example verifies that exact search results before and after dry-run are equivalent.
If search state changes, the command output should be investigated as a behavior regression.

## Pitfalls

- treating cleanup as logical deletion,
- inferring live active state from directory content alone,
- converting candidate reporting into production storage claims,
- treating aggregate diagnostics as filesystem validation proof.

## Recommended mapping

- run cleanup dry-run after the logical lifecycle is already provable with close/reopen checks,
- run cleanup execution only on example-owned scratch roots,
- use storage visibility and diagnostics output as programmer documentation,
- use post-maintenance search invariants as your safety assertion,
- keep production cleanup policy, storage accounting, and filesystem validation outside Guidance
  Examples.

## Recommended reading

- [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)
- [Cleanup dry-run example](../examples/cleanup-dry-run.md)
- [Cleanup, storage visibility, and diagnostics](../examples/cleanup-storage-diagnostics.md)
- [DocumentKey mutations](../concepts/document-key-mutations.md)
- [Recipe: run cleanup dry-run](../cookbook/run-cleanup-dry-run.md)
- [Troubleshooting: cleanup dry-run is misunderstood](../troubleshooting/cleanup-dry-run-is-misunderstood.md)

## Related reading

- [Choosing a DocumentKey mutation pattern](choosing-mutation-pattern.md)
- [Non-goals and current limits](../reference/non-goals-and-limits.md)

## Architectural and performance implications

Cleanup in this module is a verifiable maintenance slice:

- dry-run is for candidate classification and state-inspection confidence only;
- delete-mode cleanup is for bounded operational cleanup demonstration;
- both are kept outside the persistence invariant proof path.

Performance constraints used for claims:

- command output and invariants are serially validated;
- no durability or capacity throughput claims are made from these examples;
- storage visibility output is documentary, not a replacement for filesystem integrity tooling.
