# Part 4 — Search Server and Control Plane

<div class="eg-page-meta" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Part overview</span>
</div>

Search Server lets people and applications use a shared search service through a browser or HTTP API. It manages who can search, write to, or administer each index. A source-enabled deployment adds Document Server for separately authorized access to stored originals.

| What do you need to do? | Start here |
| --- | --- |
| Deploy the service | [Choose a deployment topology](deployment.md#choose-the-supported-topology) for standalone, source-enabled, or offline use. |
| Send data and search | [Start with the HTTP API overview](http-api.md#route-family-map). Choose prepared fields, a raw upload, or an existing stored source. |
| Set up an account or grant access | [Use the administration guide](administration.md) to authenticate, create an index, and configure access. |
| Diagnose a problem | [Follow the incident decision table](operations.md#incident-decision-table) to pick the first check. |

## Architecture and policy

The [server architecture](architecture.md) locates control and execution boundaries and shows where the service calls the kernel. The [security model](security-model.md) identifies index-level confidentiality, integrity, conflict-of-interest, authentication, and authorization decisions. [Label-policy setup](label-policy-setup.md) gives the supported configuration procedure. The configured index policy governs operations at the product boundary. Each deployment must establish any separate document-level or field-level guarantees.

## API and administration

### Index data and run queries

- [Physical-index routes](physical-index-api.md) for lifecycle, prepared mutations, search, and diagnostics.
- [Raw-source ingestion](raw-source-ingestion-api.md) for the upload format, limits, and per-document results.
- [Indexing from Document Store](../document-store/backend-handoff.md#index-current-sources-under-two-authorities) for an existing source key.
- [Metaindex routes](metaindex-api.md) for administering and searching groups of physical indexes.
- [Pipeline routes](pipeline-api.md) for managing templates, simulating analysis, and binding templates to indexes.

### Configure identities and access

- [Authentication](authentication-http-api.md) for capability discovery, session status, login, and logout.
- [Index security](index-security-api.md) for ownership, ACLs, labels, conflict rules, and accepted authentication.
- [Local identity](identity-administration-api.md) and [external enrollment](external-enrollment-api.md) for subjects, grants, and provider bindings.
- [Browser sessions](browser-session-api.md) and [account recovery](account-recovery-api.md) for session invalidation and recovery.
- [Credentials and keys](credential-and-key-api.md) for API bearer issuance and provider key custody.

### Inspect service state and audit

- [Operational HTTP reference](operational-http-api.md) for component diagnostics, active requests, and cancellation probes.
- [Audit events](audit-events-api.md) for paged inspection and chain verification.

## Deployment and operations

Begin with [deployment](deployment.md) for the local assembly, then use [hardened deployment](hardened-deployment.md) for its narrower security and infrastructure requirements. The [operations guide](operations.md) covers routine checks and incident decisions. [Regulated deployment acceptance](acceptance-and-assurance.md) provides the named-profile test and evidence matrix that an installation owner must execute. The [multi-subject policy witness](multi-subject-policy-witness.md) provides runnable local checks for direct search and index writes. The [external sign-in acceptance guide](external-provider-acceptance.md) connects provider setup, session verification, index authority and revocation.
