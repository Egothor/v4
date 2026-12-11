# PDF, DOC, DOCX, and ODT extraction

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

The four baseline extractors produce **one normalized `body` text value**, when any text is available. They do not produce analyzer tokens, OCR output, title metadata, page coordinates, or a rendered document. The application must select an analyzer and index the returned value separately. The API returns a closed `ExtractionResult` with a status, values, provenance, diagnostics, and explicit `partial` and `truncated` flags. A rejection contains no extracted values.

## The shared admission boundary

![Five-stage extraction path from bounded source bytes through format verification, security checks, format-specific text projection, and a closed result; failed format or safety checks lead to rejection without a text value.](assets/images/binary-extraction-path.svg)

*Figure 1. Extraction ends at a bounded text value; indexing is a separate application decision.*

`BaselineDocumentExtractors.pdf()`, `.doc()`, `.docx()`, and `.odt()` return the four library extractors. Each copies source bytes under `maxInputBytes`, detects the actual format, compares it with the declared format, and applies its own checks before text projection. The request's safe descriptor, immutable byte source, limits, and cancellation handle are distinct from an HTTP upload route. The factory order is deterministic: PDF, DOC, DOCX, ODT.

The accumulator folds adjacent whitespace to one space, places a boundary between extracted paragraphs or text elements, and uses the smaller of `maxExtractedCharacters` and `maxFieldValueCharacters` as its text capacity. Its output field is named `body`; the field/value result is not a guarantee of document completeness. The extraction result records an extractor descriptor fingerprint and a source-content fingerprint when a bounded copy succeeds. If the bytes cannot be copied under the limit, the source fingerprint is the explicit `sha256:unavailable-by-limit` marker. These values identify input or extractor policy without exposing source content.

## Run the public API example

The downloadable [Java example](examples/BinaryExtractionExample.java) and [repository-local Gradle runner](examples/binary-extraction.init.gradle) use **public** extractor interfaces. The example accepts a format and a local file, reads at most the configured 20 MiB plus one admission byte, constructs a safe logical descriptor, and prints status and lengths without printing source text or its path. It runs in the extractor module's working directory; the `../docs/` prefix below is therefore intentional. The eight positive/rejection [synthetic fixtures](examples/fixtures/positive.pdf) in the table below follow the repository's deterministic test-fixture patterns. They contain no real customer documents; the active-content fixtures contain inert markers used to exercise rejection. Four additional synthetic fixtures support the index/reopen trace later in this chapter.

From the repository root, run:

```console
$ ./gradlew -q \
    -I docs/analysis/examples/binary-extraction.init.gradle \
    :kernel-analysis-document:docsRunBinaryExample \
    --args='PDF ../docs/analysis/examples/fixtures/positive.pdf'
status=EXTRACTED
values=1
field=body chars=17 truncated=false
partial=false
diagnostics=0
```

Substitute the format and fixture in `--args` for each row below. These are **observed** outputs from the published example and fixture files on the current checkout; the `body` text itself is established by the deterministic extractor fixtures and deliberately omitted from the console program. PDFBox/POI may also emit a local logging-provider warning on standard error; that warning is not an extraction status.

| Format | Fixture | Status | Values, body length, diagnostics |
| --- | --- | --- | --- |
| PDF | [positive.pdf](examples/fixtures/positive.pdf) | `EXTRACTED` | 1 value; 17 characters; 0 diagnostics |
| PDF | [malformed.pdf](examples/fixtures/malformed.pdf) | `REJECTED_MALFORMED_INPUT` | 0 values; 1 diagnostic |
| DOC | [positive.doc](examples/fixtures/positive.doc) | `EXTRACTED` | 1 value; 33 characters; 0 diagnostics |
| DOC | [active.doc](examples/fixtures/active.doc) | `REJECTED_ACTIVE_CONTENT` | 0 values; 1 diagnostic |
| DOCX | [positive.docx](examples/fixtures/positive.docx) | `EXTRACTED` | 1 value; 18 characters; 0 diagnostics |
| DOCX | [external.docx](examples/fixtures/external.docx) | `REJECTED_SECURITY_RISK` | 0 values; 1 diagnostic |
| ODT | [positive.odt](examples/fixtures/positive.odt) | `EXTRACTED` | 1 value; 17 characters; 0 diagnostics |
| ODT | [active.odt](examples/fixtures/active.odt) | `REJECTED_ACTIVE_CONTENT` | 0 values; 1 diagnostic |

