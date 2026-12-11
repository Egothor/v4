# Dynamization in operation: events, planners, and replacement

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--algorithm">Algorithms</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

The word *dynamization* covers two decisions that must be separated. A **pre-publication transaction planner** decides how a pending mutation and existing barrels should appear in one new manifest generation. An **ordinary lifecycle planner** sees an already published barrel collection and may propose a later, separate replacement generation. Both ultimately use immutable replacement barrels and manifest publication, but their event timing, inputs, and generation counts differ.

## When does anything run?

<div class="eg-tech-diagram" markdown="1">

![Dynamization event timing and the number of manifest generations published by each path.](assets/images/dynamization-events.svg){ width="100%" }

</div>

*Figure 1 — A transaction planner can fold mutation and replacement into one publication. An opt-in post-publication lifecycle pass may add a second publication; a no-action plan adds none.*

In the current resident implementation, automatic lifecycle maintenance is **disabled by default**. Its policy is package-private; `configureLifecycleDynamization` and manual trigger methods are package-private too. The existence of internal planners is therefore **not** a public application setting or an assurance that ordinary indexing will automatically keep barrel count small. The default transaction planner is the single merge-group planner; alternative transaction planners are configured through an internal seam. A product layer may choose a policy internally, but a general library user cannot rely on a stable public strategy-switch API.

The event contract maps persistent add-only operations and mixed ordered `applyMutations` to **post-publication reactive** opportunities: the mutation is visible first, and an enabled lifecycle policy may publish one follow-up maintenance generation. Persistent delete-only `applyMutations`, delete-by-query, delete-by-document-key, update-by-document-key, and keyed add-or-update are **pre-publication transaction** events, allowing pending deletes and new ghost barrels to be considered before one publication. Volatile delete/update paths can invoke post-publication lifecycle maintenance. An empty or ineffective batch is not a dynamization event. Cleanup and lazy sidecar materialization are not dynamization events. Background/scheduled dynamization is not implemented by this event contract.

For an enabled ordinary trigger, `ResidentTankerKernel.runLifecycleDynamizationTrigger` holds the mutation lock, checks the trigger flag, suppresses recursive triggering, snapshots current manifest statistics, calls a read-only planner, validates source/group/compaction policy bounds, and executes an accepted plan. A no-action or rejected plan publishes nothing. A planner/execution failure is recorded in the trigger result; the already published primary mutation is not retroactively made invisible. The last result and diagnostics distinguish disabled, trigger-not-enabled, no action, rejection, execution, and failure. This is a synchronous bounded pass, not an unowned background thread.

## Four ordinary read-only strategy families

`ResidentDynamizationStrategyFamily` has **four** implemented internal values. Each produces a `ResidentReorganizationPlan` against a specific base manifest generation. The plan selects compatible source barrels, retains unselected barrels, records estimated rewrite/benefit metrics, and may contain several target groups. Planning alone does not write a barrel.

| Family | Deciding signal | Typical proposed action | Useful hypothesis and trade-off |
| --- | --- | --- | --- |
| `TIERED_K_WAY` | At least `tieredK` barrels in the same estimated stratum and compatibility class | Merge groups of `k` | Limits multiplicity within estimated strata; can rewrite data even with few deletions. |
| `BUDGETED_STRATIFIED` | First, qualifying deletion ratio under rewrite budget; otherwise active-barrel pressure under that budget | One deletion-heavy compaction or bounded fan-in merge | Explicitly caps estimated rewrite work; can leave fan-out high when budget is insufficient. |
| `K_MERGE_CAPACITY_STRATIFIED` | Capacity-stratum overflow in a k-merge adapter, plus zero-live retirement | Compatible merge groups and zero-live retirement | Uses capacity classes based on physical `maxDoc`; different from the older ordinary tiered heuristic. |
| `GALAMBOS1998` | Power-of-two placement conflict, low fill, or zero-live source | Flat compatible merge, self-compaction, or retirement | Encodes the EGOTHOR-adapted historical placement rule; bounded source views, fan-in, groups, and iterations. |

These are **selection policies**, not four incompatible file formats. Replacement output still obeys the same barrel, manifest, and snapshot invariants. The ordinary read-only planner can compare all four families against the same captured manifest snapshot. The separate synthetic dry-run CLI compares only the k-merge and Galambos1998 transaction algorithms. Swapping a policy changes write amplification, active barrel shape, and maintenance timing; no family has an unmeasured claim of universal superiority.

