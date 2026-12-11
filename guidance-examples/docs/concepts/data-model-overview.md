# Guidance examples data model overview

## Purpose

Provide a high-level conceptual model for the example flows, so integrators can reason about what to send, what to receive, and what can be observed through public APIs.

## What the reader will learn

- how user input is represented as `DocumentInput`,
- what `DocumentKey` contributes to lifecycle control,
- how `DocumentMetadata` is returned as materialized output,
- the public role of `SearchHit` in read paths,
- what is meant by a committed persistent logical state in examples.

## Data flow diagram

```mermaid
flowchart TD
    A[DocumentInput] --> B[public ingestion API]
    B --> C[Committed logical state in persistent index]
    C --> D[Exact search request]
    D --> E[SearchHit results]
    E --> F[Render: key (if present)]
    E --> G[Render: metadata (if present)]
    E --> H[Render: score/diagnostics if exposed]
    F --> I[Deterministic command output]
    G --> I
    H --> I
```

The diagram is conceptual only. It does not describe storage layout, file formats, or planner internals.

## User-supplied input and logical objects

`DocumentInput` in these pages is an operator-facing concept: the caller creates deterministic documents and sends them through supported public ingestion calls.

From an integrator perspective:

- the searchable fields and body text provide match candidates for exact search,
- optional external identity is carried separately in `DocumentKey`,
- optional materialized context can be returned via `DocumentMetadata`.

## `DocumentKey` role

`DocumentKey` is an external logical identifier used by public lifecycle operations.

It is not modeled as a physical storage route in the guidance docs. It is used to:

- anchor deterministic delete/update/add-or-update scenarios,
- make test assertions stable,
- support external correlation between fixture and expected result.

## `DocumentMetadata` role

`DocumentMetadata` is a materialization payload.

In these examples it is used to produce deterministic assertions and bug-report-ready output,
not to provide internal routing, storage address, or replacement for logical identity.

## `SearchHit` role

`SearchHit` is the query-facing representation returned by public search calls.

From the examples, `SearchHit` can be used to render:

- `key` when a key-based identity is present,
- `metadata` when materialization payload is available,
- `score` or simple diagnostics when the public API exposes them.

This is a high-level integration contract for readable tests and reproducible output.

## Persistent index conceptual boundary

The examples treat the persistent index as the committed logical container for command-visible state.

`open`, `close`, `reopen`, mutation, and search are the observable surfaces.

The module validates this boundary by:

- using caller-supplied index paths,
- executing close/reopen explicitly,
- re-running exact search after reopen.

## What is intentionally not described

- byte-level posting structures,
- barrel internals,
- page/offset math,
- checksum layout,
- codec strategies,
- search ranking policy internals,
- performance behavior or benchmark claims.

## Related pages

- [Documents, keys, and metadata](documents-keys-and-metadata.md)
- [Identity, evidence, and result materialization](identity-vs-evidence-vs-materialization.md)
- [Logical state and storage surfaces](logical-state-and-storage-surfaces.md)
- [Storage variant and acceleration overview](storage-variant-overview.md)
- [Persistent index lifecycle](persistent-index-lifecycle.md)
- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [`index-metadata-exact`](../examples/index-metadata-exact.md)
- [Guidance Examples glossary](../reference/glossary.md)
- [Terminology index for guidance examples](../reference/terminology-index.md)

## Related concepts and next steps

- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Guidance examples diagram index](../reference/diagram-index.md)
