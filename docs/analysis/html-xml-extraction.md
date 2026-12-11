# HTML and XML extraction: field mappings and failure behavior

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

HTML and XML share angle-bracket syntax but have different search-extraction contracts. The standalone HTML extractor recognizes a bounded, practical subset of rendered-page text zones and can degrade with diagnostics under its default policy. The XML extractor uses hardened JDK StAX, selects text by explicit root-anchored paths, and fails closed on malformed structure or disabled XML features. Neither component is a browser, a crawler, an OCR engine, or a mechanism for fetching linked resources.

```mermaid
flowchart TB
  H["HTML source"] --> HP["Baseline HTML lexer/parser<br/>zone mapping"]
  X["XML source"] --> XP["Hardened StAX stream<br/>root-anchored path mapping"]
  HP --> HF["Search fields<br/>title · headings · body · other zones"]
  XP --> XF["Configured target fields<br/>text and CDATA events"]
  HF --> A["Caller-selected analyzer and index field"]
  XF --> A
```

*Figure 1 — The two extractors decide which text becomes a named field; the caller still decides how those fields map to an index schema.* HTML byte input may perform bounded charset restarts. The XML public input shown here is already decoded text.

## Run the public API example

The downloadable [Java source](examples/MarkupExtractionExample.java) uses the exported HTML and XML APIs with synthetic text only. Its [repository-local Gradle runner](examples/markup-extraction.init.gradle) compiles against the markup module and runs without JUnit. From the repository root:

```console
$ ./gradlew -q \
    -I docs/analysis/examples/markup-extraction.init.gradle \
    :kernel-analysis-markup:docsRunMarkupExample
HTML values=4 diagnostics=0
HTML title=Example title
HTML all_text=Example title Main heading Sub heading First paragraph
HTML headings=Main heading Sub heading
HTML body=First paragraph
HTML strict malformed: rejected
XML values=2 diagnostics=0
XML title=Hello
XML body=Body text
XML malformed: MALFORMED_INPUT
```

This output was observed on the current checkout. The default HTML mapping emits four values in this fixture; `all_text` deliberately repeats the specialized title, heading, and body evidence for a separate aggregate field. A caller should choose which fields to index rather than concatenate all four and count the same words twice. Strict HTML rejects the mismatched nesting. XML emits only the two configured root-anchored fields; the malformed XML throws a bounded exception with `MALFORMED_INPUT`. The example fails if either negative case unexpectedly succeeds. It prints full text only because the inputs are fixed synthetic fixtures; for operational documents, log field names, lengths, and safe diagnostic codes instead. The example does **not** publish an index generation or run a search.

### Follow an extracted field into a reopened index

The second [Java example](examples/ExtractedMarkupToIndexInput.java) uses a fixed synthetic HTML or XML source containing `structured extraction sample`. It selects the returned `body` value and writes that value to the bounded `index-user-data` teaching input. This matters for HTML: its default extractor can also return `all_text`, and indexing both values into the same field would duplicate evidence. The bridge rejects a missing, duplicated, changed, or diagnostic-bearing `body` and creates a new TSV file.

From the repository root, run the HTML case with a fresh example index:

```console
$ mkdir -p build
$ demo_root="$(mktemp -d build/docs-markup-XXXXXX)"
$ ./gradlew -q \
    -I docs/analysis/examples/markup-extraction.init.gradle \
    :kernel-analysis-markup:docsRunMarkupBridge \
    --args="HTML ../$demo_root/input.tsv"
format=HTML
field=body chars=28
guidance-records=1
$ ./gradlew -q :guidance-examples:run \
    --args="index-user-data --index ../$demo_root/index --input ../$demo_root/input.tsv"
index-user-data: first-open-added-documents=1
index-user-data: reopen-generation=1
index-user-data: query-term=structured
index-user-data: exact-hits=1
index-user-data: result-count=1
```

The displayed `index-user-data` lines are the relevant subset of its longer observed output. Repeat with `--args="XML ../$demo_root/input.tsv"` and **a new** `demo_root`: the XML run also returned `field=body chars=28`, generation 1 after reopen, and one exact `structured` hit. The example first extracts the term from each source, then the teaching command creates a public `DocumentInput`, publishes and closes the index, reopens it in a new kernel instance, and queries that term. Both runs were executed on the current checkout. They do not prove a generic backend XML upload route or the standalone HTML extractor's use in the backend's own lightweight upload path.