The default internal ordinary-policy configuration uses `tieredK=3`, at most 16 target groups, stratum width 8, deletion threshold 2,500 basis points (25%), active-barrel threshold 8, and estimated rewrite budget 1,024 units. These are **policy inputs and planner estimates**, not production capacity recommendations or byte-denominated SLOs. The lifecycle wrapper additionally limits selected sources per plan to 4,096 and per group to 512; compaction can be disallowed. Its default disabled instance does not enable any automatic trigger.

### What the planner measures

The ordinary snapshot separates static barrel facts, generation-specific liveness, and estimates. Let \(M_b\) be a barrel's physical `maxDoc`, \(L_b\) its current live count, \(D_b=M_b-L_b\), and \(S_b\) its reported total owned bytes. The implementation computes the integer deletion ratio and the simple estimates as follows (integer division truncates toward zero):

\[
r_b=\begin{cases}
0,&M_b=0,\\
\left\lfloor10{,}000D_b/M_b\right\rfloor,&M_b>0,
\end{cases}
\qquad
m_b=\begin{cases}
S_b,&S_b>0,\\
L_b,&S_b\le0\ \text{and}\ L_b>0,\\
M_b,&\text{otherwise},
\end{cases}
\qquad
h_b=\left\lfloor m_b/w\right\rfloor.
\]

Here \(w\) is the configured stratum width (8 by default), \(h_b\) is the **ordinary tiered stratum**, and \(m_b\) is a fallback size metric. For this resident snapshot, `totalOwnedBytes` currently combines posting-payload bytes and available scoring-statistics bytes; it is **not** the complete on-disk barrel size including every sidecar. Missing optional byte statistics are marked unavailable rather than fabricated. This distinction matters when comparing strata to file-system usage.

\[
C_b=L_b,\qquad
V_b=D_b+D_b\,[r_b\ge\tau].
\]

\(C_b\) is the estimated rewrite *cost*, \(V_b\) the estimated *benefit*, \(\tau\) the configured deletion threshold in basis points, and the bracket is 1 when its predicate is true. Both estimates have document-count units; neither is measured I/O, CPU time, or latency. The default budget of 1,024 consequently permits a selected set only when its sum of **live-document estimates** fits 1,024. The budgeted planner's deleted-ratio test uses \(r_b\), while the tiered planner uses \(h_b\). The k-merge planner uses a different, geometric stratum derived from physical \(M_b\), while Galambos1998 uses physical \(M_b\) for an unchanged source and the sum of effective live counts for a merge object. A single word such as “size” cannot substitute for these definitions.

Compatibility is another independent input. The snapshot assigns a group from the currently exposed schema, analyzer/field counts, posting and positional layout, metadata/key/lexicon evidence, scoring compatibility, and layout identity. A group ID is deterministic *within the captured snapshot*; it is not a persistent barrel property or a promise that every conceivable future compatibility dimension is known. Every emitted merge group must stay inside one compatibility group.

### A hand-checkable four-policy trace

The following is a **constructed planner input**, not a benchmark or a transcript from a persisted index. Assume \(k=3\), \(w=8\), \(\tau=2{,}500\), active-barrel threshold 8, rewrite budget 1,024, all four sources in one compatibility class, and all positive `totalOwnedBytes` values. Rows are in manifest order.

| Source | \(M_b\) | \(L_b\) | \(D_b\) | \(S_b\) bytes | \(r_b\) bp | \(h_b=\lfloor S_b/8\rfloor\) | \(C_b\) | \(V_b\) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| A | 10 | 10 | 0 | 16 | 0 | 2 | 10 | 0 |
| B | 10 | 10 | 0 | 17 | 0 | 2 | 10 | 0 |
| C | 10 | 10 | 0 | 23 | 0 | 2 | 10 | 0 |
| D | 10 | 10 | 0 | 20 | 0 | 2 | 10 | 0 |

<div class="eg-tech-diagram" markdown="1">

![Four strategy plans for the same compatible four-barrel manifest: tiered and capacity k-merge choose A+B+C, budgeted retains all, and Galambos1998 chooses A+D.](assets/images/dynamization-four-policies.svg){ width="100%" }

</div>

