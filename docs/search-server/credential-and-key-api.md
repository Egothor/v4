# Credentials and provider-owned keys

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--security">Security &amp; assurance</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

## Two objects, two lifecycles

An **API-key credential** authenticates a subject at the HTTP boundary. Its bearer value has the form `<credentialId>.<secret suffix>`. The issue operation returns the entire bearer value once as `oneTimeSecret`; later inventory returns only credential metadata. Disabling the credential prevents subsequent bearer authentication. The `verificationSecretRef` in the issue request identifies a backend key reference used for verifier derivation; it is not the bearer value and is absent from credential inventory.

A **catalog key reference** identifies material owned or read by a configured secret provider. The catalog stores provider reference metadata, owner, provider kind, algorithm, state, and index usage relationships. Provider generation and monitored import can create and assign one. Assignment attaches an existing **unowned** reference to one enabled subject. A subject can request retirement of an **active, caller-owned** reference when its provider supports the action; the server checks index usage and refuses API-verifier and local TOTP purpose references. These operations do not return raw key bytes. A catalog key may support an API-key verifier or another security use, but the two objects are never interchangeable.

```mermaid
flowchart TB
  C[Authorized HTTP caller] --> G[Search Server identity and permission gate]
  G -->|Issue or disable API credential| A[Identity repository: credential metadata and verifier]
  G -->|Generate, import, disable, delete| P[Configured secret provider]
  P -->|Safe reference after provider success| K[Server catalog: key reference and owner]
  K -->|Usage check| I[Index and security references]
  G -->|Redacted outcome| C
```

*Figure 1 — The HTTP response contains metadata or a one-time API bearer value, never provider key material.* The provider and catalog are separate persistence boundaries. The diagram omits the monitored import directory and audit store; both affect failure handling below.

## Registered route inventory

The table describes the registered server routes. Authentication is required for every route. `SECURITY_ADMIN` and `SERVER_ADMIN` mean **effective identity permissions in the active session**, not merely a role name or a key owner field. A missing credential is rejected at the HTTP authentication boundary with `401`; an authenticated caller lacking a required administrator permission receives a hidden `404`.

| Method and path | Authority | Required body | Success and meaning |
| --- | --- | --- | --- |
| `GET /v1/security/key-providers` | Security administrator | None | `200`, safe capability inventory for recognized provider kinds. |
| `GET /v1/security/keys` | Security administrator | None | `200`, all catalog key-reference summaries. |
| `GET /v1/security/keys/own` | Authenticated subject | None | `200`, only references owned by the caller. |
| `GET /v1/security/api-keys` | Security administrator | None | `200`, redacted API-credential lifecycle inventory. |
| `POST /v1/security/api-keys:issue` | Security administrator | `subjectId`, `verificationSecretRef`; optional `notBefore`, `notAfter` | `201`, safe summary and one-time bearer value. |
| `POST /v1/security/api-keys:disable` | Security administrator | `credentialId` | `200`, credential disabled. |
| `POST /v1/security/keys:generate` | Security administrator | `ownerSubjectId`, `keyReferenceId`, `providerKind`, `algorithmId` | `201`, provider-generated key registered and assigned. |
| `POST /v1/security/keys:import` | Security administrator | `filename`, plus the four generate fields | `201`, monitored file imported into provider custody and assigned. |
| `POST /v1/security/keys:assign` | Security administrator | `keyReferenceId`, `ownerSubjectId` | `200`, previously unowned reference assigned. |
| `POST /v1/security/keys:disable-own` | Authenticated owner | `keyReferenceId` | `200`, unused reference disabled in provider and catalog. |
| `POST /v1/security/keys:delete-own` | Authenticated owner | `keyReferenceId` | `200`, unused reference deleted in provider and removed from catalog. |