## HTML: selected visible zones, not a browser DOM

`HtmlMarkupExtractor` uses a baseline ANTLR grammar. With `HtmlMarkupExtractionConfig.defaults()`, the extractor recognizes title, headings, body containers, lists, tables, links' visible text, image alternative text, metadata, code/preformatted text, and `noscript` text. It omits `script`, `style`, `template`, comments, doctype, link targets, image URLs, CSS-generated text, and JavaScript output. Zones can be mapped to multiple named fields, including an aggregate `all_text`; the exact output depends on the configured `HtmlZoneFieldMapping` list. A field's presence does not imply that the original HTML bytes were retained as a kernel stored field.

The following minimal Java use mirrors the public calls exercised by `HtmlMarkupExtractorTest`:

```java
HtmlMarkupExtractor extractor =
        new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());
ExtractedMarkupDocument result = extractor.extract(new MarkupExtractionInput(
        "html-fixture",
        "<html><head><title>Example title</title></head>"
        + "<body><h1>Main heading</h1><h2>Sub heading</h2>"
        + "<p>First paragraph</p>"
        + "<script>hidden terms</script></body></html>"));

for (ExtractedMarkupValue value : result.values()) {
    System.out.println(value.fieldName() + ": " + value.text());
}
```

*Library fragment:* use imports from `org.egothor.kernel.analysis.markup`; the fragment assumes those module dependencies are already available to the Java application. The same test family establishes exact `title = Example title` and `headings = Main heading Sub heading` behavior for this zone pattern, and body text containing `First paragraph`; the skipped script content is absent from aggregate searchable text. The loop prints all configured fields, including any aggregate zones, so it avoids implying that those three fields are the entire result. A caller should inspect `result.diagnostics()` and the configured field list before mapping values into the kernel.

| HTML input or policy | Observed library contract in tests | Indexing implication |
| --- | --- | --- |
| Closed title, heading, paragraph, and script elements | Title/headings/body evidence appears; script text does not enter `all_text`. | Map only intended extracted zones; do not make a script's source bytes searchable by accident. |
| `HtmlMarkupExtractionConfig.defaults()` with malformed nested tags | Bounded degraded extraction can retain visible text and diagnostics. | A document with recovered text is **not** equivalent to a fully parsed source; preserve that status in source provenance. |
| `HtmlMarkupExtractionConfig.strictDefaults()` with malformed nesting | Throws `HtmlMarkupExtractionException`. | Reject or quarantine the source; do not publish partial text as a successful strict extraction. |
| UTF-8 bytes with an explicit conflicting declaration or hint | Byte-input policy evaluates BOM, hints, declaration, and configured conflict behavior; a restart may be attempted when allowed. | Choose and document the charset policy at the standalone library boundary. A decoded `MarkupExtractionInput` performs no charset detection. |

The defaults use `BOUNDED_DEGRADED` malformed-input handling, `PREFER_DECLARED_CHARSET`, UTF-8 as the fallback name, and a bounded restart count. `strictDefaults()` changes malformed-input handling to `STRICT_FAIL_CLOSED`. The standalone byte path can decode windows-1250, IBM852, or ISO-8859-2 fixtures when its declaration/hint and policy permit. By contrast, the backend lightweight raw-source writer first applies strict UTF-8 decoding and then its own HTML text projection. **Do not infer that the backend route exposes the standalone HTML extractor's legacy-charset restart behavior.**

## XML: explicit path mapping and strict rejection

`XmlMarkupExtractor` processes a decoded `MarkupExtractionInput` with JDK StAX. The caller supplies `XmlMarkupFieldMapping` paths and target names through `XmlMarkupExtractionConfig.defaults(mappings)`. A root-anchored path can select direct text, CDATA, or an entire subtree. Matching mappings may write one text event to several target fields, while overlapping mappings to the **same** field do not duplicate that event. Configured whitespace policy joins text at boundaries for search; output is not a byte-preserving XML serialization.

