# From source fields to a published mutation

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## The four ownership boundaries

An application supplies a `DocumentInput`: an external ID, one or more named byte fields, and a document key or opaque result metadata. A `FieldProjectionPlan` maps a source field name to zero or more indexed field routes. Each route declares a target numeric field ID, analyzer identity, admission policy, and lexical-variant producer. `DocumentIngestCompiler` compiles the projected bytes into an immutable `PreparedIngestDocument`; `ResidentBarrelAssembler` then accepts prepared evidence into one mutable, unpublished barrel. `seal()` produces an immutable resident barrel. Persistent publication encodes the new barrel and publishes a manifest generation that references it.

```mermaid
flowchart TB
    I[DocumentInput: named byte fields] --> P[FieldProjectionPlan: zero or more routes]
    P --> C[DocumentIngestCompiler: tokenize, admit, emit variants, hash]
    C --> E[PreparedIngestDocument: primitive occurrence evidence]
    E --> A[ResidentBarrelAssembler: capacity check and localDocId]
    A --> B[Sealed immutable barrel]
    B --> F[Persistent G5 writer: pages and optional evidence]
    F --> M[Manifest and CURRENT publication]
    M --> R[Reader snapshot: postings plus liveDocs]
```

*Figure 1 — Evidence and ownership flow.* The compiler's workspace is reused while compiling a document; the prepared document is an immutable handoff. The assembler owns its copied primitive evidence until sealing. The persistent writer chooses page and codec layouts **after** barrel assembly; the assembler itself does not write G5 files. The diagram omits locks, validation, checksums, and optional planner-triggered reorganization, which are covered by [persistent generations](persistence.md) and [dynamization strategies](dynamization-strategies.md).

### A projected field is an explicit choice

`DocumentIngestCompiler.compile` visits input fields in their supplied order. For each field name, it asks the projection plan for its route count; a field with no route contributes no indexed occurrence. For each route, the compiler reads that field's bytes and begins the target field with its configured boundary gap. It records field-length evidence according to the ingest profile. Thus a source field is not automatically searchable merely because it was present in `DocumentInput`, and two projections of the same source bytes can incur two tokenization passes with different target IDs or analyzer identities.

The baseline `DocumentIngestCompiler` tokenizer treats every byte value **at most `0x20`** as a separator and each maximal run of larger byte values as one candidate token. This is a byte-level contract. It does not claim Unicode word segmentation, language-aware punctuation handling, or document-format extraction. The compiler then calls the route's `TokenAdmissionPolicy`; an admitted token must yield at least one lexical variant. Every emitted variant is hashed with that route's `AnalyzerId` and the configured `TermHashFunction`. The variant producer controls the emitted bytes, kind, evidence weight, and semantics. When canonical term evidence mode is `PREFIX_LAZY_REBUILDABLE`, the compiler also retains canonical bytes for a later local-lexicon path. Richer analyzers and source extractors have their own contracts and must be wired deliberately; the plain byte tokenizer here should not be treated as their substitute.

For the [first-index fixture](first-index.md), `body` is projected to field ID 2 with `AcceptAllTokenAdmissionPolicy` and `IdentityVariantProducer`. The three source documents therefore provide deterministic exact-term evidence for the `quick` probe. This fixture establishes the resident library lifecycle, not a claim about stemming or broad multilingual tokenization.

## Capacity-atomic assembly

`ResidentBarrelConfig(maxDocuments,maxOccurrences,maxUniqueTerms)` bounds a mutable assembler. Before accepting a prepared document, `ResidentBarrelAssembler.tryAdd` checks all three capacities and the new canonical evidence count. It counts only structural keys not already in the assembler when checking the unique-term limit. If any limit would be exceeded, the method returns `WOULD_EXCEED_CAPACITY` **without changing assembler state**. If accepted, the document receives the next dense barrel-local ID, starting at zero, and its occurrence arrays, optional key/metadata, lengths, and canonical evidence are appended. A sealed assembler returns `SEALED` for another add.