Successful mutation responses other than API-key issuance use `{"status":"SUCCESS","affectedCount":1}`. The inventory `*Count` fields count returned entries. These routes have no list pagination parameters in the current HTTP parser; administrators must account for the response size of their catalog. The exact JSON schema is in the server's `egothor-t16-openapi.yaml` resource.

## Discover provider capabilities before acting

`GET /v1/security/key-providers` returns one summary for each **recognized** kind, including kinds for which no provider is configured. Each summary contains `providerKind`, `referenceScheme`, `configured`, five lifecycle flags (`generateSupported`, `importSupported`, `disableSupported`, `deleteSupported`, `metadataSupported`), and `discoveryStatus`. `CONFIGURED` means at least one lifecycle capability is advertised; `CONFIGURED_UNSUPPORTED` means a provider is present but advertises none of those five operations; `UNCONFIGURED` means lookup failed or no registry is present. A recognized kind is **not** evidence that its lifecycle operation works in this installation. In particular, `KMS` is a recognized future reference kind, not an implemented KMS SDK integration. `TEST_IN_MEMORY` belongs to test configuration, not key custody for production.

The following is a **source-checked request template and illustrative redacted shape**, not a captured deployment response:

```http
GET /v1/security/key-providers HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
```

```json
{
  "providerKind": "ZEROECHO", "referenceScheme": "zeroecho",
  "configured": true, "generateSupported": true,
  "importSupported": true, "disableSupported": false,
  "deleteSupported": true, "metadataSupported": true,
  "discoveryStatus": "CONFIGURED"
}
```

This is an **illustrative single provider summary**, not the complete inventory response. The actual response wraps summaries in `{"status":"SUCCESS","providerCount":<count>,"providers":[...]}`; its flags depend on configuration. Select `providerKind` from a configured summary and verify the specific flag immediately before an operation. Provider capability does not establish that a given algorithm identifier, file, or key reference will be accepted.

## Issue, inspect, and disable an API credential

The target `subjectId` must identify an enabled subject. The `verificationSecretRef` must identify a catalog key in `ACTIVE` state. The server resolves its provider reference and rejects unavailable material. An `UNASSIGNED` reference returns `422 KEY_UNAVAILABLE` until an administrator assigns it to an enabled subject. The identity validator also requires its ID to begin `api-key-` and rejects IDs containing `term`, `catalog`, or `audit`: a generic active reference is not an API-key verifier. `notBefore` and `notAfter`, if supplied, are ISO-8601 instants. The inventory status is `NOT_ACTIVE` before `notBefore`, `EXPIRED` at or after `notAfter`, `DISABLED` if disabled, otherwise `ACTIVE`. The issue response derives its status from the supplied validity fields and the server clock. There is no API-key renewal route: issue a new credential and disable the old one under the organization's rotation procedure.

These are **source-checked HTTP templates**. The placeholders and outputs are illustrative, not an observed standalone service transcript. Send the one-time response directly to a protected custodian; do not capture its unredacted body in shell history, browser storage, logs, tickets, or screenshots.

```http
POST /v1/security/api-keys:issue HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"subjectId":"sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","verificationSecretRef":"api-key-verifier","notAfter":"2027-01-01T00:00:00Z"}
```

Expected successful status is `201`; the response has `status: "SUCCESS"`, an `apiKey` summary, `oneTimeSecret: "<credentialId>.<secret suffix>"`, and `custody: "DISPLAY_ONCE"`. The secret is returned **only** by this successful issue response. The server wipes its temporary response-copy bytes after constructing the response; transport, client, proxy, and operator custody remain deployment responsibilities. Never treat a lost issue response as retrievable from inventory.

```http
GET /v1/security/api-keys HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
```

```json
{
  "status": "SUCCESS", "apiKeyCount": 1,
  "apiKeys": [{
    "credentialId": "api-key-<generated-id>",
    "subjectId": "sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
    "status": "ACTIVE", "notBefore": null,
    "notAfter": "2027-01-01T00:00:00Z"
  }]
}
```

