# Catalog pages and source payload segments

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## The physical path of a source read

The byte layouts in this chapter describe the current implementation. Integrators should use the [source-store API](http-api.md) for a supported access contract.

The document store has its own persistent structure. It does not write original source bytes into kernel barrels. Given an operator-configured store root and a domain ID, the store derives a domain directory beneath `domains/<two hash hex characters>/<two hash hex characters>/<domain ID>/`. The shard components come from the SHA-256 digest of the domain ID; they are path distribution, not authority. The selected generation is identified by the domain's `current` file. Its immutable root points to directory pages; those pages select leaf-page chains, which contain the source-key mapping, item/version/file records, labels, and segment descriptors. File-version evidence finally selects a payload record in a sealed segment.

<div class="eg-tech-diagram" markdown="1">

![A source key is resolved through the selected catalog root, directory page, source-key and item/version/file leaves, then a sealed segment record; fingerprints and canonical key equality are checked at the relevant boundaries.](assets/images/catalog-read-path.svg){ width="100%" }

</div>

*Figure 1 — The lookup path.* A hash narrows the source-key search; the catalog still compares canonical source-key bytes when resolving a hash collision. The segment belongs to a publication generation, but a later catalog generation can retain a reference to it.

The root's directory has **six page families**: `SEGMENTS`, `CURRENT_ITEMS`, `ITEM_VERSIONS`, `FILE_VERSIONS`, `SOURCE_KEYS`, and `STORED_LABELS`. Each family has 16 first-level buckets and 256 slots per directory page. The root holds at most 96 directory-page descriptors (six families times 16 buckets). A directory page has 256 fixed 160-byte descriptors; a fixed-width leaf has at most 64 entries. When a slot overflows, immutable leaves form a bounded chain rather than making the entire domain a single fixed-size table. The implementation sets a one-million-page traversal guard on such chains; this is a safety bound, **not** a desirable latency target. Source-key and stored-label leaves use bounded variable records with a slot table instead of treating their nominal 8-byte entry width as a complete record.

!!! note "Current path and historical first slice"
    `KappaDomainStore` calls `KappaScalableCatalogStore` for normal store/read operations. `KappaCatalogStore` and format version 3 also exist as the earlier bounded flat catalog: one 224-byte generation header followed by at most 32 segments, 16 items, 16 item versions and 64 file versions. Those numbers must not be presented as the capacity of the scalable format-4 path. The current source segment is still format version 1 and stores full, uncompressed payload records.

## Artifact and byte map

| Artifact under the domain root | Selected content and ownership |
| --- | --- |
| `current` | Mutable selection pointer. Format 4, 128-byte fixed header plus generation filename. It binds domain, generation sequence and root fingerprint, with its own SHA-256 fingerprint. Maximum accepted length: 256 bytes. |
| `generations/domain-generation-<20-digit sequence>.kdcg` | Immutable format-4 root: 256-byte header plus 160 bytes per present directory-page descriptor. It binds domain, policy fingerprint, generation, accounting and root fingerprint. Maximum root length: \(256+96(160)=15{,}616\) bytes. |
| `catalog-pages/catalog-page-g<generation>-k<kind>-b<bucket>-s<slot>.kpcp` | Immutable format-4 page. `sdir` denotes a directory page; a four-digit slot denotes a leaf. A page starts with a 320-byte header, including kind, bucket, slot, count, entry width, domain binding, page fingerprint, and an optional next-leaf descriptor. |
| `segments/source-segment-g<20-digit owner generation>-s<20-digit segment>.kpsg` | Immutable format-1 payload segment: 160-byte header, 128-byte directory record for each payload, then the payload region. The filename identifies the generation that created it; later generations may select it. |
| `staging/` | Temporary generation, page, segment, and `current` artifacts used during publication. It is not the active catalog. |
| `materialization-mappings-v2/<first-two-token-hex>/<64-token-hex>.dsm` | Durable, adapter-owned source evidence for one `ds:` result-card token. It is outside the selected catalog generation but inside the backed-up source-store domain root. |

The source-store catalog pointer, root and page formats and the source-segment format encode fixed-width integers in **big-endian** byte order and carry a `0x01020304` byte-order mark. Their magic and version fields are checked on decode. The separate adapter-owned `.dsm` mapping also uses big-endian integers but **does not carry that byte-order mark**; its exact layout appears below. A catalog root or page fingerprint is SHA-256 over the artifact with its fingerprint field zeroed. Page descriptors also bind the selected page's length and SHA-256 fingerprint. Source segments have a similarly zeroed-field segment fingerprint and per-record source/stored fingerprints. These fingerprints detect accidental damage and incorrect binding; an unkeyed digest is not a substitute for authorization or a digital signature.

