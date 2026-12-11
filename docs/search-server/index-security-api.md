# Index security administration HTTP routes

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

These routes configure the **physical index as the protected object**. They do not label individual documents or replace the document server's source-object policy. An index policy mutation is a privileged operation against an existing index, not a way to create a new physical index. The [worked label-policy setup](label-policy-setup.md) gives one ordered request sequence; this chapter is the route contract and explains its validation boundaries.

## The authority gate shared by mutations

Every mutation in this family first requires an authenticated subject and an `indexId` in the JSON body. The HTTP handler probes current `INDEX_CONFIGURE_SECURITY` authority for that physical target and, when needed, obtains a conflict-policy execution reservation **before** dispatching the specific mutation. The service then requires `SECURITY_ADMIN` or `SERVER_ADMIN` identity permission for ACL and policy changes, and rechecks the current index/session authorization at publication. Owner transfer accepts those administrative permissions or `SECURITY_CISO_OVERRIDE` at its service boundary; the HTTP physical-index gate still applies. An owner or a security administrator is not automatically exempt from active confidentiality, integrity, accepted-authentication, state, or conflict checks.

```mermaid
flowchart TB
    A[Authenticated request with indexId] --> P[Probe INDEX_CONFIGURE_SECURITY]
    P -->|allowed| C[Reserve conflict execution if required]
    P -->|denied| H[Closed index unavailable]
    C -->|allowed| M[Parse and validate mutation]
    C -->|denied| H
    M --> G[Check security-admin identity permission]
    G --> R[Recheck current index and session]
    R --> U[Audit and publish policy change]
```

*Figure 1. Index policy mutation boundary.* The diagram omits transport body-size and JSON syntax rejection, which can occur before this flow. The handler's probe and reservation precede disclosure of detailed mutation errors for a hidden target. The service revalidates against current index and identity state; a previous successful inventory response is not a mutation permit. A successful policy update can change the conditions for the **next** request, including the administrator's own access.

## Read the safe policy inventory

