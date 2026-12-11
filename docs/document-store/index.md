# Part 3 — Document Store and Document Server

<div class="eg-page-meta" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Part overview</span>
</div>

The `egothor-document-store` module models stored source objects, source keys, versions, provenance, labels, and controlled access. `egothor-document-server` provides a separate HTTP runtime. A source key and a stored-object reference are product identities; neither is a kernel `localDocId` or a physical route into a barrel.

## Architecture and storage

The [architecture chapter](architecture.md) explains publication and the boundary from the kernel index. [Source identity and versions](source-identity-and-versions.md) traces exact source-key bytes through collision-safe lookup, item and file versions, and current/historical selection. [Catalog pages and payload segments](catalog-and-segments.md) maps the current scalable catalog and source payload layout. Start here when designing storage, backup, or an API client that must distinguish source identity from search hits.

## Security and API

[Source-object security](security.md) identifies the protected object and the access decision applied to it. The [source-key HTTP API](http-api.md) maps supported document-server operations; the [route contracts](source-key-route-reference.md) give exact request fields, conditional response fields, permission scopes, and status mappings. [Backend authority and handoff](backend-handoff.md) follows token issuance, domain permission policy, and current-source indexing across the separate service boundary. A server policy on an index and a document-store policy on a source object must be evaluated at their respective boundaries.

## Operations

The [operations guide](operations.md) covers a worked default-domain workflow. [Backup and restore](backup-and-restore.md) maps the five compose volumes and records both a storage-layer cold copy and an isolated service restart from copied volumes. All ten source-backed result cards remained materializable after a process restart and after a coherent five-volume restore. A [second isolated acceptance run](recovery-acceptance.md#observed-isolated-five-volume-extension) also recovered current and historical HTTP bytes, preserved the source-audit prefix, and verified the backend audit chain. A [classified-source rehearsal](recovery-acceptance.md#exercise-the-same-label-decisions-after-volume-restore) verified the same BLP, Biba and token-scope decisions before and after restoring the five volumes. Target-filesystem qualification remains open. Operators can reproduce the [signed archive and source-audit checkpoint](backup-evidence.md) on synthetic backup fixtures.
