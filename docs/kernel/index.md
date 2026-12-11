# Part 1 — Search Kernel Library

<div class="eg-page-meta" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Part overview</span>
</div>

The kernel's chapters are organized by the **question being answered**. Theory explains why the index is built from immutable barrels and deterministic identities. Indexing explains how documents enter and leave visible state. Storage describes the bytes and navigation structures. Search follows a query through a pinned generation. Persistence and assurance explain publication, recovery, measurement, and validation. These are different views of the same implementation, not separate engine modes.

Bell–LaPadula and Biba authorization are product-layer responsibilities. An application embedding the kernel must provide its own access-control boundary; the kernel's `liveDocs` predicate is document visibility within an index, not an authorization decision.

## Find the right entry point

- **Create and reopen an index.** Run the [first persistent-index tutorial](first-index.md), continue with the [complete resident lifecycle](resident-lifecycle-example.md), then use the [public API guide](public-api.md), [SPI injection guide](spi-control-plane.md), and [persistent-generation reference](persistence.md).
- **Understand terms, documents, and updates.** Start with [term identity](term-identity.md), continue through [ordered mutations](indexing-and-mutations.md), then read [document-key lifecycle](document-key-lifecycle.md).
- **Inspect stored postings and codec choices.** Read [posting pages](posting-layout.md), the [persistent postings byte map (G5)](g5-file-format.md), [positional evidence](position-evidence.md), and the [position-mode planner](g5-position-mode-planner.md).
- **Trace a search or ranking result.** Follow the [query lifecycle](query-and-lifecycle.md), then [Boolean evaluation](boolean-query-evaluation.md), [phrase and proximity execution](phrase-and-proximity-execution.md), [query-string syntax](query-language.md), [search API contracts and failures](search-api-contracts.md), [prefix enumeration](prefix-enumeration.md), and [scoring](scoring-and-cost.md).
- **Understand index reorganization.** Begin with the [dynamization model](dynamization.md), then the [implemented strategies](dynamization-strategies.md) and [generation publication](persistence.md).
- **Operate and assess an index.** Use [persistence and recovery](persistence.md), [compatibility and upgrade](compatibility-and-upgrade.md), [validation](validation-and-assurance.md), and [configuration comparisons and capacity](performance-methodology.md).

## The model shared by all chapters

```mermaid
flowchart TB
    S[Source fields] --> I[Indexing: analyze, hash, assemble]
    I --> B[Immutable barrel: postings and evidence]
    B --> G[Manifest generation: active barrels and liveDocs]
    G --> Q[Search: snapshot, fan-out, verify, rank]
```

*Figure 1 — The kernel's main data path.* Indexing produces immutable barrel evidence; publication selects a generation; search pins that generation. Maintenance follows a separate path from an existing generation through barrel rewrite to a **new** generation. Cleanup of obsolete files happens after publication and is not the logical commit. The figure omits optional sidecars, query parsing, and application authorization; the chapters below give their exact boundaries.

### Start with the library

The [first-index tutorial](first-index.md) introduces creation and exact lookup. The [complete resident lifecycle](resident-lifecycle-example.md) provides downloadable, compiled Java source for update, delete, snapshot pinning, no-op behavior, reopen, and read-only validation. The [public API guide](public-api.md) identifies exported contracts, ownership, snapshot lifetimes, and errors. The [SPI control-plane guide](spi-control-plane.md) demonstrates explicit provider resolution and resident term-hash injection while identifying extension interfaces that are not wired into the current facade. Read these first if you intend to embed the kernel in a Java application.

### Theory and design

The [term-identity chapter](term-identity.md) derives numeric `FieldTermKey` lookup without a mandatory global lexicon. [Dynamization](dynamization.md) explains the cost trade-off between many immutable barrels and rewriting them; [strategy mechanics](dynamization-strategies.md) compares the implemented planner families, triggers, thresholds, and replacement consequences. This route is suitable for studying the design before tuning it.

### Indexing and mutations

[Fields and query capabilities](schema-and-queries.md) defines the schema that makes term evidence meaningful. [Indexing and ordered mutations](indexing-and-mutations.md) follows projection, analysis, barrel assembly, and durable mutation publication. [Document keys and replacement](document-key-lifecycle.md) explains logical identity, delete-by-key/update semantics, and why a key is not a physical barrel address. Use this route to reason about source-to-index behavior and mutation visibility.

### Storage and encodings

[Posting pages](posting-layout.md) explains planner choice and per-page codecs. The [persistent postings byte-level guide](g5-file-format.md) shows file regions, fixed-width directory records, payload lanes, and worked encoded bytes. [Positional evidence](position-evidence.md) maps the record format; the [position-mode planner](g5-position-mode-planner.md) derives the inline/external selection and its two-file cost. [Skip directories](skip-directory.md) explain optional navigation, and [live-document state](live-docs-layout.md) shows how a generation marks deleted documents while immutable postings remain. Use this route when investigating index size, decoding, or corruption.

### Search and ranking

[Query-string syntax](query-language.md) separates parser, binder, and execution. [Search API contracts and failures](search-api-contracts.md) maps supported shapes to the correct public entrance, result-window costs, diagnostics, and rejection handling. [Query lifecycle](query-and-lifecycle.md) follows pinned snapshots, barrel fan-out, `liveDocs`, and detached results. [Boolean evaluation](boolean-query-evaluation.md) gives the implemented AND, OR, mixed-clause and candidate-work algorithms with a worked barrel-local trace. [Phrase and ordered proximity](phrase-and-proximity-execution.md) derives positional predicates, occurrence counts, resource ceilings, and the ranked scoring boundary. [Prefix enumeration](prefix-enumeration.md) explains why enumeration has a different boundary from exact lookup. [Scoring and cost](scoring-and-cost.md) derives the implemented TF-IDF and BM25 term formulas, top-\(k\) work, and the [boundary for future SIMD acceleration](scoring-and-cost.md#simd-readiness-and-java-vector-api-adoption). Use this route when implementing a client or studying retrieval complexity.

### Persistence and assurance

[Persistent generations](persistence.md) maps `CURRENT`, manifests, barrels, live state, publication order, backup, and cleanup. [Compatibility and upgrade](compatibility-and-upgrade.md) separates byte, API, analyzer, and query compatibility and gives a controlled cutover decision. [Configuration comparisons and capacity](performance-methodology.md) provides storage and publication worksheets. [Choose a position-storage profile](measured-positional-queries.md) compares mixed and external-only position storage on the same corpus. [Validation and assurance](validation-and-assurance.md) maps malformed-input rejection, read-only `fsck`, and recovery decisions.

## Mathematical notation

The algorithm chapters define symbols before deriving bounds. For example, let \(B\) be the number of active barrels and \(p_b\) the number of postings in barrel \(b\). The total posting count is

\[
P = \sum_{b=1}^{B} p_b.
\]

Subsequent analyses distinguish execution time \(T\), working memory \(S\), and storage or I/O cost \(I\), with explicit workload and layout assumptions. This example defines notation; it does not assert an implementation-wide complexity bound.
