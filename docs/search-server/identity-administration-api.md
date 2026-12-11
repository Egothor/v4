# Local identity administration HTTP routes

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

This chapter covers **17 registered operations**: four subject operations, five group operations, six role operations, one permission-catalog read, and one session-assurance-policy write. Account credentials, recovery, external evidence binding and enrollment, API keys, and browser-session lifecycle are separate route families. Creating a subject here creates an identity record; it does **not** create a password, TOTP secret, API key, browser session, or external identity binding.

## Authority and state boundaries

All 17 operations require an authenticated session whose **identity permissions** contain `SECURITY_ADMIN` or `SERVER_ADMIN`. `IDENTITY_MANAGE` alone is not sufficient for these handlers. The service checks that permission before releasing an inventory or applying a mutation. It audits reads and outcomes; repository mutations use a precommit audit followed by a persisted identity change. A successful role assignment does not bypass a physical index's owner, ACL, label, accepted-authentication, state, or conflict checks. The [index security reference](index-security-api.md) describes those separate decisions.

```mermaid
flowchart TB
    A[Security administrator] --> H[Identity administration]
    H --> R[(Local identity repository)]
    R --> S[Authentication creates a session]
    S --> I[Index policy evaluation]
    classDef actor fill:#e7f2ff,stroke:#265a90,color:#102a44
    classDef store fill:#e9f4ed,stroke:#277649,color:#123d27
    classDef decision fill:#fff0e3,stroke:#a45216,color:#492405
    class A actor
    class R store
    class I decision
```

*Figure 1. Identity administration and later access are separate decisions.* The diagram omits credential validation and transport limits. The authentication path derives product permissions from **enabled roles assigned to the subject**; a group assignment is recorded in the session for index-principal evaluation, but does not itself add product permissions. A matching assurance rule can reduce active clearance and compartments. Index authorization subsequently applies the physical target's current policy. Neither the identity inventory nor a successful mutation proves that an ordinary subject may search an index.

The subject's durable `maxClearanceLabel`/`maxClearanceRank`, compartments, and integrity label/rank are identity metadata. A session receives active values at authentication time, subject to requested clearance and matching assurance caps. The index-level confidentiality and integrity registries are configured independently; writing a label string to a subject does not create an index level or grant access. Use [label-policy setup](label-policy-setup.md) for a coherent index-level configuration.

## Route inventory and response shapes

Every mutation accepts JSON. Successful subject, group, and role creation returns HTTP `201`; session-assurance create-or-replace and the other successful mutations return `200`. The mutation body is `{"status":"SUCCESS","affectedCount":1}` for a persisted change. An already-present role or group assignment, or removal of an absent assignment from an enabled subject, completes with `affectedCount: 0`. This count reports the administrative change, not the number of sessions or indexes affected.

The four inventories return HTTP `200` with `status: "SUCCESS"` and one named array: `subjects`, `groups`, `roles`, or `permissions`. They are sorted by ID or permission name. The GET requests do not create or change an assignment.

### Subjects

- `GET /v1/security/subjects` — safe subject inventory. Each item reports `subjectId`, `enabled`, `displayName`, `securityDomainId`, maximum clearance label/rank, `compartments`, integrity label/rank, `roleIds`, and `groupIds`. It omits aliases, extension attributes, credential material, external evidence, recovery state, tokens, secrets, and paths.
- `POST /v1/security/subjects` — create an **enabled** local subject. Required: `subjectId`, a canonical `sub-` prefixed UUID such as `sub-11111111-1111-1111-1111-111111111111`. Optional: `displayName` (default `HTTP Subject`, at most 256 characters), `description` (at most 512), `securityDomainId` (default `default`, at most 64), `maxClearanceLabel` (default `PUBLIC`, at most 128), nonnegative `maxClearanceRank` (default 0), `compartments` (default empty), `integrityLabel` (default `ORDINARY`, at most 128), and nonnegative `integrityRank` (default 0). The record starts with no roles, groups, aliases, or extension attributes.
- `POST /v1/security/subjects:update-security` — replace the subject's maximum clearance label/rank, compartment set, and integrity label/rank. The OpenAPI schema requires `subjectId`, `maxClearanceLabel`, `maxClearanceRank`, `compartments`, `integrityLabel`, and `integrityRank`. Both ranks must be nonnegative. The current HTTP parser accepts an omitted `compartments` field and replaces the old set with **empty**, so always supply the intended set explicitly. The route requires an existing **enabled** subject and preserves its other metadata, assignments, and recovery contact. Omission is not an instruction to retain an old value.
- `POST /v1/security/subjects:disable` — disable the subject named by required `subjectId`. On successful repository publication it also disables that subject's enabled API-key and local-password credentials and invalidates active local-account recovery; the identity record remains. Active external mappings, external-enrollment policy target references, or enabled document-server grants can block the change until their references are resolved. A newly authenticated session cannot be created for a disabled subject. Do not assume that a pre-existing browser or bearer session is immediately revoked by this mutation; validate the session lifecycle separately.

