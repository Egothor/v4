# Cookbook index

## Purpose

Provide short, task-oriented recipes for integrators who want to move directly from concepts to executable flows.

## What the reader will learn

- which command and test sequence applies to a common integration task,
- which public/facade APIs and guidance classes are involved,
- where to read a minimal reproducible bug report recipe.

## Recipe map

- [Recipe: create or open a persistent index](create-or-open-persistent-index.md)
- [Recipe: load markdown documentation corpus](load-markdown-documentation-corpus.md)
- [Recipe: index source markdown corpus](index-source-markdown-corpus.md)
- [Recipe: index keyed documents](index-keyed-documents.md)
- [Recipe: index metadata-only documents](index-metadata-only-documents.md)
- [Recipe: run exact search](run-exact-search.md)
- [Recipe: render search results safely](render-search-results.md)
- [Recipe: delete, update, and add-or-update by DocumentKey](delete-and-update-by-document-key.md)
- [Recipe: run cleanup dry-run](run-cleanup-dry-run.md)
- [Recipe: write a JUnit reproducer](write-a-junit-reproducer.md)

## Recommended learning path

1. Start with:
   - [Recipe: create or open a persistent index](create-or-open-persistent-index.md)
   - then [Recipe: run exact search](run-exact-search.md)
2. Add document strategy:
   - [Recipe: index keyed documents](index-keyed-documents.md) or [Recipe: index metadata-only documents](index-metadata-only-documents.md)
   - [Recipe: index source markdown corpus](index-source-markdown-corpus.md) for the documentation corpus flow
3. Add lifecycle or maintenance flow as needed:
   - [Recipe: delete, update, and add-or-update by DocumentKey](delete-and-update-by-document-key.md)
   - [Recipe: run cleanup dry-run](run-cleanup-dry-run.md)
4. If output interpretation is required, add:
   - [Recipe: render search results safely](render-search-results.md)
5. Convert to reproducer:
   - [Recipe: write a JUnit reproducer](write-a-junit-reproducer.md)

## Related guidance

- concept pages in `docs/concepts/`
- decision guides in `docs/decision-guides/`
- command reference and troubleshooting pages:
  - [Command reference](../reference/command-reference.md)
  - [Troubleshooting index](../troubleshooting/index.md)
