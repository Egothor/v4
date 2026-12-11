# DocumentKey mutations

## Purpose

Explain lifecycle operations implemented by the `document-key-lifecycle` and `cleanup-dry-run` examples.

## Mutation flow diagram

```mermaid
flowchart TD
    A[Index keyed fixtures] --> B[Apply baseline mutation]
    B --> C{Lifecycle operation}
    C -->|deleteByDocumentKey| D[Mark document as logically deleted]
    C -->|updateByDocumentKey| E[Delete by key, then add replacement]
    C -->|addOrUpdateDocumentsByDocumentKey| K[Replace matched keys and add missing keys]
    D --> F[Logical state changed]
    E --> F
    K --> F
    F --> G[close]
    G --> H[reopen]
    H --> I[exact search verification]
    I --> J[Pre/post assertions reflect logical state]
```

The diagram shows that update is modeled as a logical delete-plus-add operation.
It does not imply in-place posting mutation.

## What the reader will learn

- how delete by `DocumentKey` is modeled as logical state transition,
- how update by `DocumentKey` is implemented as delete plus add,
- how add-or-update by `DocumentKey` handles an existing key and a missing key,
- what can and cannot be inferred about physical storage from example output.

## Conceptual model

`DocumentKey` operations are used in examples to demonstrate lifecycle semantics:

- delete-by-key
- update-by-key
- add-or-update-by-key

The examples intentionally assert behavior after reopen, not only during one live process.

## Logical state semantics

- delete by key marks the keyed document as no longer logically live in the committed state.
- update by key is expressed as delete then add under the new body.
- add-or-update by key replaces old live content for matched keys and adds a new keyed document
  when no old live document matches that input key.

The examples do not assume physical posting rewrites.
That is a storage-maintenance concern, and it is not part of the mutation contract used here.

## Practical implication

- close and reopen before assuming persisted lifecycle state,
- keep a record of keys you mutate,
- treat query outcomes as evidence of logical visibility.

## Common pitfalls

- expecting physical files to disappear immediately,
- confusing logical state change with cleanup,
- using metadata-only documents for key-based mutation.

## Related examples

- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [`cleanup-dry-run`](../examples/cleanup-dry-run.md)
- [Logical state and storage surfaces](logical-state-and-storage-surfaces.md)

## Limitations

- missing-key add-or-update behavior is shown as add-new-document behavior through the public API,
- duplicate-key policy is intentionally not generalized in this slice.

## Next reading

- [Documents, keys, and metadata](documents-keys-and-metadata.md)
- [Cleanup and storage maintenance](cleanup-and-storage-maintenance.md)
- [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)
- Recipe page:
  - [Recipe: delete, update, and add-or-update by DocumentKey](../cookbook/delete-and-update-by-document-key.md)
- Troubleshooting:
  - [Troubleshooting: DocumentKey mutation does not match](../troubleshooting/document-key-mutation-does-not-match.md)
