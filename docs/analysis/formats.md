# Source formats and bounded extraction

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

## Capability matrix

For a raw upload to Search Server, use the backend baseline column. If you call an extractor directly from Java, use the library implementation column. An image-only PDF can complete extraction without yielding searchable text because the baseline reads the text layer.

| Source family | Library implementation | Current backend raw-source baseline | Principal limitation |
| --- | --- | --- | --- |
| PDF | Apache PDFBox baseline text extraction | Supported | Text layer only. Image-only pages can yield zero fields even when extraction completes. |
| Legacy DOC | Bounded OLE2 document extractor | Supported | Supported text projection, not full Word rendering. |
| DOCX | Bounded ZIP/XML document extractor | Supported | Package and XML limits apply. |
| ODT | Bounded ZIP/StAX document extractor | Supported | Package and XML limits apply. |
| Plain text | Byte decoding and text projection | Supported | Charset choice and malformed-byte policy matter. |
| Markdown | Dependency-free conservative markup extractor | Supported | Source-oriented extraction, not full CommonMark/MkDocs rendering. |
| HTML | Search-oriented markup extractor | Supported | Removes script/style and tags; not browser-grade HTML5 rendering. |
| XML | Bounded JDK StAX library extractor | Library component | Do not infer a generic backend raw-source route from library availability. |

After a raw upload, check `status`, `reason`, and `extractionStatus` in the [per-record HTTP result](../search-server/raw-source-ingestion-api.md#read-the-result-and-reconcile-commitments). In the [mixed PDF example](../search-server/raw-source-ingestion-api.md#verify-text-coverage-in-a-mixed-pdf-batch), the image-only record reports `EXTRACTED` with `REJECTED` and `EXTRACTION_EMPTY`. The index stays unchanged for that record. Follow the [operator sequence](#safe-operator-sequence) to check a representative fixture through the same route and confirm the expected result by searching the target index.

The raw-source upload boundary accepts source bytes and a safe descriptor; the backend chooses extraction and indexing policy. The local indexer's direct-directory mode is narrower: it currently indexes `text/plain` with `plain-text` or `plain-text-lowercase`. Use its server-upload mode when backend extraction of PDF, DOC, DOCX, ODT, Markdown, or HTML is needed. A source may be classified by declared media type and bounded content checks; a misleading extension is not proof of format. [Character-set evidence and text admission](charset-boundaries.md) explains why library-level legacy charset detection does not override the UTF-8 requirements of the backend lightweight-source route or direct local indexer.

## Default document-extractor budgets

For format-specific parser paths, positive/hostile fixture outcomes, and the difference between PDF truncation and DOC fail-closed output limits, see [PDF and office extraction](binary-document-extraction.md).

`ExtractionResourceLimits.defaults()` sets 20 MiB maximum input, 1,048,576 extracted characters, 16 field/value records, 1,048,576 characters per field/value, 4,096 metadata characters, 32 retained diagnostics, nesting depth 128, 1,024 container entries, and a 64:1 expansion-ratio cap. Embedded objects and temporary-file bytes are set to zero. Timeout is disabled by default; callers that need a deadline must configure and enforce it through the supported request boundary. These defaults belong to the binary-document extraction module. The separate [Markdown markup extractor](markdown-extraction.md) uses `MarkupResourceLimits.defaults()` with a 1 MiB input limit and its own line/construct budgets. These are library defaults, not a promise that every server route exposes every knob or that all parsers can be interrupted at an arbitrary instruction.

For compressed formats, input bytes \(B\) and expanded bytes \(E\) must both be bounded. A ratio cap \(E/B\le 64\) under the default policy limits expansion relative to compressed input but does not replace absolute output and entry-count caps. Parsing time and peak memory can still vary with structure, malformed content, and third-party parser behavior. Test hostile and deeply nested inputs within an isolated operating environment appropriate to the deployment.

For the effective limits across client discovery, HTTP framing, Base64 source requests and archive inflation, see [identify the enforcing boundary](admission-and-failures.md#identify-the-enforcing-boundary).

## Result interpretation

An extractor returns field values, provenance, status, and bounded diagnostics. `partial` or `truncated` means the output must not be used as evidence that the full document was processed. An unsupported, malformed, encrypted, or resource-exceeding source can be rejected without indexing. The application must decide whether to fail the batch, retain a safe per-source status, or retry after operator correction. Never fabricate missing title, snippet, or body text from a path or a raw source dump merely to fill a result card.

## Safe operator sequence

1. Confirm the file's declared media type and the route's supported format set.
2. Set input, expansion, field, and diagnostic budgets for the deployment. Ensure the source-store budget and backend ingest budget agree.
3. Run a small representative fixture through the same route and inspect accepted/rejected counts, extraction status, and safe provenance.
4. Confirm query analysis matches the index field analyzer and that the expected term is found.
5. Keep raw source bytes in the source-store trust boundary; do not attach them to public errors or audit summaries.

**Evidence trail:** `BaselineDocumentExtractors`, `ExtractionResourceLimits`, `DocumentSourceClassifier`, markup extractor implementations, `DocumentSourceStreamingWriter`, and their deterministic tests. This page does not claim OCR, arbitrary PDF JavaScript execution, browser-equivalent rendering, or all XML variants in the backend.
