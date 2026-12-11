# Persistent generations and recovery boundaries

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

A barrel is an immutable physical index unit. A manifest generation names the active barrel set and the live/deleted state needed to interpret it. A writer prepares new evidence, validates it, and publishes a new manifest generation; readers pin a generation. Replacing barrel files without publishing the corresponding manifest cannot become a logical commit. Conversely, deleting files named by a pinned generation can break an active reader even if a newer generation exists.

The [G5 file-format field guide](g5-file-format.md) gives exact barrel regions, directory records, and byte examples. This chapter explains how those files become an observable generation. The [live-document layout](live-docs-layout.md) details the three generation-owned `.gdbld` representations and why they preserve the same visibility predicate.

## Inventory: which file owns which fact?

The names below are **current internal persistent-format names**, not a stable application file API. Here \(g\) denotes manifest generation, \(b\) barrel ID, \(r\) barrel generation, and \(\ell\) skip level. A manifest reference, when required, binds canonical name, owner, length, checksum, and versioned format information; finding a similarly named file in a directory is not enough to trust it.

| File pattern | Ownership and contents | Required to interpret a generation? |
| --- | --- | --- |
| `CURRENT` | The single 160-byte active-generation pointer: generation, manifest name, length, and CRC32C. | **Yes.** Reopen follows exactly this pointer. |
| `manifest-g.gdbm` | Versioned generation record with base generation, next barrel ID, compatibility metadata, and one entry per active barrel. | **Yes** for the generation named by `CURRENT`; retained older manifests matter to cleanup and existing readers. |
| `barrel-b-r.gdbb` | Immutable primary barrel: numeric term/page directories, posting lanes, document identity and metadata, and scoring statistics. | **Yes** when referenced by the active manifest. A delete does not mutate it. |
| `live-g-b.gdbld` | Generation-owned liveness for one active barrel. | **Yes** for every barrel referenced by that manifest. A new generation gets new live-state files even when a primary barrel is reused. |
| `positions-b-r.gdbpos` | Authoritative position records for a positional barrel. | Required when a positional-capable manifest entry refers to it; absence or mismatch must fail safely. |
| `doc-key-b-r.gdbdk` | Derived barrel-local key lookup accelerator. | Required **when referenced** by the manifest; attachment of a `DocumentKey` alone does not imply one exists. |
| `local-lexicon-b-r.gdblx` | Barrel-local canonical term enumeration for enabled prefix paths; some owner-bound instances can be built lazily. | Required for a prefix path whose configured mode needs it; exact numeric lookup does not need it. |
| `skip-b-r-ℓ.gdbskℓ` | Optional owner-bound navigation level into posting pages. | It is an accelerator, not posting evidence. The ordinary reader can retain a trusted prefix of levels and fall back; strict validation can reject malformed references. |
| `key-filter-b-r.gdbkf` | Optional owner-bound candidate filter for document-key resolution. | Auxiliary; not an active-state root or a substitute for authoritative key evidence. |
| `field-term-lookup-b-r.gdbftk` | Optional owner-bound full-hash exact-lookup sidecar. | An accelerator under the selected trust profile; sorted numeric metadata remains the fallback where that profile allows it. |
| `WRITE.lock` | Resident persistent writer/maintenance coordination file. | It is a lock target, not a manifest or indexed data file. Do not copy its mere presence as evidence of an active writer. |

```mermaid
flowchart TB
    C[CURRENT: generation g and manifest checksum] --> M[manifest-g.gdbm: active barrel entries]
    M --> E[Evidence set: immutable barrel, generation live state, and feature-required artifacts]
    E --> Q[Numeric posting lookup plus liveDocs visibility]
```

*Figure 1 — The authoritative root is `CURRENT`, then the manifest and its referenced evidence.* The evidence-set node contains separately owned files, not one merged payload: a positional query needs authoritative positions, while exact lookup need not load a lexicon or skip file. The figure omits non-manifest auxiliary files and older retained generations. A barrel ID and local document ID are physical coordinates inside one snapshot, not application identity.

```mermaid
stateDiagram-v2
    [*] --> Open: validate published manifest
    Open --> Preparing: writer builds immutable evidence
    Preparing --> Prepared: files and references validated
    Prepared --> Published: manifest publication/swap
    Published --> Open: new readers pin new generation
    Published --> Maintenance: old files become candidates
    Maintenance --> Open: retain pinned generations and clean eligible files
    Preparing --> Open: failed preparation leaves old generation
```

