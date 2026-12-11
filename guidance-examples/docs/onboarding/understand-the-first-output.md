# Understand the first output

## Purpose

Decode what the first example emits so you can distinguish stable guidance signals
from internal implementation details.

## Where output stability comes from

The first example uses deterministic fixture and deterministic command flow, so key
text blocks are stable for that specific path.

## Phase markers

- `phase=first-open` indicates the initial open/index lifecycle phase.
- `phase=reopen-open` indicates reopen verification after close.

These are useful checkpoints for proving durable logical-state workflows.

## Hit and query sections

Stable output typically includes:

- `exact-hits=` with deterministic hit count,
- one or more `index-keyed-exact-hit[...]` lines,
- stable keys in the hit payload.

The output intentionally keeps key/value material in a form suitable for test
comparisons and human verification.

## Score and diagnostics

When present, score and diagnostics are emitted through public result materialization.
Treat these as public output channels for this guidance implementation, not as
performance contracts.

## What output intentionally hides

- absolute local index paths,
- internal package names,
- sensitive or raw external document contents.

## Interpretation rules

- Use output markers to anchor test assertions and docs-to-test consistency.
- Do not treat markers as storage format identifiers.
- If behavior changes after a dependency update, refresh assertions before
  inferring a regression.

## Related guidance

- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Command reference](../reference/command-reference.md)
