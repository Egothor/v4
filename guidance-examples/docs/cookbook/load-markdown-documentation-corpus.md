# Recipe: load markdown documentation corpus

## Purpose

Create a stable, deterministic source document set from guidance-examples markdown files for future ingestion and search examples.

## What this recipe explains

This recipe prepares documentation records before indexing. It is explicitly example-side and does not add a Markdown parser to the kernel layer.

## When to use this recipe

Use this when an example needs deterministic text content but no dedicated parser exists yet and you still want a repeatable source pipeline.

## Public/facade APIs and guidance classes involved

- `GuidanceDocumentationCorpusLoader` (new example-side loader)
- `GuidanceDocumentationDocument` (new immutable record)
- `MarkdownTitleExtractor` (simple title extraction helper, not a full parser)
- existing public/facade search and persistence APIs are not used in this slice; this step only prepares input records

## Step-by-step outline

1. Identify a documentation root, for example `guidance-examples/docs`.
2. Validate that the root exists and is a directory.
3. Reject a root that is generated `site` output, hidden, or a symbolic link.
4. Walk files deterministically and keep only regular `.md` files.
5. Exclude nested generated site output (`site/`) and hidden files/directories.
6. Apply example-side document-count, per-file byte, and total source-byte guardrails.
7. Read each file as UTF-8 text.
8. Extract only the first ATX heading (for example `# Title`) when present.
9. Derive a fallback title from the file name when no heading is available.
10. Compute a stable top-level section value from the first path segment.
11. Return immutable records sorted by normalized relative path.

## Why source markdown is used instead of generated HTML

- source markdown is the stable author input,
- generated site output is not guaranteed to be stable across tooling configurations,
- this slice keeps integration behavior tied to source artifacts that contributors can inspect and edit directly.

## Why this is not a kernel Markdown parser

- it extracts only a title line and full UTF-8 source content,
- it does not parse links, lists, tables, fenced blocks, emphasis, code spans, or heading levels,
- it is intentionally small and safe for integrator-style ingestion setup.

## Metadata extracted

- stable relative path (`concepts/...`, `examples/...`, `onboarding/...`, or `root`)
- extracted heading text or fallback title
- section label derived from top-level folder
- full UTF-8 markdown content
- compact metadata text string suitable for future result-materialization payload construction

## Example-side resource guardrails

The loader has conservative limits for document count, per-file source bytes, and total source bytes.
These limits keep guidance examples bounded and safe when `--docs` points at caller-supplied local input.
They are not kernel indexing limits and should not be interpreted as production capacity guidance.

## What this enables

The executable indexing example converts these records to `DocumentInput` objects and then runs an end-to-end ingestion and query flow.

## Matching test

- `GuidanceDocumentationCorpusLoaderTest`

## Common pitfalls

- loading generated `site/` directory instead of source markdown,
- pointing the docs root directly at `site/`, a hidden directory, or a symbolic link,
- assuming filesystem order without explicit sorting,
- placing absolute paths into records or diagnostics,
- mixing production/private documents into example fixtures without redaction,
- assuming this loader makes search semantics parser-aware.

## What this recipe does not cover

- no parser-complete Markdown normalization,
- no generated HTML ingestion,
- no indexing and no search execution in this slice,
- no external Markdown parser dependency.

## Related pages

- [Recipe: load markdown documentation corpus](load-markdown-documentation-corpus.md)
- [Recipe: index source markdown corpus](index-source-markdown-corpus.md)
- [Index the guidance documentation corpus](../examples/index-docs-corpus.md)
- [Adding a new guidance example](../reference/adding-a-new-example.md)
- [Documentation style guide for guidance-examples](../reference/documentation-style-guide.md)
- [Guidance examples data model overview](../concepts/data-model-overview.md)
- [Cookbook index](index.md)
