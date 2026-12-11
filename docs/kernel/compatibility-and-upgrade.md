# Compatibility, migration, and upgrade decisions

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

An index is compatible only when its **active persistent evidence** and the supplied runtime options agree. Java source compatibility, binary file compatibility, analyzer compatibility, and query semantics are different questions. A project version number alone cannot answer any of them.

| Change under consideration | Read-side consequence | Safe operator action |
| --- | --- | --- |
| Java API or module export changes | Application may fail to compile or link even when index bytes are unchanged. | Rebuild the application against the exact release modules and run its integration tests. |
| `CURRENT`, manifest, barrel, liveDocs or sidecar format changes | Reopen validates magic, version, byte order, bounds, checksums and references. An unsupported format fails closed. | Preserve a coherent backup; use an explicitly implemented migration path if one exists, otherwise rebuild the index from retained sources. |
| Analyzer/filter sequence or normalization changes | Identical visible terms can produce different normalized bytes, positions or hashes. | Create a new compatible index and reingest; test representative exact and positional queries. |
| Field IDs, capabilities or projection change | Posting keys and positional evidence may no longer correspond to queries. | Treat it as a schema migration; reindex and compare results before cutover. |
| Term-hash function or protected derivation material changes | Numeric term identity may change; a query with new material can miss all old postings. | Keep old material for the old index or rebuild under a new profile. Never rotate it by editing persistent metadata. |
| Scoring/statistics profile changes | Ranking and score interpretation may change even if hit membership does not. | Run a relevance regression corpus and preserve the old profile for rollback. |
| Document-key resolver profile changes | Key-based update/delete resolution may no longer match the selected sidecar. | Validate with a copy and the [document-key lifecycle](document-key-lifecycle.md); do not infer keys from barrel-local IDs. |

`ResidentPersistentOpenOptions` carries compatibility metadata and technical profiles used on open. The active manifest binds compatibility evidence; the resident open path follows only `CURRENT` and rejects a mismatch instead of selecting an older plausible file. `ResidentPersistentOpenException` exposes a bounded phase and reason, including missing `CURRENT`, missing active file, checksum/version/byte-order failure, and incompatible manifest metadata. These diagnostic categories are for triage, not a license to modify a binary file.

## A controlled cutover

1. **Inventory** the source release, active generation, schema, analyzer descriptors, hash compatibility, resolver profile, and exact file set selected by `CURRENT`. Record the application and JDK versions. Do not collect raw source text or keys in a shared ticket.
2. **Preserve** the application, config, key/provider material, and a coherent index snapshot. The [backup boundary](persistence.md) requires all selected files and compatible runtime material; copying only the `.gdbb` files is insufficient. Verify the copy by opening it in an isolated environment before proceeding.
3. **Choose** one of two explicit paths: reopen unchanged index bytes with a compatible current binary, or build a fresh index from authoritative source material. Do not describe a rebuild as an in-place migration. No general cross-version on-disk upgrader is established by this manual.
4. **Exercise** exact, Boolean, phrase/proximity where configured, key replacement/deletion, liveDocs filtering, and a query after close/reopen. Compare counts and representative identities, then compare ranking separately. Run `fsckPersistent` through the supported public boundary on a copy or authorized offline index.
5. **Cut over** only after the new instance is ready and the rollback copy remains intact. Rollback means restoring the old coherent deployment and its compatible runtime/key material; it is not choosing the highest-numbered manifest or reversing `CURRENT` by hand.

```mermaid
flowchart TD
    I[Inventory current profile] --> B[Coherent backup and restore rehearsal]
    B --> Q{Same persistent and semantic compatibility?}
    Q -->|yes| O[Open copied index with current binary]
    Q -->|no or unknown| N[Rebuild from authoritative sources]
    O --> V[Validate results and failures]
    N --> V
    V -->|pass| C[Controlled cutover]
    V -->|fail| R[Keep old service and investigate]
```

*Figure 1 — Upgrade decision.* The “same compatibility” branch must be established by the actual open validation and application tests, not inferred from a semantic version. The diagram does not promise zero downtime or a migration utility.