For example, to inspect the DOCX external-reference rejection directly:

```console
$ ./gradlew -q \
    -I docs/analysis/examples/binary-extraction.init.gradle \
    :kernel-analysis-document:docsRunBinaryExample \
    --args='DOCX ../docs/analysis/examples/fixtures/external.docx'
status=REJECTED_SECURITY_RISK
values=0
partial=false
diagnostics=1
```

The Gradle runner compiles the Java example against the module's runtime classpath and runs it; it does not run JUnit tests. Replace a fixture path with a file you are authorized to process, and set a deployment-specific resource policy before using the pattern in an ingest service. Its local path argument is used only to open bytes; the logical source descriptor deliberately does not retain the path. **Extraction is complete at this point; no index or query has been created by this command.**

## Trace each binary format through index reopen

The second downloadable [Java example](examples/ExtractedBinaryToIndexInput.java) selects the PDF, DOC, DOCX, or ODT extractor through its public API. Four published synthetic fixtures contain the same phrase, `structured extraction sample`: [PDF](examples/fixtures/structured.pdf), [DOC](examples/fixtures/structured.doc), [DOCX](examples/fixtures/structured.docx), and [ODT](examples/fixtures/structured.odt). The PDF, DOCX, and ODT fixtures come from the deterministic repository fixture factory; the DOC was generated from a one-line synthetic text file with LibreOffice's MS Word 97 export filter. The bridge checks that extraction returned exactly one `body` value with that phrase, then writes the **returned text** as one bounded, four-column input record for the repository's `index-user-data` teaching command.

The bridge refuses a different **extracted text value** or a partial/rejected extraction, and creates a new output file rather than replacing an existing one. A different supported source with identical extracted text would pass this content check; the example does not authenticate fixture bytes. It is a synthetic integration demonstration, not a general document export or backend upload procedure.

Run the following PDF case from the repository root. The temporary directory makes repeated runs independent:

```console
$ mkdir -p build
$ demo_root="$(mktemp -d build/docs-binary-XXXXXX)"
$ format=PDF
$ fixture=structured.pdf
$ ./gradlew -q \
    -I docs/analysis/examples/binary-extraction.init.gradle \
    :kernel-analysis-document:docsRunBinaryBridge \
    --args="$format ../docs/analysis/examples/fixtures/$fixture ../$demo_root/input.tsv"
format=PDF
extraction-status=EXTRACTED
field=body chars=28
guidance-records=1
$ ./gradlew -q :guidance-examples:run \
    --args="index-user-data --index ../$demo_root/index --input ../$demo_root/input.tsv"
index-user-data: example-id=GE-USER-DATA-INPUT-001
index-user-data: input-format=guidance-user-data-v1-tab-separated
index-user-data: input-source=supplied-file
index-user-data: hit-detail-mode=supplied-input-redacted
index-user-data: input-records=1
index-user-data: output-status=demonstration-only-not-production-ingestion-or-evidence
index-user-data: phase=first-open
index-user-data: first-open-generation=1
index-user-data: first-open-added-documents=1
index-user-data: first-open-deleted-documents=0
index-user-data: phase=reopen-open
index-user-data: reopen-generation=1
index-user-data: query-term=structured
index-user-data: exact-hits=1
index-user-data: result-count=1
index-user-data-hit[0]: score=-1.0986122886681098
```

*Observed isolated run on the current checkout.* Repeat with `format=DOC` and `fixture=structured.doc`, then `DOCX`/`structured.docx` and `ODT`/`structured.odt`, choosing a new `demo_root` each time. All four runs were performed:

| Extracted source | Extractor status | `body` characters | Published generation after reopen | Exact `structured` hits |
| --- | --- | ---: | ---: | ---: |
| PDF | `EXTRACTED` | 28 | 1 | 1 |
| DOC | `EXTRACTED` | 28 | 1 | 1 |
| DOCX | `EXTRACTED` | 28 | 1 | 1 |
| ODT | `EXTRACTED` | 28 | 1 | 1 |

