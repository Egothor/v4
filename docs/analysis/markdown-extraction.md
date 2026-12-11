# Extract searchable fields from Markdown

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Tutorial</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## The input and result boundary

`MarkdownMarkupExtractor` consumes a `MarkupExtractionInput` containing an **already decoded Java `String`** and a safe diagnostic label. It does not open a file, detect a charset, render HTML, or index terms. The caller owns decoding and selects which extracted fields map to index fields. The extractor is immutable and thread-safe; each call uses local bounded scanning state and returns immutable `ExtractedMarkupValue` records with a field name, text, coarse zone, and source offsets when available.

```mermaid
flowchart TB
    S[Source bytes] --> D[Caller: decode under explicit charset policy]
    D --> M[MarkdownMarkupExtractor: bounded structural scan]
    M --> V[Extracted field values + bounded diagnostics]
    V --> A[Caller: bind fields and run analyzer]
    A --> I[Kernel: hash terms and publish postings]
    classDef caller fill:#e6f4f1,stroke:#23756f,color:#143e3b
    classDef extractor fill:#eee9ff,stroke:#6750a4,color:#32215b
    class D,A caller
    class M,V extractor
```

*Figure 1 — Extraction is upstream of the analyzer.* The green caller stages decide decoding and field mapping; the purple extractor stages supply bounded text evidence. A link target such as `index.md` is not automatically a searchable field merely because a link label is extracted.

The default configuration emits up to six *named field streams*: `all_text`, `heading`, `code`, `table`, `link_text`, and `image_alt`. A field is absent from the returned list when no text was emitted for it. `all_text` deliberately repeats text also emitted into specialized fields; indexing every returned value into one target field without a schema decision can double-weight headings, code, labels, and image alternatives. Keep the distinction between **extraction field name** and **kernel numeric field ID** explicit.

## Run a small extraction

The following source uses only exported markup-module types. The display loop is diagnostic; a production ingest path should apply a declared field mapping, document-level failure policy, and bounded downstream analyzer.

```java title="ExtractMarkdown.java"
import org.egothor.kernel.analysis.markup.ExtractedMarkupDocument;
import org.egothor.kernel.analysis.markup.ExtractedMarkupValue;
import org.egothor.kernel.analysis.markup.MarkdownMarkupExtractionConfig;
import org.egothor.kernel.analysis.markup.MarkdownMarkupExtractor;
import org.egothor.kernel.analysis.markup.MarkupExtractionInput;

public final class ExtractMarkdown {
    public static void main(String[] args) {
        String source = "# Search Guide\n\nUse [index](index.md) and ![Map](map.svg).\n";
        MarkdownMarkupExtractor extractor =
                new MarkdownMarkupExtractor(MarkdownMarkupExtractionConfig.defaults());
        ExtractedMarkupDocument document =
                extractor.extract(new MarkupExtractionInput("tutorial", source));
        for (ExtractedMarkupValue value : document.values()) {
            System.out.println(value.fieldName() + " = " + value.text());
        }
        System.out.println("diagnostics = " + document.diagnostics().size());
    }
}
```

Save the listing under `build/docs-markdown-example/ExtractMarkdown.java` in a checkout, then build only the module jar and run the sample. This uses repository-local artifacts; a consuming build should declare its own module dependency rather than copy a jar from `build/`.

```bash
./gradlew --no-daemon -q :kernel-analysis-markup:jar
mkdir -p build/docs-markdown-example
javac -cp kernel-analysis-markup/build/libs/kernel-analysis-markup-0.1.0.jar \
  -d build/docs-markdown-example build/docs-markdown-example/ExtractMarkdown.java
java -cp build/docs-markdown-example:kernel-analysis-markup/build/libs/kernel-analysis-markup-0.1.0.jar \
  ExtractMarkdown
```

The compiled example produced this output on the current checkout:

```text
all_text = Search Guide Use index and Map .
heading = Search Guide
link_text = index
image_alt = Map
diagnostics = 0
```

The space before the final period is part of the current conservative extraction of the example's inline image syntax; do not silently “correct” it when checking an exact expected result. The `:` classpath separator is for Unix-like systems; use `;` on Windows. The source label `tutorial` is diagnostic metadata and does not become an analyzer identity.

