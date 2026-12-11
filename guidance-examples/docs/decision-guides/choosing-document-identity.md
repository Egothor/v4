# Choosing document identity for your first guidance example

## Purpose

Help you decide whether to use `DocumentKey`, metadata-only documents, or key-plus-metadata in a first integration flow.

## What the reader will learn

- when to supply `DocumentKey`,
- when metadata-only input is sufficient,
- when key-plus-metadata is the best fit,
- what each choice enables and prevents.

## Choice: use `DocumentKey` when you need

Use `DocumentKey` if your flow needs any of:

- deterministic delete by key,
- deterministic update by key,
- deterministic add-or-update by key,
- stable external correlation for lifecycle tests.

`DocumentKey` enables keyed mutations and allows command examples to validate post-delete,
post-update, and post-add-or-update states.

## Choice: use metadata-only documents when you need

Use metadata-only documents if your early requirement is to validate searchable output and result materialization,
not keyed mutation.

In this case:

- indexed search works,
- result metadata can still be rendered for assertions,
- key-based mutation by example contract is unavailable.

## Choice: use key-plus-metadata when you need both

Use both when you need stable mutation identity and rich materialization.
This is the path for APIs that require both lifecycle operations and reporting payload.

## What this enables or prevents

- Search result materialization is available for both keyed and metadata-driven flows.
- Key-based delete/update/add-or-update requires a valid `DocumentKey`.
- External correlation from output is reliable only when key is intentionally emitted.
- Document identity stays logical; this is not a low-level storage route.

## Common pitfalls

- treating metadata as an identity contract,
- assuming metadata-only documents can be updated by key,
- interpreting emitted identifiers as physical storage locations.

## How the existing examples map

- `index-keyed-exact` demonstrates keyed documents.
- `index-metadata-exact` demonstrates metadata-only documents and materialization.
- `document-key-lifecycle` demonstrates key-based delete/update/add-or-update.

## Recommended reading

- [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [`index-metadata-exact`](../examples/index-metadata-exact.md)
- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [Recipe: index keyed documents](../cookbook/index-keyed-documents.md)
- [Recipe: index metadata-only documents](../cookbook/index-metadata-only-documents.md)
- [Troubleshooting: metadata is not rendered](../troubleshooting/metadata-is-not-rendered.md)

## Related reading

- [Choosing a DocumentKey mutation pattern](choosing-mutation-pattern.md)
- [Command reference](../reference/command-reference.md)
