# Embed the Java kernel

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

The reusable kernel is a Java library, not a required server. Start with the executable `guidance-examples` application and its `IndexKeyedExactCommand` implementation. It constructs a schema and analyzer configuration, opens a persistent resident kernel, applies keyed mutations, closes it, reopens it, and executes an exact query. The [complete resident lifecycle](resident-lifecycle-example.md) provides a second compiled public-API example covering query-selected replacement, snapshot pinning, a no-op delete, reopen, and read-only fsck. Use these lifecycle patterns with a deliberate field schema and corpus. Maven publication coordinates are not asserted here because this checkout's examples use project modules and a Gradle wrapper.

## Modules and responsibilities

| Module | Public responsibility |
| --- | --- |
| `kernel-api` | Immutable value contracts: schema, documents, keys, query requests/results, scoring, term identity, storage and SPI interfaces. |
| `kernel-analysis-*` and `kernel-ingest` | Analyzer configuration, token evidence, and ingestion contracts. |
| `kernel-resident` | Resident implementation and persistent kernel facade, including diagnostics and maintenance entry points. |
| `kernel-query-parser` | Query-string parsing and diagnostics under the supported grammar. |
| `kernel-query-execution` | Bound query execution and scoring integration. |

The exported API is the compatibility surface. The Java module descriptors export `org.egothor.kernel.api.*`, the resident facade package, and selected analyzer, ingest, parser, and executor packages. Classes under `internal` or versioned persistence packages are implementation evidence, not application extension points. An exported type can describe a capability without making every facade implement it: check the implementation's method contract. Public `FieldTermKey` is a numeric pair of field ID and deterministic term hash. `DocumentKey` is an application-level logical key. An optional logical `globalId` is not a physical map from key to barrel and local ID. For the actual key resolver profile, `.gdbdk` byte layout, publication semantics, costs, and an executed lifecycle example, see [document keys and atomic replacement](document-key-lifecycle.md).

## The smallest complete dependency graph

```mermaid
flowchart TB
    C[Schema and analyzer; projection and hash; ingest and capacity; compatibility metadata]
    C --> O[ResidentPersistentOpenOptions]
    O --> K[ResidentTankerKernel.openPersistent]
    K --> M[Apply DocumentInput mutations]
    M --> G[Published manifest generation]
    G --> Q[SearchRequest built with compatible field and term identity]
    Q --> R[SearchResult and diagnostics]
```

*Figure 1 — Configuration, publication, and query sequence for the resident persistent facade.* The schema and projection must agree on field IDs and analyzer identity. The query request must use compatible field and term identity; it is constructed by the caller, not emitted by the manifest. The figure omits optional resolver, codec, planner, and scoring profiles; those are configuration decisions, not values to discover in a query hot loop. The diagram does not imply a public constructor for an internal barrel or a mutable persistent file layout.

| Public boundary | Construct or invoke | Observable contract for this facade |
| --- | --- | --- |
| Schema | `FieldDefinition`, `FieldId`, `FieldCapability`, `SchemaSnapshot` | Stable field identity and analyzer binding. A positional query needs positional evidence; enum presence alone does not provide a resident executor. |
| Analysis and projection | `AnalyzerProfileDescriptor`, `FieldProjection`, `StaticFieldProjectionPlan`, `TermHashFunction` | Index and query must agree on normalized bytes, analyzer identity, and hash function. Their descriptors form persistent compatibility evidence. |
| Input | `DocumentInput.withDocumentKeyAndMetadata(...)` or another validated factory | Requires a nonblank external ID, at least one field, and a document key or metadata. Input fields are copied into an immutable list; raw source text is not automatically a retrievable stored field. |
| Mutation | `AddDocument`, `DeleteByQuery`, `UpdateDocument` through `applyMutations(List)` | Caller order is preserved. An effective persistent batch publishes synchronously before return; no-op batches publish nothing. Delete/update selectors on this facade currently accept exact-term query roots. |
| Open | `ResidentTankerKernel.openPersistent(Path, ResidentPersistentOpenOptions)` | Empty root initializes generation `0`; existing root follows only `CURRENT`, validates referenced files, and rejects incompatible metadata or malformed active state. The caller owns the root and kernel lifetime. |
| Read | `acquireReaderSnapshot()`, `search(SearchRequest)`, supported query-string methods | A request pins a manifest generation and checks `liveDocs`; an explicitly acquired snapshot must be released. Direct `search(request)` handles its own snapshot. |
| Results | `SearchResult.hits()`, `totalHits()`, `totalHitRelation()`, `diagnostics()` | Hit list is immutable and detached from cursors. The total count's precision is indicated by its relation; `UNKNOWN` means its number is only a lower bound. |
| Generation | `commit()`, `activeManifest()` | `commit()` reports the current generation. It performs no flush or publication. The active manifest exposes the generation observed by this instance. |

For a version-accurate construction example, read the compiled `PersistentExampleSupport` and `KeyedExactExampleDocuments` classes in `guidance-examples`, then run [the first persistent-index tutorial](first-index.md). That example's setup is deliberately explicit: `body` is field ID 2, the analyzer descriptor is stable, the projection binds the same analyzer ID, and compatibility metadata is derived with the same hash and capacity profile. A copy that changes only the visible field name or only the query hasher can fail to reopen or silently miss terms; change an index profile as one deliberate compatibility migration.

## Lifecycle in order