*Figure 2 — The identical live result set can be represented by different barrel populations. A proposed group is written only if the plan passes compatibility and publication checks.*

The ordinary tiered planner finds the first cohort with at least three eligible sources in stratum 2 and selects **A+B+C**. D remains active. The capacity-stratified k-merge planner puts all four physical sizes \(M_b=10\) into geometric stratum 3 because \(3^2<10\le3^3\); the fourth object overflows the allowed three and carries the first three into a merge, again retaining D. The two plans agree here by construction, but their thresholds differ: with exactly **three** equal sources, ordinary tiered planning selects a group while k-merge permits three and selects none. The budgeted planner sees neither deletion pressure nor active-barrel count above 8 and returns no action. Galambos1998 instead starts with preferred slot \(i=\lceil\log_2 10\rceil=4\): A, B, and C occupy slots 4, 5, and 6; D enters auxiliary bucket 4 and merges with A from main slot 4. In the next pass the A+D merge object has size 20 (the sum of live counts) and is placed first in slot 5. B and C then fit in slots 4 and 6. The final plan merges **A+D** and retains B and C. This hand-derived trace assumes source identifiers follow the shown manifest order.

Now replace source D's liveness by \(L_D=5\), \(D_D=5\), leaving \(M_D=10\) and its byte metric unchanged. Then \(r_D=5{,}000\), \(C_D=5\), and \(V_D=10\). The budgeted planner chooses D for one-source compaction because 5,000 bp exceeds the threshold and its estimated cost 5 fits the budget. It returns immediately; it does not also perform a fan-out merge in that plan. Ordinary tiered planning still selects A+B+C because their stratum and compatibility have not changed. The k-merge capacity class for D remains based on \(M_D=10\), while Galambos1998 initially places unchanged D by its **physical** size 10 and evaluates the low-fill test \(8L_D\le M_D\), which is false (40 is not at most 10). A merge containing D would be sized from its five live documents. These differing decisions explain why changing strategies changes index shape even though all strategies preserve the same live result set.

For budgeted fan-out, a further subtlety is observable in the code: when barrel count is *strictly greater* than the threshold, the planner scans forward from the first candidate in manifest order, adds compatible sources until \(k\) are selected, and **stops at the first next compatible source that would exceed the budget**. It does not search arbitrary later combinations for an optimum. A delete-heavy candidate is chosen by highest integer basis-point ratio, then lower estimated rewrite cost, then lower barrel ID; an over-budget winner is recorded before the fan-out attempt. These tie and early-stop rules make plans reproducible, while also showing why a feasible later group may remain unselected.

### Tiered k-way

The tiered planner iterates manifest-ordered barrel statistics and finds the first unselected compatibility/stratum cohort containing at least `k` sources. It forms a `k`-source group, marks those sources selected, and repeats until the configured target-group limit. With `k=3`, six eligible barrels in one cohort may yield two independent groups, each materialized as a new barrel. A seventh barrel remains active. A different compatibility class never participates in either group. This method responds to multiplicity; it does not first ask whether a barrel has many deleted documents.

### Budgeted stratified

The budgeted planner first searches for a deletion-heavy barrel. Qualifying deletion ratio is based on `deleted/maxDoc × 10,000`; selection favors the highest ratio and uses deterministic tie-breaking. If its estimated rewrite cost fits the budget, it proposes **one-barrel compaction** and stops. If not, it records a budget-exceeded reason and may try fan-out relief. Fan-out relief is considered only when active barrel count exceeds the configured threshold; it gathers up to `k` compatible sources under the estimated rewrite budget and needs at least two. This explains a common no-action outcome: deletion pressure can be real, yet its estimated rewrite cost or compatibility/budget constraints prevent publication. The estimate is a planner ordering signal, not measured disk bytes.

### K-merge capacity stratification

The k-merge planner normalizes active sources (and, in a transaction, new ghost sources), removes zero-live sources, partitions by compatibility class, and assigns each source to a capacity stratum. For placement size `maxDoc`, `stratumIndex(k,s)` is 0 for `s=1`; otherwise it is the smallest positive `i` with `s ≤ k^i`. Within one compatibility/stratum cohort, **more than `k`** objects causes the first `k` to be combined into a carry object. The planner repeats until no cohort overflows, subject to fan-in and iteration bounds. Thus `k=3` allows three objects in one stratum and carries on the fourth; this is different from the ordinary `TIERED_K_WAY` planner, which selects when a cohort reaches `k`.

