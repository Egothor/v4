# Admit, reject, and diagnose source documents

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

Source acceptance is a sequence of separate decisions. The caller chooses a route and declares a media type; the backend or library classifies bytes within a bounded input budget; the selected extractor checks structural, security, and output limits; the analyzer finally turns accepted text into term evidence. A valid extension or MIME label is insufficient evidence that the file's bytes are safe or supported. Conversely, an extractor's `EXTRACTED` result does not by itself prove that the target index accepted a mutation or that a later query can see it.

```mermaid
flowchart LR
    F[Source bytes and declared type] --> C[Bounded format classification]
    C --> L[Input, structure and security limits]
    L --> X[Format-specific text extraction]
    X --> V[Fields, provenance, closed status]
    V --> A[Analyzer and index admission]
    A --> G[Published index generation]
```

*Figure 1 — The admission chain.* A rejection at any stage stops the relevant downstream operation. The diagram does not imply that original source bytes are stored in the kernel; source storage is a separate product decision.

## Closed extraction outcomes

The binary-document API's `ExtractionStatus` is deliberately parser-independent. A caller should branch on the closed status and retained diagnostic codes, not on exception class text or a parser stack trace.

| Status | Meaning for a batch or user interface | Safe next action |
| --- | --- | --- |
| `EXTRACTED` | Extraction completed without retained diagnostic or truncation. | Inspect the returned field count and target ingest admission. An image-only PDF can complete with zero values. |
| `PARTIAL_WITH_DIAGNOSTICS` | Bounded text exists, but diagnostics or truncation make it incomplete. | Record the partial state; decide explicitly whether partial indexing is allowed. Do not say the entire document was indexed. |
| `REJECTED_UNSUPPORTED_FORMAT` | The selected extractor cannot handle the declared/detected format. | Correct the declaration or route to a supported extractor; do not rename a binary file to `.txt`. |
| `REJECTED_RESOURCE_LIMIT` | A configured input, output, nesting, container, or expansion budget was exceeded. | Review the source and capacity policy; do not globally disable limits to admit one file. |
| `REJECTED_CANCELLED` | Extraction was cancelled before safe completion. | Diagnose the cancellation/deadline and retry under an explicit policy if the source remains valid. |
| `REJECTED_SECURITY_RISK`, `REJECTED_ACTIVE_CONTENT` | Security policy rejected dangerous structure or active content. | Quarantine or route through a separately approved preprocessing workflow. |
| `REJECTED_MALFORMED_INPUT` | The source could not be safely parsed. | Preserve the original in its authorized source boundary and correct or replace it. |
| `REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED` | Password handling is outside the baseline extractor. | Obtain a separately authorized plaintext derivative; never put a password into an API error or log. |
| `EXTRACTION_INTERNAL_FAILURE` | An internal parser failure was mapped to a safe result. | Preserve a bounded correlation ID and format/version; escalate without publishing raw bytes or stack traces. |

Retained `ExtractionDiagnosticCode` values further distinguish declared/actual mismatch, unsupported format, resource limit, malformed input, encrypted input, active content, external resource, output truncation, cancellation, deadline, and isolated parser failure. A diagnostic is evidence for one extraction attempt. It is not a general statement that every format backend handles the same way.

## Budget the whole pipeline

The binary-document defaults cap input at 20 MiB, extracted characters at 1,048,576, field/value records at 16, metadata characters at 4,096, retained diagnostics at 32, nesting depth at 128, archive entries at 1,024, and expansion ratio at 64:1. Embedded-object count and temporary bytes must be zero in this baseline. A zero timeout means **no default deadline**; the caller must configure and enforce one where a bounded wall-time requirement exists. Markup extraction has separate defaults. These ceilings are independent: a small ZIP can exceed its expanded-byte or entry budget, and a short document can have pathological nesting.

### Identify the enforcing boundary

| Boundary | Quantity to measure | Default or verification result |
| --- | --- | --- |
| Local Indexer candidate discovery | Source file size before opening the upload stream | The CLI's default per-file selector is 20 MiB. A smaller `--max-file-bytes` limit excludes oversized candidates and can be evaluated with `--dry-run`. |
| Search Server EGDS transport | Encoded HTTP body, decompressed stream including framing, and raw bytes in each frame | The default limits are 8 MiB on the incoming stream, 32 MiB after decompression, and 1 MiB per source payload. A legal compressed stream can still exceed the decoded per-file limit. |
| Document Store source-key HTTP body | UTF-8 JSON bytes, including Base64 and source identifiers | The parser accepts at most 131,072 body bytes. The separately configured payload limit can reduce the effective capacity. |
| Binary and markup library calls | Raw source bytes, then parser- and projection-specific resources | Binary extraction defaults to 20 MiB input. The separate markup APIs default to 1 MiB. Each has its own output and structural checks. |

