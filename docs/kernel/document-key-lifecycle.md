# Document keys, lookup, and atomic replacement

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Technical reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## The identity contract

A `DocumentKey` is a logical identifier supplied with a document. It consists of a key-policy ID, caller-canonicalized key bytes, and a deterministic 128-bit hash. It is not a `localDocId`, a global physical locator, or a full-text term. The class does not normalize the input. Its hash preimage has the public domain separator `gdbs-document-key-v1` and three length-prefixed components: the domain, UTF-8 policy ID, and canonical bytes. The lengths are unsigned four-byte big-endian integers. Applications must use the same canonicalization, policy ID, and hash on indexing and lookup; a differently normalized visible string is a different key. The policy ID is limited to 128 UTF-8 bytes and the canonical key to 4,096 bytes. Ordinary caller keys beginning with reserved `ds:` bytes are rejected; that namespace has a separate trusted source-materialization use.

The authoritative association is stored **inside each immutable `.gdbb` barrel** as local document identity evidence. Documents without keys remain valid and searchable. The optional `.gdbdk` file is a derived, barrel-local accelerator that maps sorted key hashes and canonical evidence to candidate `localDocId` values. It cannot itself establish that a candidate is live or that a mutation may be published. The selected manifest can reference the sidecar; no tanker-owned `DocumentKey → (barrel,localDocId)` map is required for correctness.

```mermaid
sequenceDiagram
    participant App as Application
    participant R as Snapshot-bound resolver
    participant B as Active barrels
    participant M as Manifest publisher
    App->>R: resolve DocumentKey under configured profile
    loop each active barrel
        R->>B: optional no-false-negative filter
        R->>B: local .gdbdk lookup or explicit fallback
        B-->>R: bounded candidate localDocIds
    end
    R->>B: revalidate liveness and authoritative .gdbb identity
    R->>M: propose changed liveDocs and optional new barrel
    M-->>App: publish one new generation or fail closed
```

*Figure 1 — A candidate is not a durable physical address.* The resolver may skip a barrel only when a validated filter proves the key absent. Hash collisions, duplicate live keys, stale snapshots, and incompatible identity policy are resolved or rejected before publication. A filter never grants a hit.

## Resolution strategies and when to use them

The persistent open options default to **disabled document-key resolution**, even though the default sidecar build policy is eager. An application must explicitly configure a `DocumentMutationResolverProfile` before using key mutations. The executable lifecycle example configures barrel-local lookup with an exact-keyword fallback, `UNIQUE_REQUIRED` keys, and `FAST_HASH_ONLY` collision policy. That fixture choice is not a recommendation for identity systems that require canonical collision verification.

| Public strategy | Required evidence | Work and failure behavior |
| --- | --- | --- |
| `NONE` | No key resolver. | Key mutation is unavailable; query-based delete remains separate. |
| `BARREL_LOCAL_DOCUMENT_KEY_INDEX` | Barrel identity and optional manifest-referenced `.gdbdk`. | Fan out across active barrels, binary-search each sorted local index, revalidate candidates against authoritative identity and `liveDocs`. |
| `BARREL_KEY_FILTERED_LOOKUP` | As above, plus validated no-false-negative per-barrel filter. | A definite absence skips local lookup; a possible hit still uses local lookup. Missing, stale, corrupt, or untrusted filter degrades to the local path or configured fallback. |
| `EXACT_KEYWORD_QUERY` | Explicit indexed keyword field and compatible identity verification. | Compatibility fallback through ordinary exact posting lookup; not a hidden default and not a substitute for canonical checks under strict policy. |

`STRICT_COLLISION_CHECK` requires canonical key evidence to reject a same-hash, different-key candidate. `FAST_HASH_ONLY` accepts the residual hash-collision risk by treating hash equality as identity. `UNIQUE_REQUIRED` allows at most one **live** document with a key; a duplicate live resolution rejects update. `ALLOW_DUPLICATES` can support delete-all semantics where the operation permits them, but `updateByDocumentKey` still requires exactly one live candidate. A deleted document's key can remain in the immutable sidecar until replacement: the liveness check, rather than sidecar absence, determines whether it is a current match.

### The derived `.gdbdk` byte layout

The file name is `doc-key-<barrelId>-<barrelGeneration>.gdbdk`. Format version 1 uses little-endian fixed-width structural metadata. The 80-byte header contains magic `0x4744444b`, version, byte-order marker `0x4c453030`, header and file lengths, owner barrel ID/generation, `maxDoc`, entry count, 56-byte entry width, and canonical-byte arena length. The writer emits unused header bytes as zero. Sorted entries begin at byte 80; the arena follows them; a 32-byte footer ends the file. The writer emits CRC32C over every byte before the footer. The current reader checks magic, version, byte order, owner, `maxDoc`, counts, bounds, sorted order, **entry** reserved zeros, footer coverage, and checksum; it does not separately reject nonzero unused header padding when the checksum is otherwise valid. A manifest reference additionally binds file length and checksum.

| Relative entry bytes | Type and content | Why it is present |
| --- | --- | --- |
| 0–15 | Two `u64` words: 128-bit key hash. | Binary-search prefix and collision group. |
| 16–19 | `i32 localDocId`. | Candidate within this barrel only. |
| 20–35 | Four `i32` values: policy offset/length, canonical-key offset/length in the arena. | Exact key evidence when strict verification is selected. |
| 36–55 | Two reserved `i64` values and one reserved `i32`, all zero. | Versioned structural space and corruption checks. |

<div class="eg-tech-diagram" markdown="1">