The capacity size is physical `maxDoc`, while effective live count controls whether a zero-live source is discarded. This choice avoids silently shrinking a capacity class merely because deletions changed visibility. A merge result still contains only live documents. The ordinary adapter maps zero-live active sources to retirement and merge groups to target replacement groups. The transaction planner's policy ID is `resident-k-merge-v2`; its documented `k` is at least 2 and its default maximum source fan-in is 64.

### EGOTHOR-adapted Galambos1998

The implemented variant must be distinguished from a verbatim transcription of a historical paper. It partitions sources by compatibility class, removes zero-live sources, and marks a nonempty active barrel for self-compaction when \(8L\le M\), where \(L\) is effective live count and \(M=\texttt{maxDoc}\). Ghost sources are normalized separately. An unchanged source has physical placement size `maxDoc`; a merge or self-compaction object has placement size equal to the sum of its sources' effective live counts. For positive size \(s\), the preferred slot is \(i=\lceil\log_2 s\rceil\), and the eligible slots are \(i,i+1,i+2\). Objects are sorted deterministically and placed in the first free eligible main slot. Overflow objects enter auxiliary buckets; each bucket merges with its occupied preferred main slot when present. The flattened merged objects are placed again until no auxiliary bucket remains or a policy bound is reached.

```mermaid
flowchart LR
 N["Normalize active and ghost views<br/>discard zero-live; flag ≤1/8-live active"] --> K["Partition by compatibility class"]
 K --> S["Sort placement objects<br/>source: physical maxDoc<br/>merge: live-count sum"]
 S --> I["Try slots i, i+1, i+2<br/>i = ceil(log₂ size)"]
 I -->|fits| F["Retain/adopt or emit existing merge object"]
 I -->|all occupied| A["Auxiliary bucket at preferred slot"]
 A --> G["Flatten compatible sources into one merge object"]
 G --> S
```

This algorithm is bounded: default limits are 512 source views, 256 groups, 256 flat merge fan-in, and 512 placement iterations. The ordinary adapter maps a one-source low-fill group to compaction, a multi-source group to merge, and a zero-live source to retirement. Because the planner makes deterministic placement decisions, repeated runs on the same snapshot and policy should produce the same plan; new mutations or a different manifest generation can change the answer.

## The separate pre-publication transaction planners

The transaction seam has a default **single merge-group** planner plus explicit **k-merge** and **Galambos1998** implementations. It receives active views, active views with pending deletes, and ghost views for not-yet-published new barrels. A transaction plan may retain old sources, adopt ghosts unchanged, discard zero-live views, or form flat merge groups. Multiple compatible groups can be executed in one new manifest generation. The generic execution boundary deliberately does not know which policy produced the groups.

Pre-publication planning matters most for keyed delete-plus-add and related transactions: it can see the effective post-delete live count and the new ghost before publication. A post-publication pass would first expose the primary mutation generation and only later publish a maintenance generation. Both can preserve correctness, but they have different generation counts and observer timing. The current event contract chooses the route by operation; applications cannot assume every mutation uses the same route.

The read-only ordinary `K_MERGE_CAPACITY_STRATIFIED` and `GALAMBOS1998` families adapt their corresponding transaction algorithms to an already published state; `TIERED_K_WAY` and `BUDGETED_STRATIFIED` are ordinary planners. Therefore “four ordinary families” and “three transaction implementations” are counts of **two different interfaces**, not seven interchangeable end-user settings.

## How replacement preserves the index

Suppose selected source barrels contain live-document set \(U\). Replacement construction reads indexed evidence, maps each surviving source `localDocId` to a target-local ID, rewrites posting and optional positional evidence under the new barrel's own key/document directory, and excludes deleted sources. It does not need to re-read original source files, a global document-routing table, or a mandatory global term lexicon. The replacement's live set \(R\) must equal \(U\), with each retained document represented once. Unselected active barrels remain in the manifest.

Before publication, readers pinned to generation \(g\) still see the old barrels. After publication, new readers see \(g+1\) and the replacement; no reader sees a partially written barrel. In persistent mode staged files are validated before the manifest/`CURRENT` transition. Old files remain while pinned readers need them; cleanup is separate. A stale base generation or changed source evidence must invalidate the plan rather than silently apply it to a different state. This is why a read-only plan carries source IDs/generations and a base manifest generation.