*Figure 2 — Publication and cleanup are different transitions.* A crash before pointer replacement leaves the old `CURRENT` authoritative. The diagram does not promise identical rename/fsync semantics on every filesystem or that an arbitrary copy of open files is a coherent backup.

## The correctness argument

Let \(M_g\) denote a valid manifest at generation \(g\), and let \(F(M_g)\) be every required file it references. A reader opened at \(g\) requires all \(F(M_g)\) until release. A new generation \(g+1\) is eligible for publication only when its required file set is complete and validated. Therefore the safety obligation at publication is

\[
\operatorname{valid}(M_{g+1})\Longrightarrow
\forall f\in F(M_{g+1}),\;\operatorname{present}(f)\land\operatorname{valid}(f).
\]

The implication captures file-set consistency; it does not by itself establish durable ordering after power loss. Actual durability depends on file forcing, directory synchronization, rename semantics, and the filesystem/platform. Operators must test crash and reopen behavior on the target stack. Cleanup computes retained files from its configured manifest window; it does **not** enumerate every reader snapshot in another process. A safe maintenance policy must retain every generation that may still have a live reader, or wait for those readers to close before deleting old files. The default window is a convenience policy, not a proof of safety for arbitrarily long snapshots.

## What the generation pointer contains

`CURRENT` is a versioned binary pointer, not a plain-text manifest filename. Its 64-byte little-endian header contains magic `0x47444350`, major/minor version, byte-order marker, header length, flags, checksum kind, fixed name-region length, total file length, manifest generation, referenced manifest file length, and referenced manifest CRC32C. A fixed-size filename region follows; a 32-byte footer records its own offset and a CRC32C over the header and name region. Reopen validates the pointer, canonical filename, referenced manifest length, checksum, and generation before accepting the target.

| Byte range, inclusive | `CURRENT` field | Width and interpretation |
| --- | --- | --- |
| 0–3 | Magic | `u32`, value `0x47444350` (`50 43 44 47` on disk). |
| 4–15 | Major, minor, byte-order marker | Three little-endian `u32` values; the marker is `0x4C453030`. |
| 16–31 | Header length, flags, checksum kind, name-region length | Four `u32` values; current header and name region are each 64 bytes. |
| 32–39 | Total file length | `u64`; the current writer emits 160 bytes. |
| 40–47 | Manifest generation | `u64`; this is the selected logical generation. |
| 48–55 | Referenced manifest byte length | `u64`, checked against the named file. |
| 56–63 | Referenced manifest CRC32C | Stored in a `u64` slot, constrained to an unsigned 32-bit value. |
| 64–127 | Fixed manifest filename region | Canonical simple filename, zero-padded; no arbitrary path traversal. |
| 128–159 | Footer | Magic, checksum kind, reserved zero, footer offset, and CRC32C over header plus name region. |

The pointer is protected by **two distinct checksum relationships**: its footer checks its own header/name bytes, while the length and CRC32C in its header bind the named manifest. CRC32C detects accidental corruption and wrong-file pairing; it is not a cryptographic authenticity mechanism. A reader must not select `manifest-(g-1).gdbm` when `CURRENT` names a damaged `manifest-g.gdbm`.

The manifest in turn binds each barrel and live-docs artifact by filename, length, checksum, generation, and compatibility metadata. Optional positions and sidecars have explicit references when required. Reopen must not infer ownership by finding a plausible file with a matching prefix. A visible `CURRENT` pointing to an incomplete or mismatched manifest is an integrity failure.

The current manifest writer lays out a 128-byte header, fixed-width active-barrel entry records, an optional 144-byte compatibility record, and a 32-byte footer. The entry width depends on the highest referenced feature family: 272 bytes for key-index capable entries, 368 with local lexicon fields, 464 with position fields, 824 with skip-directory fields, or 856 with static attributes. These are **internal versioned record widths**, not a stable external serialization API. For \(B\) entries of width \(w\), compatibility bytes \(c\in\{0,144\}\), and no other region, the current writer's length is

\[
S_{\mathrm{manifest}}=128+B w+c+32\quad\text{bytes}.
\tag{1}
\]

The header names the generation, base generation, next barrel ID, entry count and width, compatibility region, and format identifiers. Every entry binds its barrel and generation-owned live state. Reopen validates header/version, entry bounds, canonical names, owner agreement, referenced lengths and checksums, and compatibility before returning the kernel. A compatible runtime schema and analyzer/hash configuration are therefore part of reopening, not merely a query-time preference.

### A measured three-generation example

The observed run used a new disposable index path. Gradle runs the example with `guidance-examples/` as its working directory, so the resulting root is `guidance-examples/build/docs-persistence-demo` relative to the repository root.