In each case the bridge produced TSV from the extractor's returned value; `index-user-data` loaded it into a public `DocumentInput`, published generation 1, closed the first kernel, opened a fresh instance, and queried `structured`. The term appears in each source and in its verified extracted value. The hit after reopen therefore exercises the extraction-to-index-to-query path for **these four fixtures**. The negative score in the transcript is an outcome of the one-document corpus and example scoring profile, not a relevance-quality recommendation. The output intentionally redacts supplied-input hit metadata. These runs do not exercise server raw-source upload, source-store persistence, or authorization.

## PDF: PDFBox text layer

The PDF extractor loads bounded bytes with PDFBox, rejects encrypted documents, then inspects catalog open actions, catalog additional actions, JavaScript and embedded-file name trees, and page annotation actions before writing text through `PDFTextStripper`. It sorts text by position and writes into a bounded writer. This is a projection of the PDF text layer, so a scanned image without text will not become searchable through this extractor. Text order can differ from visual reading order in complex page layouts.

```text
PDF bytes → PDFBox document → encryption / action inspection
          → page text stripper → bounded writer → body
```

The deterministic test creates a PDF containing `PDF baseline text` and expects `EXTRACTED` with that phrase in `body`. An encrypted PDF returns `REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED`; a PDF with an active action returns `REJECTED_ACTIVE_CONTENT`; a broken `%PDF-1.7` prefix returns `REJECTED_MALFORMED_INPUT`. Under a ten-character output budget, the test expects `PARTIAL_WITH_DIAGNOSTICS`, `truncated=true`, and at most ten retained characters. That output must not be interpreted as the complete document.

### Distinguish page pixels from extractable text

PDF pages can contain positioned character glyphs, raster images, or both. PDFBox's text stripper projects the character layer. A raster page can look legible in a viewer and still produce an empty extraction. Conversely, when just one page of a mixed PDF has text, a successful extraction can yield searchable content from that page while the raster page contributes no terms. `EXTRACTED` with `partial=false` reports a completed text projection. It says nothing about the share of the visible document represented by searchable text.

![PDF text contributes searchable characters. The same raster page is empty after text extraction, whether it stands alone or shares a document with a text page.](assets/images/pdf-text-layers.svg)

*Figure 2. Search evidence follows the PDF text layer. All three fixtures display content in a viewer, but only two yield a body field.*

| Fixture | Page representation | Expected library output |
| --- | --- | --- |
| `text.pdf` | One text page with the marker `textlayeralpha`. | One `body` value of 14 characters. |
| `image.pdf` | One raster page displaying the bitmap letters **INK**. | `EXTRACTED`, zero values, zero diagnostics. |
| `mixed.pdf` | The same raster page followed by a text page containing `mixedlayerbeta`. | One `body` value of 14 characters. |

From the repository root, use Python 3 and its standard library to generate three small, deterministic PDFs. The bitmap is an image object with no underlying PDF text instructions. The two text controls use PDF character operators. It writes only to a newly created directory under the repository's `build/`.

```bash
mkdir -p build
pdf_work=$(mktemp -d build/docs-pdf-layers.XXXXXX)
python3 - "$pdf_work" <<'PY_PDF'
from pathlib import Path
import sys

target = Path(sys.argv[1])
glyphs = {
    "I": ["111", "010", "010", "010", "111"],
    "N": ["1001", "1101", "1011", "1001", "1001"],
    "K": ["101", "110", "100", "110", "101"],
}
rows = ["0".join(glyph[row] for glyph in glyphs.values()) for row in range(5)]
pixels = bytes(0 if pixel == "1" else 255 for row in rows for pixel in row)

def stream(attributes, content):
    return (b"<< " + attributes + f" /Length {len(content)} >>\nstream\n".encode()
            + content + b"\nendstream")

def write_pdf(filename, pages):
    objects = [b"<< /Type /Catalog /Pages 2 0 R >>", b""]
    page_refs = []
    for kind, marker in pages:
        resource = len(objects) + 1
        if kind == "text":
            objects.append(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
            mapping = f"/Font << /F1 {resource} 0 R >>"
            commands = f"BT /F1 18 Tf 30 55 Td ({marker}) Tj ET".encode()
        else:
            attrs = (f"/Type /XObject /Subtype /Image /Width {len(rows[0])} /Height {len(rows)} "
                     "/ColorSpace /DeviceGray /BitsPerComponent 8").encode()
            objects.append(stream(attrs, pixels))
            mapping = f"/XObject << /Im1 {resource} 0 R >>"
            commands = b"q 144 0 0 60 30 30 cm /Im1 Do Q"
        contents = len(objects) + 1
        objects.append(stream(b"", commands))
        page_refs.append(f"{len(objects) + 1} 0 R")
        objects.append(
            (f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 240 120] "
             f"/Resources << {mapping} >> /Contents {contents} 0 R >>").encode())
    objects[1] = (f"<< /Type /Pages /Count {len(pages)} /Kids [{' '.join(page_refs)}] >>").encode()
    file = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = []
    for number, body in enumerate(objects, 1):
        offsets.append(len(file))
        file.extend(f"{number} 0 obj\n".encode() + body + b"\nendobj\n")
    start = len(file)
    file.extend(f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode())
    for offset in offsets:
        file.extend(f"{offset:010d} 00000 n \n".encode())
    file.extend((f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>"
                 f"\nstartxref\n{start}\n%%EOF\n").encode())
    (target / filename).write_bytes(file)

write_pdf("text.pdf", [("text", "textlayeralpha")])
write_pdf("image.pdf", [("image", "")])
write_pdf("mixed.pdf", [("image", ""), ("text", "mixedlayerbeta")])
PY_PDF
```

