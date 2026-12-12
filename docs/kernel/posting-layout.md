# Posting layout: pages, slices, lanes, and codecs

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

Start by identifying the writer. Both writers group one term's postings into independently encoded units, but their bitmap and placement rules differ.

| Compact resident slice | Persistent G5 logical page |
| --- | --- |
| Bitmap uses one bit per possible ID in the span, packed eight bits per byte. | Bitmap stores the span in little-endian 64-bit words. |
| The slice directory records the first ID. In delta encoding the lane starts with that absolute ID, followed by gaps. | The logical-page descriptor supplies `firstDocId`. In delta encoding the lane contains only the subsequent gaps. |
| The in-memory directory tracks the slice's payload offset and document-lane length. | The 112-byte descriptor in `SLICE_DIRECTORY` locates the page in `PAYLOAD` and identifies each lane. The physical page's `budgetStart` counts charged bytes separately. |

For IDs `100, 102, 104, 106`, the compact bitmap uses one byte and a G5 bitmap for the same span uses one 64-bit word. For a G5 page holding these four IDs, the smaller delta lane wins under the default codec profile. The [G5 worked construction](g5-file-format.md#worked-construction-one-term-two-codecs-two-pages) also shows how placement differs from accounting. Its second physical page has `budgetStart = 144`, and the logical page on it starts at byte 32 of `PAYLOAD`.

## Four different units

The word *page* is often overloaded. EGOTHOR separates the following units so that storage placement does not accidentally dictate term ownership or decoding semantics.

| Unit | Owns | Purpose |
| --- | --- | --- |
| Barrel | Local document IDs, posting dictionary, immutable published evidence | Physical index and publication unit. |
| Physical page | A bounded packing budget that may charge several term-owned logical pages | Controls page grouping and occupancy; in G5 the charged descriptor bytes and encoded payload live in separate file regions. |
| Posting slice or logical page | Exactly one `FieldTermKey` and explicit bounds | Navigable portion of one inverted list. |
| Codec frame or lane | One owner's encoded document, frequency, or position-reference evidence | Decode and optional skip granularity. |

![Conceptual physical-page budget grouping three independently encoded, term-owned slices; actual G5 descriptors and payload occupy separate file regions.](assets/images/posting-page-anatomy.svg){ width="100%" }

*Figure 1 — A conceptual packing budget, supported codec choices, and the separate positional artifact.* Colors identify logical ownership. The box is **not** a contiguous G5 file interval: G5 stores fixed-width descriptors in `SLICE_DIRECTORY` and their compact encoded lanes in `PAYLOAD`. The two writer paths also have different byte accounting. The directory identifies the requested slice without scanning another term's payload.

A physical-page budget can group slices from different terms because every slice's start, length, owner, and codec are recorded outside the encoded payload. One term can occupy multiple slices. A frame belongs to one slice and therefore one term. Structural fields such as offsets, sizes, codec IDs, flags, and checksums are fixed-width metadata; Pack7 is used only for suitable payload values. The physical page is not the term dictionary and is not the unit of semantic ownership. In G5, the page directory's start field advances by **charged descriptor-plus-payload bytes**; it is not an address into `PAYLOAD` or a promise of contiguous file-page I/O.

## Verified compact resident selection

The compact resident posting writer splits each sorted term list into slices under a byte target. For a candidate slice with \(n\) postings, first and last local document IDs \(d_1\) and \(d_n\), and span \(u=d_n-d_1+1\), it compares three document-lane representations:

\[
S_{\mathrm{range}}=0\quad\text{if }u=n,\qquad
S_{\mathrm{bitmap}}=\left\lceil\frac{u}{8}\right\rceil,\qquad
S_{\mathrm{delta}}=\sum_{j=1}^{n}\ell_7(\delta_j).
\]

Here \(\delta_1=d_1\), \(\delta_j=d_j-d_{j-1}>0\) for \(j>1\), and \(\ell_7(x)\) is the unsigned Pack7 byte length of \(x\). The range case needs no document-lane bytes because the directory's first ID and count determine every ID. For noncontiguous IDs, the writer selects bitmap when its byte count is strictly smaller than the delta stream; otherwise it selects delta. Ties are deterministic. Every representation still writes a positive Pack7 frequency per posting. These statements follow the compact writer's `ResidentSliceDocuments.laneBytes` and `ResidentEncodedPostingIndex.appendEncodedSlice`, not an assumption about all resident formats.

This is **local selection**. Two slices of the same term can have different density and receive different document codecs. The slice boundary and physical-page budget influence which local patterns are compared. Page packing can put several small term-owned slices in one physical page. A frequent term is not assigned one universal codec merely because its first slice is sparse.

For example, consider sorted local IDs `100, 101, 102, 103`: \(u=n=4\), so the range document lane is empty. For `100, 102, 104, 106`, \(u=7\), so a bitmap needs one byte; its delta stream needs several. For sparse IDs separated by thousands, bitmap span grows while Pack7 deltas stay bounded by the gap sizes. These examples illustrate the decision rule; actual slice limits and metadata costs determine the final layout.

### What the current persistent G5 writer does

The persistent G5 writer **does select a document codec per logical page**. `ResidentPersistentG5PrimaryLayout.previewPage` evaluates enabled delta Pack7, bitmap, and contiguous candidates under the remaining physical-page budget. The default `ResidentG5DocIdCodecProfile.defaults()` enables all three. The separate `ResidentG5LogicalPagePlanner` class is a delta-only synthetic planner and is **not** the authoritative persistent writer path. This distinction matters: its narrower output must not be used to describe a `.gdbb` file. A reader uses the recorded per-page codec ID and rejects unsupported or malformed layouts; it never guesses from payload bytes.

Positional fields use separate authoritative positional evidence when the external mode applies. A primary posting page carries document and occurrence-count lanes plus references to position records; phrase and ordered-proximity verification reads the required records after document candidates are identified. The separate positional artifact is manifest-bound and required when the layout declares it. This avoids forcing exact or ordinary Boolean traversal to decode every position list.

## Cost model and why one codec cannot dominate

Let \(n\) be postings in a slice, \(u\) its document-ID span, and \(f_j\) its positive frequencies. Ignoring fixed structural metadata, compact payload size is

\[
S_{\mathrm{payload}}=S_{\mathrm{doc}} + \sum_{j=1}^{n}\ell_7(f_j),
\]

where \(S_{\mathrm{doc}}\) is selected from the *eligible* range, bitmap, and delta cases above. In other words, the total is the chosen document-lane bytes plus the frequency-lane bytes; no global minimum over an ineligible range candidate is implied. A slice directory adds \(O(1)\) fixed-width metadata per slice, so splitting a list into \(s\) slices costs \(O(s)\) metadata entries. Physical-page packing trades budget underfill against metadata overhead and the grouping of logical pages; actual I/O locality depends on the separate serialized regions, reader mode, and storage cache.

Sequential decode is \(O(n)\) in the number of posting records produced, with different constants and skip behavior. A bitmap may scan bytes for empty positions but can exploit word operations; delta decoding reads variable-length integers; a range synthesizes IDs from bounds. The choice should consider read costs as well as payload bytes. Neither a smaller file nor a fewer-byte lane automatically yields a faster query on all hardware or all term distributions.

The separate G5 lanes also provide a clean boundary for future SIMD experiments: a decoder can fill primitive document-ID and occurrence-count buffers, after which filtering or scoring can operate on homogeneous values. Contiguous and bitmap representations offer more direct word-oriented operations. Pack7's variable-length groups require validated decoding and are not directly a fixed-width vector array. The [SIMD readiness and adoption policy](scoring-and-cost.md#simd-readiness-and-java-vector-api-adoption) distinguishes this architectural opportunity from an implemented Vector API scorer or a measured performance gain.

A posting layout planner belongs to the control plane. It makes a deterministic selection while building or rewriting an immutable barrel. Per-posting decoding reads a prevalidated descriptor and follows the selected implementation; it does not call an SPI registry for every hit. For any proposed additional codec, evaluate payload bytes, directory bytes, page utilization, decode branches, skip latency, cache misses, and write cost on the same corpus and query trace.

## Exact lookup and validation

The query computes a deterministic term identity from the analyzer and normalized bytes, then forms a numeric `FieldTermKey` with the field ID. The barrel's dictionary locates term-owned slices through fixed-width structural metadata. A global lexicon is not required for exact lookup; optional local lexicons support enumeration operations such as prefix expansion. A reader validates bounds, owners, monotonic IDs, codecs, checksums, and version compatibility at the appropriate open or access stage. A corrupt slice must not turn into a plausible partial hit list.

The posting payload contains barrel-local `localDocId` evidence. A public document key or optional logical `globalId` is not embedded as physical routing in every posting. During replacement, source live documents are remapped to target-local IDs; the manifest publishes the replacement barrel atomically for new readers while existing readers retain their pinned generation.

## Where G5's layout helps

A G5 logical page keeps the evidence for one `FieldTermKey` in navigable lanes: a document-ID lane, one positive occurrence count per posting, and—when the field is positional—a position lane. A short position record can be **inline in the same compact logical-page payload** as the document and occurrence lanes. The descriptor identifies each lane by offset and length; long records can instead be referenced in `.gdbpos`. This arrangement is especially useful when a query needs more than document membership, yet should inspect positions only for document-level candidates.

![G5 document, occurrence-count, and position lanes feeding membership, phrase, and ranked query paths.](assets/images/g5-workload-paths.svg){ width="100%" }

*Figure 2 — Evidence locality and query-specific work.* An inline position record shares the logical page's compact payload with document IDs and occurrence counts. The fixed-width descriptor is stored in a separate directory; the figure does not imply a padded 4 KiB disk block or one physical read per query.

| Query or data pattern | Evidence and execution path | Why this layout is useful |
| --- | --- | --- |
| Exact and membership-only Boolean | Locate the term's pages, traverse document IDs, enforce `liveDocs`, and combine candidate IDs. | Position verification and score calculation are unnecessary for this path. The page descriptor permits term-local navigation without scanning other terms' payloads. |
| Phrase and ordered proximity | First align document candidates, then inspect the required ordered positions for those candidates. | Short position records can be read from the same logical-page payload as the corresponding posting. External records remain addressable through the page's references. Candidate filtering can avoid positional work for documents that fail the document-level predicate. |
| Ranked term and Boolean search | Read occurrence counts and the required term and document statistics, then calculate TF-IDF or BM25 contributions and retain the requested top-\(k\) window. | Frequency evidence is adjacent to document evidence in the logical payload. Scores can reflect the selected query model without storing a fixed score on every posting. |
| A term whose local-ID density changes | Divide the list into logical pages and select contiguous, bitmap, or delta Pack7 for each page. | The document-ID representation can follow local density while the directory preserves ownership and bounds. |

### A phrase workload in numbers

Suppose one barrel has 10,000 documents containing term A, 1,000 containing term B, and only 100 containing **both**. A two-term phrase query first uses document-ID evidence to find those 100 candidates; it need not verify positions for the other documents. For each candidate, it checks the required ordered positions. If the needed records are short enough to be inline, their bytes are already in the corresponding logical-page payload; external records require a `.gdbpos` reference. This is an **illustrative workload**, not a measured latency claim or an assertion that only five or any other fixed number of the 100 candidates will satisfy the phrase.

Let \(C\) be the document candidates and \(v_{t,d}\) the number of positions actually inspected for term \(t\) in candidate \(d\). The positional verification work is proportional to the inspected values, \(V=\sum_{d\in C}\sum_{t\in q}v_{t,d}\), in addition to the document-list traversal. The layout is particularly useful when \(|C|\) is small relative to the posting-list lengths and many candidate records remain inline. When nearly every document co-occurs or records are long and external, the query must inspect substantially more positional evidence; the benefit shrinks.

### Inline positions and locality

With the default positional profile, **all positions of one posting** may be inline when the record has at most **16 positions** and its Pack7 bytes fit the remaining inline budget. At the default 4,096-byte page target, that budget is \(\lfloor0.20\times4096\rfloor=819\) encoded bytes **per logical page**, shared by its inline records. It is not a limit of 819 position values, nor does a posting with 17 positions keep its first 16 inline: that record is external. See the [position-record layout and selection rules](position-evidence.md#how-many-positions-can-be-inline).

The compact **payload bytes of a logical page** are laid out in document, occurrence-count, and optional position-lane order. For an eligible short record, phrase verification can use inline bytes without following an external `.gdbpos` reference. This is the concrete locality benefit. The 112-byte descriptor, however, lives in `SLICE_DIRECTORY`, and G5's physical-page target is a **charged packing budget**, not a padded or aligned on-disk page. An inline record therefore does not prove that the entire posting arrives in one operating-system read. The current default resident-open path can also eagerly decode posting evidence; on-disk layout alone does not determine every query's I/O or heap use.

### Byte budget and codec choice

For a candidate logical page with \(n\) postings and remaining physical-page budget \(B\), an enabled document codec \(c\) is feasible when

\[
112+D_c(n)+V(n)+P(n)\le B,
\]

where \(D_c\) is the encoded document-ID lane, \(V\) is the occurrence-count lane, and \(P\) is the inline-position or position-reference lane. The writer extends the page while an enabled representation fits, then starts another logical-page candidate. It opens a new physical page only when the next candidate cannot fit the remaining budget. This byte constraint makes the posting count per logical page depend on ID gaps, frequencies, positions, and earlier page occupancy. The [G5 field guide](g5-file-format.md#worked-construction-one-term-two-codecs-two-pages) derives a one-term codec transition and shows ten singleton terms that together charge 1,130 bytes under the default 4,096-byte target while writing only ten payload bytes.

The design favors **selective evidence access** and local representation choices; it does not make every query faster. A phrase with many document-level candidates that fail only after long positional scans can spend substantial \(O(V)\) work verifying positions. External records still require separate evidence access, and additional logical pages cost descriptors and navigation. The useful performance questions are therefore specific: candidate count, positions actually examined, fraction of records inline, external-record reads, decoded bytes, page occupancy, allocations, and tail latency. The [query execution chapter](query-and-lifecycle.md#correctness-conditions-for-positional-queries) and [capacity guide](performance-methodology.md) explain how to account for those costs when comparing settings. No cross-system speed or compression result follows from this layout description alone.

**Implementation trail:** `ResidentEncodedPostingIndex.encodeTermSlices`, `appendEncodedSlice`, `ResidentSliceDocuments`, `ResidentPostingSliceDirectory` for compact resident slices; `ResidentPersistentBarrelWriter`, `ResidentPersistentG5PrimaryLayout`, `ResidentG5DocIdCodecProfile`, `ResidentPersistentG5DocIdCodecSelectionTest` for persistent G5.
