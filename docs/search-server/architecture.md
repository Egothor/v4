# Search-server control plane and execution boundary

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

The backend turns a reusable Java search kernel into a networked product. It owns transport validation, identity sessions, index inventory and lifecycle, pipeline templates, security policy, audit, and request orchestration. The kernel owns postings, manifest generations, query execution, and ranking after an authorized call. The separate document server owns sealed original source payloads and object-level disclosure. The Angular client presents the resulting capabilities through a same-origin gateway.

```mermaid
flowchart TB
    C[Client or browser] --> G[Gateway: static files and /v1 proxy]
    G --> T[Backend transport: limits, parsing, correlation]
    T --> A[Identity and session validation]
    A --> P[Index catalog and policy decision]
    P -->|authorized search| Q[Kernel reader snapshot and query]
    P -->|authorized mutation| W[Kernel writer and manifest publication]
    P -->|source-backed operation| D[Document-server token/source boundary]
    Q --> R[Safe response projection]
    W --> R
    D --> R
    T --> U[Bounded operational and audit evidence]
    P --> U
```

*Figure 1 — Control-plane decisions precede kernel work.* Each arrow represents an explicit handoff. The diagram does not mean audit can be ignored after a successful kernel call: route contracts determine whether audit persistence is required before a response. Gateway TLS and external IdP protocol processing are deployment-owned and omitted here.

## Request stages

1. The transport recognizes a registered method and route, bounds body and parameter sizes, parses a typed request, and assigns safe request/correlation identifiers. Unknown, malformed, or over-limit requests fail before expensive kernel work.
2. The backend validates API-key, browser-session, or trusted-proxy authentication under the configured access mode. A provider assertion is not accepted directly from an arbitrary client header; the deployment proxy must strip and replace trusted headers at its controlled boundary.
3. Index operations resolve the catalog entry and effective subject. [Authorization](security-model.md) checks accepted authentication, label/integrity rules, compartments, conflict policy, and discretionary grants before disclosing index state or executing a query. Some denials are intentionally hidden as `404`.
4. Search pins a manifest generation, binds a query to field/analyzer identity, fans out over active barrels, filters through live-document state, scores, and projects a bounded result window. The optional source-backed card path asks the document server for authorized display fields and preserves status when unavailable.
5. Mutation validates fields, source trust, index state, and quotas, then applies kernel mutations and publishes a new manifest generation. A source store publication and an index publication are separate transactions; a client must handle a partial cross-service outcome through stable identity and explicit retry policy.
6. Every route returns closed status, safe diagnostics, and request IDs. Audit and operational logs must avoid raw source bytes, credentials, protected query text, and private storage paths.

## Persistent ownership

The backend's identity repository, index catalog, pipeline/template state, operational logs, audit records, and kernel index roots are distinct durable concerns. The document server has its own source catalog, payload segments, audit, and public verification descriptor mount. A backup should capture a coherent dependency set, not simply copy one index directory and assume account, policy, source, and signing state will follow. The [deployment](deployment.md) and [operations](operations.md) guides set the run order and readiness checks.

An index can be created, opened, closed, and configured for auto-start. Opening loads and validates the persistent kernel state; closing releases its serving handle without deleting data. Server-wide and per-owner quotas bound auto-start. A running gateway can be healthy while the backend, a particular index, or the document server is unavailable. Check each readiness boundary separately.

## Concurrency and failure containment

The HTTP layer groups endpoint families behind bounded concurrency and request budgets. Search uses pinned snapshots, so a concurrent writer can publish a later generation without changing the reader's view. Writer coordination and persistent publication remain kernel responsibilities; server routing must not bypass them. Long-running source extraction or a slow document server can consume the request budget, so connection and response limits are part of the backend-to-source-store configuration. A timeout yields a safe unavailable status; it is not permission to leak raw source data from another path.

The application has one authoritative backend decision point for index operations, but deployment infrastructure still matters. A misconfigured trusted-proxy source range, missing keyring password, exposed internal listener, stale verification descriptor, or lost audit storage can defeat availability or the intended trust boundary. Test restart with persistent volumes, denied access with synthetic users, malformed request handling, and safe logs before claiming operational readiness.

**Evidence trail:** backend route registry and handlers, `IndexAuthorizationService`, request limiter, persistent identity/catalog stores, kernel resident facade, document-server orchestration, and the 0.1.0 smoke. Architecture here describes ownership and observed release boundaries, not a certification or complete threat assessment.
