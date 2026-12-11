# Cleanup and storage maintenance

## Purpose

Explain why cleanup is maintenance and how the cleanup examples use dry-run, delete-mode cleanup,
storage visibility, and diagnostics through public APIs.

## Maintenance flow diagram

```mermaid
flowchart TD
    A[Committed logical state] --> B[Run cleanup through public API]
    B --> C{Mode}
    C --> D[Dry-run classification]
    C --> E[Delete-mode maintenance]
    D --> F[Render public cleanup result]
    E --> F
    F --> G[exact search before cleanup]
    G --> H[exact search after cleanup]
    H --> I[Search results remain stable]
```

This diagram emphasizes that dry-run and invariant search checks are user-facing validation, not a replacement for production policy.

## What the reader will learn

- cleanup as explicit post-persistence maintenance,
- dry-run and delete-mode behavior,
- storage visibility through public cleanup result counters,
- diagnostics through public aggregate snapshots,
- what cleanup is not in this slice,
- why logical query state is verified after maintenance.

## Maintenance semantics

Cleanup is command-driven maintenance over committed data layout.
In these examples, it is used to classify maintenance candidates in dry-run mode and to execute
delete-mode cleanup on an example-owned scratch root.

It is intentionally presented as a separate concern from:

- commit/publish,
- rollback/repair,
- active-state discovery from directory contents.

## Dry-run behavior

`cleanup-dry-run` uses a dry-run public option.
The examples check for explicit output that:

- cleanup can identify candidate classes,
- no actual file deletion is performed.

That check is part of bug-report reproducibility and test expectation.

## Delete-mode cleanup behavior

`cleanup-execute` uses the public default cleanup policy.
It creates deterministic cleanup candidates, runs delete-mode cleanup, and then repeats exact-search
checks so the example remains about maintenance rather than logical mutation.

## Storage visibility and diagnostics

`storage-report` renders only public cleanup result fields from a dry-run pass.
It does not infer active state from directory contents or parse persistent files.

`diagnostics` renders aggregate public diagnostics from the resident kernel.
It does not print per-document physical identity or filesystem validation proof.

## Why this is checked after reopen

The examples close and reopen between lifecycle phases and before search checks.
This verifies that logical state assertions survive persistence boundaries independent of maintenance scheduling.

## What this does not cover

- production cleanup tooling,
- production storage-overhead evidence,
- filesystem validation proof,
- repair or rollback.

## Related examples

- [`cleanup-dry-run`](../examples/cleanup-dry-run.md)
- [Cleanup, storage visibility, and diagnostics](../examples/cleanup-storage-diagnostics.md)
- [Non-goals and current limits](../reference/non-goals-and-limits.md)

- [Logical state and storage surfaces](logical-state-and-storage-surfaces.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Next reading

- [Command reference](../reference/command-reference.md)
- [Public API boundaries for guidance examples](../reference/public-api-boundaries.md)
- [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)
- Recipe page:
  - [Recipe: run cleanup dry-run](../cookbook/run-cleanup-dry-run.md)
- Troubleshooting:
  - [Troubleshooting: cleanup dry-run is misunderstood](../troubleshooting/cleanup-dry-run-is-misunderstood.md)