## Durable result-card mapping records

The document-server indexing adapter computes a deterministic 64-character hexadecimal **version-2** materialization token from the domain, canonical source key, and file-entry ID. The backend stores that opaque token in the indexed document key. To materialize a result after a process restart, the document server needs the reverse evidence: canonical source key and file-entry ID. A digest alone cannot reconstruct either value, so the adapter publishes one bounded `.dsm` record per token under the **same domain root** as the source catalog. The two-character directory shard is a path-distribution choice, not an authority boundary. The mapping is checked against the requested token, current domain, and file-entry identity before it can select a source object. A different file entry produces a different token; an existing token-to-file binding cannot be repointed.

The token preimage concatenates: a 32-bit big-endian byte length and UTF-8 bytes of the literal `egothor-kappa-document-server-backed-index-token-v2`; a length-prefixed UTF-8 domain ID; 32-bit source-kind and canonicalization-version codes; a length-prefixed canonical UTF-8 source key; and a length-prefixed ASCII file-entry ID. SHA-256 of those exact bytes becomes the 64 lowercase hexadecimal characters after the reserved `ds:` document-key prefix. Length prefixes separate variable fields unambiguously. Reindexing the same source/file identity retains its token; a different file entry receives a distinct token and therefore a distinct backend document key. The token is deterministic identity evidence, **not** a capability or confidentiality protection for the source key.

| Byte interval | Width | Content |
| --- | ---: | --- |
| `[0, 8)` | 8 | Magic `0x45475448444d4150` (`EGTHDMAP`). |
| `[8, 12)` | 4 | Mapping-record format version `2`. |
| `[12, 44)` | 32 | Raw SHA-256 token bytes represented by the filename's 64 hexadecimal characters. |
| `[44, 48)` | 4 | Source-key kind code. |
| `[48, 52)` | 4 | Source-key canonicalization-version code. |
| `[52, 56)` | 4 | Canonical source-key byte length \(s\). |
| `[56, 60)` | 4 | File-entry ID byte length \(f\). |
| `[60, 60+s)` | \(s\) | Canonical UTF-8 source-key bytes, at most 8,192. |
| `[60+s, 60+s+f)` | \(f\) | ASCII file-entry ID, at most 96 bytes. |
| `[60+s+f, 92+s+f)` | 32 | SHA-256 of every preceding record byte. |

All integers are **big-endian**. Both variable fields must be nonempty; the maximum record length is \(92+8{,}192+96=8{,}380\) bytes. Decode checks magic, version, exact lengths, checksum, filename token, source-key kind/canonicalization, domain-bound recomputation of the token, and file-entry syntax. An invalid existing record or unexpected nonregular file fails closed; an unknown token yields no source evidence. The checksum detects damage, while the domain/token check binds identity. Authorization still occurs at the source-object boundary. **The record contains a canonical source key in readable bytes**; protect the source-store volume and its backups accordingly. Do not copy mapping records into public diagnostics.

```mermaid
flowchart LR
    I[Authorized index-current handoff] --> R[Encode token-bound mapping]
    R --> T[Write private staging file; force file]
    T --> P[Atomic rename to .dsm; force directory]
    P --> W[Submit target-index write]
    W --> Q[Later search or restart]
    Q --> V[Open and verify .dsm]
    V --> A[Check token scope and source label]
    A --> C[Materialized card]
```

*Figure 2 — Mapping publication and read order.* The mapping is durable **before** the target-index write. The source store and backend index do not share a transaction; if the target write outcome is uncertain, a published mapping cannot change the file-entry identity of an existing hit. An ordinary card read opens and verifies one record, with \(O(s+f)\) time and space for its bounded bytes and digest; startup counts published records against a configured capacity. The current implementation does not cache resolved mappings. Therefore result-card latency includes a small file read per card, and operators should measure this on their own storage before setting search latency objectives. Directory-force support is required for publication; an unsupported filesystem fails the indexing handoff closed. The registry serializes requests only within one runtime; deploy **one writer per domain root** rather than sharing a writable root between document-server processes. A coherent backup must include the mapping directory with the source store and backend index.

### A segment with two source payloads

For two payloads of lengths \(x_0\) and \(x_1\), with the default no-alignment policy, the segment layout is:

