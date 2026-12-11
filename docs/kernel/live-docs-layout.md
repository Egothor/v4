# Live-document state: three representations, one visibility rule

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

An immutable posting can remain on disk after its document is deleted. Every query path must therefore combine posting evidence with the **live-document view from the same manifest generation**. The kernel selects one of three persistent representations for each generation-owned `live-<generation>-<barrelId>.gdbld` file. The representation changes storage and cursor cost, never which documents are visible.

## File layout and owner binding

The `.gdbld` layout is internal and versioned. The public query contract is the live-document predicate.

```mermaid
flowchart LR
 H["96-byte header<br/>magic · version 2.0 · generation · barrel ID · maxDoc · live/deleted counts · representation"] --> P["payload<br/>empty, deleted-ID Pack7 stream, or live bitmap words"]
 P --> F["32-byte footer<br/>offset · CRC32C"]
 classDef meta fill:#e7f0ff,stroke:#265a9a,color:#102f57
 classDef data fill:#e5f6ef,stroke:#138464,color:#124837
 classDef checksum fill:#fff0d9,stroke:#ae6a11,color:#613600
 class H meta
 class P data
 class F checksum
```

The header uses little-endian fields. Offsets 0–28 contain eight 32-bit words: magic `0x47444C44`, major version `2`, minor version `0`, byte-order marker, header length `96`, flags, checksum kind, and representation ID. Offset 32 stores total file length as `u64`; 40 and 48 store manifest generation and barrel ID as `u64`. Offsets 56, 60, 64, and 68 hold `maxDoc`, live count, deleted count, and payload length as 32-bit integers. Remaining header bytes are reserved. The footer carries CRC32C of header and payload. The manifest references the exact generation-owned filename, length, and checksum, so a reader cannot silently substitute a different live-docs file.

| Representation ID | Payload | Runtime lookup on one arbitrary ID | Ordered posting traversal |
| ---: | --- | --- | --- |
| 1: `ALL_LIVE` | Empty | Constant true after bounds validation | Direct pass-through; no per-hit bitset read. |
| 2: `DELETED_DOCID_LIST_PACK7` | Positive deltas of sorted deleted local IDs | Binary search of a bounded decoded `int[]` | Monotone deleted-ID cursor advances with sorted postings. |
| 3: `LIVE_BITSET` | `ceil(maxDoc/64)` little-endian 64-bit words | One indexed bit test | One bit test per candidate or batch lane. |

For the deleted list, the writer starts `previous=-1` and encodes `deletedId−previous`; therefore deleted IDs `1,3` produce Pack7 bytes `02 02`, not `01 02`. A bitset uses bit 1 for live document 1. Its payload is always 8-byte word aligned; for `maxDoc=128` it uses 16 bytes. The deleted list example uses two bytes, subject to the policy thresholds below. All three forms represent the same predicate \(\operatorname{live}(d)\) for \(0\le d<\texttt{maxDoc}\).

## Selection policy and memory bound

For zero deletions, the writer selects `ALL_LIVE`. Otherwise it estimates the encoded Pack7 deleted-list bytes \(D\) and the bitmap bytes \(W=8\lceil\texttt{maxDoc}/64\rceil\). The default `ResidentLiveDocsRepresentationPolicy` permits Pack7 only when it is enabled, \(D\le 0.5W\), the deleted count is at most 65,536, the decoded `int[]` occupies at most 262,144 bytes, and the encoding scratch requirement fits 1 MiB. If any condition fails, `LIVE_BITSET` is selected; an encoded-file resource bound may still reject publication. The explicit `bitsetOnly()` policy chooses bitset for every non-all-live state.

The half-size threshold is a **policy choice**, not a mathematical optimum. A two-byte list for `maxDoc=128` is selected under defaults because \(2\le8\); a 32-byte list of 32 deleted IDs for `maxDoc=64` loses to its eight-byte bitset. Encoding one list and decoding it into a bounded primitive array shifts work from per-hit bit tests to monotone membership checks on ascending postings. Random `isLive(d)` on that decoded list uses binary search; the query fan-out obtains a specialized ascending predicate or batch filter to avoid binary search for every sorted hit.

The representation is chosen when publishing a new generation. A different representation of the **same** logical live set still requires a new manifest generation; rewriting the old `.gdbld` in place would break snapshot isolation. Delete-by-query can publish changed live-docs without rewriting the corresponding immutable `.gdbb` posting barrel. A later compaction can omit deleted document evidence from its new barrel.

## Cost and failure model

Let \(M=\texttt{maxDoc}\), \(D_c\) be deleted count, and \(p\) be sorted candidate postings examined. Persistent payload is 0 for all-live, \(\sum_{j=1}^{D_c}\ell_7(\Delta_j)\) for Pack7, or \(8\lceil M/64\rceil\) for bitset. The decoded deleted-list heap is \(4D_c\) bytes, excluding array header. Random membership is \(O(\log D_c)\) for that list and \(O(1)\) for bitset/all-live; sequential merge of ordered candidates and deleted IDs is \(O(p+D_c)\) worst case and usually stops before the end of the deleted list. All representations still pay the posting traversal cost. A query with many deleted matches may spend substantial work before producing a live result.

On reopen, the reader must reject unsupported version or tag, wrong generation/barrel owner, inconsistent `liveCount+deletedCount=maxDoc`, truncated or noncanonical Pack7, nonincreasing or out-of-range deleted IDs, wrong bitmap length/cardinality, checksum mismatch, and excessive decoded-memory requirements. It must not treat corruption as `ALL_LIVE`: that would resurrect deleted documents. The format-specific validation is a correctness and data-safety boundary, not just a compression detail.

**Evidence trail:** `ResidentPersistentLiveDocsWriter`, `ResidentPersistentLiveDocsReader`, `ResidentPersistentLiveDocs`, `ResidentLiveDocsRepresentationPolicy`, and tests of representation selection and malformed inputs.
