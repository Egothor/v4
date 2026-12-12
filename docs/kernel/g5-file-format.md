# Persistent G5 postings: a byte-level field guide

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

**G5** is the name used here for the persistent page-and-lane postings layout in a resident barrel (`.gdbb`). Each logical posting page has separate byte streams for document IDs and occurrence counts. A positional page also stores inline positions, references to a separate position file, or both.

The layout has three nested addresses: a **file offset** locates a named region inside the `.gdbb` barrel; a **payload offset** locates one logical posting page inside the payload region; a **lane offset** locates encoded document, occurrence-count, or position-reference bytes inside that logical page. Each address is interpreted relative to its own layout region. Applications integrate through the [public API](public-api.md). This chapter describes an internal, versioned byte format.

Read the [posting layout comparison](posting-layout.md) when working with compact resident slices. The [two-page construction](#worked-construction-one-term-two-codecs-two-pages) shows how the G5 page budget and encoded payload advance separately.

## What is stored in each file

<div class="eg-tech-diagram" markdown="1">

![Published generation pointers and the files containing authoritative or optional index evidence.](assets/images/g5-file-topology.svg){ width="100%" }

</div>

*Figure 1 — The manifest pins a barrel collection and live-document state; positions and sidecars have distinct ownership and use.*

The barrel is the physical index unit and is immutable after publication. `CURRENT` and the manifest determine what a new reader sees; an already-open reader pins its manifest generation. The primary `.gdbb` barrel is authoritative for postings, document identity, result metadata, and field-length evidence. The `.gdbpos` artifact is authoritative when positional evidence is declared. [Hierarchical skip directories](skip-directory.md) are separate, optional navigation sidecars. See [persistence and recovery](persistence.md) for publication and cleanup.

## The `.gdbb` region map

<div class="eg-tech-diagram" markdown="1">

![Exact G5 primary-barrel regions in byte order, with record sizes and roles.](assets/images/g5-region-map.svg){ width="100%" }

</div>

*Figure 2 — Fixed-width navigation metadata precedes payload bytes. Optional canonical term evidence appears only when emitted; the footer covers all preceding bytes.*

All multibyte values use little-endian byte order. The 128-byte header records magic `0x47444242`, major/minor `0/5`, byte-order marker `0x4C453030`, file length, barrel ID and generation, `maxDoc`, page target, region-table offset/count, term/page/slice counts, payload length, checksum kind, codec-format ID `1`, and G5 layout-format ID `2`. The numeric magic appears as bytes `42 42 44 47` on disk. A reader validates version, byte order, sizes, region bounds, and checksum before trusting payload.

Each region-table entry is `kind:u32, reserved:u32, fileOffset:u64, byteLength:u64`. Current G5 emits these region kinds: term table 3, physical-page directory 4, logical-page (slice) directory 5, empty frame directory 6, payload 7, document identity 11, document metadata 13, scoring statistics 15, optional canonical term evidence 12, and footer 10. The footer has magic, checksum kind, reserved field, footer offset, and CRC32C. CRC32C covers header through the last pre-footer region; it detects accidental corruption, not malicious tampering.

### A measured example

The direct-index example generated in this checkout has one document, ten distinct field-term keys, ten logical pages, one physical page, and a ten-byte payload. Its `build/docs-direct-index/barrel-0-0.gdbb` file is 2,487 bytes:

| Region | File offset | Bytes | End, exclusive |
| --- | ---: | ---: | ---: |
| Header | 0 | 128 | 128 |
| Region table | 128 | 216 = 9 × 24 | 344 |
| Term table | 344 | 400 = 10 × 40 | 744 |
| Physical-page directory | 744 | 16 | 760 |
| Logical-page directory | 760 | 1,120 = 10 × 112 | 1,880 |
| Frame directory | 1,880 | 0 | 1,880 |
| Payload | 1,880 | 10 | 1,890 |
| Document identity | 1,890 | 180 | 2,070 |
| Document metadata | 2,070 | 253 | 2,323 |
| Scoring statistics | 2,323 | 132 | 2,455 |
| Footer | 2,455 | 32 | 2,487 |

The payload bytes are `01 01 01 01 01 01 01 01 01 01`: each one-posting list selects the contiguous codec, needs no doc-ID lane bytes, and writes occurrence count 1 as one Pack7 byte. The physical page's **budget accounting** charges each logical page 112 structural bytes plus one payload byte, or 1,130 charged bytes under a 4,096-byte target. The 112-byte records are physically in the directory, and the payload contains only ten bytes. The target is a packing budget, not padding emitted into the file.

The [query-workload guide](posting-layout.md#where-g5s-layout-helps) explains how page lanes serve membership, ranked, phrase, and proximity paths. The measured file above demonstrates why a G5 page target must not be read as a fixed disk-block length.

## From `FieldTermKey` to an encoded lane

A 40-byte term-table record contains `fieldId:u32` at 0, reserved zero at 4, the 128-bit term hash as two 64-bit words at 8 and 16, `firstPage:i32` at 24, `pageCount:u32` at 28, `postingCount:u32` at 32, and reserved zero at 36. Exact lookup computes the numeric field-term identity, locates that term record, and follows only its logical-page range. The optional local lexicon serves enumeration; exact lookup does not depend on it.

The 16-byte physical-page record contains `budgetStart:u32`, `usedBudgetBytes:u32`, `remainingBudgetBytes:u32`, and reserved zero. `budgetStart` is the cumulative **charged** size of earlier physical pages; it is not an offset into the compact payload region. The writer charges both each 112-byte logical descriptor and its encoded payload against the page target, although the descriptor is stored in the separate directory. Several term-owned logical pages can share one physical page. A frequent term can occupy several logical pages, possibly in several physical pages. Neither arrangement changes term ownership.

<div class="eg-tech-diagram" markdown="1">

![Exact byte groups of a 112-byte G5 logical-page descriptor and the three payload lanes it addresses.](assets/images/g5-page-descriptor.svg){ width="100%" }

</div>

*Figure 3 — The descriptor sits in `SLICE_DIRECTORY`; its offsets address lane bytes in the separate `PAYLOAD` region. The file-address equation is shown below the diagram.*

The 112-byte logical-page record consists of 24 little-endian 32-bit words and two reserved 64-bit words:

| Relative bytes | Stored fields | Use |
| --- | --- | --- |
| 0–15 | term index, physical-page index, payload offset, page budget offset | Owner and placement. |
| 16–31 | logical length, payload length, structural bytes, doc codec ID | Logical length = 112 + payload length; structural bytes = 112. |
| 32–47 | value codec ID, position mode, flags, posting count | Value codec 1 is occurrence-count Pack7. |
| 48–63 | base, first, last, next-page-first local doc ID | Bounds and page-to-page navigation; no next page is -1. |
| 64–79 | doc lane offset/length, value lane offset/length | Intervals relative to this logical page's payload start. |
| 80–95 | position lane offset/length, two reserved words | Optional positional evidence. |
| 96–111 | two reserved 64-bit words | Zero in the current writer. |

For payload region start \(A_P\) and descriptor payload offset \(o\), the page's first encoded byte is \(A_P+o\). A lane with relative offset \(r\) and length \(n\) occupies \([A_P+o+r,A_P+o+r+n)\). The current writer places doc, value, then position lanes contiguously. The 112-byte descriptor is **not** inside this interval. Structural fields, including hashes, page IDs, offsets, lengths, flags, and codec IDs, are fixed-width metadata and never use Pack7.

## The three G5 document-ID codecs

The default `ResidentG5DocIdCodecProfile.defaults()` enables all three stable codecs for **new persistent barrels**. An explicit profile can restrict the set, including `deltaOnly()`. The selected codec ID is recorded separately for each logical page. Reopening an existing barrel reads that ID; a newly selected open profile does not reinterpret existing bytes.

<div class="eg-tech-diagram" markdown="1">

![Exact document-lane byte examples for contiguous, bitmap, and delta Pack7 G5 logical pages.](assets/images/g5-codec-lanes.svg){ width="100%" }

</div>

*Figure 4 — The page descriptor carries the first document ID and codec ID. The byte lanes sit in the payload region, in document/value/optional-position order.*

| ID | Eligibility and document-lane bytes | Decode |
| ---: | --- | --- |
| 3, contiguous all | IDs exactly `firstDocId + ordinal`; **zero bytes** | Synthesize ID from descriptor and ordinal. |
| 2, bitmap | \(8\lceil u/64\rceil\) bytes for span \(u=d_n-d_1+1\); little-endian 64-bit words | Enumerate set bits; add bit offset to `firstDocId`. |
| 1, delta Pack7 | Encode positive gaps **after** the first ID | Start at `firstDocId`; add each decoded gap. |

Bitmap bit zero represents the first document. For IDs 100, 102, 104, 106, bits 0, 2, 4, 6 give `0x55`, followed by seven zero bytes. This short list would actually favor delta bytes; the diagram illustrates the encoding, **not the default choice**. The codec selection test verifies that a denser noncontiguous list of 18 IDs in span 23 chooses an eight-byte bitmap; IDs 0, 1000, 2000 choose delta; contiguous IDs 0–7 choose the empty lane.

Pack7 stores unsigned values in least-significant 7-bit groups with bit 7 set on all but the last byte. For example, 900 becomes `84 07`, and 1000 becomes `e8 07`. The decoder rejects truncation, noncanonical longer forms, overflow beyond nonnegative Java `int`, zero subsequent gaps, and out-of-bounds lanes. Every posting still has a **separate positive occurrence-count Pack7 value**. That value is term frequency, not a stored TF-IDF or BM25 score; scoring uses this evidence and separate statistics at query time. A document codec does not encode frequencies or structural addresses.

### Deriving the selected representation

For \(n\) postings with span \(u\), write \(V=\sum_{j=1}^n\ell_7(f_j)\) for occurrence-count bytes and \(P\) for position-lane bytes. The three document costs are

\[
D_\mathrm{delta}=\sum_{j=2}^{n}\ell_7(d_j-d_{j-1}),\qquad
D_\mathrm{bitmap}=8\left\lceil\frac{u}{64}\right\rceil,\qquad
D_\mathrm{contiguous}=0\quad\text{only if }u=n.
\]

The first ID is already in fixed-width page metadata. For a physical page with remaining logical budget \(B\), an enabled codec is feasible when \(112+D_c+V+P\leq B\). The writer extends the candidate logical page while at least one enabled representation fits. When no codec can extend the current logical page, the first rejected posting starts the next logical-page candidate against the remaining physical budget. If even one posting cannot fit that remainder, the writer opens a new physical page; a posting that cannot fit an empty physical page is rejected. Among feasible codecs for the accepted slice, choose the fewest encoded bytes. Equal-byte ties use deterministic traversal-cost order **contiguous, bitmap, delta**, then advance cost and codec ID. These costs are fixed ordinal tie-breaks in code, not measured latency.

This explains per-page variation: a dense prefix and sparse tail of one term can have different codec IDs. The decision occurs during immutable-barrel construction. The query loop reads the descriptor; it performs no SPI registry lookup per hit.

### Worked construction: one term, two codecs, two pages

Consider an **illustrative, non-positional** list with frequency one on local document IDs \(0,1,\ldots,31,1000,2000,3000,4000\), a 144-byte page target, and the default profile enabling all three document-ID codecs. This is a calculation from the writer rules above, not a captured barrel fixture. It deliberately makes the boundary and codec transition visible.

```mermaid
flowchart LR
  T["Term row<br/>firstPage = 0<br/>pageCount = 2"] --> A["Logical page 0<br/>IDs 0–31<br/>codec 3 · contiguous"]
  T --> B["Logical page 1<br/>IDs 1000, 2000, 3000, 4000<br/>codec 1 · delta Pack7"]
  A --> P0["Physical page 0<br/>budget 144 / 144"]
  B --> P1["Physical page 1<br/>budget 122 / 144"]
  A --> R0["PAYLOAD [0, 32)<br/>32 frequency bytes"]
  B --> R1["PAYLOAD [32, 42)<br/>6 doc + 4 frequency bytes"]
```

*Figure 5 — A term owns both logical descriptors. Physical pages account for descriptor plus payload bytes, while the actual encoded lanes form a separate, tightly packed 42-byte payload region.*

| Field | Logical page 0 | Logical page 1 |
| --- | ---: | ---: |
| Physical page index; page budget offset | `0`; `0` | `1`; `0` |
| Posting count; first/last ID | `32`; `0`/`31` | `4`; `1000`/`4000` |
| Next-page-first ID | `1000` | `-1` sentinel |
| Selected document codec; document lane | `3`; zero bytes | `1`; `e8 07 e8 07 e8 07` |
| Value lane | 32 bytes of `01` | 4 bytes of `01` |
| Payload offset; payload length | `0`; `32` | `32`; `10` |
| Logical length charged to page | \(112+32=144\) | \(112+10=122\) |

The first 32 IDs form a contiguous page: the descriptor gives the first ID and the document lane is empty. Trying ID 1000 in the same page makes the list noncontiguous. Its delta lane would then need 31 one-byte gaps plus a two-byte gap, and its 33 frequency values need 33 bytes: \(112+33+33=178>144\). The bitmap is larger still. The writer therefore seals page 0 and retries ID 1000. Because its physical page has no remaining budget, it opens physical page 1. The four sparse IDs on that page have three 1000-sized gaps, encoded as `e8 07` each; \(112+6+4=122\) fits. The physical-page directory records budget starts `0` and `144`, used sizes `144` and `122`, and remaining sizes `0` and `22`. Those budget starts are **not** payload offsets: the second logical descriptor addresses payload byte 32.

For `advanceTo(2000)`, the cursor can reject page 0 from its last-ID bound 31, open page 1, initialize from first ID 1000, decode the first positive gap to 2000, and read that posting's frequency from the corresponding ordinal in the value lane. It must not treat a document-lane byte position as a value-lane ordinal. The current compact cursor also has dense-page seek optimizations for contiguous and bitmap pages; the persisted descriptor and lane bounds remain authoritative.

A separate packing case demonstrates shared physical pages: under a 256-byte target, two different one-posting terms with frequency one each charge \(112+1=113\) bytes. Their logical descriptors can occupy offsets 0 and 113 within one physical-page budget (226 used), while each term still has its own term-table range and one payload byte. Sharing the physical-page budget never merges posting ownership.

The compact **in-memory** resident slice encoder has different byte accounting: its bitmap is byte-granular at \(\lceil u/8\rceil\), and its delta stream includes the first absolute local ID. These compact-slice rules must not be used to predict G5 `.gdbb` bytes. The persistent writer reconstructs G5 pages from posting evidence.

## Position evidence and the third lane

The page's position mode is none (0), external (2), or mixed (3). An external position lane stores Pack7 `.gdbpos` file-absolute record offsets: first offset absolute, subsequent offsets as positive deltas **within that page**. The standalone `.gdbpos` artifact has a 128-byte header bound to its owner barrel and a 32-byte footer; its records contain position counts and increasing positions encoded with Pack7. It does not duplicate term/doc identity in each record.

Mixed mode starts the position lane with a bit selector of \(\lceil n/8\rceil\) bytes. A set bit marks an inline record: Pack7 position count, first absolute position, then positive position deltas. An external selection occupies a fixed four-byte slot in the mixed lane and refers to a record in `.gdbpos`. Selection respects configured maximum inline position count and inline byte budget. Ordinary exact/Boolean traversal can use the document and occurrence lanes; phrase and ordered-proximity verification read positions for candidates. See the [positional evidence byte map](position-evidence.md) and [query execution](query-and-lifecycle.md).

The [positional-mode planner and worked two-file example](g5-position-mode-planner.md) derives the actual default mixed/external decision, byte counts, and sidecar retention. The default optimized-mixed policy can choose a slightly larger primary lane to keep a short record inline; smallest document-lane bytes alone do not describe the complete layout decision.

## Space, work, and validation

Let \(T\) be field-term keys, \(Q\) physical pages, \(L\) logical pages, \(R\) region records, and \(P\) payload bytes. Before document evidence and positional artifacts, the primary file uses

\[
128+24R+40T+16Q+112L+P+32\quad\text{bytes}.
\]

The frame-directory region currently contributes zero bytes. The 112-byte page descriptor is a deliberate navigation cost: splitting every posting into its own page would squander space despite tiny payloads. Sequential decoding of a chosen page takes \(O(n)\) posting work for delta or contiguous lanes, and \(O(n+u/64)\) bit/word work for a bitmap; storage is \(O(L+P)\) beyond term and document tables. The precise latency depends on cache misses, skip structure, and query mix, not just compressed size.

A reader must validate file and region bounds, owner, supported codec/mode, nonoverlapping lane intervals, declared posting count, strictly increasing local IDs, `maxDoc` bounds, position-reference agreement, and checksums. Every query path also enforces live-document state; immutable postings of deleted documents can remain physically present until maintenance. A corrupt page must fail rather than yield plausible partial hits.

**Evidence trail:** `ResidentPersistentBarrelWriter`, `ResidentPersistentG5PrimaryLayout`, `ResidentDeltaPack7CodecV0`, `ResidentG5DocIdCodecProfile`, `ResidentPersistentPositionsArtifact`, `ResidentPersistentG5DocIdCodecSelectionTest`, and `ResidentPersistentG5PrimaryMalformedLayoutTest`. The measured offsets come from the generated direct-index artifact in this checkout; build artifacts are not published as reference fixtures.
