# Positional evidence: G5 lanes and the `.gdbpos` artifact

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## Two files, one owned posting

The primary `.gdbb` barrel owns the `FieldTermKey`, logical page, local document ID, frequency, and a position-reference lane. When a posting's positions are external, the lane points into a companion authoritative `.gdbpos` artifact bound to that exact barrel ID, generation, length, and checksum. The position artifact is a **sequential record stream**: it does not repeat the term hash, field ID, local document ID, or a standalone lookup dictionary. Its record order and primary-page references supply ownership. A reader must not scan it and infer a term or document from record order alone.

~~~mermaid
flowchart LR
  T[".gdbb term row<br/>FieldTermKey"] --> P["logical G5 page<br/>doc/value/position lanes"]
  P -->|inline selector bit| I["inline position count<br/>first value + positive deltas"]
  P -->|external reference offset| X[".gdbpos record<br/>count + values"]
  P -->|frequency| V["posting occurrence count"]
  X --> C["phrase/proximity verifier"]
  I --> C
  V --> C
~~~

*Figure 1 — The primary descriptor and lane determine record ownership. Position evidence is read only for query paths that need it; ordinary exact/Boolean membership can traverse document and frequency lanes without opening every position record.*

The current G5 page position modes are **none** (ID 0), **external** (ID 2), and **mixed** (ID 3). External mode stores a page-local sequence of Pack7 file-absolute record offsets: the first is absolute and later values are positive deltas. Mixed mode begins with a bit selector of \(\lceil n/8\rceil\) bytes for \(n\) postings. An inline bit is followed by that posting's Pack7 count, first absolute position, and positive position deltas in the lane; an external bit is followed by a fixed four-byte little-endian offset into `.gdbpos`. Mixed mode therefore allows a page to keep short position lists near posting evidence and send longer ones to the sidecar.

### How many positions can be inline?

With the **default** `ResidentG5PositionProfile`, an individual posting is eligible for inline storage only when it has **at most 16 positions** and its *entire* encoded record fits the remaining inline-position byte budget. The writer does not inline the first 16 positions of a longer record: that posting uses external positional evidence. The profile charges all inline records of one logical G5 page against a budget of **20% of the configured page target**. With the default 4,096-byte target, integer division gives \(\lfloor4096\times0.20\rfloor=819\) bytes. That is a limit on encoded position-record **bytes**, not a quota of 819 position values; each record includes its count and Pack7-encoded first position and gaps. The physical page still charges its descriptor, document-ID lane, occurrence-count lane, selector and any external references against the full page target.

Consequently, there is no single fixed count of positions “per G5 page.” The 16-position threshold applies **per posting**; the 819-byte default applies to the **aggregate inline records of one logical page**; and several independently owned logical pages may share a physical-page budget. Both limits are profile settings for newly published barrels, and a profile restricted to external mode inlines no positions. The separate default hard limit of 1,048,576 positions per posting governs acceptance or overflow handling, not inline placement.

The mixed-storage profile has two implementations. `POSITION_MIXED_MIRRORED` retains a complete sequential sidecar stream, including records also copied inline; this simplifies conservative validation and replacement. `POSITION_MIXED_OPTIMIZED`, the default for new mixed positional barrels, emits sidecar records only for externally selected postings. Both must produce the same ordered positions for phrase and proximity queries. An optimized barrel with all records inline need not gain a sidecar merely to preserve a conceptual “one file per posting” symmetry.

For the precise mode-selection rule, including the default optimized policy's locality trade-off and a calculated two-posting `.gdbb`/`.gdbpos` byte map, see [G5 positional mode planning](g5-position-mode-planner.md).

## Exact artifact layout

The canonical name is `positions-<barrelId>-<generation>.gdbpos`. The current writer emits:

| File interval | Size | Meaning |
| --- | ---: | --- |
| Header | 128 bytes | Version, byte order, format/layout IDs, owner binding, counts, payload bounds, checksum kind. |
| Payload | Variable | Consecutive Pack7 position records, with no per-record term or document key. |
| Footer | 32 bytes | Magic, checksum kind, CRC coverage start (zero), coverage length (footer offset), CRC32C over header and payload. |