```console
$ ./gradlew -q :guidance-examples:run --args='cleanup-dry-run --index build/docs-persistence-demo'
cleanup-dry-run: first-open-generation=1
cleanup-dry-run: first-open-added-documents=3
cleanup-dry-run: delete-live-documents=1
cleanup-dry-run: delete-generation=2
cleanup-dry-run: update-added-documents=1
cleanup-dry-run: update-deleted-documents=1
cleanup-dry-run: update-generation=3
cleanup-dry-run: cleanup-mode=dry-run
cleanup-dry-run: obsolete-candidates=1
cleanup-dry-run: deleted-candidates=0
cleanup-dry-run: current-generation=3
cleanup-dry-run: retained-manifest-generations=[1, 2, 3]
cleanup-dry-run: bytes-deleted=0
```

*Observed, selected output; exit status `0`.* The full command also queried deleted, replaced, and retained terms before and after the dry run: the deleted and old replacement terms returned zero hits, while the replacement and retained terms returned one hit each. The dry run did not change those results. These counters describe a deterministic teaching fixture, not a production cleanup rate or capacity forecast. Reusing the same path for a second first-run experiment would encounter existing state; choose a fresh root.

The resulting `CURRENT` is **160 bytes**, names `manifest-3.gdbm`, records generation **3**, and records the referenced manifest length **848 bytes**. The active manifest has **two** barrel entries, each 272 bytes, plus a 144-byte compatibility record; equation (1) gives \(128+2\cdot272+144+32=848\). The measured root also contains `manifest-0.gdbm` through `manifest-3.gdbm`, four immutable `.gdbb` barrels, generation-owned `live-1-*`, `live-2-*`, and `live-3-*` files, and owner-bound `.gdbdk` files. In generation 3, only barrels 2 and 3 have `live-3-*` files; older files remain because the dry run does not delete anything. With the default window retaining current generation 3 plus previous generations 2 and 1, `manifest-0.gdbm` is the single obsolete candidate in this fixture. Its presence does **not** make it an alternative active state.

```mermaid
flowchart TB
    C[CURRENT selects generation 3] --> M3[manifest-3.gdbm: active barrels 2 and 3]
    M3 --> L3[live-3-2.gdbld and live-3-3.gdbld]
    M3 --> B3[barrel-2-2.gdbb and barrel-3-3.gdbb]
    C --> R[Cleanup retains manifests 1, 2, and 3]
    R --> X[manifest-0.gdbm is an obsolete dry-run candidate]
```

*Figure 3 — Active-state selection and maintenance retention in the executed fixture.* Retention does not change `CURRENT`; a deleted file count of zero in dry-run mode is expected. The diagram does not show all historical barrel and live-state files or the key-index sidecars; the manifest's validated references, not this drawing, define the exact file set.

## Publication as a sequence of checks

The persistent writer holds the publication lock and preflights the requested entries against current compatibility and resource bounds. For a new barrel it stages the immutable `.gdbb` and required positional/skip evidence, reads its reference back, then moves the staged artifacts into their final generation names. For a live-docs-only change it can reuse the barrel but writes and validates a new live-docs artifact for the new manifest generation.

The final publication sequence in `ResidentPersistentManifestPublication.publishEntriesLocked` is:

1. Sort candidate entries deterministically by barrel ID. For each, validate the barrel reference and owner, write the generation's live-docs file, read it back, and assemble a manifest entry that includes required optional evidence.
2. Write the new manifest to a temporary file and publish its generation-named file. Read that manifest back and validate its referenced resident-byte bound.
3. Build a `CURRENT` pointer containing the new manifest generation, filename, length, and checksum. Write `CURRENT.tmp`, read it back, then atomically replace `CURRENT`. Force the containing directory according to the selected publication policy.
4. Reopen through the published pointer and validate the resulting generation before returning success. If this post-pointer validation fails, report a distinct post-`CURRENT` publication exception; the pointer may already have moved, so retry logic must inspect published state rather than assume rollback.

The default robust internal publication profile requires atomic move, file forcing, and writer locking; directory sync is best effort. A stricter Unix-local profile requires directory sync as well. These profile labels describe configured I/O contracts, not cross-platform guarantees: a filesystem or mount can refuse an operation, and an operator must qualify its actual storage stack. The implementation does not silently downgrade an explicitly required atomic move or file force.

