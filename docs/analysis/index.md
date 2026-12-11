# Part 2 — Analysis and Content Extraction

<div class="eg-page-meta" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Part overview</span>
</div>

This Part covers analyzer descriptors, tokenization and normalization, text-decoding helpers, and bounded extraction of supported document and markup formats. The implementation is spread across `kernel-analysis`, `kernel-analysis-text`, `kernel-analysis-markup`, and `kernel-analysis-document`. An extractor yields text and provenance; an analyzer turns selected text into terms under a declared identity.

## Pipeline and first use

Begin with the [pipeline boundary](pipeline.md): byte decoding, source extraction, linguistic analysis, and indexing have different owners and failure modes. The [character-set evidence chapter](charset-boundaries.md) explains why a viable encoding candidate does not automatically admit text and identifies the actual UTF-8 product boundaries. Then run the [first analyzer](first-analyzer.md) to see a compiled descriptor, reusable workspace, emitted terms, and source positions through the public Java API.

## Linguistic analysis

[Tokenization and filter execution](tokenization-and-filters.md) explains UTF-8 token boundaries, normalization order, position gaps, stoplists, and work bounds. [Radixor stemming](radixor.md) goes deeper into dictionary-derived patch commands, ranked alternatives, and the adapter’s ASCII input limit. Its runnable trace shows patch instructions, weighted same-position terms, model identity changes, and the narrower resident string-query contracts. Read these chapters when a term appears differently at index and query time.

## Source extraction

The [Markdown walkthrough](markdown-extraction.md) is a runnable library example showing field duplication, bounded diagnostics, and why extracted text still needs an analyzer. [HTML and XML extraction](html-xml-extraction.md) compares field mapping and malformed-input contracts and runs one index/reopen query per format. [PDF and office extraction](binary-document-extraction.md) traces the four binary parsers, selected package parts, limits, hostile fixtures, and index/reopen queries. The [character-set chapter](charset-boundaries.md) includes an observed explicit conversion and index/reopen path. The [format and resource reference](formats.md) distinguishes binary-document, markup, and backend raw-source capabilities. [Admission and failure outcomes](admission-and-failures.md) maps closed statuses, hostile-input limits, and a corpus acceptance worksheet. Read this route before accepting untrusted files or choosing extraction limits.