| Byte interval | Length | Contents |
| --- | ---: | --- |
| `[0, 160)` | 160 | Magic, version 1, big-endian marker, total length, domain binding, owner generation, segment sequence, record count, directory and payload-region bounds, segment fingerprint, reserved zeros. |
| `[160, 288)` | 128 | Record 0: ordinal 0, relative payload offset 0, stored/original lengths \(x_0\), full-payload kind, no-compression kind, two 32-byte fingerprints, reserved zeros. |
| `[288, 416)` | 128 | Record 1: ordinal 1, relative payload offset \(x_0\), stored/original lengths \(x_1\), kinds, fingerprints and reserved zeros. |
| `[416, 416+x_0)` | \(x_0\) | Source bytes for record 0. |
| `[416+x_0, 416+x_0+x_1)` | \(x_1\) | Source bytes for record 1. |

The general no-alignment size is \(160+128n+\sum_{i=0}^{n-1}x_i\). An explicit alignment policy may insert zero padding before a payload, so the directory's **relative** offsets, rather than a presumed concatenation, determine where bytes start. The current codec accepts 1–1,024 records and at most 64 MiB total per segment. The current domain store further limits a store operation to 16 files, 1 MiB per file, and 4 MiB total source payload. These are implementation bounds, not suggested production corpus sizes.

A file-version record in a leaf is 576 bytes in the fixed-width part. It carries item, item-version, file-entry and file-version identities; file ordinal and segment record ordinal; owner generation and segment sequence; payload offset and stored/original lengths; and source/stored SHA-256 fingerprints. Thus a catalog reference can be checked against the selected segment directory before returning bytes. `openSegmentShallow` reads the 160-byte header and the directory, while a requested payload read seeks directly to `payloadRegionOffset + record.payloadOffset` and verifies the returned bytes' fingerprint. A full segment open validates the complete segment and all record fingerprints; a shallow open does not claim that all payload bytes were inspected.

## Publication and failure boundary

```mermaid
sequenceDiagram
    participant W as Store operation
    participant S as Segment files
    participant P as Catalog pages
    participant G as Generation root
    participant C as current
    W->>S: Write, force, validate, seal new segment
    W->>P: Write and seal changed immutable pages
    W->>G: Write, force, validate, seal new root
    W->>C: Write and validate staging pointer
    W->>C: Replace current pointer
    Note over C: New generation becomes selected
```

*Figure 3 — Publication order.* The code records directory-force outcomes as evidence; platform filesystem guarantees remain conditional. The `current` replacement is the logical selection step. A sealed artifact that is not selected by a valid current root is not automatically active; cleanup later classifies active, retained, orphan and suspicious artifacts. Never repair by picking the numerically greatest filename from a directory.

On reopen, the store validates the current pointer, selected root sequence and fingerprint, and referenced directory pages. A source read then follows selected leaf records and validates its segment reference and requested payload. A broken active reference fails closed. Earlier roots and segments may remain for historical versions and retention. Cleanup is explicit maintenance, not a logical commit or substitute for recovery. Backups must preserve a mutually consistent current pointer, selected root/pages, referenced segments, historical roots required by retention, and audit evidence; a copied `current` file alone is useless.

## Cost model and limits of the model

Let \(n\) be the number of records in a segment, \(x\) the requested payload length, \(c\) the number of leaf pages in the selected slot chain, and \(e_j\le64\) the entries examined in leaf \(j\). A lookup has constant directory depth, but its catalog work is \(O(\sum_{j=1}^{c} e_j)\) with the present linear scans within leaf chains. Its returned-byte transfer and SHA-256 verification are \(\Theta(x)\), with \(O(x)\) returned heap space because the current reader materializes a `byte[]`. Shallow segment metadata work is \(O(n)\) bytes and directory parsing; it does not read all payloads. Opening a generation validates selected directory pages, so its work also depends on the number of present page families/buckets, not only the requested key.

The first two hash levels spread ordinary cases across \(16\times256=4{,}096\) slots **per family**, but hashing does not give a worst-case constant-time guarantee. A hot slot or adversarial collision increases \(c\); source-key equality still compares canonical bytes. The fixed 64-entry leaf and 1,000,000-page traversal bound prevent unbounded *single-page* growth, not a guarantee of low latency under skew. The segment encoder currently constructs a complete byte array and the full-validation path reads the whole bounded segment. Capacity planning should use current measured segment/catalog counts and payload sizes rather than extrapolating only the asymptotic formula.

**Implementation trail:** `KappaDomainStore`, `KappaScalableCatalogStore`, `KappaScalableCatalogFormat`, `KappaCatalogPageKind`, `KappaCatalogPageDescriptor`, `KappaSourceSegmentFormat`, `KappaSourceSegmentStore`, `KappaDomainCatalogLayout`, `KappaCatalogFormat` and their persistence tests.