The inventory omits the bearer, verifier salt/value, `verificationSecretRef`, provider paths, and raw subject claims. Its status is evaluated at read time. Disable by credential ID, then inspect inventory and attempt authentication with the disabled value through a protected test client:

```http
POST /v1/security/api-keys:disable HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"credentialId":"api-key-<generated-id>"}
```

Successful disable returns `200` and `affectedCount: 1`; subsequent bearer authentication returns `401 UNAUTHENTICATED`. The deterministic HTTP test exercises issue, redacted inventory, disable, status `DISABLED`, and rejected reuse. An unknown or unavailable credential returns `422 API_KEY_UNAVAILABLE` to an authorized administrator; a nonadministrator receives a hidden denial. A malformed body may fail earlier at the HTTP validation boundary.

## Observed ZeroEcho lifecycle on a standalone server

The [standalone integration test](examples/tests/integration/policy-witness.test.mjs) creates a disposable `PRODUCTION` server with `REQUIRED` access control, a loopback listener and the ZeroEcho keyring. It generates an AES-256 verifier reference for an enabled local subject and a second ordinary provider key for the same subject. It uses the real runtime authenticator to test the issued credential. The test holds the bearer value in memory and prints only status codes and bounded outcomes.

From the repository root, build and run the test with JDK 25 and Node.js 22 or later. Reserve loopback port 18848 for the run, or select an unused port with `EGOTHOR_WITNESS_PORT`.

```bash
./gradlew --no-daemon :egothor-server:installDist
node --test docs/search-server/examples/tests/integration/policy-witness.test.mjs
```

The credential portion of the run completed with exit status 0 and printed:

```console
# provider ZEROECHO configured=true generate=true delete=true disable=false
# credential issue HTTP=201 custody=DISPLAY_ONCE
# credential inventory HTTP=200 status=ACTIVE bearerReturned=false
# issued bearer HTTP=200 subjectMatches=true
# verifier retirement HTTP=422 code=KEY_IN_USE
# issued bearer HTTP=200 subjectMatches=true
# ordinary key retirement HTTP=200 inventoryEntryRemoved=true
# credential disable HTTP=200
# credential inventory HTTP=200 status=DISABLED bearerReturned=false
# issued bearer HTTP=401 code=UNAUTHENTICATED
# server restarted after credential disable
# credential inventory HTTP=200 status=DISABLED bearerReturned=false
# issued bearer HTTP=401 code=UNAUTHENTICATED
```

An active verifier generated during the run became usable without restarting the server. During successful issuance the server validates the provider reference and makes it available to the authenticator before publishing the credential record. Inventory status `ACTIVE` represents the credential's enabled state and validity window. Confirm the intended subject with a protected authentication check before handing over the bearer.

The reserved verifier reference remained active and usable after the owner attempted retirement. An unrelated owned key was removed from inventory under the same identity. Disabling the issued bearer then took effect immediately and survived a restart. These observations cover one local ZeroEcho configuration. The monitored import case below uses the same server configuration. External custody remains a deployment responsibility.

## Manage provider-owned key references

The administrator inventory returns `keyReferenceId`, nullable `ownerSubjectId`, `providerKind`, `algorithmId`, `state`, and `usageReferences`. Own inventory returns the same safe shape filtered by the active subject ID. `usageReferences` currently lists **catalog index term-hash relationships only**. It does not enumerate identity-repository API credentials and must not be interpreted as a complete dependency graph or proof that a key is safe to retire. The inventory does not expose source URI payloads, verification values, provider paths, or key bytes.

For generation, the named provider must advertise generation, the target owner must be enabled, and `keyReferenceId` must be unused. The provider operation runs before catalog registration. For monitored import, first place a key file in the operator-configured monitored directory under the service account's controlled custody. The API accepts a **filename only**, never an absolute or relative path. The import service validates the monitored directory and file with a `SecureDirectoryStream` and POSIX attributes; on a filesystem without the secure directory handle, it returns a controlled unsupported outcome. After reading into wipeable memory, it **deletes the input file before invoking provider import**, then registers the safe reference only after provider success. An error after deletion can leave no input file to retry; reconcile provider and catalog state with a key custodian before any new import attempt. Do not copy raw file content into a request body.

