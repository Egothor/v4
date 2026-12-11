# Guidance examples diagram index

## Purpose

Provide a centralized index for conceptual and source-structure diagrams used across the guidance documentation.

## Diagram catalog

| Diagram | Page | Question it answers | Type |
|---|---|---|---|
| Document input to search flow | [Guidance examples data model overview](../concepts/data-model-overview.md) | How does user input become searchable and materialized output? | Conceptual |
| Identity versus evidence flow | [Identity, evidence, and result materialization](../concepts/identity-vs-evidence-vs-materialization.md) | Is this field used for lifecycle or for result reporting? | Conceptual |
| Logical state and storage surface flow | [Logical state and storage surfaces](../concepts/logical-state-and-storage-surfaces.md) | How do maintenance and logical state differ? | Lifecycle |
| Storage variant overview | [Storage variant and acceleration overview](../concepts/storage-variant-overview.md) | Which internal storage behaviors can vary without changing usage contracts? | Source-structure |
| Exact search result flow | [Search and result materialization](../concepts/search-and-result-materialization.md) | How do query, hit list, and rendering map into assertions? | Conceptual |
| Indexed lifecycle flow | [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md) | Why is close/reopen required in persistence checks? | Lifecycle |
| Mutation flow | [DocumentKey mutations](../concepts/document-key-mutations.md) | What do delete/update/add-or-update by key mean in logical terms? | Lifecycle |
| Cleanup maintenance flow | [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md) | How does dry-run interact with logical state? | Lifecycle |
| Source responsibility flow | [Guidance examples source map](source-map.md) | Which module class owns dispatch, support, and rendering? | Source-structure |
| Public boundary flow | [Public API boundaries for guidance examples](public-api-boundaries.md) | What module-level constraints protect public API usage? | Decision-oriented |
| Identity vs materialization mapping | [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md) | How do key and metadata patterns compare? | Conceptual |

## Scope statement

All diagrams are explanatory guidance only.

They intentionally avoid:

- byte offsets,
- internal file naming,
- checksum or header claims,
- planner or codec internals,
- any performance-sensitive internal strategy.

Use diagrams to learn workflow boundaries, not to infer private implementation contracts.

## Related pages

- [concepts/index page](../index.md)
- [Public contract versus implementation detail](public-contract-vs-implementation-detail.md)
- [Guidance examples source map](source-map.md)
- [Getting started with guidance-examples](../getting-started.md)