For `compartments`, each string is at most 128 characters and the repository validates bounded, unique references. The HTTP `subjectId` length limit is 64 characters, while the repository additionally enforces the `sub-` UUID form. An arbitrary username is not a valid subject ID.

### Groups

- `GET /v1/security/groups` — safe inventory of `groupId`, `enabled`, `displayName`, and `memberSubjectIds`. Membership identifiers are visible only through this privileged inventory.
- `POST /v1/security/groups` — create an enabled local group with required `groupId`; optional `displayName` defaults to `HTTP Group` and optional `description` is at most 512 characters. Its initial membership is empty. The ID is a lowercase machine identifier of 3–64 characters using letters, digits, and hyphens, beginning with a letter.
- `POST /v1/security/groups:add-subject` — add an **enabled** subject to an **enabled** group. The JSON body requires `subjectId` and `groupId`. An existing assignment is a successful no-op (`affectedCount: 0`).
- `POST /v1/security/groups:remove-subject` — remove the named group ID from an **enabled** subject's assignment list. The body requires `subjectId` and `groupId`. An absent assignment is a successful no-op; this path does not require the group to remain enabled or present. The subject's recovery contact is preserved.
- `POST /v1/security/groups:disable` — disable the group named by required `groupId`. First remove it from every **enabled** subject and resolve any external-enrollment policy defaults or enabled document-server grants that reference it. Otherwise repository consistency rejects the disable. Disabling does not automatically remove subject assignments.

Group membership can participate in an index ACL whose principal kind is `GROUP`. It does not confer one of the product-level `IdentityPermission` values by itself. A caller still needs the applicable route permission and must pass all other index-policy gates.

### Roles and the permission catalog

- `GET /v1/security/permissions` — the current **closed product-level** `IdentityPermission` enum as a sorted `permissions` array. Read it before creating or replacing a role. This is not the index-local ACL permission vocabulary.
- `GET /v1/security/roles` — safe inventory of `roleId`, `enabled`, `displayName`, and product-level `permissions`.
- `POST /v1/security/roles` — create an enabled role with required `roleId` and nonempty `permissions` array. Each entry must be an exact permission name from the catalog. The current HTTP facade assigns display name `HTTP Role`; this request cannot set a role description.
- `POST /v1/security/roles:update-permissions` — **replace the entire** nonempty permission set of an existing enabled `roleId`. Send every permission the role must retain. The facade sorts and deduplicates entries before storage.
- `POST /v1/security/roles:assign` — assign an **enabled** role to an **enabled** subject; body requires `subjectId` and `roleId`. An existing assignment succeeds with `affectedCount: 0`.
- `POST /v1/security/roles:revoke` — remove a role ID from an **enabled** subject's assignments; body requires `subjectId` and `roleId`. An absent assignment succeeds with `affectedCount: 0`; this route does not require the role to remain enabled or present. The subject's recovery contact is preserved.
- `POST /v1/security/roles:disable` — disable the role named by required `roleId`. First revoke it from every **enabled** subject and resolve any external-enrollment policy defaults or enabled document-server grants that reference it. Otherwise repository consistency rejects the disable. The stored role remains visible in privileged inventory, but disabled roles are excluded when a new session's product permissions are assembled.

Role IDs use the same 3–64-character lowercase machine-ID form as group IDs. Product permissions such as `INDEX_READ`, `INDEX_SEARCH_DIRECT`, and `SECURITY_ADMIN` are distinct from index-local ACL entries such as `INDEX_SEARCH` and `INDEX_READ_DOCUMENT`. For example, a role containing `INDEX_SEARCH_DIRECT` can satisfy the direct-search **route** gate but cannot alone satisfy a physical index's `INDEX_SEARCH` ACL, confidentiality, integrity, or conflict decision.

## Session-assurance policy

`POST /v1/security/session-assurance-policies` creates or replaces one durable rule identified by `policyId` (a 3–64-character lowercase machine ID). There is no corresponding public GET in this route family. Required by the OpenAPI contract: nonempty `authenticationMethods`, `maxClearanceLabel`, nonnegative `maxClearanceRank`, and `allowedCompartments`; `enabled` defaults to `true`, and `providerIds` defaults to empty. Authentication method names are `API_KEY`, `LOCAL_PASSWORD_MFA`, `DEVELOPMENT_TRUSTED_NAME`, and `EXTERNAL_EVIDENCE`. Unknown values are rejected. `providerIds: []` matches any provider for a listed method; a nonempty array narrows the match. The current HTTP parser also treats an omitted `allowedCompartments` as empty, but send it explicitly to meet the published schema.

At session creation, every **enabled matching** policy can lower the active clearance rank; when it does, the active label becomes the policy's label. A nonempty `allowedCompartments` intersects the current active compartments; an empty list adds no compartment cap. The rule cannot raise clearance or integrity, change the subject's durable maximum, grant a role, or elevate a running session. Multiple matching rules are applied to the new session in repository order; the resulting rank cannot exceed the subject/requested limit or a lower matching cap. Plan policy changes together with a fresh authentication check, rather than expecting an existing session to be rewritten.

