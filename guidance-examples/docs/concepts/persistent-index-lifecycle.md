# Persistent index lifecycle

## Purpose

Explain how the examples show durable index lifecycle with public API calls.

## Lifecycle diagram

```mermaid
flowchart TD
    A["Caller supplies --index <path>"] --> B["Parse and validate CLI argument"]
    B --> C["Open or create persistent index at path"]
    C --> D["Index deterministic fixture documents"]
    D --> E["Public commit / publication boundary"]
    E --> F["close current access point"]
    F --> G["Reopen index from same path"]
    G --> H["Run exact search"]
    H --> I["Render stable output markers"]
    I --> J["Validate logical state after reopen"]
```

This diagram intentionally models user-observable stages only.
It omits internal storage internals such as segment naming, barrel file topology, and manifest internals.

## What the reader will learn

- open/create semantics for persistent indexes,
- deterministic mutation + close + reopen pattern,
- why reopen is used before final search verification,
- how durability checks are separated from in-memory state.

## Lifecycle in user-facing terms

The examples use a caller-supplied directory:

1. Parse and validate `--index <path>`.
2. Open or create a persistent index at that path.
3. Apply deterministic fixture mutations.
4. Close the current index writer/access point.
5. Reopen the same directory as a new public access point.
6. Run exact search and assert result shape.

## Why this ordering is used

`close` and `reopen` are intentionally explicit in examples that validate persistence.
Without this step, a test can still demonstrate in-memory behavior but cannot verify:

- manifest publication,
- manifest-based reopen correctness,
- reader behavior on committed state.

The examples therefore keep reopen verification as a required integration guardrail.

## Public API level only

The example commands only call public/facade operations for:

- builder/open options,
- applyMutations/commit style mutation flow,
- reopen/reader acquisition,
- exact search execution.

No internal storage layout manipulation is used in example code.

For logical-state framing and storage-surface concepts, also read:

- [Logical state and storage surfaces](logical-state-and-storage-surfaces.md)

## What happens on close and reopen

- `close()` completes command-local access.
- reopening obtains a fresh public read/write path from the same directory.
- the same query text and expected output shape are verified again after reopen.
- post-reopen search output acts as a deterministic persistence proof point.

## Related examples

- [`index-keyed-exact`](../examples/index-keyed-exact.md) demonstrates lifecycle in a minimal keyed flow.
- [`index-metadata-exact`](../examples/index-metadata-exact.md) shows the same flow for keyless metadata documents.
- [`document-key-lifecycle`](../examples/document-key-lifecycle.md) combines lifecycle with keyed mutations.
- [`cleanup-dry-run`](../examples/cleanup-dry-run.md) adds maintenance while preserving lifecycle verification.

## Limitations

- This page does not define commit policy defaults.
- No production durability guarantees are claimed in this slice.
- No live crash recovery behavior is demonstrated.

## Architectural and performance boundaries

This page defines a correctness workflow only:

- `open` / `close` / `reopen` are treated as observable integration control points.
- command output is validated at stable marker boundaries, not through internal storage internals.
- search output after reopen is the persistence acceptance test inside this module.

Performance expectations are intentionally restrained:

- the workflow is serial by design;
- it validates reproducibility and isolation correctness;
- it intentionally does not publish throughput ceilings, latency budgets, or memory ceilings.

Use these examples to validate contract behavior before introducing benchmark-specific tuning.

## Next reading

- [Search and result materialization](search-and-result-materialization.md)
- [DocumentKey mutations](document-key-mutations.md)
- [Identity, evidence, and result materialization](identity-vs-evidence-vs-materialization.md)
- [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)
- Try [Recipe: create or open a persistent index](../cookbook/create-or-open-persistent-index.md) before running any command.
- If you see open/reopen failures, use [Troubleshooting: persistent open or reopen fails](../troubleshooting/persistent-open-or-reopen-fails.md).
