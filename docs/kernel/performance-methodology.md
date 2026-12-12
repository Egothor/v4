# Configuration comparisons and capacity accounting

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Configuration guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

Use this guide to compare index settings and estimate the resources an index needs. Start with the [G5 byte layout](g5-file-format.md), the [query cost model](scoring-and-cost.md), or the [persistent generation format](persistence.md), depending on the decision.

## Compare one configuration choice

1. Name the setting, the alternatives, and the decision the measurement will support. For example, compare the default mixed G5 position profile with external-only placement when choosing how to store positions for phrase search.
2. Hold the logical corpus, analyzer, query set, expected results, result window, and index history constant. Verify result equivalence before timing. If a changed setting itself alters the layout or active barrel count, record that change as an outcome.
3. Define the measured boundary. A publication comparison includes writes and generation publication. A reopen comparison includes file validation and initialization. A search comparison starts with the same reopen mode for both variants unless reopen mode is the setting being compared. A server request also includes server-side work outside the kernel.
4. Record the command, runtime, CPU, filesystem and storage, heap and GC, concurrency, cache protocol, sample count, and raw results. Explain how each result affects the choice and where the recommendation stops applying.

| Metric | What to use it for |
| --- | --- |
| Encoded bytes by artifact | Compare storage footprints and explain which lanes, descriptors, or sidecars account for the difference. |
| Allocated bytes per operation | Compare allocation churn within the measured boundary. In JMH, use `gc.alloc.rate.norm` in B/op. Measure retained heap and mapped or direct memory separately. |
| Mean query time | Compare repeated execution of the same query under the same cache and concurrency conditions. |
| Request-level tail latency | Compare individual requests under a stated load. JMH average-time iteration percentiles describe iteration averages. |
| Reads and bytes read | Compare access patterns. Application-level record reads and physical device I/O require separate counters. |

The [G5 position-storage profile comparison](measured-positional-queries.md) holds the corpus and reopen mode fixed, measures the same phrase and proximity queries under both settings, and accounts for primary-barrel and sidecar bytes. Repeated warmup runs exercise a warm workload. A cold comparison requires a stated cache-control procedure for the OS, filesystem, and storage device.

## Account for bytes and work before setting budgets

A resource worksheet should connect logical workload variables to named files and measured counters. Let \(B\) be active barrels, \(T\) field-term keys in a G5 barrel, \(Q\) its physical pages, \(L\) its logical posting pages, \(R\) its region-table entries, and \(P\) its posting payload bytes. Before document and optional auxiliary evidence, the primary G5 barrel has the structural cost

\[
S_{\mathrm{G5,base}}=128+24R+40T+16Q+112L+P+32\quad\text{bytes}.
\tag{1}
\]

The 112-byte term-owned page descriptor lives in the directory, **outside** its encoded payload. Thus ten one-byte payload slices cost at least \(10(112+1)\) bytes in page-directory and payload space even if one physical page holds them all. [The byte-level example](g5-file-format.md) shows the actual regions and the other document-evidence bytes; equation (1) is only the named subset, not the total `.gdbb` file length. Codec comparison must count document lane, frequency lane, optional position lane, fixed descriptors, and auxiliary artifacts. A smaller document-ID lane can lose on page count, decode work, or position I/O.

For persistent mutation publication, let \(B'\) be active barrels in the target generation, \(s_b\) the size of its newly written live-state artifact for barrel \(b\), \(S_n\) newly required immutable barrel and auxiliary bytes, \(w\) the manifest entry width, and \(c\in\{0,144\}\) the compatibility-record bytes. [The publication sequence](persistence.md) yields the final-artifact lower bound

\[
W_{\mathrm{final}}\ge S_n+\sum_{b=1}^{B'}s_b+(128+B'w+c+32)+160.
\tag{2}
\]

Temporary artifacts, read-back, filesystem metadata, and forcing can add physical writes. A delete-only publication can reuse all primary barrels yet still writes target liveDocs for each active barrel and a new manifest. This is a reason to measure **publication frequency and active-barrel count together**, not an assertion that batching always improves end-to-end latency: batching can increase the delay before a caller sees its requested mutation if the application chooses an asynchronous layer. The current public persistent façade publishes effective mutations synchronously.

For an exact query over a pinned generation, use the decomposition from [ranking and cost](scoring-and-cost.md): barrel dispatch, dictionary lookup, postings decoded, positions examined, scores computed, and \(O(C\log k)\) worst-case accepted top-\(k\) heap work for \(C\) offered candidates. Record both **logical** counts (candidates, hits, active barrels) and **physical** counts (pages, bytes, reads, allocations). Two queries with equal hit count can have very different decode and verification cost. A delete mark may leave dead postings in immutable barrels, so observed physical work can exceed the visible result set.

| Worksheet item | Record or calculate | Why it changes the result |
| --- | --- | --- |
| Query and visibility | Terms and fields, exact/Boolean/phrase/proximity/ranked shape, `topK`, total and live candidates, deleted fraction. | Changes posting traversal, position verification, and score collection. |
| Barrel and page shape | Active barrels, selected generations, page target, slices per term, codec IDs, skip profile, position sidecars. | Changes fan-out, navigation metadata, locality, and decode work. |
| Publication | Effective mutations per generation, \(B'\), manifest width, per-barrel live-state sizes, new primary/auxiliary bytes. | Explains fixed generation cost and write amplification. |
| Process memory | Warm resident heap, pinned snapshots, direct/mapped bytes, allocation/op, GC configuration. | Separates object retention from churn and file-cache effects. |
| Storage | Actual bytes by suffix, temporary peak, read/write I/O, force count, device and filesystem. | Distinguishes encoded size from physical I/O and backup headroom. |

If the workload needs a storage budget, start with **measured bytes by suffix per generation**, then reserve additional space for one target publication, temporary files, retained manifests and referenced artifacts, backup/snapshot overlap, and rebuild or reorganization. The correct multiplier depends on retention and mutation policy; there is no universal compression ratio or safe fixed percentage.

## Match layout to workloads

The posting layout suggests which costs to check when choosing settings. See [where G5's layout helps](posting-layout.md#where-g5s-layout-helps) for the corresponding storage and query mechanisms.

| Workload hypothesis | Measure | Counterevidence or limiting condition |
| --- | --- | --- |
| Membership-only exact or Boolean queries avoid positional verification. | Document candidates, pages or resident arrays visited, position records opened, allocation and latency. | Barrel fan-out, dictionary lookup, or deleted postings may dominate despite zero positional reads. |
| Phrase/proximity queries benefit when short position records are inline and document-level filtering is selective. | Candidate count, inline/external record ratio, positions examined, sidecar reads, warm/cold latency. | A common-term phrase with many false candidates or long external records can make verification dominant. |
| Local document-codec selection suits lists whose ID density changes by page. | Codec IDs by page, document-lane bytes, descriptor overhead, occupancy, decode time. | Additional slices and metadata can outweigh payload savings or harm locality. |
| Ranking uses stored occurrence counts and statistics without a fixed per-posting score. | Candidates scored, score model, top-\(k\) retention, CPU and allocation per offered hit. | A large candidate population or deep result window can dominate collection and scoring cost. |

For a university exercise, vary document frequency, local-ID span, inline-position fraction, positional candidate selectivity, page target, and barrel count one factor at a time. Predict encoded lane bytes and the number of records that phrase verification must inspect, then compare the prediction with observed descriptor, payload, sidecar, cache, and publication costs. Include a difficult workload as well as a favorable one. Distinguish the default eager resident-open path from a compact encoded path: a compact disk layout does not itself prove fewer query-time reads or a smaller heap footprint.