With `pdf_work` set by the generator, run the existing public extraction example against each file:

```bash
set -e
for fixture in text image mixed; do
  printf '%s\n' "$fixture.pdf"
  ./gradlew -q -I docs/analysis/examples/binary-extraction.init.gradle \
    :kernel-analysis-document:docsRunBinaryExample \
    --args="PDF ../$pdf_work/$fixture.pdf"
done
```

The example exited `0` for all three fixtures. This is the observed output with the logging-provider notice omitted.

```console
text.pdf
status=EXTRACTED
values=1
field=body chars=14 truncated=false
partial=false
diagnostics=0
image.pdf
status=EXTRACTED
values=0
partial=false
diagnostics=0
mixed.pdf
status=EXTRACTED
values=1
field=body chars=14 truncated=false
partial=false
diagnostics=0
```

A corpus qualification should include image-only documents and mixed documents with known markers on both page types. For business workflows that depend on scanned text, supply an independently authorized, text-layer derivative and verify representative terms from the scanned pages. Keep the original and the derivative distinguishable in provenance. Review extraction coverage before interpreting a zero-hit query as evidence of absence.

## Legacy DOC: OLE2 and HWPF

The old binary Word format is a Compound File Binary container. The DOC extractor detects the container, inspects it for encryption and common macro or OLE active-content entries, then uses Apache POI HWPF to read the document range paragraph by paragraph. It appends a boundary after each paragraph. This is Word text extraction, not Word layout rendering or an embedded-object interpreter.

```text
OLE2 bytes → encryption / active-entry inspection → HWPF document
           → paragraph ranges → body
```

The deterministic fixture contains `Legacy DOC baseline fixture text` and yields `EXTRACTED`. A compound file with `EncryptionInfo` is rejected as encrypted; one with `_VBA_PROJECT_CUR` is rejected as active content; a container without a valid Word document is rejected as malformed. Unlike PDF's bounded writer case, HWPF first exposes `characterLength()`. If that exceeds the smaller configured output limit, the extractor returns `REJECTED_RESOURCE_LIMIT` with **no** text value. The ten-character test establishes this behavior for the current implementation; callers must not depend on getting a prefix from DOC.

## DOCX: the selected OOXML part

DOCX is a ZIP package. The extractor reads the package with bounded JDK ZIP processing, requires `[Content_Types].xml` and `word/document.xml`, rejects macro, embedded OLE/ActiveX, and external-relationship indicators, then projects static text from `word/document.xml` with StAX. The selected text source is the main document part; this contract does not promise text from headers, comments, tracked changes, or arbitrary other package parts.

```text
ZIP package ─┬─ [Content_Types].xml  (required package marker)
             ├─ word/document.xml   (selected text source)
             ├─ *.rels / other parts (checked for hazards and limits)
             └─ embedded / active entries (rejection)
                           ↓
                    StAX text projection → body
```

