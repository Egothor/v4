# Documents, keys, and metadata

## Purpose

Explain how `DocumentKey` and `DocumentMetadata` are used in guidance examples and what each demonstrates.

## Identity and materialization diagram

```mermaid
flowchart TD
    A[Document input] --> B{Has DocumentKey?}
    B -->|Yes| C[Keyed document path]
    C --> D[DocumentKey-based logical identity available]
    D --> E[deleteByDocumentKey / updateByDocumentKey / addOrUpdateDocumentsByDocumentKey enabled]
    D --> F[Optional metadata available for output]
    F --> G[Renderer can include key + metadata]
    B -->|No| H[Metadata-only document path]
    H --> I[Searchable by indexed content]
    I --> J[Metadata-only result materialization]
    J --> K[No key-based lifecycle mutation without key]
    K --> L[Use keyed model when mutation by identity is required]
```

The diagram separates two teaching concerns:

- `DocumentKey` determines whether lifecycle operations can be addressed by identity.
- `DocumentMetadata` determines what result materialization can be returned for assertion and diagnostics.

## What the reader will learn

- when `DocumentKey` is required for lifecycle operations,
- how metadata-only documents are indexed and materialized,
- why metadata is not the same as routing identity,
- what output means at integration level.

## Integration intent

### DocumentKey

`DocumentKey` provides external logical identity for operations that need stable identity, such as:

- deterministic delete by key,
- update by key (delete plus add pattern),
- add-or-update by key (replace matched keys and add missing keys),
- fixture-level traceability in deterministic examples.

### DocumentMetadata

`DocumentMetadata` is the result materialization payload.
In these examples, metadata is used to produce deterministic hit output that is easy to assert.
It is not documented here as a storage-routing primitive.

### Keyed vs keyless documents

- Keyed documents: have both content and a `DocumentKey`.
- Metadata-only documents: have metadata and searchable body text but no `DocumentKey`.
- Key-plus-metadata documents are supported by the public API when both identity and materialization payloads are needed.

## Decision support

- Use `DocumentKey` when you need external identity for delete/update/add-or-update operations.
- Use metadata-only documents when you only need searchable, materializable output.
- Use key-plus-metadata when you need both lifecycle control and richer output.

## What the current examples prove

- `index-keyed-exact` uses deterministic keyed fixtures and shows repeated reopenable search.
- `index-metadata-exact` intentionally keeps records keyless and validates that hits can still be materialized from metadata.
- `document-key-lifecycle` requires keys for targeted delete/update/add-or-update operations.
- `cleanup-dry-run` requires keys for targeted delete/update operations before maintenance
  classification.

## Important usage distinction

`DocumentMetadata` enables result reporting and debugging in examples.
It does not replace explicit identity semantics needed for mutation APIs.

Do not assume metadata can always be used in place of a key for mutation operations.
Use only the APIs and requirements of your API version and tests.

## Common pitfalls

- treating metadata as stable identity,
- assuming metadata-only documents can be updated by key,
- treating an emitted key as a physical route inside index storage.

## Safe output guidance

The examples avoid outputting raw external data, secrets, credentials, or absolute file paths.
Metadata values are small synthetic strings intended for deterministic assertions.

## Related examples

- [`index-metadata-exact`](../examples/index-metadata-exact.md)
- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [Identity, evidence, and result materialization](identity-vs-evidence-vs-materialization.md)

## Limitations

- no parser pipeline is demonstrated for external document formats,
- metadata depth and schema enforcement are example-scoped and minimal.

## Conceptual follow-up

- [Guidance examples data model overview](data-model-overview.md)
- [Logical state and storage surfaces](logical-state-and-storage-surfaces.md)

## Next reading

- [DocumentKey mutations](document-key-mutations.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Recipe: index keyed documents](../cookbook/index-keyed-documents.md)
- [Recipe: index metadata-only documents](../cookbook/index-metadata-only-documents.md)
- [Troubleshooting: metadata is not rendered](../troubleshooting/metadata-is-not-rendered.md)

## Terminology references

- [Glossary](../reference/glossary.md)
- [Terminology index](../reference/terminology-index.md)
