# Index the guidance documentation corpus

## Purpose

`GE-DOCS-CORPUS-EXACT-001` demonstrates how an integrator can index a local source Markdown documentation corpus as ordinary UTF-8 text and then run deterministic exact searches after closing and reopening the persistent index.

This is an executable documentation example, not a Markdown parser feature. The kernel sees text bytes projected into the normal body field.

## What this example demonstrates

- accepts a caller-supplied persistent index path,
- resolves the module documentation root by default or accepts `--docs <path>`,
- loads source Markdown files with `GuidanceDocumentationCorpusLoader`,
- converts each source document into `DocumentInput` using public/facade APIs,
- derives `DocumentKey` from the normalized relative documentation path,
- builds UTF-8 `DocumentMetadata` with title, section, and relative path,
- enables the tanker's k-merge capacity dynamization strategy during first open by default (`k=5`), or an
  explicit strategy via `--dynamization`.
- commits, closes, reopens, and runs exact searches for stable documentation terms,
- renders safe hit summaries with score, key, and metadata where public APIs expose them.

## Why source Markdown is used

Source Markdown is the author-maintained input. Generated HTML depends on site tooling, templates, extensions, and build settings, so this example avoids generated site output completely.

The example does not parse Markdown structure. It indexes the source file text as UTF-8 input and uses only a small title extractor for safe result metadata.

## Relation to smaller exact-search examples

`index-keyed-exact` and `index-metadata-exact` use tiny canonical fixtures to show the same
open/create, commit, close/reopen, exact-search, and hit-rendering pattern with predictable records.
`index-docs-corpus` reuses that pattern with a larger source corpus and example-side loader
guardrails. It is still an exact-search example; it does not introduce query-string, prefix, phrase,
proximity, scoring-diagnostics, or production evidence behavior.

## Command

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index>'
```

To point the command at another documentation source root:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index> --docs <docs-root>'
```

To choose a dynamization strategy explicitly:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index> --docs <docs-root> --dynamization=strategy=galambos-1998'
```

You can also use the separated form:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index> --dynamization strategy=k-merge-capacity,strategy-arity=7'
```

The supplied docs root must exist, must be a directory, and must not be generated `site` output, a hidden directory, or a symbolic link. Command output reports only `docs-root-mode=default` or `docs-root-mode=supplied`; it does not print the local absolute docs path.

The source loader also applies example-side limits for document count, per-file bytes, and total source bytes. These are guardrails for bounded examples and bug-report fixtures, not kernel limits or production capacity guidance.

## Expected output shape

Output includes:

- `example-id=GE-DOCS-CORPUS-EXACT-001`,
- `docs-root-mode=default` or `docs-root-mode=supplied`,
- `markdown-input=source-utf8-text-not-markdown-parser-feature`,
- `dynamization=strategy=k-merge-capacity,strategy-arity=5` (default),
- `dynamization=strategy=galambos-1998` (example alternative),
- `document-count=<n>`,
- `first-open-active-barrels=<n>`,
- `first-open-manifest-live-documents=<n>`,
- `first-open-manifest-deleted-documents=<n>`,
- `dynamization-last-trigger=<reason|timestamp|status>`,
- `dynamization-last-publication=<reason|timestamp|status>`,
- first-open commit counters,
- reopen marker,
- exact probe terms such as `metadata`, `exact`, and `cleanup`,
- hit lines with score, relative-path key, and UTF-8 metadata.

## Source code map

- `GuidanceExamplesMain` remains the thin process launcher.
- `GuidanceExamplesCli` routes the `index-docs-corpus` command.
- `IndexDocumentationCorpusCommand` owns argument validation and the end-to-end flow.
- `GuidanceDocumentationCorpusLoader` loads source Markdown documents.
- `DocumentationCorpusDocumentInputs` maps loaded records to public `DocumentInput`, `DocumentKey`, and `DocumentMetadata` values.
- `PersistentExampleSupport` opens, commits, closes, reopens, and runs exact searches through public/facade APIs.
- `SearchHitRenderer` renders public hit fields.

## Matching test

`GuidanceExamplesIndexDocumentationCorpusCommandTest#indexDocsCorpusCommandIndexesClosesReopensAndSearches`

The test uses `@TempDir` for the persistent index path, resolves the real module documentation source root, verifies the corpus is non-empty, checks close/reopen markers, checks exact probe hits, and asserts that output does not contain local absolute paths or internal package references.

## Step-by-step flow

1. Parse `--index <path>` and optional `--docs <path>`.
2. Resolve the default docs root when `--docs` is omitted.
3. Load source Markdown files as UTF-8 text.
4. Convert each loaded document to an add mutation.
5. Use the relative docs path as the normalized document-key text.
6. Store title, section, and relative path in UTF-8 metadata.
7. Apply mutations and commit.
8. Close the index through try-with-resources.
9. Reopen the same persistent index.
10. Run exact searches for stable documentation terms.
11. Render hit summaries without raw source text or absolute paths.

## What this proves

The example proves that a source documentation corpus can be prepared, indexed, committed, reopened, and queried through public/facade APIs only.

## Intentionally not demonstrated

- Markdown-aware indexing,
- Markdown parser completeness,
- generated HTML parsing,
- query-string, prefix, phrase, or proximity search,
- cleanup execution,
- storage report output,
- production benchmark evidence,
- generated site publishing or MkDocs theme customization.

## Common mistakes

- treating generated `site/` output as the source corpus,
- pointing `--docs` at a generated, hidden, symlinked, or excessively large corpus root,
- printing absolute local paths in example output,
- using metadata as a lookup or routing key,
- assuming exact search understands Markdown syntax.

## Related reading

- [load markdown documentation corpus](../cookbook/load-markdown-documentation-corpus.md)
- [index source markdown corpus](../cookbook/index-source-markdown-corpus.md)
- [public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)
- [non-goals and limits](../reference/non-goals-and-limits.md)