The *write cost* of a full replacement has at least \(\Omega(S_{\mathrm{read}}+S_{\mathrm{written}})\) byte movement for the selected evidence. Its query benefit is workload-dependent: fewer active barrels reduce fan-out overhead, while removal of dead postings helps only terms that encounter them. A policy that minimizes bytes now may increase query work later. No strategy is universally optimal without a specified update/delete/query distribution and measured hardware.

## Run a reproducible planner comparison

The internal simulator is exposed as a Gradle verification task, not as a public library API or an index-management command. It operates on synthetic barrel counts: it does **not** create, open, rewrite, or measure a real index. From the repository root, run:

```console
$ ./gradlew -q :kernel-resident:dynamizationDryRun -PdryRunArgs='--planner all --iterations 3 --update-percent 25 --seed 7 --initial-documents 64 --k 3 --searches-after-update 2'
DRY-RUN PLANNER ANALYSIS ONLY - not production benchmark evidence
configuration:
  planners: kmerge,galambos1998
  iterations: 3
  updatePercentBasisPoints: 2500
  seed: 7
  initialDocuments: 64
  k: 3
  searchesAfterUpdate: 2
...
planner: kmerge
...
final: barrels=4 live=64 maxDoc=112 deleted=48
cumulative: read=0 write=0 total=0 amortizedMilli=0
cumulativeIncludingSearch: searchRead=576 total=576 amortizedPerUpdatedDocument=12
...
planner: galambos1998
...
iteration 3:
  deleted: 16
  addedGhostDocs: 16
  mergeGroups: 1
    merge target=5 sources=[2 4] read=32 write=22
...
final: barrels=3 live=64 maxDoc=102 deleted=38
cumulative: read=32 write=22 total=54 amortizedMilli=1125
cumulativeIncludingSearch: searchRead=556 total=610 amortizedPerUpdatedDocument=12
```

The omitted lines are per-iteration counters, not hidden procedure steps; the command prints them in full. At the third iteration, the k-merge policy retains four barrels and rewrites nothing, while Galambos1998 merges synthetic sources 2 and 4, leaving three barrels. The latter pays 32 model read units and 22 model write units. Its synthetic search-read total is slightly lower (556 versus 576), yet its total including update work is higher (610 versus 576). The equal printed amortized-per-updated-document integers are rounded model values; they do not prove equal real performance. Use `--planner kmerge` or `galambos1998` for one algorithm, `--format csv` for machine-readable output, and `--verbose` for more step detail. A fixed seed makes the synthetic delete distribution reproducible.

## Choosing and evaluating a policy

| Observed workload condition | Plausible policy to evaluate | Required measurement |
| --- | --- | --- |
| Many small compatible barrels, low deletion | Tiered k-way or capacity-stratified k-merge | Active barrel count, merge bytes per ingested byte, query fan-out latency. |
| High deletion concentration and strict write budget | Budgeted stratified | Declined plans, dead postings visited, rewrite estimate versus actual bytes. |
| Capacity-balanced geometric growth | K-merge capacity stratified | Stratum occupancy, carry frequency, worst-case transaction latency. |
| Interest in historical three-slot placement and low-fill repair | Galambos1998 | Flat fan-in, iteration bound hits, write amplification, query fan-out. |

These are testable hypotheses, **not benchmark conclusions**. Use the same corpus and mutation/query trace for all planners; report cold and warm cache results, top-k latency distribution, maintenance latency, bytes read/written, active-barrel count, deleted fraction, and retained generations. A dry-run simulator can reveal shape and plan decisions without writing a full index, but its estimated costs do not establish production performance. Internal strategy changes require tests for compatibility partitions, zero-live retirement, stale-base rejection, reopen, and pinned-reader behavior.

**Evidence trail:** `ResidentPlannerEventOperation`, `ResidentTankerKernel.runLifecycleDynamizationTrigger`, `ResidentLifecycleDynamizationPolicy`, `ResidentReadOnlyDynamizationPlanner`, `ResidentKMergeTransactionPlanner`, `ResidentGalambos1998TransactionPlanner`, and `ResidentSingleMergeGroupTransactionPlanner`.