The following request bodies are **templates**, not captured output. Replace IDs, provider kind, algorithm, and filename according to the actual capability inventory and key policy:

```http
POST /v1/security/keys:generate HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"ownerSubjectId":"sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","keyReferenceId":"key-example","providerKind":"ZEROECHO","algorithmId":"AES-256"}
```

```http
POST /v1/security/keys:import HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"filename":"key-upload-0001.bin","ownerSubjectId":"sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","keyReferenceId":"key-imported","providerKind":"ZEROECHO","algorithmId":"AES-256"}
```

An import or generate success returns `201` with `affectedCount: 1`, then `GET /v1/security/keys` should show the assigned reference in `ACTIVE` state. The route does not return the import filename. The `ZEROECHO` examples require an actual configured provider that advertises the relevant capability; they do not assert that every deployment has it. Source-backed HTTP tests use `TEST_IN_MEMORY` to exercise these paths; they do not qualify production provider custody.

To assign an **existing unowned** catalog reference, use `POST /v1/security/keys:assign` with `{"keyReferenceId":"key-unassigned","ownerSubjectId":"sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"}`. Success returns `200`. The service rejects owner transfer, including reassignment to another subject, with `KEY_OWNER_TRANSFER_REJECTED`; create a separate governed replacement reference rather than treating this route as transfer. Check the target is enabled and read the inventory after a lost response.

An authenticated owner may use `POST /v1/security/keys:disable-own` or `POST /v1/security/keys:delete-own` with `{"keyReferenceId":"key-example"}`. Both require the key to be `ACTIVE`, caller-owned, and unused by catalog index consumers. The server refuses **every reference whose ID begins `api-key-` or `mfa-totp-`** with `KEY_IN_USE`, even when no credential currently refers to it. API-key issuance and local administrator bootstrap store identity dependencies separately from the catalog; the purpose reservation prevents concurrent creation/retirement from invalidating a credential without requiring an atomic transaction across identity, catalog, and provider stores. Other catalog keys are also refused with `KEY_IN_USE` when an index uses them. `disable-own` sets catalog state to `DISABLED` after provider success; `delete-own` removes the catalog reference after provider deletion. A nonowner or inactive target yields `KEY_UNAVAILABLE`. Provider lifecycle failure or unsupported capability is reported without exposing provider exception text. Deterministic service and HTTP tests cover successful ordinary-key retirement, index-use refusal, and both reserved-purpose refusals.

## Observed import from the monitored directory

The standalone assembly reads from `imports/` under its server root. It accepts a nonempty file of at most 1,048,576 bytes through this route. The configured provider can impose a smaller or algorithm-specific size. For an `AES-128` import into ZeroEcho, the witness uses a synthetic 16-byte binary key. It places the file inside the private test state root and gives the directory mode `0700` and the file mode `0600` for the successful request. Provision the directory and file as the service account, with the same owner and group on both. The runtime rejects symbolic links and requires a platform that supports POSIX attributes and a secure directory stream. Qualify those controls on the filesystem that will hold the deployment's import directory.