`GET /v1/security/indexes` returns `200` with `{"status":"SUCCESS","indexes":[...]}` for a caller with `SECURITY_ADMIN` or `SERVER_ADMIN`. Each summary has `indexId`, `ownerSubjectId`, `state`, `aclEntries`, `confidentiality`, `integrity`, `conflict`, `acceptedAuthentication`, `confidentialityLevels`, and `integrityLevels`. ACL entries report principal kind/ID, permission names, and enablement. The label summaries report **descriptor** values and selected policy rule names; the level arrays show registered ranks and enabled state. The projection omits storage paths, document text, raw metadata, keys, and credentials. This security-administrator inventory is a different surface from [physical management inventory](physical-index-api.md#inventory-and-search-targets) and end-user search-target discovery.

This inventory is deliberately **partial policy evidence**. It does not expose nested confidentiality-policy label/rank/compartments, nested integrity-policy label/rank/trusted-ingest fields, or nested conflict-policy class/group. Therefore the inventory alone cannot prove every operand of an enabled policy after mutation. Retain the approved request and safe audit evidence, and test the intended allowed and denied behavior with separate sessions; an authorized configuration inspection may be needed for exact nested values.

`GET` has no mutation body and does not reserve a conflict assignment. `401` means no valid authentication; a caller without the required security-administration identity permission receives a closed `404`. The route lists safe summaries from the catalog; it is not a test of whether a particular ordinary subject could search each index. Use an actual authorized and denied request for that decision.

## Owner and discretionary grants

### Transfer the owner

`POST /v1/security/indexes:transfer-owner` requires `indexId` (at most 96 characters) and `ownerSubjectId` (at most 64). The new owner must be an **enabled existing subject**. Success is `200` with `{"status":"SUCCESS","affectedCount":1}`. The transfer preserves the single-owner invariant in index-local and catalog state. A subject ID is not a username; obtain the exact ID from an authorized identity inventory. The route has separate owner-transfer checks and can reject a transfer even after the initial physical-index probe. Do not retry a transfer after an ambiguous connection failure without reading the current owner.

### Grant or revoke one ACL permission

`POST /v1/security/indexes:grant-acl` and `POST /v1/security/indexes:revoke-acl` both require `indexId`, `principalKind` (`SUBJECT`, `GROUP`, or `ROLE`), `principalId`, and a named `permission`. A grant requires the named principal to exist and be enabled; it adds one permission to an existing matching entry or creates/enables that entry. A revoke removes one permission from the matching entry and removes the entry if no permissions remain. Neither route replaces the whole ACL. Success is `200` with the aggregate mutation result; a grant is **not** proof that the subject passes labels, conflict, accepted authentication, state, or any separate operation requirement.

The supported ACL permission vocabulary is:

- Search and disclosure: `INDEX_SEARCH`, `INDEX_READ_METADATA`, `INDEX_READ_DOCUMENT`.
- Document changes: `INDEX_ADD_DOCUMENT`, `INDEX_UPDATE_DOCUMENT`, `INDEX_DELETE_DOCUMENT`, `INDEX_DELETE_BY_QUERY`.
- Lifecycle: `INDEX_OPEN`, `INDEX_CLOSE`, `INDEX_ARCHIVE`, `INDEX_RESTORE`, `INDEX_DELETE_INDEX`.
- Configuration and operations: `INDEX_MANAGE`, `INDEX_CONFIGURE_SECURITY`, `INDEX_CONFIGURE_PIPELINE`, `INDEX_CONFIGURE_AUTOSTART`, `INDEX_READ_DIAGNOSTICS`, `INDEX_EXPORT_SUPPORT_BUNDLE`.

This is the current enum vocabulary, not a promise that every named operation has a public HTTP route. The permission catalog and deployed route set determine usable operations. An ACL entry can authorize only the operation it names; for example, `INDEX_SEARCH` does not itself grant `INDEX_READ_DOCUMENT`.

```http
POST /v1/security/indexes:grant-acl HTTP/1.1
Authorization: Bearer <REDACTED_SECURITY_ADMIN_KEY>
Content-Type: application/json

{"indexId":"idx-example","principalKind":"SUBJECT","principalId":"<EXISTING_SUBJECT_ID>","permission":"INDEX_SEARCH"}
```

This is a **request template**, not a captured service transcript. Replace the subject placeholder with an enabled subject ID. Read the resulting `aclEntries` via `GET /v1/security/indexes` and test the subject's own request under its active session attributes.

## Mandatory labels and level order

### Replace both level registries

`POST /v1/security/indexes:update-level-registries` requires `indexId`, `confidentialityLevels`, and `integrityLevels`. Each array contains level records with `levelId`, nonnegative `rank`, and optional `enabled` (default `true`). Each registry must contain enabled `ANONYMOUS` at rank 0. This request **replaces both entire registries**, not one entry. The service rejects a replacement that would invalidate the index's current confidentiality or integrity descriptor, or an enabled policy's referenced label/rank. Unknown or disabled references must not be used as a fallback to weaken a policy. Read the current full arrays, preserve needed levels, then submit both complete replacements.

### Replace confidentiality descriptor and policy

`POST /v1/security/indexes:update-confidentiality` requires `indexId`, `classificationLevel`, nonnegative `classificationRank`, and `compartments`. Its optional `policy` object selects `enabled`, `readRule` (`NO_READ_UP`, `SAME_LEVEL_READ`, `READ_DISABLED`), `writeRule` (`NO_WRITE_DOWN`, `SAME_LEVEL_WRITE`, `TRUSTED_WRITE_ONLY`, `WRITE_DISABLED`), `compartmentRule` (`REQUIRE_ALL`, `IGNORE`), and optional policy label/rank/compartments. The service validates the descriptor's label/rank against the current confidentiality registry; it also validates an **enabled** policy's label/rank. If `policy` is omitted, the parser constructs a **disabled** policy. If nested `policy.compartments` is omitted, it becomes empty rather than inheriting the top-level `compartments`. Send both explicitly when compartment enforcement is intended.

`NO_READ_UP` compares the active session clearance with the index classification. The implemented `NO_WRITE_DOWN` path requires trusted **source classification evidence** and compares that source rank with the target index rank; it is not merely a comparison of the active subject's clearance. See [the decision model](security-model.md#confidentiality-belllapadula-style-rules) for exact inequalities and the [configuration sequence](label-policy-setup.md#3-apply-the-confidentiality-rule) for a request body that keeps descriptor and policy compartments aligned.

### Replace integrity descriptor and policy

`POST /v1/security/indexes:update-integrity` requires `indexId`, `integrityLevel`, and nonnegative `integrityRank`. Top-level `trustedIngestRequired` and `allowedIngestProfiles` describe the index's integrity descriptor. The optional nested `policy` selects `enabled`, `readRule` (`NO_READ_DOWN`, `SAME_LEVEL_READ`, `READ_UNRESTRICTED`), `writeRule` (`NO_WRITE_UP`, `SAME_LEVEL_WRITE`, `TRUSTED_WRITE_ONLY`, `WRITE_DISABLED`), policy label/rank, and its **own** trusted-ingest requirement and profiles. An omitted nested policy is disabled; nested trust settings do not inherit top-level settings. The service validates descriptor and enabled-policy levels against the current integrity registry.

`NO_READ_DOWN` and `NO_WRITE_UP` use the active subject's integrity rank against the index rank. Trusted-ingest requirements are additional gates, not substitutes for the rank check. See [the decision model](security-model.md#integrity-biba-style-rules) and [the worked setup](label-policy-setup.md#4-apply-the-integrity-and-ingest-rule). For both label routes, the body supplies a replacement descriptor **and** policy; an omitted `policy.enabled` defaults to `false` in the current parser, which can unintentionally disable enforcement if an administrator assumes it means “keep the current value.”

## Conflict and authentication acceptance

### Replace conflict metadata and policy

`POST /v1/security/indexes:update-conflict` requires `indexId`, `conflictClass`, and `conflictGroup`. Optional nested `policy` has `enabled`, `conflictClass`, and `conflictGroup`. The nested class/group default from the top-level values, but `enabled` defaults to `false`; supply it explicitly to enforce a conflict rule. The catalog descriptor and evaluator policy are separate values updated in one request. A later protected access may reserve the session's group in the named class; merely listing security inventory does not. When changing a protected index, the **current** policy is applied to authorize the mutation before the proposed policy is published.

### Replace accepted-authentication policy

`POST /v1/security/indexes:update-accepted-authentication` requires `indexId` and optionally supplies `allowedProviderIds`, `allowedProviderKindIds`, `allowedAuthenticationMethods`, `allowedEvidenceSchemaIds`, `minimumAssuranceRank`, `requireMfa`, `allowDevelopmentProviders`, `requireProductionEligibleProvider`, `rejectPublicProviders`, and `serviceOnly`. The route replaces the whole accepted-authentication policy. Omitted arrays become empty and omitted booleans are `false`; `minimumAssuranceRank` defaults to 0. Preserve every intended predicate explicitly. A stricter new policy can make the administrator's next API-key request fail even when its `SECURITY_ADMIN` role remains unchanged. Validate the actual transport evidence before imposing production-provider, MFA, or assurance requirements. The [worked setup](label-policy-setup.md#5-restrict-accepted-authentication) shows the current API-key boundary.

## Response, audit, and recovery of an attempted change

For all eight mutation routes above, success is HTTP `200` with `status: "SUCCESS"` and an `affectedCount` aggregate. Authentication failure is `401`. A hidden or unauthorized physical target returns `404 INDEX_UNAVAILABLE` before detailed mutation validation; a denied security-admin identity permission can also be represented as a closed `404`. Invalid JSON or enum syntax can return `400`. Policy and registry validation failures inside the index mutation service are deliberately mapped to `404 INDEX_UNAVAILABLE`; some principal or owner prechecks can return `422` with a safe reason. Read the safe error `code`, `requestId`, and `correlationId`; do not use denial wording to infer whether an index or principal exists.

Each accepted mutation is audited with safe operation, actor, target and outcome metadata; the index path performs a precommit audit before publication. A `200` means the server completed its mutation response, not that every intended subject can now access the target. For a request whose connection ended before a response, inspect the partial safe inventory and audit trail before deciding whether to retry; use controlled configuration inspection if the omitted nested policy values matter. After replacing a policy, perform an authorized and a denied operation from **separate subject sessions**. Confirm that the new rule is effective, the denial does not disclose protected index details, and the administrative account retains a supported recovery route. The request examples here and in the setup chapter are templates; the named multi-subject executed transcript remains a separate D4 acceptance task.

**Implementation trail:** `EgothorHttpApi` security route registration and `securedIndexSecurityMutation`, `ServiceBackedHttpApplicationFacade` request parsers and response mapping, `SecurityAdministrationService`, `IndexAuthorizationService`, `IndexOwnerAdministrationService`, bundled OpenAPI, and current HTTP authorization tests.