| Interruption point | Published generation visible to new readers | Required recovery interpretation |
| --- | --- | --- |
| Before new artifacts are complete | Old `CURRENT` | Ignore or clean staged artifacts only through safe maintenance. |
| New barrel/live-docs files exist, before new manifest | Old `CURRENT` | New files are unreferenced; old generation remains authoritative. |
| New manifest exists, before pointer replacement | Old `CURRENT` | The new manifest is not yet a logical commit. |
| After `CURRENT` replacement, before final reopen validation | New pointer may be visible | Inspect and validate the referenced generation; do not assume the caller's exception means the old generation remains current. |
| After successful reopen | New generation | Old readers may still pin old files; cleanup remains separate. |

This table states logical visibility, not a universal power-loss durability theorem. Atomic rename and `fsync`/directory-force semantics differ by platform and storage. The repository's publication fault-point tests exercise the boundaries; a deployment still needs storage-specific crash testing.

### Diagnose by the last completed boundary

| Observed condition | What can be concluded | Safe next action |
| --- | --- | --- |
| Writer lock unavailable before publication | This attempt did not acquire the required publication lock. Another writer may have changed `CURRENT`. | Coordinate writers; reopen or compare the current generation before constructing a new mutation. |
| Error before replacing `CURRENT` | The old pointer remains authoritative; newly written generation files may be unreferenced. | Preserve diagnostics, resolve the cause, and use the supported maintenance classifier later. Retry in the same instance only if its public failure contract permits it. |
| Error after replacing `CURRENT`, including failed directory force or post-pointer reopen | The new generation **may already be active**. The original instance can fail closed because its heap view may disagree with disk. | Close the failed instance; open a new instance against the same root and compatible options. Inspect its validated generation and logical results before deciding whether a mutation needs replay. |
| New open rejects `CURRENT`, manifest, or a required referenced file | There is no validated active generation for this reader. The presence of an older manifest is not permission to select it. | Preserve a copy for diagnosis; run read-only `fsckPersistent` on a copy; restore a coherent verified backup or rebuild from authoritative source data. Do not edit `CURRENT` by hand. |
| Cleanup reports a failed delete or retry candidate | Maintenance could not remove an eligible file; logical state did not roll back. | Keep the result and retry later after resolving permissions, open handles, or platform constraints. Do not treat the count as a publication failure. |

The public `ResidentTankerKernel.fsckPersistent(Path,int)` returns a **read-only aggregate**: status and counts of OK, informational, warning, and error checks, plus checked manifest/barrel/artifact counts. It does not repair or disclose file paths, document IDs, terms, or individual findings. A `WARNING` aggregate is not an automatic backup approval; inspect the deployment's diagnostic evidence and verify a reopen and representative queries under the same compatibility options. `destroyPersistent(Path)` is a separate recursive, destructive lifecycle method for an already closed, wholly owned root; it performs no fsck, repair, rollback, or active-state discovery.

On open, versioned artifacts, byte order, bounds, checksums, owner IDs, capability descriptors, and required positional sidecars are validated at their specified boundary. A reader must reject a missing or mismatched required artifact. Treat checksum or version failure as a data-integrity incident. Do not repair by clearing a directory or setting a different current-generation pointer. Preserve a copy for diagnosis and restore from a verified coherent backup or rebuild from authoritative source data.

## Snapshot, delete, and rewrite cost

If there are \(B\) active barrels, a delete by query may have to fan out across all of them. A document key is logical identity, not a central physical routing map; without such a map, worst-case lookup work includes per-barrel checks. Deletion marks live state; it need not immediately reclaim posting bytes. An update is a delete plus an add, with the add placed in a new immutable barrel. The current manifest can therefore reference dead posting space until a later rewrite or cleanup.

