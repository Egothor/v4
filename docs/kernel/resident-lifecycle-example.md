# A complete resident-kernel lifecycle

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Tutorial</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

The [first-index tutorial](first-index.md) introduces creation and exact lookup. This walkthrough continues through **ordered mutation, snapshot ownership, an ineffective repeat operation, and independent reopen**. Its [complete Java source](examples/ResidentLifecycleExample.java) imports only exported API, ingest, and resident packages. The fixture is deliberately small; its capacities, analyzer, and metadata are teaching choices rather than a recommended deployment profile.

## Run the complete Java program

Use JDK 25 and a Unix-like shell. From the repository root, run the [companion build script](examples/run-lifecycle.sh) with a **new** root under `build/`. The script compiles the public modules and the [downloadable Java example](examples/ResidentLifecycleExample.java) before executing it:

```bash
sh docs/kernel/examples/run-lifecycle.sh \
  build/docs-kernel-lifecycle-manual-1
```

The run produced:

```text
seed: generation=1 added=2
update: pinned=1 active=2 added=1 deleted=1
delete: generation=3 deleted=1 repeated=0
reopen: generation=3 oak-hits=1
fsck: status=OK errors=0 warnings=0
```

*Observed transcript, exit status `0`.* The script's repository-local compiled class directories are an example verification classpath, **not** published dependency coordinates. Use a fresh root on every run: the Java example rejects an existing path, including an empty one, to avoid changing unrelated state. On Windows, invoke the Java source with an equivalent classpath and the platform's classpath separator. The program itself reads no corpus files and makes no network calls.

## Construct one coherent configuration

The example's `openOptions()` method supplies the following independently chosen inputs before any storage is opened:

![Five configuration inputs converge in persistent open options, which open the index root.](assets/images/resident-lifecycle-config.svg)

*Figure 1 — Profile dependencies for this example.* The analyzer ID used by `FieldProjection` is the same ID recorded for the schema's `body` field and supplied to exact-query hashing. The explicit hash and projection tokens identify stable *semantics* for compatibility checking; the factory cannot discover what an arbitrary caller-supplied projection or hash implementation means. The graph omits optional key resolution, prefix lexicons, positional evidence, skip directories, custom resource limits, and codec profiles because this fixture does not enable them.

- **Indexed field:** UTF-8 `body`, numeric field ID `2`, group `_text`. Only projected `body` bytes contribute postings; `FieldTermKey` uses field ID `2`.
- **Analyzer:** plain-text descriptor `docs-resident-lifecycle-v1` with no filters and an identity lexical variant. The ASCII fixture tokens retain their bytes. The stable `AnalyzerId` does not turn the baseline byte tokenizer into a general language analyzer.
- **Capabilities:** `EXACT_TERM_SEARCH` and `FULL_TEXT_SEARCH`. The program probes exact terms and makes no prefix or phrase capability claim.
- **Term hash:** `Fnv1aTermHashFunction` with stable descriptor tokens. Indexing and querying use the same function and analyzer ID; this is a deterministic, noncryptographic fixture choice.
- **Capacity and ingest:** `ResidentBarrelConfig(16, 1024, 64)` and `IngestProfile.defaultProfile()`. These small bounds serve the fixture, not throughput or capacity planning.
- **Persistent options:** `ResidentPersistentOpenOptions.derivedDefaults(...)` derives bounded compatibility metadata and leaves document-key resolution disabled. Default resource limits and G5 profiles apply.

The call to `derivedDefaults` includes four explicit compatibility values: a term-hash function ID, its nonnegative version, a configuration fingerprint, and a field-projection fingerprint. The strings are compatibility promises by the application, not class names, file paths, timestamps, or cryptographic integrity proofs. Reusing the same strings after changing tokenization, hash behavior, or projection semantics would defeat the intended semantic check. Conversely, changing them without a planned rebuild can cause a valid existing root to reject reopen. See [compatibility and upgrade](compatibility-and-upgrade.md) for the migration decision.

The sample uses metadata-only `DocumentInput` values. Their `source=docs-lifecycle-example` metadata is returned only as opaque result materialization data; it is **not** a `DocumentKey`, a stored source field, an authorization label, or a mutation selector. Key-based mutations require a separate resolver profile and are covered by [document-key lifecycle](document-key-lifecycle.md).

## Follow each published generation

The input set has exactly two documents. The `cedar` term occurs only in `doc-cedar`; `oak` occurs only in `doc-oak`. Replacement changes the first document's indexed text to `maple bright`, and the final delete selects `maple`.

