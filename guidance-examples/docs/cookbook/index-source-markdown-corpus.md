# Recipe: index source markdown corpus

## Purpose

Index the guidance source Markdown documentation corpus as UTF-8 text and verify it with deterministic exact searches.

This recipe extends the loader-only preparation flow into the executable `index-docs-corpus` command.

## When to use this recipe

Use this recipe when you need a repeatable local documentation corpus for public/facade API indexing examples and do not need Markdown-aware parsing.

## Public/facade APIs or guidance classes involved

- `GuidanceDocumentationCorpusLoader`
- `GuidanceDocumentationDocument`
- `DocumentationCorpusDocumentInputs`
- `DocumentInput`
- `DocumentKey`
- `DocumentMetadata`
- `PersistentExampleSupport`
- `SearchHitRenderer`

## Steps

1. Choose an index directory that belongs to the example run.
2. Let the command resolve the module docs root, or pass `--docs <path>` for a source Markdown directory.
3. Load source `.md` files as UTF-8 text.
4. Convert each document into a keyed public document input.
5. Use the normalized relative docs path for `DocumentKey`.
6. Store title, section, and relative path as UTF-8 `DocumentMetadata`.
7. Commit and close the index.
8. Reopen the persistent index.
9. Run exact probes for stable documentation terms.
10. Render public hit fields without raw Markdown body text.

## Command

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index>'
```

Optional docs root:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index> --docs <docs-root>'
```

You can set the dynamization strategy explicitly:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index> --docs <docs-root> --dynamization strategy=k-merge-capacity,strategy-arity=7'
```

You can also pass the same configuration as a single token:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index> --docs <docs-root> --dynamization=strategy=galambos-1998'
```

## Related command

- `index-docs-corpus`

## Related JUnit test

- `GuidanceExamplesIndexDocumentationCorpusCommandTest`

## Common pitfalls

- using generated HTML instead of source Markdown,
- assuming the example adds a Markdown parser,
- depending on host filesystem ordering,
- logging local absolute paths,
- placing sensitive private corpus text into metadata.

## What this recipe does not cover

- Markdown-aware indexing,
- generated HTML ingestion,
- query-string, prefix, phrase, or proximity searches,
- cleanup execution,
- storage report output,
- production benchmark or capacity-planning evidence.

## Related reading

- [load markdown documentation corpus](load-markdown-documentation-corpus.md)
- [index docs corpus example](../examples/index-docs-corpus.md)
- [run exact search](run-exact-search.md)
- [render search results](render-search-results.md)
