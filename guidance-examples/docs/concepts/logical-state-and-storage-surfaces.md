# Logical state and storage surfaces

## Purpose

Separate user-observable logical state from storage-surface observations when using the guidance examples.

## What the reader will learn

- how logical state is advanced through public operations,
- what cleanup maintenance does and does not do,
- why directory contents should not replace public API observations,
- what high-level storage roles may exist conceptually in examples.

## Conceptual lifecycle diagram

```mermaid
flowchart TD
    A[Public mutation API call] --> B[Committed logical state]
    B --> C[Public open/search view]
    C --> D[SearchHit evidence in commands]
    B --> E[Physical storage surfaces]
    E --> F[Cleanup classification candidates]
    F --> G[Dry-run report]
    G --> H[No logical state change]
    H --> C
```

This page treats storage surfaces as supporting implementation locations, not as public contracts.

## Logical state as integration contract

For integrators, the stable contract is the committed logical state that is visible through public open/search/mutation behavior.

In this module this contract is exercised through:

- explicit open/create,
- deterministic mutations,
- close/reopen,
- exact search checks.

The tests assert behavior from this public view.

## Storage surfaces as conceptual categories

The following names are only high-level roles, not file-level or API contracts:

- primary index data (committed logical state base),
- live/deleted visibility state,
- optional lookup accelerators,
- cleanup candidate reporting surfaces.

The wording is conceptual. The examples intentionally avoid tying behavior to specific file names or physical layout.

## Cleanup as maintenance

`cleanup-dry-run` in this module demonstrates maintenance classification and reporting.

It is presented as:

- a maintenance-oriented operation over storage-related surfaces,
- distinct from logical commit operations,
- a reporting phase that keeps search-visible state stable in this example slice.

No file deletion is requested in dry-run mode in these examples.

## What directory contents can and cannot prove

Directory contents can support local investigation, but they are not the source of truth for external integrations.

Integrators should treat:

- command markers,
- close/reopen checks,
- exact search assertions

as the safe verification set for behavioral reproducibility.

## Limitations

- no production repair/discard policy documentation,
- delete-mode cleanup is demonstrated only on deterministic example-owned scratch roots,
- storage visibility is demonstration output only, not production storage accounting.

## Related pages

- [Persistent index lifecycle](persistent-index-lifecycle.md)
- [Storage variant and acceleration overview](storage-variant-overview.md)
- [Identity, evidence, and result materialization](identity-vs-evidence-vs-materialization.md)
- [Search and result materialization](search-and-result-materialization.md)
- [Cleanup and storage maintenance](cleanup-and-storage-maintenance.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Next reading

- [`cleanup-dry-run`](../examples/cleanup-dry-run.md)
- [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)
- [Recipe: run cleanup dry-run](../cookbook/run-cleanup-dry-run.md)
- [Troubleshooting: cleanup dry-run is misunderstood](../troubleshooting/cleanup-dry-run-is-misunderstood.md)