- **Generation 0 — open:** `openPersistent(root, options)` initializes the new root. No documents are visible.
- **Generation 1 — seed:** one ordered `applyMutations(List.of(AddDocument, AddDocument))` returns `added=2` and `deleted=0`. Exact probes return `cedar=1` and `oak=1`.
- **Generation 2 — pin and replace:** `acquireReaderSnapshot()` pins generation `1`. Then `UpdateDocument(exactQuery("cedar"), replacement)` returns `added=1` and `deleted=1`. Fresh `kernel.search(...)` calls see `cedar=0`, `maple=1`, and `oak=1` while the handle remains pinned to generation `1`.
- **Generation 3 — delete:** after the handle closes, `deleteByQuery(exactQuery("maple"))` returns `1`; fresh probes see `maple=0` and `oak=1`. Repeating the delete returns `0`, and `commit()` still reports generation `3`.
- **Reopen generation 3:** a **new** `openPersistent` with the same options selects the generation named by `CURRENT`. Exact probes return `cedar=0`, `maple=0`, and `oak=1`.

![Generation timeline with a generation-one reader pin held through generation two and released before generation three.](assets/images/resident-lifecycle-generations.svg)

*Figure 2 — Observable generation transitions in the executed fixture.* Each effective mutation publishes before returning. `commit()` in this facade merely reports the current generation; it does not flush a deferred batch. The pinned handle retains its generation-`1` manifest while the replacement publishes generation `2`; the handle closes **before** the subsequent delete publishes generation `3`. The program does **not** pass that handle into `kernel.search(request)`; the convenience search method acquires its own current snapshot, so its probes after replacement see generation `2`. Closing the handle releases its pin. The diagram does not imply that a stale snapshot authorizes a write or that old generation files can be removed while still needed by a reader.

An `UpdateDocument` here is a **query-selected** replacement. The exact selector happens to match one live fixture document; the API does not infer a unique logical key from its external ID or metadata. In a real corpus, the same term could select multiple live documents. Use a verified `DocumentKey` with an enabled resolver profile when the task is key-addressed replacement. The update is delete plus add and never mutates the old posting bytes in place. The number of active barrels and on-disk bytes can grow even when the visible document count returns to two; reclamation is separate maintenance.

## Interpret reopen and validation without overclaiming

The example closes the writer before reopening and uses the same schema, analyzer, projection, hash descriptors, ingest profile, and capacity. A successful reopen and `oak` hit demonstrate that the selected generation can be loaded and searched in this local run. They do not prove power-loss durability on an arbitrary filesystem, source-text retrieval, or product-layer access control. The kernel does not apply Bell–LaPadula or Biba decisions to this fixture.

After the second kernel closes, `ResidentTankerKernel.fsckPersistent(root, 16)` produces a **read-only aggregate**. The observed run reported `status=OK` with zero errors and warnings. The three active barrels use authoritative sorted term metadata for exact lookup. The program does not request the optional full-hash `.gdbftk` accelerator, whose confirmed absence is informational. The public result provides aggregate counts and leaves query behavior to separate verification. The [validation chapter](validation-and-assurance.md) describes the checked layers and how to interpret failures. The `findingLimit=16` parameter bounds retained internal findings while the check still evaluates the whole active state.

| Failure or variation | Meaning and safe response |
| --- | --- |
| The path exists before running | The example refuses to touch it. Choose a new disposable path; never use `destroyPersistent` to make an uncertain operational root look fresh. |
| Reopen rejects an incompatible profile | Do not change only the supplied descriptor string to bypass the check. Compare actual schema/analyzer/hash/projection semantics and plan a rebuild or controlled cutover. |
| `applyMutations` or delete throws after a publication attempt | A post-`CURRENT` failure can mean the new generation is already selected. Close the failed instance, reopen in a new one, and inspect its generation and representative queries before replaying a business mutation. |
| Search returns zero unexpectedly | Check field ID, analyzer ID, normalized term bytes, hash function, live state, and query diagnostics. A missing hit is not proof that the source document was never submitted. |
| Fsck reports `ERROR` | Preserve evidence, stop writes, and restore a coherent verified copy or rebuild from authoritative sources. A `WARNING` needs its own review; neither result repairs files. |

For sizing, let \(B\) be active barrels, \(P_q\) the postings visited for a query, \(S_{\mathrm{new}}\) the bytes encoded for the mutation's new barrel **if any** and its new generation-owned state, and \(M\) the new manifest bytes. Exact search must account for barrel fan-out and the postings actually decoded; it is not a constant-time whole-index operation merely because each dictionary probe uses a numeric key. An effective mutation must perform at least \(\Omega(S_{\mathrm{new}}+M)\) output work before considering validation, checksums, and any configured dynamization. A no-op delete avoids that publication work. The exact CPU, heap peak, and I/O counts depend on the layout, barrel population, storage profile, and optional maintenance policy; see [indexing costs](indexing-and-mutations.md), [query evaluation](boolean-query-evaluation.md), and [persistent publication](persistence.md) for their explicit models.

**Evidence trail:** the [compiled Java source](examples/ResidentLifecycleExample.java), `ResidentPersistentOpenOptions.derivedDefaults`, `ResidentTankerKernel` mutation/search/snapshot/reopen methods, `ReaderSnapshot`, and `ResidentPersistentOperatorDiagnostics.fsckFieldTermFullHash`. The recorded output is from the command above against a fresh local root; no production Java source or JUnit test was changed for this chapter.
