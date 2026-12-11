# Hierarchical skip directories for G5 posting lists

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## What is authoritative?

A G5 posting list consists of term-owned logical page descriptors and encoded lanes in the primary `.gdbb` barrel. A `.gdbskN` file is a **rebuildable accelerator** that maps selected first local document IDs to page indexes or entries in the next lower skip level. It does not own document identity, frequency, positions, liveness, or postings. Absence of the sidecar does not make a barrel unsearchable. The default `ResidentSkipDirectoryProfile.disabled()` writes none; a caller can opt in for **future** persistent publications with `ResidentPersistentOpenOptions.withSkipDirectoryProfile(ResidentSkipDirectoryProfile.of(2, 2))`. The public profile accepts at most three levels and requires each relative stride to be at least 2. Changing it does not rewrite existing immutable barrels.

~~~mermaid
flowchart LR
    H["L2 .gdbsk2<br/>selected L1 entries"] --> M["L1 .gdbsk1<br/>selected L0 entries"]
    M --> L["L0 .gdbsk0<br/>selected G5 pages"]
    L --> P[".gdbb page descriptor<br/>term-owned payload lanes"]
    P --> D["decoded localDocId + frequency"]
~~~

*Figure 1 — A skip entry is a navigation hint. The final posting and value evidence comes from the primary barrel. The diagram omits manifest references, `liveDocs`, and optional positions.*

## Construction from one term's page sequence

Let a term own \(P\) consecutive G5 logical pages. For level 0 with stride \(s_0\), the writer emits \(\lfloor P/s_0\rfloor\) entries. Entry \(j\), counting from 1, refers to logical page \(j s_0-1\) **relative to that term's first page** and records that page's `firstLocalDocId`; its target is the **absolute** logical-page index in the owning `.gdbb` directory. A short list with \(P<s_0\) produces no level-0 entry.

For level \(\ell>0\), let \(E_{\ell-1}\) be the preceding level's entry count for the term. The new count is \(\lfloor E_{\ell-1}/s_\ell\rfloor\). Its \(j\)-th first ID is copied from lower-level entry \(j s_\ell-1\). The stored higher-level target is the **relative stride** \(s_\ell\), not a direct page index; the cursor resolves a selected upper entry back to a lower entry using its ordinal and stride.

\[
E_0=\left\lfloor\frac{P}{s_0}\right\rfloor,\qquad
E_\ell=\left\lfloor\frac{E_{\ell-1}}{s_\ell}\right\rfloor.
\tag{1}
\]

For example, a term with ten pages whose first IDs are \(0,10,20,\ldots,90\) and profile \((2,2)\) produces level-0 entries \((10,p_1),(30,p_3),(50,p_5),(70,p_7),(90,p_9)\). Level 1 contains first IDs 30 and 70, each with target value 2. Here \(p_j\) is the absolute G5 page index of the \(j\)-th term page; it must not be confused with a byte offset. The level-0 count is 5, and the level-1 count is 2. A target document ID of 75 can use the level-1 boundary at 70, then the level-0 boundary at 70, before checking primary page `lastLocalDocId` values and decoding the appropriate page.

## On-disk record map

Each nonempty level is a separate manifest-referenced file named `skip-<barrelId>-<generation>-<N>.gdbskN`, where `N` is the zero-based level. All integer fields are little-endian. The file is exactly **128-byte header + 16 bytes per term + 8 bytes per entry + 32-byte footer**; no padding is added between regions.

| Header offset | Width | Meaning |
| ---: | ---: | --- |
| 0–39 | 10 × 4 | Magic `0x4744534B`, major version, skip version 1, little-endian marker, header length 128, flags 0, CRC32C kind, format ID 1, layout ID 1, reserved zero. |
| 40–63 | 3 × 8 | Total file length; owner barrel ID; owner barrel generation. |
| 64–79 | 4 × 4 | Level index; relative stride; term count; total entry count. |
| 80–111 | 4 × 8 | Term-directory offset and length; entry-region offset and length. |
| 112–127 | 2 × 8 | Owning primary barrel file length and CRC32C. |

The term directory begins at byte 128. Its term order is the same as the primary G5 term table, so there is no duplicate term hash here. Each 16-byte row stores `entryStart:int32`, `entryCount:int32`, and an eight-byte zero reserved field. The first row starts at entry index 0; rows cover the entry array contiguously, and the terminal implied start equals total entry count. Each 8-byte entry stores `firstLocalDocId:int32` and `target:int32`. First IDs are strictly increasing **within each term**, and values and targets are nonnegative.

The 32-byte footer stores footer magic `0x47534B54`, CRC32C kind, eight zero reserved bytes, footer offset, and CRC32C over every preceding byte. The manifest also records each sidecar's file length, checksum, format and layout IDs, level/stride, and owner primary length/checksum. The reader validates these bindings before trusting navigation. It does not infer a sidecar from a filename alone.

For the ten-page example with one term, level 0 occupies \(128+16+5\cdot8+32=216\) bytes, and level 1 occupies \(128+16+2\cdot8+32=192\) bytes. These are **format sizes**, not measured disk allocation or a claim that two sidecars are worthwhile for a ten-page list.

## How an advance uses the directory

The G5 skip cursor traverses available levels from highest to lowest. At each level it binary-searches the term's first-ID entries for the boundary around a requested `targetLocalDocId`. Upper-level results bound the lower-level search. Level 0 yields a candidate primary-page interval. The cursor then binary-searches that interval using the primary page descriptors' **last** local document IDs, opens the first page that can contain the target, and decodes its document-ID lane. The final posting still undergoes ordinary `liveDocs` filtering in the query path; a skip entry is never proof that a document is live.

With \(E_\ell\) entries at level \(\ell\), binary search performs at most \(O(\sum_\ell\log(E_\ell+1)+\log(P+1))\) directory/page comparisons before lane decoding, under a fixed number of levels. The configured maximum of three levels makes this \(O(\log(P+1))\) for one distant advance, plus decoding work in the selected page. Memory for the loaded primitive skip arrays is \(O(T+\sum_\ell E_\ell)\) integers for \(T\) terms, and sidecar file bytes have the same order. This is an upper-bound model; short advances can stay within a page, and actual latency depends on cache residency, payload codec, and storage I/O.

The normal reopen path can retain a trusted **prefix** of available skip levels and fall back to fewer levels if a later sidecar cannot be trusted. A strict validation path rejects malformed referenced levels. Neither path promotes sidecar data to authoritative posting evidence. A profile that emits no entries writes no skip file even when strides are configured.

**Source trail:** `ResidentPersistentSkipDirectoryArtifact.buildLevelZero/buildHigherLevel/read`, `ResidentPostingSkipDirectory.Level`, `ResidentG5SkipExecutionPostingCursor.findDistantPage`, `ResidentPersistentManifestPublication`, and skip-directory artifact tests.