```java
XmlMarkupExtractor extractor = new XmlMarkupExtractor(
        XmlMarkupExtractionConfig.defaults(List.of(
                XmlMarkupFieldMapping.of("root.article.title", "title"),
                XmlMarkupFieldMapping.of("root.article.body", "body"))));
ExtractedMarkupDocument result = extractor.extract(new MarkupExtractionInput(
        "xml-fixture",
        "<root><article><title>Hello</title>"
        + "<body><![CDATA[Body text]]></body>"
        + "<ignored>drop</ignored></article></root>"));

for (ExtractedMarkupValue value : result.values()) {
    System.out.println(value.fieldName() + ": " + value.text());
}
```

With these mappings the deterministic output values are `title: Hello` and `body: Body text`; there is no `ignored` field. `XmlMarkupExtractorTest` checks this exact field selection. A separate test maps `root.tag1.subtag.**` and `root.tag2.**` into separate fields and `root.**` into `all_text`, confirming that subtree aggregation and overlapping target fields are deliberate configuration choices. Namespace prefixes are ignored under the default policy, but this is **not** namespace URI-aware XPath evaluation.

| XML input | Verified result | Safe caller behavior |
| --- | --- | --- |
| Well-formed mapped text and CDATA | One immutable value per target field, with matching text in configured order. | Apply a declared analyzer and index projection; test the resulting query separately. |
| `<root><a></root>` | `XmlMarkupExtractionException` with `MALFORMED_INPUT`; no partial document returned. | Reject or correct the source. |
| DTD plus an external entity reference | `XmlMarkupExtractionException` with `UNSUPPORTED_CONSTRUCT`; no entity contents emitted. | Keep external resolution disabled; do not retry with a permissive parser in the same ingest flow. |
| Input exceeding depth, field length, or byte budget | Bounded exception under the configured `MarkupResourceLimits`. | Diagnose the specific budget and source; do not globally remove limits to accept one file. |

The XML extractor disables DTDs and external entities and installs a rejecting resolver. It does not implement DOM, XPath, schema validation, XInclude, attribute extraction, or degraded malformed-XML recovery. The current backend raw-source format matrix does not claim a generic XML upload route merely because this library component exists. The synthetic XML bridge above verifies one library extraction, index publication, reopen, and query; an integrator still has to validate its own field mappings, analyzer, and source admission policy.

## Resources, diagnostics, and evidence units

Both extractors use `MarkupResourceLimits` and immutable results with bounded diagnostics. HTML's parser creates a token stream and parse structures, so its peak memory can exceed the raw input size plus returned fields; the configured input, nesting, construct, field, and diagnostic limits all matter. XML's StAX input is streamed from a caller-owned decoded string, but output aggregation still retains the extracted field characters and path state. Let \(C\) be decoded characters, \(E\) emitted characters, \(X\) text events, \(M\) configured XML mappings, \(H\) the maximum path segments compared by one mapping, and \(W\) the total character comparisons inside literal segment-name equality. Reading and emitting have unavoidable lower work \(\Omega(C+E)\). The current mapping loop checks up to \(M\) patterns per text event; its structural checks cost \(O(XMH)\), with \(W\) additional comparison work. A pattern has at most 64 segments, but treating \(H\) as a variable makes the dependency visible. This does **not** claim a universal linear upper bound for malformed HTML, a particular JDK StAX provider, or charset retries. Measure parser CPU, peak heap, emitted characters, diagnostics, and concurrent source count for the chosen profile.

Keep three statuses distinct in operational records: extraction completed or rejected; analyzer/index mutation accepted or rejected; query visible after publication and reopen. A recovered HTML field can be useful while still being incomplete evidence. A failed XML parse cannot be converted into a success by observing that the source contained some visible words before the error.

**Implementation trail:** `HtmlMarkupExtractor`, `HtmlMarkupExtractionConfig`, `HtmlMarkupExtractorTest`, `XmlMarkupExtractor`, `XmlMarkupExtractionConfig`, `XmlMarkupExtractorTest`, `MarkupResourceLimits`, `DocumentSourceStreamingWriter`. The field and rejection cases above come from current tests; the displayed Java fragments are library-level entry patterns, not captured server-upload transcripts.