![The 80-byte document-key sidecar header is followed by 56-byte sorted entries, a variable canonical-byte arena and a 32-byte CRC32C footer.](assets/images/document-key-sidecar.svg){ width="100%" }

</div>

*Figure 2 — Sidecar layout; offsets in an entry are relative to the arena, not the file start.* A one-entry illustrative file with policy UTF-8 byte `70` (`p`) and key byte `61` (`a`) has an arena of 2 bytes, so the entry occupies `[80,136)`, arena `[136,138)`, footer `[138,170)`, and total length 170. The 128-bit hash is derived from the domain-separated preimage; the example does not invent its value.

For \(n\) keyed entries and \(A\) arena bytes, the exact encoded size is

\[
S_{\mathrm{gdbdk}}=80+56n+A+32\quad\text{bytes}.
\]

The implementation currently reads the bounded sidecar into heap memory before decoding it. A binary search locates the first matching hash in \(O(\log(n+1))\) comparisons per barrel, then examines the \(h\) entries in that hash group; canonical comparison can add up to the compared key lengths. The local lookup sorts its bounded candidate output by `localDocId` using insertion sort, so its worst-case sorting cost is \(O(h^2)\) within the configured candidate bound. Across \(B\) active barrels with \(n_b\) indexed keys and \(h_b\) same-hash candidates, lookup work before candidate revalidation is approximately \(O\!\left(B+\sum_b[\log(n_b+1)+h_b^2]\right)\), plus sidecar-open I/O when not already resident. This is an upper accounting for the specific local-index path, not a latency guarantee or a bound for the keyword fallback. A no-false-negative filter can reduce local probes for absent keys, but fan-out still considers every active barrel.

## Delete, update, and the publication boundary

`deleteByDocumentKey(key)` resolves and revalidates the live candidate set. A miss returns zero without publishing a generation. An accepted deletion changes generation-owned `liveDocs`; it does not edit `.gdbb` or `.gdbdk` in place. `updateByDocumentKey(key,replacement)` requires exactly one live old document. A replacement with no key inherits `key`; one carrying a different key is rejected. Persistent update publishes the old document's deletion and the new barrel evidence in **one manifest generation**. `addOrUpdateDocumentsByDocumentKey` resolves keyed inputs against the base snapshot, deletes matched live documents, adds their replacements, and adds missing or unkeyed inputs according to its result contract. Persistent key transactions can pre-plan a merge with active and ghost barrels, but still publish one final generation. An explicitly enabled volatile lifecycle pass may publish an additional maintenance generation after the primary mutation; the persistent key transaction does not run that post-publication pass.

The correctness condition is a generation-level set transition. Let \(L_g\) be live logical documents at generation \(g\), \(D\) the validated old candidates, and \(A\) the newly indexed documents. A successful key update publishes

\[
L_{g+1}=(L_g\setminus D)\cup A,
\]

with \(|D|=|A|=1\) for `updateByDocumentKey`. A pinned reader of \(g\) sees the old document; a new reader of \(g+1\) sees the replacement. Neither may combine the old live state with new postings. If publication fails before `CURRENT` replacement, the old heap-visible generation remains active and a retry may be possible after the cause is resolved. If failure occurs after `CURRENT` replacement, disk state may already have advanced: the same instance fails closed and the supported recovery is to reopen the root, never to assume rollback.

## Run and inspect the lifecycle

Run the tested example in an unused directory beneath `build/`:

```console
$ ./gradlew -q :guidance-examples:run --args='document-key-lifecycle --index build/docs-key-lifecycle-v2'
document-key-lifecycle: phase=first-open
document-key-lifecycle: first-open-generation=1
document-key-lifecycle: first-open-added-documents=4
document-key-lifecycle: phase=delete-by-key
document-key-lifecycle: delete-generation=2
document-key-lifecycle: delete-live-documents=1
document-key-lifecycle: phase=update-by-key
document-key-lifecycle: update-generation=3
document-key-lifecycle: update-added-documents=1
document-key-lifecycle: update-deleted-documents=1
document-key-lifecycle: phase=add-or-update-by-key
document-key-lifecycle: add-or-update-generation=4
document-key-lifecycle: add-or-update-replaced-keys=1
document-key-lifecycle: add-or-update-deleted-documents=1
document-key-lifecycle: add-or-update-added-documents=2
document-key-lifecycle: phase=post-delete-verify
document-key-lifecycle: reopen-generation=4
document-key-lifecycle: query-term=deletetoken
document-key-lifecycle: exact-hits=0
document-key-lifecycle: phase=post-update-verify
document-key-lifecycle: query-term=updatedtoken
document-key-lifecycle: exact-hits=1
document-key-lifecycle: phase=post-add-or-update-added-verify
document-key-lifecycle: query-term=addupdateadded
document-key-lifecycle: exact-hits=1
```

*Observed and abridged output. Exit status `0`.* The command also prints fixture IDs, retained-document checks, result metadata, and the add-or-update replacement check. The repeated delete of the same key returns zero internally and publishes no generation. Generation numbers 1 through 4 prove one publication per effective phase for this fixture; the reopen checks operate on generation 4. The example is a deterministic functional demonstration, not production throughput or crash-recovery evidence.

**Implementation trail:** `DocumentKey`, `DocumentMutationResolverProfile`, `ResidentTankerKernel` key methods, `ResidentDocumentKeyLookupIndex`, `ResidentPersistentDocumentKeyIndexCodec`, writer/reader, document-key persistent tests, and `DocumentKeyLifecycleCommand`.