| Assembler data | Ownership and reason |
| --- | --- |
| Local document count and key/metadata arrays | Preserve optional result identity by local ID; the local ID has meaning only inside this barrel. |
| Primitive term table | Maps the numeric `(fieldId, hashHigh, hashLow)` key to a temporary assembler ordinal. This ordinal is not persistent global term identity. |
| Parallel occurrence arrays | Carry term ordinal, local document ID, position, position length, variant grouping, weight, and semantics without an object per occurrence. |
| Field-length arrays | Carry local document ID, field ID, and length for the selected statistics profile. |
| Canonical evidence arena | Retains bytes only when the configured evidence mode requests them; exact numeric lookup does not depend on these bytes. |

`seal()` copies the live portions of these arrays to exact-size immutable barrel state. It is an ownership boundary: later mutation of compiler workspace buffers cannot rewrite a published barrel. The G5 encoder subsequently converts the sealed evidence into posting slices, logical pages, codec frames, and optional positional/skip artifacts. See the [G5 byte map](g5-file-format.md) for offsets and the [adaptive posting layout](posting-layout.md) for codec selection; neither physical layout is chosen by `tryAdd`.

### Buffering is a configured physical choice

The direct `ResidentTankerKernel.openPersistent(...)` facade defaults `useAddMutationBuffering` to `false`. Its add-only persistent path therefore builds **one new barrel per added document**, even when a batch contains several documents. The three-document first-index fixture publishes one generation referencing three new barrels. `ResidentTankerKernelBuilder.persistent(...).withAddMutationBuffering(true)` selects the buffered path: `addDocuments` keeps accepting prepared documents into an assembler until capacity would be exceeded, seals that barrel, and retries the rejected document in a fresh assembler. A single document too large for an empty assembler fails rather than being silently truncated.

Buffering changes the number and size of physical barrels and thus later fan-out and dynamization opportunities; it does not change application document keys, exact term identity, or the rule that published barrels are immutable. There is no universal “best” capacity or buffering choice: fixture-sized settings are not production sizing evidence. Compare both modes on a named corpus using active-barrel count, encoded bytes, ingest latency, query fan-out, and memory peak.

## Ordered mutation semantics

`DocumentMutation` is a sealed command family: `AddDocument`, `DeleteByQuery`, and `UpdateDocument`. `applyMutations(List)` preserves caller order in its planner. A later delete can observe a document added earlier in the same batch. An update first deletes documents matched by its selector against the current working barrel set and then adds its replacement in a new barrel. The resident facade currently accepts **exact-term roots** for delete/update selectors; a structured query type existing in `kernel-api` does not make it an accepted mutation selector. Key-based add-or-update and delete use a separately configured resolver; see [document-key lifecycle](document-key-lifecycle.md).

```text
working := copies of the active barrel references and live-state views
for mutation in caller order:
    if AddDocument: compile input; append a newly sealed barrel to working
    if DeleteByQuery: enumerate matching live documents across working barrels;
                      replace affected live-state views
    if UpdateDocument: perform the delete step, then the add step
if working has an effective change: publish one primary generation
otherwise: return zero counts without publication
```

*Algorithm 1 — Logical ordered mutation plan.* This pseudocode describes `buildMutationPlan` and the ordinary primary-publication boundary; the current persistent implementation has specialized add-only and delete-only paths. It does not imply that every delete rewrites immutable posting bytes or that an add reuses an existing barrel. The delete-only persistent path uses its query transaction publication; add-only uses the selected buffered/unbuffered assembly path; mixed ordered batches use the general plan. All effective persistent paths publish synchronously before their mutation method reports success. Configured lifecycle dynamization can perform an additional maintenance publication after the primary mutation, subject to its event rules.

| Batch shape | Current persistent path | Visibility and generation implication |
| --- | --- | --- |
| Empty or no matching delete/update with no replacement | No effective plan | Zero counts; no new generation. |
| Add-only | Direct or configured buffered assembly | New immutable barrel files and generation-owned live state are published; default direct mode gives one barrel per document. |
| Delete-only | Query transaction over active barrels | One primary logical mutation generation when effective; posting bytes remain in immutable barrels and live state changes. |
| Mixed add/delete/update | Ordered mutation plan | Later commands see earlier changes in the working set; one primary generation publishes the final state. |