The [standalone integration test](#observed-zeroecho-lifecycle-on-a-standalone-server) sends this request shape. The key bytes remain in the monitored directory until the server reads them. The request identifies the staged file by filename and supplies the intended owner, reference, provider and algorithm.

```http
POST /v1/security/keys:import HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"filename":"witness-import.bin",
 "ownerSubjectId":"sub-00000000-0000-4000-8000-000000000001",
 "keyReferenceId":"api-key-witness-imported",
 "providerKind":"ZEROECHO","algorithmId":"AES-128"}
```

The test first uses mode `0640` on the synthetic file in its private directory. The server refuses it, leaves it in place and publishes no catalog reference. With mode `0600`, import returns `201` with `{"status":"SUCCESS","affectedCount":1}`. The server consumes the file and the administrator sees an `ACTIVE` reference with the assigned owner and expected provider and algorithm. The test then issues a disposable credential against the imported verifier, authenticates with it before restart and confirms that it remains usable after restart. Disabling the issued credential restores the expected authentication denial.

```console
# import mode=0640 HTTP=422 code=IMPORT_FILE_CONTROL_REJECTED fileRetained=true
# import mode=0600 HTTP=201 fileRemoved=true ownerMatches=true state=ACTIVE
# imported verifier bearer HTTP=200 subjectMatches=true
# server restarted after monitored import
# imported verifier bearer HTTP=200 subjectMatches=true
# imported verifier bearer after disable HTTP=401 code=UNAUTHENTICATED
```

The run exited with status 0. File removal here means the import directory entry was deleted. Filesystem snapshots, backups and storage-level retention remain subject to the deployment's custody controls. If a later attempt fails after the input file has been removed, inspect the safe catalog inventory and reconcile with the key custodian before staging another copy. This run covers one local POSIX filesystem and the standalone ZeroEcho provider.

## Failure, audit, and retry boundaries

| Condition | HTTP-level outcome for an authenticated authorized caller | Operator action |
| --- | --- | --- |
| Missing or disabled target subject for issue, generate, import, or assign | `422 SUBJECT_UNAVAILABLE` | Recheck subject inventory and enabled status. |
| Unknown, inactive, or invalid verifier reference on API-key issue | `422 KEY_UNAVAILABLE` | Inspect safe key inventory and provider state; do not disclose the verifier material. |
| Unknown API credential on disable | `422 API_KEY_UNAVAILABLE` | Recheck redacted credential inventory. |
| Duplicate key reference or attempted owner transfer | `422 KEY_OWNER_TRANSFER_REJECTED` | Select a new reference or correct the ownership procedure. |
| Referenced key on disable/delete | `422 KEY_IN_USE` | Remove or migrate its catalog consumer through the supported index/security procedure first. |
| `api-key-` verifier or `mfa-totp-` local TOTP reference on disable/delete | `422 KEY_IN_USE`, regardless of current inventory | Retain the purpose-reserved reference; use the supported credential lifecycle, not own-key retirement. |
| Unsupported generation/import or unsafe monitored-file/platform condition | `422` with a safe `PROVIDER_*` or `IMPORT_FILE_*` reason | Inspect provider capabilities and monitored-directory controls; do not relax file permissions blindly. |
| Unauthenticated request | `401` | Supply a valid supported session credential. |
| Authenticated nonadministrator on an administrator route | Hidden `404 SECURITY_ADMIN_REQUIRED` | Obtain the appropriate delegated permission; do not infer target existence. |

The service emits security-administration audit outcomes for these operations, including inventory reads. Provider generation/import and catalog registration span **more than one persistence boundary**. If the provider succeeds but catalog registration fails, the service attempts provider cleanup; that attempt can itself be unsupported or fail. Own-key retirement likewise calls the provider before changing the catalog. A lost HTTP response or post-provider failure must therefore be reconciled against safe inventory, provider custody records, and audit before retry. API-key issuance cannot return its secret again: disable an uncertain credential if present, then deliberately issue a replacement. Do not log request bodies containing secret material, bearer headers, or the one-time issue response.

**Implementation trail:** `EgothorHttpApi` route registration, `ServiceBackedHttpApplicationFacade` request parsing and response mapping, `SecurityAdministrationService` authorization and lifecycle rules, `MonitoredKeyImportService` file controls, `egothor-t16-openapi.yaml` schemas, and `HttpTransportServiceTest` security-administration HTTP cases. This reference describes the current server code; capability flags and operational transcript outcomes must be checked on the actual deployment.
