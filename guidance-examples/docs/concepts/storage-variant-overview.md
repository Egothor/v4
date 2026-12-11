# Storage variant and acceleration overview

## Purpose

Help integrators understand which storage behaviors are internal variants and which remain outside explicit guidance scope.

## What the reader will learn

- what can vary internally without breaking command-level usage,
- why examples avoid asserting against internal variant choice,
- where to place expectations for external integrators.

## Variant behavior diagram

```mermaid
flowchart TD
    A[Exact public query request] --> B[Public facade query path]
    B --> C[search execution result]
    C --> D[Committed logical visibility]
    B --> E[Internal accelerators may vary]
    E --> F[local lexicons / index hints]
    E --> G[live/deleted bookkeeping]
    E --> H[scoring evidence channels]
    F --> C
    G --> C
    H --> C
    D --> I[Deterministic example assertions]
```

The diagram is conceptual and does not define stable implementation details.

## What varies by internal implementation

The module intentionally expects internal variance in:

- variant internals for searching and maintenance,
- auxiliary accelerator structures,
- local metadata used to support operational features.

Because these are internal, guidance code does not hardcode or depend on them.

## What examples intentionally do rely on

The examples rely on public/facade contracts:

- command input and argument validation,
- deterministic fixture indexing through public APIs,
- key-based lifecycle calls,
- exact search and result rendering,
- cleanup dry-run reporting via public call path.

## Exact query and what it avoids

Exact query in this module is selected because:

- it provides stable reproducibility,
- it does not require user-visible term enumeration management,
- it keeps initial teaching focus on lifecycle correctness and result materialization.

This does not imply a universal best-practice for all workloads.

## Local lexicons, positional evidence, and scoring signals

The following areas may exist internally depending on build and variant choices:

- local lexicons for advanced query paths,
- positional evidence for phrase/proximity behavior,
- richer scoring diagnostics.

These areas are not the required dependency for current examples and are discussed as future capability surfaces.

## Limitations

- no variant configuration examples in this module,
- no prefix/phrase/proximity implementation,
- no planner or codec behavior described,
- no layout-level tuning guidance.

## Related pages

- [Persistent index lifecycle](persistent-index-lifecycle.md)
- [Documents, keys, and metadata](documents-keys-and-metadata.md)
- [Search and result materialization](search-and-result-materialization.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)
- [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)

## Next reading

- [Logical state and storage surfaces](logical-state-and-storage-surfaces.md)
- [Guidance examples data model overview](data-model-overview.md)
- [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)

