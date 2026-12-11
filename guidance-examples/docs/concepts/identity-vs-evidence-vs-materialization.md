# Identity, evidence, and result materialization

## Purpose

Separate three terms that are often confused when reading index examples: identity, search evidence, and result materialization.

## What the reader will learn

- when `DocumentKey` is required,
- what search evidence demonstrates,
- what `DocumentMetadata` can be used for in output,
- why output markers are documentation anchors, not storage fields.

## Flow diagram

```mermaid
flowchart TD
    A[DocumentKey] --> B[deleteByDocumentKey]
    A --> C[updateByDocumentKey]
    C --> D[delete + add replacement]
    D --> E[Logical state transition]
    F[Search term] --> G[Search evidence]
    G --> H[SearchHit]
    I[DocumentMetadata] --> J[Rendered result payload]
    H --> K[assertion and diagnostics]
    J --> K
    E --> K
```

`DocumentKey` controls lifecycle operations; it is not a low-level storage locator.
`SearchHit` carries evidence-level query output from public search calls.
`DocumentMetadata` powers materialized output and is not itself a mutation key.

## Identity is external and logical

`DocumentKey` provides a stable external identity in flows where an external actor needs to
address a specific document through public APIs.

This applies to:

- deterministic delete-by-key,
- deterministic update-by-key,
- explicit test correlation in bug reports.

## Search evidence is visibility, not a direct map to internals

Search evidence means a match can be returned from public search APIs.

The examples use exact search as a controlled visibility check.  
Evidence should be interpreted as:

- "the fixture entered committed logical state in a way that search can observe it",
- "this command path can read matching output after reopen."

The examples intentionally avoid claiming any internal posting ownership or file-level proof from this evidence.

## Result materialization is not identity

`DocumentMetadata` enriches output and can simplify assertions.

Use it to:

- add human-readable context to printed results,
- preserve deterministic payload values in tests,
- reduce dependence on internal storage details.

Do not use it as a direct substitute for key-based mutation.

## Why key-only, metadata-only, and key-plus-metadata patterns exist

The module keeps different fixture profiles to show tradeoffs:

- key-only patterns: lifecycle addressability without materialization payload in the same form,
- metadata-only patterns: searchable material without key-based mutation in examples,
- key-plus-metadata patterns: both lifecycle control and richer rendered output.

Choosing one pattern depends on the operation you need first, not on storage internals.

## Example-visibility rules

- output markers such as `example-id` and phase counters are stable anchors for reproducibility,
- they are part of guidance output contracts,
- they are not part of internal storage contracts.

## Related pages

- [Documents, keys, and metadata](documents-keys-and-metadata.md)
- [Search and result materialization](search-and-result-materialization.md)
- [DocumentKey mutations](document-key-mutations.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)
- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)

## Next reading

- [Guidance examples data model overview](data-model-overview.md)
- [Logical state and storage surfaces](logical-state-and-storage-surfaces.md)