## What this baseline recognizes

The extractor is a deterministic, search-oriented subset designed for the repository's Markdown corpus. It recognizes ATX headings, conservative Setext headings, paragraphs, ordered and unordered lists, nested-list flattening, blockquotes, fenced code (including Mermaid fence bodies as **code text**), inline code, inline links, image alternative text, simple emphasis markers, pipe tables, horizontal rules as structure, and simple safe HTML `img` alternative text. It does not claim CommonMark or MkDocs Material rendering compatibility, full HTML parsing, reference-style link resolution, footnotes, definition lists, task-list state, strikethrough semantics, directives, or generated-site parsing.

| Source construct | Search evidence in default fields | Important boundary |
| --- | --- | --- |
| `# Title` or conservative Setext heading | `heading` plus `all_text`. | Heading punctuation is structure; the heading text is retained. |
| `` `code` `` or fenced code | `code` plus `all_text`. | Markdown inside a fence stays code text; a Mermaid diagram is not rendered into semantic graph nodes. |
| `[label](target)` | `link_text` plus `all_text` for `label`. | The target URI/path is not indexed as visible label text by this extraction. |
| `![alt](image)` or supported simple `<img alt=...>` | `image_alt` plus `all_text`. | The image itself is not OCR processed; unsupported HTML remains outside browser-grade parsing. |
| Pipe table | Cell text in `table` and `all_text`. | Separator rows are structure, not searchable hyphen text. |
| Unterminated fence under defaults | Bounded code text plus a malformed-input diagnostic. | A stricter malformed-input policy can reject instead of degrading. |

An extracted field value is still **text**, not a sequence of normalized terms. The analyzer determines Unicode casing, token positions, stoplist behavior, and stemming. A change to extraction options can alter emitted bytes and therefore the effective indexed term space even if the `AnalyzerId` of the downstream lexical analyzer is unchanged. Record the extractor config fingerprint alongside index schema and plan a rebuild when its field/text semantics change; that fingerprint is **not** a replacement for the analyzer ID in term hashing.

## Bound work and handle malformed input

`MarkdownMarkupExtractionConfig.defaults()` uses `MarkupResourceLimits.defaults()`: at most **1 MiB UTF-8 input bytes**, **1,048,576 total extracted characters**, **4,096 field/value records**, **262,144 characters per value**, **128 nesting depth**, **8,192 zones**, **64 retained diagnostics**, **128 malformed-recovery events**, and **262,144 entity/expansion characters**. Markdown-specific defaults also limit a source line to **16,384 characters**, a pipe table to **128 columns**, fence info to **128 characters**, link/image label to **1,024**, target to **2,048**, and a scanned simple HTML tag to **2,048**. These markup limits differ from the 20 MiB baseline for PDF/DOC/DOCX/ODT in the [binary-document format reference](formats.md); do not apply one module's defaults to another.

Let \(n\) be input characters and \(v_j\) the extracted characters in emitted value stream \(j\). A scanner must inspect at least \(\Omega(n)\) characters of a complete source, and retaining the result requires \(\Omega(\sum_j v_j)\) character storage. Duplicating visible text into `all_text` and a specialized field makes \(\sum_j v_j\) larger than the visible source text even without an archive expansion. Exact running time depends on inline recognizers, table/fence structure, and configured per-line bounds; the API does not promise a universal constant-factor `O(n)` bound for hostile Markdown. Measure input-length and construct distributions for a selected corpus rather than extrapolating from a short heading fixture.

The default malformed policy is `BOUNDED_DEGRADED`: an unterminated fence can produce searchable code text and a bounded diagnostic. Resource-limit violations fail the call; a strict malformed policy can also reject syntax that the default degrades. A caller must decide whether to accept a result with diagnostics, reject it, or store a safe per-source status. Do not silently interpret “returned some text” as “the entire document was faithfully rendered.” Never expose raw source content or unsafe local paths through a public error, audit summary, or search card.

**Implementation trail:** `MarkdownMarkupExtractor`, `MarkdownMarkupExtractionConfig`, `MarkupResourceLimits`, `ExtractedMarkupDocument`, `MarkdownMarkupExtractorTest`, and the compiled example above. The source module is a library boundary; server raw-source support must be checked separately against its route and ingest policy.
