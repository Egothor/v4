# Source objects, versions, and catalog publication

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-sitemap-outline:</span> Architects</span>
</div>

## Two persistent systems with different identities

The document store preserves original source objects and their product-level versions. The kernel index stores analyzed terms and barrel-local posting evidence. A `sourceKey` identifies a source object in the document-server domain; a kernel `DocumentKey` identifies a logical indexed document; neither is a physical `barrelId/localDocId` route. Index-from-source reads an authorized source, extracts and indexes selected content into a target index, and records the relevant association through product-owned contracts. Replacing source bytes does not automatically mutate every index that previously consumed them; an indexing operation and its authorization remain separate.

```mermaid
sequenceDiagram
    participant Client as Operator/helper
    participant Backend as Search backend
    participant DS as Document server
    participant Catalog as Source catalog
    participant Kernel as Target index
    Client->>DS: store sourceKey + bytes + source token
    DS->>Catalog: seal payload and publish catalog generation
    DS-->>Client: bounded store status
    Client->>Backend: index-from-source + backend credential
    Backend->>Backend: authorize target index mutation
    Backend->>DS: retrieve source under document authority
    DS->>Catalog: resolve current source version
    DS-->>Backend: bounded source evidence
    Backend->>Kernel: extract, analyze, publish index mutation
    Backend-->>Client: bounded indexing status
```

*Figure 1 — Two authorization and publication boundaries.* The document server owns source-key storage, source-token verification, and source disclosure audit. The backend owns target-index authorization and kernel publication. The diagram does not imply a cross-service atomic transaction or exactly-once delivery.

## Catalog, payload, and version semantics

For the format-4 root, page families, precise byte map, publication sequence, and access costs, see [catalog pages and source segments](catalog-and-segments.md).

The Document Store manages its own filesystem layout. The current catalog records immutable generation roots and pages for item/file/current-version binding, plus references to sealed source payload segments. A current pointer selects a catalog generation; active objects are resolved from that catalog, not by scanning directory names. A file version points to a payload record with owner generation and segment identity, bounds, and fingerprint. Publishing a new version creates new immutable evidence and a new catalog generation; readers of the old generation retain their view until safe maintenance can reclaim unreferenced artifacts.

A source object can have current and historical versions. The HTTP boundary includes source-key store, current read, version listing/read, metadata, and snippet route families when enabled. Those routes must check domain, token scope, object policy, and audit outcome. Retention and cleanup are explicit document-store operations; cleanup cannot stand in for commit or repair. The worked documentation-corpus flow uses the default domain; a wider domain vocabulary in the API does not itself demonstrate every multi-domain or historical-version workflow.

For \(v\) versions of one source and \(s\) sealed payload segments, catalog lookup should be reasoned about in terms of indexed catalog depth and version-list traversal rather than directory scan cost. Reading one payload of \(x\) bytes necessarily incurs \(\Omega(x)\) byte transfer when materialized. Source-version storage is at least the retained payload evidence plus catalog metadata; delta/compression options require a named profile and measurement before claiming a ratio. Kernel postings and source bytes have different lifecycle and capacity budgets.

## Trust and leakage

The backend API key does not become a document-server token. A document-server token does not authorize target-index write or search. The backend can issue short-lived source-scoped tokens according to its document-server permission policy and exports public verification material; private signing keys stay backend-owned. The document server remains unavailable for token-protected routes until it can load valid public verification material. Source bytes, source keys, and payload paths are sensitive and must not be copied into ordinary search errors, logs, or shared support artifacts.

The configured ordinary search flow may materialize a result card through backend-held default-domain authority without a caller-supplied document-server token or file-entry ID. A result card's `MATERIALIZED`, `DENIED`, `UNAVAILABLE`, `UNSUPPORTED`, or `NOT_REQUESTED` state is product evidence, not proof that the kernel itself authorized source disclosure. Absence of rich metadata should remain a safe status rather than fabricated title or snippet text.

**Implementation trail:** source-store catalog and segment classes, `DocumentServerSourceKeyRuntime`, `DocumentServerIndexFromSourceRuntime`, document-server route handlers, backend index-from-source orchestration, and current implementation.