For a successful effective persistent mutation, let \(B'\) be the number of active barrels in the **target** generation, \(s_b\) the encoded bytes of each new `live-g-b.gdbld`, \(S_n\) the total bytes of newly required immutable barrel and auxiliary artifacts, and \(w\) the selected manifest entry width. The current publisher writes one target live-state file for **each** active barrel and one manifest and `CURRENT`, even if most primary barrels are reused. Its minimum output volume is therefore

\[
W_{\mathrm{publish}}\ge S_n+\sum_{b=1}^{B'}s_b+(128+B'w+c+32)+160,
\tag{2}
\]

with \(c\in\{0,144\}\) compatibility bytes for the manifest. This is a byte **lower bound** on the named final artifacts, not a measured physical write count: temporary files, read-back validation, forcing, filesystem metadata, optional sidecars, and copying can add work. Even a delete-only generation that reuses every `.gdbb` has \(\Omega(B')\) live-state files and manifest entries. The exact \(s_b\) depends on the selected [liveDocs representation](live-docs-layout.md), not simply on the number of deleted documents. An ineffective batch publishes no target generation. Equation (2) helps explain why frequent tiny mutations with many active barrels create publication amplification and why grouping additions or maintenance policy can matter; it does not prescribe a merge threshold.

For source barrels with \(P\) total postings, a full rewrite of their surviving evidence has at least \(\Omega(P_{\mathrm{live}})\) output work and may read \(O(P)\) old postings. If \(D\) is dead evidence, maintenance can trade extra write and I/O now for fewer active barrels and less dead scan later. There is no universal amortized cost without a chosen merge policy and workload; the [dynamization chapter](dynamization.md) derives the trade-off and states its assumptions. The `cleanupPersistentStorage` API is a maintenance operation on eligible artifacts, not the publication step.

## Backup, restore, and cleanup procedure

1. Assign one writer owner to the storage root. Before a **portable cold backup**, stop mutations, wait for in-flight searches, close reader snapshots and the kernel, then copy the entire root to a separate destination. A live recursive copy can mix generations; a filesystem snapshot is usable only when its atomicity, captured file set, and durability have been qualified on that platform.
2. Record the selected generation, schema/analyzer/hash compatibility profile, application source-data checkpoint, and backup creation context. Keep the root's relative filenames intact. The binary `CURRENT` pointer, manifest, and every file referenced by it must be from the same coherent moment. Protect the backup according to the sensitivity of document keys, metadata, source-derived terms, and access patterns; the kernel does not encrypt these files by itself.
3. Validate a **copy** before putting it into service: run `ResidentTankerKernel.fsckPersistent(copyRoot, findingLimit)` for aggregate diagnostics, then open the copied root with the same compatible `ResidentPersistentOpenOptions`, inspect the generation, and run representative exact and deletion-visibility queries. An aggregate fsck result alone is insufficient to prove that application schema and analyzer configuration match.
4. Restore to a new, offline root and repeat validation before changing the application's root selection. Do not overwrite a root held by an open kernel, rewrite `CURRENT`, or select the highest-looking manifest. If source data is authoritative and no coherent backup can be validated, rebuild a new index through public mutation APIs.
5. For maintenance, choose a `ResidentPersistentCleanupOptions` retention window that covers **all** still-possible reader generations, including cooperating processes; otherwise wait for old readers to finish. Run `dryRunDefaults()` first, inspect candidate and unknown-file counts, then run delete mode only after the classification is acceptable. Cleanup acquires the same persistent writer lock even in dry-run mode. Unknown files are always preserved.
6. Interpret `ResidentPersistentCleanupResult` as one maintenance pass: `currentGeneration()` is the pointer selected under the lock; `retainedManifestGenerations()` lists the manifests actually found and read; `obsoleteCandidateCount()` is classification; `deletedFileCount()` and `bytesDeleted()` describe attempted successful deletion; `failedDeleteCount()` and `retryCandidateCount()` describe files left for later action. Name samples are bounded and may be incomplete. A cleanup result never reports a logical commit.

For the executed teaching fixture above, the following **cold-copy** commands were run after the example closed its kernels:

```console
$ cp -a guidance-examples/build/docs-persistence-demo guidance-examples/build/docs-persistence-copy
$ diff -qr guidance-examples/build/docs-persistence-demo guidance-examples/build/docs-persistence-copy
```

*Observed on the current checkout; both commands exited `0`, and `diff -qr` printed no differences.* This proves byte-for-byte equality of the copied directory entries at that moment; it does **not** substitute for the API fsck, compatible reopen, query replay, or a qualified power-loss backup test. The paths are disposable fixture paths, not prescribed production locations.

`ResidentPersistentCleanupOptions.defaults()` is **delete mode**: it retains the current manifest and two immediately previous generations when present, treats known temporary artifacts as stale after one hour, preserves unknown files and retained-owner candidate filters, and bounds each returned name sample to 64. `dryRunDefaults()` keeps those settings but performs no deletion. A missing older manifest is not recreated. On Windows, deletion of an open file can fail; this resident open path itself is primarily heap-resident and does not rely on mmap, but other open handles can still affect deletion. Preserve the active root and use the reported retry candidates only after the handle or permission problem is resolved.

The public API documents exact `Path`, `IOException`, and result types. This chapter intentionally does not publish offsets or magic constants of private layouts as a stable external file-format contract. Applications should persist their own input source and logical document keys independently so a rebuild remains possible.

**Evidence trail:** resident manifest publication, persistent reopen and malformed-file tests, `ResidentTankerKernel` Javadoc, reader snapshot API, and internal storage diagnostics.