For a single uncompressed EGDS frame, let \(B\) be the raw file size in bytes and \(D\) the UTF-8 descriptor length in bytes. The decoded stream size is \(6+12+D+B\). The 1 MiB frame limit applies to \(B\). gzip changes the transmitted size, while the decoded file and framing lengths stay the same. A reverse proxy can impose a smaller incoming body limit.

For a source-key JSON request with body limit \(L\) and \(J\) bytes of JSON overhead outside the Base64 payload, the encoded payload consumes \(4\lceil B/3\rceil\) bytes. Before applying the configured payload limit, the largest representable source is bounded by

\[
B \le 3\left\lfloor\frac{L-J}{4}\right\rfloor .
\]

Even with hypothetical zero overhead, a 131,072-byte JSON ceiling can carry at most 98,304 source bytes. Include real descriptor overhead when sizing a request. Each route applies its own payload encoding and limits.

### Account for archive inflation and retained output separately

Let \(B\) be the admitted ZIP package length in bytes, \(R\) the configured expansion ratio, and \(C\) the extraction profile's maximum retained text characters. The DOCX/ODT ZIP reader counts inflated bytes for **all** entries. Selected XML and policy parts are buffered. Remaining entries are inflated and drained into a scratch buffer. The reader enforces the container entry count, checks each selected entry against its own bound while reading, and checks each drained entry against the archive-wide formula. It checks the cumulative total after each entry, so it can inflate part or all of a further entry before detecting that the total exceeds the budget.

For an accepted package under ordinary finite resource settings, aggregate expansion is limited to \(\max(1,\lfloor RB\rfloor)\) bytes. A selected entry has the smaller of that bound and \(\max(8192,8C+65536)\) bytes. For example, a 256 KiB package under the default policy has a 16 MiB aggregate inflation budget and an 8,454,144-byte cap on any selected entry. An inflated part can hit its byte bound before any text is emitted. The retained character limit applies later to the accumulated text.

When a path consumes \(B\) input bytes, emits \(E\) characters and analyzes \(T\) tokens, those stages account for at least \(\Omega(B+E+T)\) unit work. A compressed path also processes the inflated bytes. Parser CPU and peak heap depend on format structure, parser buffering, retained parts and concurrent requests. Measure the actual corpus and concurrency when dimensioning memory. Binary extraction deadlines use cooperative checks. When one of those checks detects expiration, the result carries `REJECTED_RESOURCE_LIMIT` with `DEADLINE_EXPIRED`. A route deadline and an extractor deadline govern different work.

## Corpus acceptance worksheet

For each declared format—PDF, DOC, DOCX, ODT, text, Markdown, HTML, and library-only XML—retain a small synthetic **positive** fixture and at least one **negative** fixture relevant to its parser. Record exact bytes or a checksum, MIME declaration, route, selected extractor profile, status/diagnostic, bounded output fields, indexing result, and a query after reopen. For PDF include a text-layer document and an image-only document; absence of OCR is a supported limitation. For Office containers include an encrypted or active-content example and an over-limit archive. For HTML/XML include external references and malformed structure; no parser should fetch external network resources as a side effect of admission. A query fixture must state its analyzer and field ID.

The [Markdown walkthrough](markdown-extraction.md) demonstrates public-library extraction. The [HTML/XML chapter](html-xml-extraction.md) and [PDF and office chapter](binary-document-extraction.md) include format-specific success and rejection fixtures and observed index/reopen queries. The [charset chapter](charset-boundaries.md) includes an explicit conversion and a search readback. Use these examples as a baseline for selecting a representative corpus and qualifying the actual ingest boundary.

**Evidence trail:** `ExtractionStatus`, `ExtractionDiagnosticCode`, `ExtractionResourceLimits`, `DocumentSourceFormat`, `BaselineDocumentExtractors`, markup extraction APIs, backend raw-source writer, and tests. **Owner and review point:** analysis maintainer and ingest owner; review whenever a parser dependency, format classifier, or admission limit changes.
