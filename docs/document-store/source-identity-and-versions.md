# Source identity and version selection

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-sitemap-outline:</span> Architects</span>
</div>

A source key is the caller's durable name for one original source **inside one document-store domain**. It is not a kernel document key, a URL fetch instruction, a filesystem path, a file-version ID, or a barrel-local document ID. One source key resolves to one internal stored item; that item can have successive item versions, each with one or more file entries and file versions. The current catalog generation selects the current item version, while retained earlier versions remain addressable under historical-read authority.

The [two-version recovery template](recovery-acceptance.md#prepare-a-two-version-witness-before-capture) uses the source key `synthetic/recovery-witness` and file entry `fle-recovery-main` for both writes. After the second write, the template expects these results.

| Template item version | Template file version | Expected bytes | Read operation |
| --- | --- | --- | --- |
| `ivn-recovery-1` | `fvn-recovery-1` | `alpha` | Historical read with `versionId: ivn-recovery-1` |
| `ivn-recovery-2` | `fvn-recovery-2` | `bravo` | Current read with the source key and file entry |

An equivalent HTTP client exercise observed `bravo` from the current read and `alpha` from the historical read of version 1, both before and after the isolated restore.

Supply the **item-version ID** as `versionId` when you [request historical bytes](source-key-route-reference.md#read-current-or-historical-bytes). A source write publishes a Document Store catalog state. Making that version searchable requires a separate [target-index write](backend-handoff.md#index-current-sources-under-two-authorities).

<div class="eg-tech-diagram" markdown="1">

![Exact source-key bytes select a hash slot and collision chain; byte equality resolves an internal item whose current and retained versions refer to file versions in sealed segments.](assets/images/source-identity-map.svg){ width="100%" }

</div>

*Figure 1 — A logical source and two stored versions.* The hash narrows lookup but cannot establish equality by itself. A later selected catalog may point to a segment created in an earlier generation. `g1` and `g2` are illustrative owner-generation labels, not a promise that every store creates exactly one physical file of each kind.

## Canonical evidence and lookup

The current source-key policy is `CALLER_KEY` with `EXACT_UTF8_V1`. It validates well-formed Unicode, rejects blank text and control characters, then uses the **exact UTF-8 bytes** as canonical evidence. It does not lower-case, normalize Unicode, resolve URLs, decode percent escapes, follow redirects, normalize paths, or consult the network. Thus `https://example.invalid/A` and `https://example.invalid/a` are different keys. An application that wants aliases or URI normalization must choose and persist that policy **before** sending keys; the store will not reconcile aliases later.

The canonical evidence limit is **8,192 UTF-8 bytes**, not Java characters. For a key with \(a\) ASCII code points and \(u_j\) non-ASCII code points requiring \(b_j\in\{2,3,4\}\) UTF-8 bytes, its admitted size is

\[
  k = a + \sum_j b_j \le 8192.
\]

The HTTP parser first accepts a `sourceKey` of at most 16,384 Java characters. The narrower model-byte bound is checked later; a value that passes the parser can fail with HTTP `422`. A multibyte key can exceed the byte bound well before reaching 8,192 characters. The JSON body has its own 131,072-byte ceiling, including encoded payload. [Route contracts](source-key-route-reference.md) gives the other field limits and status behavior.

The lookup hash is SHA-256 over an explicit domain-separation label, the source-key kind, canonicalization version, owning domain ID, and canonical bytes. The variable-length byte fields are length-prefixed with 32-bit big-endian lengths. In notation where \(L(x)=\operatorname{BE32}(|x|)\mathbin\Vert x\), the current strategy computes

\[
  \begin{aligned}
  h = \operatorname{SHA256}\!\bigl(&L(\text{separator})\mathbin\Vert
       \operatorname{BE32}(\text{kind})\\
       {}\mathbin\Vert{}&\operatorname{BE32}(\text{canonicalization version})\\
       {}\mathbin\Vert{}&L(\operatorname{UTF8}(\text{domain ID}))\\
       {}\mathbin\Vert{}&L(\text{canonical key bytes})\bigr).
  \end{aligned}
\]

The hash is a **lookup discriminator**, not a bearer credential or access decision. The catalog searches its hash-selected source-key leaf chain and then checks both the hash and exact canonical key bytes. A deterministic test forces two distinct keys to the same hash: they receive distinct internal item IDs and return their own payloads, while a third absent key with that hash is rejected. This is a collision-handling test, not a claim that SHA-256 collisions were found in ordinary operation.

For a new source key, the store derives an internal `itm-<hash>` ID, trying a bounded numeric suffix when that candidate is occupied. A repeated exact key reuses its assigned item ID. The internal ID is a catalog identity; a client should retain its source key and opaque version IDs instead of reconstructing or depending on the derived ID. Source-key resolution never routes to a kernel barrel.

## Item versions, file entries, and current selection

| Identifier | Scope and role | Client-facing consequence |
| --- | --- | --- |
| Domain ID | Chooses one source-store security and catalog domain. It contributes to the lookup hash. | The same key text in another domain is a different lookup; a token must match the configured domain. |
| Source key | Exact caller-supplied logical name of a stored item. | Use the same canonical text on later stores and reads; do not infer equality from a URL's apparent meaning. |
| Internal stored item ID | Persistent catalog mapping assigned on first store and reused for that source key. | Do not use it as an HTTP or kernel document identifier. |
| Item-version ID | Opaque caller-selected ID of one retained item version. | `versions/read` takes this value as `versionId`; reusing a retained ID is rejected. |
| File-entry ID | Opaque name of a file position within the item. | Current/historical reads select one entry; `fle-main` is an example, not a reserved identifier. |
| File-version ID | Opaque ID of one file payload version under the item. | It is distinct from the item-version ID and cannot replace `versionId` in the historical-read route. |
| Catalog generation | Monotonic selection/publication sequence for a domain. | A successful source store selects a new catalog state; this is not a target-index commit. |
| Segment owner generation and record ordinal | Physical location of sealed bytes referenced by a file-version record. | Internal persistence evidence; never a source-read route for clients. |

For a two-version fixture using `sourceKey = synthetic/example`, the application stores `ivn-example-v1` with file entry `fle-example-main`, file version `fvn-example-v1`, and synthetic bytes `alpha`. A later accepted store of the same key uses `ivn-example-v2` and `fvn-example-v2` for bytes `bravo`. The selected catalog then returns `bravo` for a current read and `alpha` for a historical read of `ivn-example-v1`. The route integration test executes this current/historical distinction with its own `ivn-route-v1`/`ivn-route-v2` fixture. The [cold-copy exercise](backup-and-restore.md#executed-storage-layer-cold-copy-exercise) independently reopens a copy of the source store and verifies the same logical distinction at storage level.

The store rejects reuse of a retained item-version ID and reuse of a retained file-version ID for the same item. A new accepted version does not rewrite an older sealed segment in place. The selected generation can still reference earlier segments for retained versions. A caller must not assume a source write reindexes any target index: the backend's index-from-source operation has its own permission, publication, and failure outcome. There is no cross-service atomic transaction that simultaneously commits source bytes and postings.

When stored labels are required, the store expects item, version, and file labels for the write. Creating a later version cannot silently change the already stored item's security label; the current implementation rejects that attempt. Source-object read and write policies, token scopes, and audit decisions are described in [source-object security](security.md). A current read and a historical read require different operation permissions, so retention of older bytes does not automatically grant their disclosure.

## Work and storage implications

Hash construction and exact key validation take \(\Theta(k)\) time and \(O(k)\) canonical-byte storage for a key of \(k\le8192\) bytes. Let \(c\) be the number of source-key leaf pages traversed in the selected slot chain, \(e_j\le64\) its entries per page, and \(k_j\) the length of a compared candidate key. A conservative lookup bound is

\[
  O\!\left(k + \sum_{j=1}^{c}\sum_{i=1}^{e_j} k_{j,i}\right),
\]

plus the fixed directory traversal and page I/O. Under a well-distributed hash and short chains, the ordinary case is much smaller; the implementation does not promise constant worst-case lookup under forced collisions or skew. Version enumeration first materializes the **full retained list** and evaluates authorization per version. The route's `maxVersionCount` setting only limits the IDs copied into the HTTP response; it does not cap catalog traversal, authorization work, or intermediate retained-version memory. If \(v\) versions are retained, this path has at least \(\Omega(v)\) work and intermediate space before response truncation. An HTTP `truncated` flag must be handled, not interpreted as full history. A payload read of \(x\) bytes transfers and verifies \(\Theta(x)\) bytes and currently materializes a returned byte array of \(O(x)\) size. The [physical catalog chapter](catalog-and-segments.md) gives page sizes, segment records, and the shallow/full validation distinction.

**Implementation and test trail:** `DocumentSourceKey`, `DocumentSourceKeyHashStrategy`, `KappaSourceKeyCatalogEntry`, `KappaDomainStore`, `KappaScalableCatalogStore`, `DocumentSourceKeyCatalogTest`, `KappaDomainStoreTest`, and `EgothorDocumentServerApplicationTest`. The fixture names and bytes above are synthetic; their store/read behavior is grounded in the cited deterministic tests and the separately executed cold-copy example.