```http
POST /v1/security/session-assurance-policies HTTP/1.1
Authorization: Bearer <REDACTED_SECURITY_ADMIN_KEY>
Content-Type: application/json

{"policyId":"api-public","enabled":true,"authenticationMethods":["API_KEY"],"providerIds":[],"maxClearanceLabel":"PUBLIC","maxClearanceRank":0,"allowedCompartments":[]}
```

This is a **request template**. If accepted, the HTTP response is `200` with `{"status":"SUCCESS","affectedCount":1}`. With an empty provider list it applies to every newly authenticated API-key session, including an administrator using an API key. Verify an intended administrative access path before deploying such a broad rule. A later policy replacement with `"enabled":false` disables that record; it does not delete the record.

## Minimal administrative sequence

The following is a **source-checked request sequence, not an observed service transcript**. Replace the sample IDs with non-sensitive deployment IDs and use an authenticated security-administrator credential. The first request creates only an identity record; a separate credential or external binding is needed before the new subject can sign in.

```http
POST /v1/security/subjects HTTP/1.1
Authorization: Bearer <REDACTED_SECURITY_ADMIN_KEY>
Content-Type: application/json

{"subjectId":"sub-11111111-1111-1111-1111-111111111111","displayName":"Research reader","securityDomainId":"default","maxClearanceLabel":"PUBLIC","maxClearanceRank":0,"compartments":[],"integrityLabel":"ORDINARY","integrityRank":0}
```

```http
POST /v1/security/roles HTTP/1.1
Authorization: Bearer <REDACTED_SECURITY_ADMIN_KEY>
Content-Type: application/json

{"roleId":"role-research-reader","permissions":["INDEX_READ","INDEX_SEARCH_DIRECT"]}
```

```http
POST /v1/security/roles:assign HTTP/1.1
Authorization: Bearer <REDACTED_SECURITY_ADMIN_KEY>
Content-Type: application/json

{"subjectId":"sub-11111111-1111-1111-1111-111111111111","roleId":"role-research-reader"}
```

The create responses have HTTP `201` and the assignment has `200`, each with `status: "SUCCESS"` and `affectedCount: 1` when this is a fresh record/assignment. `GET /v1/security/subjects` should then show the role ID on the sample subject; `GET /v1/security/roles` should show the role's two permission names. To use group-based index ACLs, create a group, add the subject with `POST /v1/security/groups:add-subject`, and verify `memberSubjectIds` in `GET /v1/security/groups`. The index still needs a suitable [index-local grant and policy](index-security-api.md#owner-and-discretionary-grants). A real access check must use the subject's own fresh authenticated session, not the administrator's session.

## Rejection, audit, and verification

An unauthenticated request returns `401`. A request authenticated without `SECURITY_ADMIN` or `SERVER_ADMIN` receives a closed `404` and no inventory payload when service authorization is reached. Malformed JSON, missing required fields, invalid enum names, empty required arrays, and invalid subject/group/role/session-assurance request records are rejected as `400 MALFORMED_REQUEST` before service mutation. A mutation rejected **by the service** returns `422` with a bounded safe reason such as `STORE_REJECTED`, `SUBJECT_UNAVAILABLE`, `GROUP_UNAVAILABLE`, or `ROLE_UNAVAILABLE`; this covers duplicate IDs, blocked disables, absent or disabled assignment targets, and invalid replacement security attributes after the subject is found. A genuine identity-repository failure remains a redacted `500 INTERNAL_FAILURE`. An HTTP success does not identify a credential, prove an index grant, or guarantee that a previous session has changed.

For a change whose response was lost, read the relevant privileged inventory and available audit records before retrying. This is especially important for whole-role permission replacement and whole-subject security-tuple replacement. A stored identity mutation emits a precommit audit record before the repository write. The later outcome audit can fail after a successful write, so a precommit record alone is not proof of persistence and an absent outcome record is not proof of failure. After a privilege reduction, inspect the inventory, establish a **fresh** subject session, and test the intended allowed and denied index operations from separate subjects. After disabling a subject, inspect the inventory and attempt fresh authentication to confirm denial; evaluate any pre-existing session against the deployment's session-revocation behavior separately. Preserve request and correlation IDs for diagnostics, while keeping credentials and personal data out of logs. The broader executed multi-subject BLP/Biba/conflict acceptance transcript remains an open D4 task.

**Implementation trail:** bundled `egothor-t16-openapi.yaml`; `EgothorHttpApi.register`; `ServiceBackedHttpApplicationFacade` identity parsers, inventories, and response mapping; `SecurityAdministrationService`; `IdentityValidation`, `SubjectSessionFactory`, and `SessionAssurancePolicyRecord`; current `HttpTransportServiceTest` and `SecurityAdministrationServiceTest` cases.
