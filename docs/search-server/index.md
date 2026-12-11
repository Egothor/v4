# Part 4 — Search Server and Control Plane

<div class="eg-page-meta" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Part overview</span>
</div>

`egothor-server` owns the HTTP/OpenAPI surface, identity, authorization, catalog and index lifecycle, pipeline registry, audit, operational diagnostics, and search services. It consumes supported kernel APIs. Bell–LaPadula, Biba, and conflict-of-interest policies are product-layer decisions. Their exact scope and supported profiles must be described per release; index-level policy does not imply per-document or per-field search enforcement.

## Architecture and policy

The [server architecture](architecture.md) locates control and execution boundaries. The [security model](security-model.md) identifies index-level confidentiality, integrity, conflict-of-interest, authentication, and authorization decisions; [label-policy setup](label-policy-setup.md) gives the supported configuration procedure. Read these before assuming that a search response carries a particular security guarantee.

## API and administration

The [HTTP API](http-api.md) maps the endpoint families. The [authentication reference](authentication-http-api.md) covers capability discovery, current-session status, transport authentication and local login and logout. The [operational HTTP reference](operational-http-api.md) covers component diagnostics, active requests and cancellation-probe outcomes. The [physical-index route reference](physical-index-api.md) gives individual lifecycle, search, mutation, diagnostics, and governance contracts. The [raw-source ingestion reference](raw-source-ingestion-api.md) explains the EGDS wire format, upload limits, and per-document response handling. The [metaindex reference](metaindex-api.md) explains group management, authorized target discovery, weighted search, and browser-bound pagination. The [pipeline route reference](pipeline-api.md) separates global template administration, bounded simulation, and index-local binding. The [index security route reference](index-security-api.md) maps owner, ACL, label, conflict, and accepted-authentication changes. The [local identity route reference](identity-administration-api.md) maps subjects, groups, roles, product permissions, and session-assurance rules. The [browser-session reference](browser-session-api.md) covers inventory and the two invalidation scopes. The [account recovery reference](account-recovery-api.md) distinguishes administrator-issued secrets from optional non-enumerating self-service requests and constrained completion tokens. The [credential and key reference](credential-and-key-api.md) separates API bearer issuance from provider-owned key lifecycle and custody. The [administration guide](administration.md) is the operator route through index and policy management. All depend on the caller's identity and effective permissions.

The [external identity reference](external-enrollment-api.md) covers bindings, policy matching and enrollment decisions. The [audit event reference](audit-events-api.md) explains paged inspection and how to interpret chain verification.

## Deployment and operations

Begin with [deployment](deployment.md) for the local assembly, then use [hardened deployment](hardened-deployment.md) for its narrower security and infrastructure requirements. The [operations guide](operations.md) covers routine checks and incident decisions. [Regulated deployment acceptance](acceptance-and-assurance.md) provides the named-profile test and evidence matrix that an installation owner must execute. The [multi-subject policy witness](multi-subject-policy-witness.md) provides runnable local checks for direct search and index writes. The [external sign-in acceptance guide](external-provider-acceptance.md) connects provider setup, session verification, index authority and revocation.