1. Define field IDs, capabilities (for example positions when phrase queries are needed), analyzer identity, and scoring statistics profile. Persisted analyzer identity must be compatible on reopen; changing token normalization can change term hashes and query behavior.
2. Create or open a persistent `ResidentTankerKernel` using its public factory and a dedicated storage root. Call `open` with the configuration required by that factory. Treat a version mismatch or checksum error as a failure, not a request to recreate files.
3. Submit `DocumentMutation` batches via `applyMutations` or the supported key-based methods. In this persistent resident facade, an **effective** `applyMutations` call returns only after `CURRENT` publication and validation of the new generation. An empty or ineffective batch returns zero counts without publication. `commit()` then reports the current generation; it is not a deferred durability step. A configured lifecycle dynamization policy can publish a further maintenance generation after the primary mutation, so a caller should observe the returned/current generation rather than assume exactly one increment in every configured profile. The [first example](first-index.md) demonstrates the default fixture's one-generation publication and reopen.
4. Acquire `ReaderSnapshot` when an operation needs an explicitly shared consistent generation, issue a `SearchRequest` or supported query-string request, and close/release snapshots promptly. The direct `search(SearchRequest)` method acquires and releases its own snapshot. `SearchResult` owns an immutable hit list and no cursor, file handle, or snapshot resource; its result values can be read after the method returns.
5. Apply delete by query or `DocumentKey` through public methods. A replacement is delete plus add; there is no in-place posting update. Every query uses live-document filtering. Close the kernel before disposing of the owning directory.
6. Use `diagnostics`, `fsckPersistent`, and `cleanupPersistentStorage` only according to their documented ownership and maintenance contracts. `destroyPersistent` is destructive and must never be used as recovery for an unknown format.

The facade accepts exact and structured requests and exposes query-string paths with bounded windows. It also exposes a prefix path whose completeness can be constrained by a hard expansion limit. Inspect query status and diagnostics; do not silently present partial prefix expansion as a complete result. Phrase and proximity require a positional field and authoritative positional records. The query API does not promise that arbitrary wildcard, fuzzy, regex, or range syntax is supported by every facade method merely because a value type exists in `kernel-api`. For exact query construction and its cost model, use [term identity](term-identity.md); for parser precedence and recovery, use [query-string syntax](query-language.md); for supported shapes, window limits, result precision, and failure handling, use [search API contracts](search-api-contracts.md).

### Publication and read ownership as a state machine

```mermaid
stateDiagram-v2
    [*] --> Open: openPersistent validates CURRENT
    Open --> Publishing: effective applyMutations
    Publishing --> Open: CURRENT replaced; reopen validated; heap state swapped
    Publishing --> FailedClosed: post-CURRENT failure / uncertain heap state
    Open --> Open: commit reports current generation
    Open --> Open: search pins and releases a snapshot
    Open --> Closed: close
    FailedClosed --> Closed: close instance
    Closed --> [*]
```

*Figure 2 — Caller-visible resident-facade states.* The publication path is synchronous. A failure before `CURRENT` replacement leaves the old visible generation; a failure after replacement may already be durable and can make the original instance fail closed. Opening a **new** instance validates the generation named by `CURRENT`; it never selects an older manifest as an automatic fallback. Reader snapshots already acquired for a previous generation remain governed by their own lifetime and safe resource reclamation.

## Resource and thread ownership

A reader snapshot pins one manifest generation and may keep barrel resources alive. Release it at the end of a request or batch. Published barrels remain immutable while pinned. Writer mutations and manifest publication follow the kernel's writer coordination rules; do not assume two independent writers can mutate the same storage root safely. File cleanup is maintenance after publication and reader safety, not a logical commit. This resident persistent open path is primarily heap-resident and does not use mmap; filesystem deletion behavior still differs by platform. Do not edit barrel or manifest files while the kernel is open.

The public scoring path uses batches and a scalar fallback. It must not allocate an object for every hit to call a plugin or strategy. The [SPI control-plane guide](spi-control-plane.md) demonstrates provider resolution and explicit injection of a resolved term-hash function into the current resident facade. Other exported SPI provider contracts are not evidence that the resident G5 writer, reader, scorer, or storage path accepts arbitrary external implementations. For any component that produces persistent evidence, verify compatibility, malformed input, and reopen before relying on it; an unsupported format must fail closed rather than be guessed from a provider class name.

## Error handling and verification

Treat invalid user input, unsupported query features, resource limits, and corrupt persistent evidence as different classes of failure. `openPersistent` can throw `ResidentPersistentOpenException` for malformed or incompatible active state and `IOException` for other filesystem failures. `applyMutations` can throw `UnsupportedQueryException` for an unsupported selector or `ManifestCommitException` for persistent publication problems, including stale writer and resource-bound failures. A post-`CURRENT` publication exception is **not** proof that nothing changed; close the failed instance, reopen the root in a new one, and inspect its validated generation before replaying a business mutation. Do not catch a malformed-file exception and continue with an apparently valid partial index.

For a minimal acceptance test, run the [observed tutorial](first-index.md) in a new directory, confirm its published generation and keyed hit, close, reopen in a new process, and rerun the query. Add application tests for repeated key updates, deletion visibility, analyzer change, empty fields, and a damaged **copy** of the index. Do not damage the only copy of operational state.

**Evidence trail:** `kernel-api` exports, `ResidentTankerKernel` public Javadoc, guidance examples, and persistent reopen/query tests. For exact parameters and exception types, use the generated Javadoc for the commit being embedded; this chapter is a lifecycle map, not a substitute for method contracts.
