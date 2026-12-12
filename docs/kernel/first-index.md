# Build, reopen, and query a persistent index

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Tutorial</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Run the supported example

You will index three documents, close the kernel, then reopen the same index and search for `quick`. In the output, look for `reopen-generation=1`, `exact-hits=1`, and the logical document key `example-doc-001`.

Use JDK 25 and the repository’s Gradle wrapper. Choose an unused directory beneath `build/` and run from the repository root:

```console
$ ./gradlew -q :guidance-examples:run --args='index-keyed-exact --index build/docs-example-index'
index-keyed-exact: example-id=GE-INDEX-KEYED-EXACT-001
index-keyed-exact: phase=first-open
index-keyed-exact: first-open-generation=1
index-keyed-exact: first-open-added-documents=3
index-keyed-exact: first-open-deleted-documents=0
index-keyed-exact: phase=reopen-open
index-keyed-exact: reopen-generation=1
index-keyed-exact: query-term=quick
index-keyed-exact: exact-hits=1
index-keyed-exact: result-count=1
index-keyed-exact-hit[0]: score=0.5183996445467056, key=example-doc-001, metadata-format=1, metadata=source=guidance-examples
```

*Observed transcript:* the command ran against the fixed fixture and exited with status `0`. A pre-existing target with unrelated state is unsuitable; use a new disposable path for the first run. The score is a fixture observation, not an API guarantee for other corpora or scoring profiles.

The command deliberately uses a deterministic three-document fixture. It opens a persistent resident kernel, applies keyed mutations, closes it, opens a fresh instance, and searches for `quick`. The second `generation=1` shows that the published manifest was reopened, rather than relying on the original process's heap state. The logical `DocumentKey` appears in the result; internal barrel IDs and local document IDs are not application identities.

## What the fixture actually indexes

The compiled command delegates construction to `KeyedExactExampleDocuments` and configuration to `PersistentExampleSupport`. The table gives the **source text before analysis**. The first row is the only one with the exact canonical term `quick` under this fixture's analyzer.

| External ID | Logical document key | UTF-8 `body` input |
| --- | --- | --- |
| `fixture-doc-001` | `example-doc-001` | `The quick brown fox jumps over the lazy dog.` |
| `fixture-doc-002` | `example-doc-002` | `Deterministic keyed indexing example for reusable guidance flows.` |
| `fixture-doc-003` | `example-doc-003` | `The exact term lookup uses deterministic term hashes and reopen verification.` |

Each input also carries opaque UTF-8 result metadata `source=guidance-examples`. `DocumentInput` requires a nonblank external ID, at least one field, and a document key or metadata. Here it carries **both**. The external ID, logical key, and result metadata serve distinct contracts: the `body` supplies indexed text, the key identifies a document for key-aware workflows, and metadata is returned with hits. None of these values is a barrel-local document ID. The key's hash is computed from its policy ID and normalized key bytes; the search term hash is computed separately from the field's analyzer ID and normalized term bytes.

| Configuration decision | Exact fixture setting | Why it matters on reopen |
| --- | --- | --- |
| Field | `body`, stable numeric field ID `2`; group `_text` | The query constructs a `FieldTermKey` for ID `2`; a same-named field with another ID would probe a different posting directory key. |
| Capabilities | `EXACT_TERM_SEARCH`, `FULL_TEXT_SEARCH` | This fixture proves exact matching. It does not create a positional or prefix-search acceptance test. |
| Analyzer | `guidance-examples-analyzer-v1`, plain-text tokenizer, no filters | The descriptor determines an `AnalyzerId`; the same identity and canonical bytes must be used for indexed and queried terms. |
| Term hash | `Fnv1aTermHashFunction` | The deterministic fixture hash is noncryptographic; the persistent compatibility descriptor must match on reopen. |
| Projection | One `FieldProjection` for `body`, `AcceptAllTokenAdmissionPolicy`, `IdentityVariantProducer` | The indexed field and analyzer binding remain explicit rather than inferred from the query string. |
| Capacity | `ResidentBarrelConfig(16, 1024, 64)` | These are example-sized resource settings, not recommended production sizing. |
| Persistent metadata | Derived from schema, hash descriptor, projection ID, ingest profile, and capacity | A changed runtime configuration can be rejected as incompatible with the active manifest. |

`ResidentPersistentOpenOptions.defaults(...)` in the fixture does **not** enable key-based delete or add-or-update resolution. The key is still attached to indexed documents and materialized hits. Use the separate [document-key lifecycle](document-key-lifecycle.md) example to exercise a configured resolver and key mutation methods. This distinction prevents a common integration mistake: merely attaching `DocumentKey` to an input does not configure a resolver policy.

## Map the example to library contracts

The Java implementation is in `guidance-examples`' `IndexKeyedExactCommand`, with the setup and lifecycle in `PersistentExampleSupport`. The supported public surface includes `DocumentInput`, `DocumentMutation`, `DocumentKey`, schema/analyzer descriptors, resident-kernel opening, reader snapshots, and query APIs. Copy the example with its declared module dependencies and tests before replacing its fixture with application data. Do not copy internal persistence or posting classes into an application: their byte layouts and ownership rules are not stable public APIs.