### Worked decision: reopen the fixture or rebuild it?

The repository's `index-keyed-exact` example makes the **compatible reopen** branch observable. From the repository root, give **each run a new empty index directory**; repeating the command against an existing fixture index adds the three documents again and changes the generation and hit counts. The following shell sequence creates a fresh path:

```console
$ mkdir -p build
$ example_index="$(mktemp -d build/docs-compatibility-XXXXXX)"
$ ./gradlew -q :guidance-examples:run --args="index-keyed-exact --index $example_index"
index-keyed-exact: first-open-generation=1
index-keyed-exact: first-open-added-documents=3
index-keyed-exact: phase=reopen-open
index-keyed-exact: reopen-generation=1
index-keyed-exact: query-term=quick
index-keyed-exact: exact-hits=1
index-keyed-exact-hit[0]: score=0.5183996445467056, key=example-doc-001, metadata-format=1, metadata=source=guidance-examples
```

*Observed, abridged output from the current repository using an initially empty `build/docs-compatibility-09` root; exit status 0.* The fresh-directory shell sequence reproduces the same fixture behavior without reusing that root. `IndexKeyedExactCommand` calls `PersistentExampleSupport.indexAndClose`, then opens a **new** kernel instance through `reopenAndSearch`. The equal generation values demonstrate that this fixture reopens the just-published evidence with the same options. The key and hit count check one exact query after reopen. They do not prove that every query, analyzer configuration, or storage platform behaves identically. The displayed score belongs to the fixture and is not an application acceptance threshold.

Now consider two proposed deployments using that index:

| Proposed change | What this example establishes | Required next action |
| --- | --- | --- |
| Reuse the same schema, analyzer descriptor, hash function, compatible open options, and selected files | The performed close/reopen and exact query succeed for the fixture. | Run representative application queries and key mutations on an isolated copy before production use. |
| Replace the analyzer with one that removes `quick`, changes its normalized bytes, or assigns a different analyzer identity | The performed reopen says **nothing** about the new analyzer. The new query can hash to a different `FieldTermKey` or no term at all; the old postings cannot be made equivalent by editing `CURRENT`. | Build a new index from authoritative source documents with the new analyzer and query profile. Compare exact and positional results and key behavior against the old index, then cut over with both coherent states available for rollback. |
| Change a required G5 format or remove an active file | The performed example does not exercise this failure. The persistent reader validates supported version, region bounds, and active references. | Test the new reader on an isolated copy. If it rejects the active state and no explicit migration exists, restore a coherent compatible copy or rebuild; do not select an arbitrary older manifest. |

The first row is an **observed** compatibility case; the latter two are source-backed decisions, not claimed executed failure transcripts. For a real migration, record the input corpus, field/analyzer mapping, query set, expected key identities, and backup location in the operator's procedure. These facts make the compatibility decision reviewable and repeatable.

## Failure and cost model

If the pointer has been published and a writer reports a later failure, the old process may have an uncertain heap view. Close it and open a **new** instance to determine the selected generation. If an active file is corrupt or missing, preserve the entire directory for diagnosis and restore a verified backup; cleanup is not repair. If analyzer or term identity changed, a successful byte-level reopen does not prove semantic equivalence, so run query regressions.

Let \(N\) be the number of source documents, \(T\) their admitted tokens, and \(S\) the total source bytes. A complete rebuild reads \(\Omega(S)\) source bytes and analyzes \(\Omega(T)\) token evidence before posting writes and possible reorganization. No constant-time metadata edit can make incompatible term hashes valid. A compatible reopen instead validates referenced metadata and loads resident state, so its work depends on the selected barrels and file sizes. Measure both paths on the target filesystem; the asymptotic distinction is not a capacity estimate.

**Evidence trail:** `ResidentPersistentOpenOptions`, `ResidentPersistentOpenException`, `ResidentTankerKernel.openPersistent`, persistent format readers, compatibility tests, and the [publication sequence](persistence.md). **Owner and review point:** kernel maintainer; update at every public API, analyzer identity, or persistent-format change.