An OLE2 encrypted OOXML wrapper is rejected as encrypted. The positive fixture yields `EXTRACTED` and contains `DOCX baseline text`. The active package returns `REJECTED_ACTIVE_CONTENT`; the external-relationship fixture returns `REJECTED_SECURITY_RISK`; a malformed package returns `REJECTED_MALFORMED_INPUT`. A separate test inserts a highly compressible **unused** entry: the extractor rejects it with `REJECTED_RESOURCE_LIMIT` and no values. Limits therefore apply to the whole package inspection, not only the selected XML document.

## ODT: `content.xml` projection

ODT also uses ZIP, but its selected text source is `content.xml`; a `mimetype` entry is required. JDK ZIP and StAX process the selected XML. Script directories, embedded-object and picture entries, binary entries, and external references are screened before text is returned. The baseline intentionally projects static content rather than executing LibreOffice, Basic, scripts, or linked resources.

```text
ZIP package ─┬─ mimetype       (required package marker)
             ├─ content.xml    (selected text source)
             ├─ other entries  (checked for hazards and limits)
             └─ active/external references (rejection)
                           ↓
                    StAX text projection → body
```

The positive fixture yields `EXTRACTED` and contains `ODT baseline text`. Active content yields `REJECTED_ACTIVE_CONTENT`, external references `REJECTED_SECURITY_RISK`, and malformed input `REJECTED_MALFORMED_INPUT`. As with DOCX, an unused compressed entry can exceed the expansion budget and rejects the whole source with `REJECTED_RESOURCE_LIMIT` and no values.

## Limits, work, and trust

The library defaults are 20 MiB source input, 1,048,576 retained characters, 16 field/value records, 1,024 container entries, and a 64:1 expansion-ratio cap. Embedded-object count and temporary-file bytes are fixed at zero for these baseline extractors. A timeout budget is available but defaults to zero, meaning no configured timeout. The ZIP reader checks all entries against count and expansion limits, including entries not selected for text extraction. It screens active entry names and external relationships before returning selected text.

Let \(B\) be source bytes, \(E\) the expanded package bytes inspected, \(P\) the parser's structural work, and \(C\) the retained output characters. For a successfully admitted source whose bytes are copied and whose text is emitted, staging and projection require at least \(\Omega(B+C)\) work. An over-limit source can be rejected before the full copy. ZIP processing additionally visits package entries and expanded bytes, so an illustrative work decomposition for admitted sources is \(O(B+E+P+C)\), **not** a parser-independent worst-case guarantee. PDFBox and HWPF parsing have format-dependent internal behavior; malformed structures may be expensive even under a byte limit. The bounded source copy, parser objects, selected ZIP-entry buffers, and output buffer all contribute to peak memory. A source-size or expansion cap is therefore a necessary admission control, not a proof of fixed CPU or memory use.

| Outcome | Meaning for the calling application |
| --- | --- |
| `EXTRACTED` | Process returned the projected value. It still may omit content outside the selected text layer or package part. |
| `PARTIAL_WITH_DIAGNOSTICS` | A bounded prefix or other partial output exists. Inspect `truncated`, `partial`, and diagnostics before indexing. |
| `REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED` | No password processing is available in this baseline. Ask the source owner for an approved unprotected copy. |
| `REJECTED_ACTIVE_CONTENT` or `REJECTED_SECURITY_RISK` | Do not bypass the extractor by invoking an office application or fetching links in the ingest process. |
| `REJECTED_MALFORMED_INPUT` or `REJECTED_RESOURCE_LIMIT` | Keep the source out of the index; inspect a safe status and adjust input or policy only after review. |

The extractors do not fetch network resources and their diagnostics avoid raw document text, local paths, parser stack traces, and dependency object types. A caller should log safe status, policy, and bounded provenance, then make an explicit decision about partial output. The [admission and failures](admission-and-failures.md) chapter describes the general reject/partial contract; [HTML and XML](html-xml-extraction.md) covers separate markup extractors with different field mapping.

## What the fixtures establish—and what remains to validate

`DocumentFormatExtractorTest` exercises one successful source and malformed/hostile sources for each binary format, stable repeated DOCX extraction and provenance, PDF truncation, DOC fail-closed output limit, and unused-entry expansion attacks for DOCX and ODT. These are deterministic **extractor-level** observations. They do not by themselves establish that a deployed backend route indexes every format, that a query finds an extracted term after a server restart, or that every valid document variant is supported. For a deployment, use the backend ingest route described in the [source-format reference](formats.md), then verify the accepted count, the indexed `body` term, and the query result after reopening the index.