```mermaid
sequenceDiagram
    participant App as Java application
    participant Kernel as Resident kernel
    participant Disk as Versioned index files
    App->>Kernel: open persistent index
    App->>Kernel: apply keyed document mutations
    Kernel->>Disk: write immutable barrel evidence
    Kernel->>Disk: publish CURRENT → manifest generation 1 before return
    App->>Kernel: commit() reports generation 1
    App->>Kernel: close
    App->>Kernel: reopen in a fresh instance
    Kernel->>Disk: load current manifest
    App->>Kernel: exact search "quick"
    Kernel-->>App: one keyed hit
```

*Figure 1 — The tutorial lifecycle.* The effective `applyMutations` batch publishes synchronously. In this facade, `commit()` reports the already active generation; it does not flush pending data. The disk publication boundary separates the two Java instances. The diagram omits validation, lock, force, and failure paths. A reader pins one manifest generation for its query lifetime; later maintenance may publish another without changing the old reader's view.

## Follow the call boundary

1. `Files.createDirectories(indexPath)` prepares the example-owned root. `ResidentTankerKernel.openPersistent(indexPath, options)` creates generation `0` in an empty root or validates the generation named by `CURRENT` in an existing one. A nonempty root without a valid `CURRENT` is an error, not a request to reconstruct the index.
2. `KeyedExactExampleDocuments.mutations()` creates three `AddDocument` values. `applyMutations(mutations)` returns an `IndexingResult` with three added and zero deleted documents **after** the effective persistent batch publishes and reopens its target generation for validation. A no-op batch would not increment the generation.
3. `commit()` reads the current generation, here `1`. It does not write `CURRENT` or make a prior write durable. Closing the first kernel in a try-with-resources block does not publish additional data.
4. A new `openPersistent` call uses the *same* options and reads the manifest named by `CURRENT`. The query forms an `ExactTermQuery` from `FieldTermKey.of(2, hash(analyzerId, UTF8("quick")))` and wraps it in `SearchRequest(..., 10)`. The example then calls `search(request)`; that convenience path obtains a snapshot for the request.
5. The returned `SearchResult.hits()` contains one hit. Its score is profile-specific. Its key and metadata are materialized from indexed evidence; they do not prove that the source text itself was stored for retrieval. The separate `totalHits()` value has an explicit `totalHitRelation()`; an application must inspect that relation before calling a count exact.

An application that constructs its own `ReaderSnapshot` should keep it for the intended read transaction and close it when finished. The example uses the request-level search method and therefore does not expose a snapshot variable. See [query lifecycle](query-and-lifecycle.md) for snapshot pinning and [persistent generations](persistence.md) for failure timing.

### A second probe and its expected limit

With a **new** disposable root, replace the fixture query term in the Java example with `nonexistent` and run the same compiled command. An exact lookup can return zero hits without a global term lexicon, because it computes the field-term hash and probes numeric directories. This is a suggested source edit and expected semantic outcome, **not** an observed transcript from the current checkout. Keep the fixture schema, analyzer, and hash descriptor unchanged while making that experiment; changing them at the same time obscures whether a miss is due to the query or persistent compatibility.

## Next experiments

Continue with the [complete resident lifecycle](resident-lifecycle-example.md) for a downloadable Java program that applies query-selected update and delete, pins a reader, reopens the root, and interprets fsck. Run `./gradlew -q :guidance-examples:run --args='catalog'` to discover the other executable examples. [Document-key lifecycle](document-key-lifecycle.md) exercises key-addressed delete and update, `search-phrase` and `search-proximity` exercise positional queries on suitable fields, and `cleanup-dry-run` reports reclaimable storage without deleting it. Each command requires an appropriate fresh example index path. Use [dynamization](dynamization.md) for the cost and snapshot model and [posting layout](posting-layout.md) for the storage anatomy.

## Errors and ownership

A missing `--index` is a usage failure: the launcher prints its usage line and returns a failing command result. An incompatible or corrupt persistent index must fail rather than be silently rebuilt. A persistent mutation failure **after** `CURRENT` replacement can leave the attempted generation durable while the original instance fails closed; reopen in a new instance and validate the generation named by `CURRENT` before deciding how to retry. Close kernels and reader snapshots according to their public API contracts; keep a pinned reader alive only for the work that needs its generation. Do not delete files underneath an open kernel or use file names as a cleanup policy. `guidance-examples` is a teaching harness, not a workload generator or production benchmark.

**Source and test trail:** `IndexKeyedExactCommand`, `KeyedExactExampleDocuments`, `PersistentExampleSupport.indexAndClose/reopenAndSearch`, `ResidentTankerKernel.openPersistent/applyMutations/commit/search`, and the guidance example tests. The command above is the reproducible procedure; the explanatory call trace is specific to this checkout's resident facade.