`IndexingResult` reports added documents, deleted documents, and affected barrels. It does not encode the exact published generation; call `commit()` or inspect the active manifest **after** a successful mutation to report that generation. `commit()` itself performs no flush. A failure after `CURRENT` replacement can leave a new generation durable while the original instance fails closed; reopen in a fresh instance before deciding whether a business operation needs replay. The [persistence chapter](persistence.md) gives the failure-point table.

## Work and space model

Let \(F\) be the count of **all** input field instances, including fields with no projection; \(R\) the count of applied projection routes; \(M\) the sum of input byte lengths **over those routes**; \(V\) the sum of emitted variant-byte lengths; \(E\) the number of retained occurrence records; \(U\) the number of distinct structural field-term keys in the assembled barrels; \(D\) the number of accepted documents; \(L\) the number of field-length records; and \(A\) the retained canonical-evidence bytes. One source field routed twice contributes twice to \(M\). Let \(C_p\) be the total projection-lookup work, \(C_a\) the work of admission and variant producers beyond scanning and hashing, \(C_h\) the total term-table probe work, \(C_e\) the canonical-evidence preflight, lookup, collision-check, and byte-comparison work, and \(C_s\) the canonical-evidence sorting and byte-comparison work during seal. A source-level accounting for compilation, capacity preflight, append, and seal is

\[
T_{\mathrm{build}}=O(F+M+V+E+U+L+A+C_p+C_a+C_h+C_e+C_s),
\tag{1}
\]

before persistent encoding and publication. Traversing even unprojected fields contributes \(O(F)\). The supplied `StaticFieldProjectionPlan` scans its \(P\) configured rules for each `routeCount` call and again for each route lookup; thus its lookup work has an \(O((F+R)P)\) rule-comparison bound, with string-comparison work inside \(C_p\). Scanning separators is linear in \(M\). Hashing each emitted byte slice contributes \(O(V)\) for the supplied linear-time hash; appending occurrence and length evidence contributes \(O(E+L)\). Exact-size copying during seal contributes \(O(D+E+U+L+A)\); when canonical evidence is present, `CanonicalTermEvidenceBuilder.snapshot()` also sorts entries with lexicographic byte comparisons, accounted for by \(C_s\). Without a bound on compared term lengths, \(O(U\log U)\) comparisons alone is not a byte-work bound. `PrimitiveTermTable` probe cost depends on its table behavior and key distribution, so equation (1) keeps \(C_h\) explicit rather than claiming universal constant-time hashing. Capacity preflight also counts new terms and canonical evidence for each document; its term-table scans/probes are included in \(E+C_h\), while canonical lookups and collision/byte checks are in \(C_e\).

The assembler's parallel arrays use \(O(D+E+U+L+A)\) logical storage, bounded by configured count capacities except for byte payloads governed by their own ingest limits. During `seal()`, exact-size copies and sort workspace can coexist transiently with the mutable build arrays, so peak heap is greater than final barrel array size. If \(S\) is the encoded output bytes for newly published artifacts, any writer must perform at least \(\Omega(S)\) output work; the actual CPU and I/O also include sorting, codec planning, checksums, validation, manifest work, and generation-owned live-state rewriting. A deleted posting remains in its immutable barrel until reorganization; therefore deletion reduces live results immediately but does not immediately reclaim posting bytes.

These are algorithmic accounting terms, not measured throughput or a cross-implementation benchmark. An adversarial workload with many projected routes, many unique variants per token, collisions in term-table probes, capacity-boundary retries, or many active barrels can change the dominant term. [Dynamization](dynamization-strategies.md) addresses the trade-off between many small barrels and rewrite cost; the [scoring chapter](scoring-and-cost.md) treats query-side cost separately.

**Source and test trail:** `DocumentInput`, `FieldProjectionPlan`, `DocumentIngestCompiler.compile/process/acceptVariant`, `ResidentBarrelAssembler.tryAdd/append/seal`, `ResidentTankerKernel.applyPersistentMutations/buildMutationPlan/addDocument/addDocuments`, `ResidentTankerKernelBuilder`, persistent mutation tests, and `guidance-examples` exact and document-key commands. Internal class names here identify evidence, not application extension points.
