# Part 2 — Analysis and Content Extraction

<div class="eg-page-meta" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Part overview</span>
</div>

An extractor pulls text and provenance from a source. An analyzer turns selected text into terms the index can use.

- **I have text.** [Run the first analyzer](first-analyzer.md) to see the terms and positions it emits.
- **I have a source file.** [Check the format matrix](formats.md) to choose a library extractor or the Search Server raw-source route.
- **My input was rejected.** [Find the enforcing boundary](admission-and-failures.md#identify-the-enforcing-boundary) to locate the relevant format, decoding, or resource check.

## Pipeline and first use

Begin with the [pipeline boundary](pipeline.md): byte decoding, source extraction, linguistic analysis, and indexing have different owners and failure modes. The [character-set evidence chapter](charset-boundaries.md) explains why a viable encoding candidate does not automatically admit text and identifies the actual UTF-8 product boundaries. Then run the [first analyzer](first-analyzer.md) to see a compiled descriptor, reusable workspace, emitted terms, and source positions through the public Java API.

## Linguistic analysis

[Tokenization and filter execution](tokenization-and-filters.md) explains UTF-8 token boundaries, normalization order, position gaps, stoplists, and work bounds. [Radixor stemming](radixor.md) goes deeper into dictionary-derived patch commands, ranked alternatives, and the adapter’s ASCII input limit. Its runnable trace shows patch instructions, weighted same-position terms, model identity changes, and the narrower resident string-query contracts. Read these chapters when a term appears differently at index and query time.

## Source extraction

- **Choose an extractor.** The [format and resource reference](formats.md) compares the library extractors and the backend raw-source route.
- **Follow a file through extraction.** Run the [Markdown](markdown-extraction.md), [HTML and XML](html-xml-extraction.md), or [PDF and office](binary-document-extraction.md) example for your format.
- **Trace a rejection or an incomplete result.** See [admission and failure outcomes](admission-and-failures.md) for status and resource limits, or [character-set evidence](charset-boundaries.md) for an explicit conversion and index/reopen example.

The Java implementations are in `kernel-analysis`, `kernel-analysis-text`, `kernel-analysis-markup`, and `kernel-analysis-document`.
