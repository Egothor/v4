# Authorization and information-flow controls

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--security">Security &amp; assurance</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-sitemap-outline:</span> Architects</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## Protected object and decision boundary

The backend authorizes operations on a **search index** before executing or disclosing the operation. The effective subject is the validated session, with active clearance, compartments, integrity label, authentication assurance, roles, groups, and identity permissions. The index has owner/ACL data, state, accepted-authentication policy, confidentiality classification, integrity label, and optional conflict policy. The kernel does not make these decisions; it receives an authorized request at the product boundary. Original source objects are separately protected by the document server's domain and token policy.

- **May this subject search the index?** Search Server evaluates index policy before executing the search.
- **Is this matching document still live?** Search Kernel filters deleted documents using the [pinned index generation](../kernel/query-and-lifecycle.md#snapshot-consistency). This check describes the index state.
- **May this caller read the original or receive source-backed card fields?** Document Server applies [source-object policy](../document-store/security.md) to the requested disclosure. Readback of original bytes and [result-card materialization](../document-store/source-key-route-reference.md#internal-index-and-materialization-handoff) have operation-specific authority.

```mermaid
flowchart TB
    A[Authenticated request] --> S{Session and subject valid?}
    S -->|no| D[Bounded denial]
    S -->|yes| I{Index state permits operation?}
    I -->|no| D
    I -->|yes| H{Authentication method accepted?}
    H -->|no| D
    H -->|yes| C{BLP and Biba checks pass?}
    C -->|no| D
    C -->|yes| W{Conflict policy permits?}
    W -->|no| D
    W -->|yes| R{Owner, admin, ACL or role grants?}
    R -->|no| D
    R -->|yes| E[Execute and audit outcome]
```

*Figure 1 — Index authorization order.* The implementation evaluates confidentiality and integrity before returning either policy denial; then conflict policy and the discretionary grant. Owner or admin status does not bypass earlier label, session, or accepted-authentication checks. The diagram abstracts route-specific transport validation and object-store checks.

## Confidentiality: Bell–LaPadula-style rules

Let \(c_s\) be the session's active clearance rank, \(c_o\) the index classification rank, and \(C_s,C_o\) their compartment sets. Enabled `REQUIRE_ALL` requires \(C_o\subseteq C_s\) for access. For read-like operations, `NO_READ_UP` allows only \(c_s\ge c_o\); `SAME_LEVEL_READ` requires equality; `READ_DISABLED` denies. For write-like operations, `SAME_LEVEL_WRITE` requires equality and `TRUSTED_WRITE_ONLY` requires a trusted write context. The implemented `NO_WRITE_DOWN` path requires **source classification evidence** and rejects a source rank above the target index rank: \(c_{\mathrm{source}}\le c_o\). It is incorrect to describe this particular rule as a simple comparison of the active subject rank with the index rank. Missing source classification fails closed under that rule.

| Scenario | Configured rule | Decision before ACL check |
| --- | --- | --- |
| Session rank 2 reads index rank 4 | `NO_READ_UP` | Deny. |
| Session rank 4 reads index rank 2 | `NO_READ_UP` | Pass confidentiality rank check. |
| Session rank 4 lacks index compartment `ALPHA` | `REQUIRE_ALL` | Deny even if rank passes. |
| Source rank 5 writes to index rank 4 | `NO_WRITE_DOWN` | Deny. |
| Source rank unknown writes to index rank 4 | `NO_WRITE_DOWN` | Deny. The [runtime write witness](multi-subject-policy-witness.md#source-classification-boundary) shows the current HTTP source-rank boundary. |

These are policy-check examples, not full authorization decisions. A passing row still needs accepted authentication, integrity, conflict, and owner/admin/ACL/RBAC authorization.

## Integrity: Biba-style rules

Let \(i_s\) be the session integrity rank and \(i_o\) the index integrity rank. `NO_READ_DOWN` rejects \(i_s>i_o\); `SAME_LEVEL_READ` requires equality. `NO_WRITE_UP` rejects \(i_s<i_o\); `SAME_LEVEL_WRITE` requires equality. The write policy can additionally require a trusted write context, trusted ingest context, and an allowed ingest profile. If a required profile or trust signal is absent, the request fails closed.

| Scenario | Rule | Decision before ACL check |
| --- | --- | --- |
| Integrity rank 4 reads rank 2 | `NO_READ_DOWN` | Deny. |
| Integrity rank 2 reads rank 4 | `NO_READ_DOWN` | Pass integrity rank check. |
| Integrity rank 2 writes rank 4 | `NO_WRITE_UP` | Deny. |
| Integrity rank 4 writes rank 2 | `NO_WRITE_UP` | Pass rank check; other write requirements still apply. |

The index-level policy is configurable and supports disabled or variant rules. It should not be advertised as a universal textbook “strict Biba” profile without naming the selected read and write rules. Nor does an index label automatically prove that each document in it was labeled correctly at ingest.

## Conflict, grants, and existence hiding

After label checks, an enabled conflict policy examines the session's active assignment for a conflict class. A different already-active group in that class denies; a first permitted access can establish the assignment. Finally, the service evaluates owner, administrative privilege, ACL, and role permissions. Delete-by-query has an explicit separate permission path. Index state also matters: a closed index can allow management operations while rejecting search.

An unauthorized request may be returned as a bounded denial or hidden `404` according to route and disclosure policy. A hidden response should not expose index existence in its body or details. Audit records use safe actor, operation, reason, and correlation data; they must not contain raw query text, source bytes, credentials, or protected metadata. Operators should test both a permitted request and a denied request under the intended profile.

## Residual risk and assurance boundary

These controls protect the configured backend operations at the product decision point. They do not automatically eliminate term-frequency leakage in stored index files, access-pattern leakage to infrastructure observers, timing variation, query-volume inference, backup exposure, or administrator access to underlying host resources. Term-hash derivation and source-store labels require their own threat analysis. TLS/mTLS, provider trust, secret custody, host permissions, audit retention, and backup controls remain deployment responsibilities. The described mechanisms do not themselves establish certification, accreditation, FIPS validation, or compliance readiness.

**Implementation trail:** `IndexAuthorizationService`, `AuthorizationRequest`, confidentiality and integrity policy enums, conflict evaluator, index ACL types, transport denial tests, and current implementation. The decision tables above are derived from the implemented comparisons, not merely from the names of BLP and Biba.