The little-endian header fields have these byte offsets:

| Offset | Width | Field |
| ---: | ---: | --- |
| 0–39 | 10 × 4 | Magic, major/minor version, byte-order marker, header size 128, G5 artifact format ID, authoritative layout ID, positions version, CRC32C kind, reserved zero. |
| 40–79 | 5 × 8 | Total file length; owner barrel ID; owner barrel generation; owner primary file length; owner primary CRC32C. |
| 80–119 | 5 × 8 | Record count; total position-value count; payload offset (128); payload length; footer offset. |
| 120–127 | 8 | Reserved zero. |

The footer magic is `0x47505346`. The manifest's position-file reference additionally records file length and checksum and binds it to the same primary barrel length/checksum. The writer emits the file through a temporary path, validates its length, moves it under the selected publication policy, and checks the final file length after the move. A strict reader validates canonical name, owner, version, byte order, bounds, counts, record stream, and checksum; a structural reference reader can defer full payload validation but may not claim that unchecked bytes are trusted.

## A record, byte by byte

One record contains `count:Pack7`, then `firstPosition:Pack7`, then \(count-1\) **strictly positive** Pack7 deltas. A first position may be zero. For positions \([2,5,9]\), the bytes are `03 02 03 04`: three values, first 2, then gaps 3 and 4. For \([0,128]\), the bytes are `02 00 80 01`: the gap 128 takes two Pack7 bytes. If these are the only two records, their file-absolute starts are 128 and 132, the payload is eight bytes, and total file length is \(128+8+32=168\) bytes. These numbers are derived from the writer's encoding rule; they are not an observed production artifact.

For records \(r=1,\ldots,R\) with \(n_r\) positions and values \(p_{r,j}\), the exact payload byte count is

\[
P_{\mathrm{pos}}=
\sum_{r=1}^{R}
\left[
\ell_7(n_r)+\ell_7(p_{r,1})
+\sum_{j=2}^{n_r}\ell_7(p_{r,j}-p_{r,j-1})
\right],
\tag{1}
\]

where \(\ell_7(x)\) is the shortest canonical Pack7 length of nonnegative integer \(x\). The record-count and total-position-count header fields must match the decoded stream. The preflight pass rejects nonincreasing positions, out-of-range values/counts, oversized payloads, and offsets outside the supported Java `int` reference range before publication.

## Reading and query cost

An external record offset is validated against \([128,128+P_{\mathrm{pos}})\) and paired with the expected posting frequency. The reader decodes the record count and rejects a mismatch; it then checks canonical Pack7, positive subsequent gaps, overflow, and position bounds. A malformed live record fails the query rather than silently producing a partial phrase match.

For one record with \(n\) positions, full decode processes \(\Theta(n)\) values with linear arithmetic work. A destination array sized to fit holds \(4n\) bytes of position values. A window of \(W\) positions holds \(4W\) bytes, excluding array headers, and draining the record returns \(\lceil n/W\rceil\) nonempty windows. Both access paths use a reusable 8,192-byte encoded-input buffer per active reader or cursor, separate from the decoded output. The window cursor can return positions in a caller-sized buffer and advance to a transformed target; it still decodes forward from its current record position, so a jump across \(v\) position values costs \(O(v)\) value decodes. It does not have a hidden intra-record random-access index. The primary posting page can be skipped using its own descriptors and optional [skip directory](skip-directory.md); that page-level acceleration is separate from movement within a position record.

The original source text is not needed to verify a phrase: the indexed positions are the evidence. Analyzer position rules and phrase/proximity query semantics must agree with the stored stream. Replacement barrels remap live posting ownership and rewrite or preserve corresponding positional evidence; deleted-only records need not be emitted. This preserves live match semantics while allowing storage layout and scores to change.

**Source trail:** `ResidentPersistentPositionsArtifact.preflight/writeTemporary/readReferenced`, `ResidentG5PositionMixedStorageMode`, G5 position-lane writer/reader, and positional artifact and corruption tests. The byte map above follows the current writer.
