# The analysis pipeline and its identity

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Four transformations with different owners

```mermaid
flowchart TB
    B[Source bytes and declared media type] --> C[Classification and bounded decoding]
    C --> E[Format extraction: text, fields, provenance]
    E --> T[Tokenization and normalization under AnalyzerId]
    T --> H[Term identity and barrel-local postings]
    C -.diagnostics.-> O[Operator-visible bounded status]
    E -.partial or truncation.-> O
```

*Figure 1 — The ingest boundary.* Extraction produces text and provenance; analysis turns selected text into normalized terms; indexing stores term evidence. The figure does not imply that every extractor supports every format or that a parser can run without limits. An application must decide which extracted fields map to which index fields.

Suppose `# Search Guide`, the heading in the [Markdown walkthrough](markdown-extraction.md), arrives in a UTF-8 file. Follow it through the four stages.

1. **Decode.** The caller decodes the file's bytes to characters. Check decoding first if characters are already garbled in the text.
2. **Extract.** The Markdown extractor returns `Search Guide` as a `heading` value. If the heading is missing, check extraction and the mapping from the extracted value to an index field.
3. **Analyze.** If the application selects that field and uses a plain-text analyzer with lowercase filtering, it emits `search` and `guide`. If a query word does not match the stored terms, compare the index and query analyzers.
4. **Index.** The kernel stores the term evidence for the selected field. Source-file storage remains a separate responsibility.

Source decoding owns character-set decisions and malformed-byte policy. Format extraction owns document structure, field values, provenance, truncation, and diagnostics. Linguistic analysis owns token positions, normalized bytes, alternatives, and analyzer identity. The kernel index owns deterministic term hashes, local document IDs, postings, and publication. Keeping these boundaries separate prevents a PDF parser upgrade from being confused with a posting-format change, or a stemmer-model change from silently reusing incompatible old terms.

A query and an indexed field must agree on analysis identity. If tokenization, lowercase behavior, stoplist, Radixor model, or another term-producing option differs, an identical visible word may produce a different key. The descriptor/fingerprint mechanism records configuration identity; it is not merely a display language tag. [Tokenization and filter execution](tokenization-and-filters.md) details the current UTF-8 tokenizer, stage order, preserved positions, resource bounds, and cost model. The [Radixor chapter](radixor.md) gives a detailed example of a model-bound filter.

## Cost and resource model

Let \(b\) be source bytes, \(c\) decoded characters, \(t\) tokens, and \(e\) emitted term alternatives. A streaming decoder can process \(b\) bytes with bounded buffers, but a format extractor may need container metadata or parsed document structures; its peak memory depends on parser and configured limits. Token traversal is at least \(\Omega(c)\) to inspect the text, and term emission is at least \(\Omega(e)\). A filter that emits up to \(a\) alternatives per token has an upper output count \(e\le at\), before later deduplication. No universal end-to-end `O(b)` claim follows when ZIP/XML nesting, ambiguous stemming, or complex parser behavior is involved.

Budget input bytes, expanded bytes, nesting depth, output characters, field count, diagnostics, and cancellation independently. A smaller source file can expand into a much larger document. Failed or truncated extraction must produce a bounded, typed result; it must not be interpreted as a complete document. Storing raw source text in an exception or log would cross the data-safety boundary.

## Analyzer design decisions

| Decision | Consequence |
| --- | --- |
| Tokenizer and position policy | Determines where terms start and how phrase gaps are represented. |
| Lowercase and Unicode policy | Determines exact normalized bytes; do not assume locale-dependent or full case-fold behavior. |
| Stoplist | May remove terms while preserving position semantics. |
| Stemmer or lexical alternatives | Changes recall and term count; requires model identity and weighting policy. |
| Field binding | Determines which extracted values are indexed, stored, positional, or queryable. |

Use a deterministic corpus with changed forms, already-normalized forms, unknown words, malformed bytes, and multibyte text when validating a pipeline. Run the same analyzer at indexing and query binding. If a change alters term bytes or positions, plan a rebuild of affected indexes; changing only a UI label cannot repair incompatible postings.

**Implementation trail:** analyzer descriptors and compiled plans in `kernel-api` and `kernel-analysis`, charset tracker in `kernel-analysis-text`, bounded markup/document extractors and their tests. Public method Javadoc defines the exact ownership and error contract for each component.
