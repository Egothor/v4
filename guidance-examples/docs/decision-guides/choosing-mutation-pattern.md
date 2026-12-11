# Choosing a DocumentKey mutation pattern

## Purpose

Help you decide whether to use delete-by-key, update-by-key, add-or-update-by-key, or a different
flow for lifecycle examples.

## What the reader will learn

- when delete by `DocumentKey` is appropriate,
- when update by key should be used,
- when add-or-update by key should be used,
- why update is implemented as delete plus add,
- what post-reopen checks prove.

## Delete by `DocumentKey`

Use delete when the document should cease to be logically searchable.
In examples this is validated by searching for previously matched terms and expecting no result.

## Update by `DocumentKey`

Use update when the identity remains constant but content needs replacement.
In this slice, update is intentionally modeled as:

1. delete by key,
2. add replacement with the same key where the API contract allows.

This matches the public lifecycle contract and avoids relying on storage-internal rewrite assumptions.

## Add-or-update by `DocumentKey`

Use add-or-update when a small batch may contain both keys that already exist and keys that should
be inserted. In the guidance example, one existing key is replaced and one missing key is added.

This is not a general ordered mutation language. The command demonstrates the public
`addOrUpdateDocumentsByDocumentKey` contract for deterministic keyed inputs only.

## Why this matters for persistence checks

After mutation, examples perform:

- close,
- reopen,
- exact search with expected hit expectations.

That sequence validates that logical lifecycle transitions are visible from committed state, not only from one process view.

## Pitfalls

- expecting physical files to disappear immediately,
- confusing logical delete/update with cleanup,
- trying key-based update against metadata-only documents.

## Recommended mapping

- If you need deterministic visibility of removal, start with delete by key.
- If you need deterministic replacement, use update by key.
- If you need deterministic replacement-or-add behavior for keyed inputs, use add-or-update by key.
- If you need neither, stay with keyless materialization examples.

## Recommended reading

- [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [DocumentKey mutations](../concepts/document-key-mutations.md)
- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)
- [Recipe: delete, update, and add-or-update by DocumentKey](../cookbook/delete-and-update-by-document-key.md)
- [Troubleshooting: DocumentKey mutation does not match](../troubleshooting/document-key-mutation-does-not-match.md)

## Related reading

- [Choosing document identity for your first guidance example](choosing-document-identity.md)
