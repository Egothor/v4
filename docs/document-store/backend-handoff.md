# Backend authority and source-to-index handoff

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">Integration reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

The document server and search backend have separate credentials and publication boundaries. Search Server authenticates the backend caller and checks target write admission before making a source request. Document Server then checks the scoped source token and authorizes and audits disclosure. The target writer validates the resulting input and applies the target's mutation contract before publication. Source storage success, source disclosure success, and index publication are three different outcomes.

[![Four-stage source-to-index handoff: backend token issuance, document-server source disclosure, later backend target-index mutation, and a bounded response without raw payload.](assets/images/backend-handoff.svg){ width="100%" }](assets/images/backend-handoff.svg)

*Figure 1 — The implemented ordering.* A denial at target admission stops the handoff before the source request. If disclosure succeeds, the target can still reject the prepared input. The public response carries per-source outcomes without source bytes.

## The four backend routes

These are routes on **`egothor-server`**, distinct from the eight source-key routes on **`egothor-document-server`**. Backend session or API-key authentication applies before each backend operation. Route-specific authority adds to that transport gate.

| Backend route | Additional authority and purpose | Success surface |
| --- | --- | --- |
| `POST /v1/document-server/tokens` | `DOCUMENT_TOKEN_ISSUE`, every requested document permission in the current subject's permission set, and an enabled matching domain grant. Issues a short-lived source token. | `201`; the only response here containing raw `accessToken`. |
| `GET /v1/document-server/domains/{documentStoreDomainId}/permission-policy` | `SECURITY_ADMIN` or `SERVER_ADMIN`. Reads safe domain grant state. | `200`; generation, fingerprint, enabled state, and bounded grants. |
| `POST /v1/document-server/domains/{documentStoreDomainId}/permission-policy` | `SECURITY_ADMIN` or `SERVER_ADMIN`. Replaces the domain grant policy after precommit audit. | `200`; newly computed generation and fingerprint, with safe grants. |
| `POST /v1/indexes/{indexId}/documents:index-from-source` | Target admission at the backend, scoped `DOCUMENT_INDEX_FROM_SOURCE` disclosure at the document server, then target input validation and mutation. | `207`; one closed result per submitted source, even if all sources index successfully. |

The backend's domain policy controls **which source permissions can be minted for whom**. `DOCUMENT_TOKEN_ISSUE` permits access to the issuance route but does not confer every source operation by itself. A source token does not confer target-index write authority. The document server subsequently checks the token, source-object labels, and its own audit state; [source-object security](security.md) describes those decisions. Conversely, target-index authority cannot disclose source bytes without the separate source token.

### Issue a bounded source token

The token request contains only scoping fields. The following is an **illustrative JSON body**, to be sent by an already authenticated backend client whose subject has the stated current permissions and domain grant:

```json
{
  "domainIds": ["default"],
  "permissions": ["DOCUMENT_INDEX_FROM_SOURCE"],
  "ttlSeconds": 300,
  "audience": "egothor-document-server",
  "reason": "index approved synthetic source"
}
```

`permissions` is required; clients should send 1–16 distinct closed names. The current token parser collapses duplicate permission entries before the issuer validates its effective scope, but a client should not rely on that normalization. `domainIds` is optional (maximum 32); omitted or empty selects `default`. The present baseline accepts only the `default` domain. `ttlSeconds` is optional, defaults to five minutes, and is capped at fifteen minutes by the default issuer policy. An explicit unsupported audience or non-default domain is rejected. The request cannot supply subject identity, clearance, compartments, integrity, assurance, policy fingerprint, authority generation, session claims, signing-key ID, or raw signing material. The backend derives these from its current state and signs an EdDSA compact JWS for the document-server audience.

On success the response has `status: SUCCESS`, `tokenType: Bearer`, `accessToken`, `kid`, `algorithm`, issuer, audience, subject, issuance/not-before/expiry times, `jti`, token and policy fingerprints, authority generation, domain and permission scopes, and request/correlation IDs. Treat `accessToken` as a secret that must not enter an example transcript, URL, browser storage, ordinary log, or support ticket. Issuance audit uses safe token identifiers and metadata; it does not persist the raw token. The facade maps issuer `DENIED` to hidden `404`, `REJECTED` to `422`, and unavailable/failed signing or audit to `503`; missing backend transport authentication can fail earlier with `401`.

### Administer the domain permission policy

The domain ID appears in the path. The current policy request is a **replacement**, not an incremental grant patch. Its body can contain only `domainId` (optional echo matching the path), `enabled` (defaults to `true`), and `grants`. `grants` must contain 1–256 entries. Each entry has `principalType` (`SUBJECT`, `GROUP`, or `ROLE`), `principalId` (at most 128 characters), `enabled` (defaults to `true`), and 1–16 distinct document-server permission names. An example for a pre-existing, enabled synthetic subject is:

```http
POST /v1/document-server/domains/default/permission-policy HTTP/1.1
Content-Type: application/json
Authorization: Bearer <REDACTED_BACKEND_API_KEY>

{"domainId":"default","enabled":true,"grants":[{"principalType":"SUBJECT","principalId":"sbj-docs-demo","enabled":true,"permissions":["DOCUMENT_INDEX_FROM_SOURCE"]}]}
```

This example **has not been submitted as written**. The principal must already exist and the acting backend identity must be a security or server administrator. A real replacement must preserve any other required grants after reviewing the current `GET` response. The server computes the generation and fingerprint; the client cannot set them. It attempts a precommit audit before updating the identity repository and a terminal audit afterward. Read and successful replacement return the same safe response shape: `status`, `domainId`, `enabled`, `generation`, `policyFingerprint`, `grantCount`, `grants`, `requestId`, and `correlationId`. An unauthorized administrator receives a hidden `404`; invalid policy state maps to `422`. Do not infer the contents of a hidden policy from either response.

### Index current sources under two authorities

The backend route accepts a JSON request with required `documentServerToken` and `sources`; optional `indexFieldName` defaults to `body`, and optional `documentKeyPolicyId` defaults to `default-document-key`. The token bound is 32,768 characters. `sources` contains 1–256 entries, each with a nonempty `sourceKey` (at most 8,192 characters at this parser) and `fileEntryId` (at most 96 characters). The optional field and policy identifiers are limited to 128 characters. This is a safe shape with a deliberately redacted token:

```json
{
  "documentServerToken": "<REDACTED_SOURCE_TOKEN>",
  "indexFieldName": "body",
  "documentKeyPolicyId": "default-document-key",
  "sources": [
    {"sourceKey": "synthetic/example", "fileEntryId": "fle-example-main"}
  ]
}
```

The backend calls `/v1/documents/source-key/index-current` for each source **sequentially**. For a disclosed source it receives source-derived bytes and a materialization token in process memory, constructs the trusted `ds:` document identity, and calls the ordinary backend mutation service with the caller's target-index context. That service retains target authorization, precommit/terminal audit, schema validation, and index lifecycle checks. A failed source request skips the target write. A target write failure does not roll back an earlier source-store publication, nor does it mean the source was absent.

For result-card materialization, the backend may repeat a **read-only** document-server request once after a transport failure before response headers arrive. Both attempts share one deadline and request/correlation IDs; the second uses a fresh HTTP connection. Index-from-source and explicit HTTP authorization failures are not retried. If the first read reached the document server but its response was lost, the source audit can contain two legitimate read events with the same diagnostic IDs. Operators should correlate them with transport evidence instead of treating the second event as a second target-index mutation.

The route returns `207` with `status: COMPLETED`, `acceptedSourceCount`, `indexedSourceCount`, `failedSourceCount`, and `results` in source order. Here `acceptedSourceCount` is the number of parsed source entries submitted to the loop, before any index commitments are counted. Each result contains a zero-based `sourceIndex`, SHA-256 source-key fingerprint, `status` (`INDEXED` or `FAILED`), closed `reason`, `authorityReason`, `authorizationReason`, `targetIndexReason`, and Boolean `indexed`. The raw source key, source bytes, source token, materialization token, and physical index locator are absent. A caller that passes the target gate and submits an invalid request shape receives `400` before the loop. A valid request in a disabled profile returns `503 DOCUMENT_SERVER_INDEX_FROM_SOURCE_DISABLED` with `retryable: false`. An individual source failure appears in the `207` report. Inspect every item before retrying.

| Item condition | Expected result interpretation | Next action |
| --- | --- | --- |
| `indexed: true`, `status: INDEXED` | Target mutation accepted for that source. | Verify index generation and an authorized query separately. |
| `UNAUTHORIZED` or `AUTHORITY_DENIED` | Source disclosure did not produce index input. Existence may be intentionally hidden. | Review source-token scope and source-object policy through authorized administration. |
| `AUDIT_UNAVAILABLE` | Required source audit blocked disclosure. | Restore audit readiness before attempting the handoff again. |
| `PAYLOAD_TOO_LARGE`, `REQUEST_TOO_LARGE`, `RESPONSE_TOO_LARGE`, or `DOCUMENT_SERVER_UNAVAILABLE` | Source transfer exceeded a bound or the remote service was unavailable. | Check the applicable request, response, or payload limit and the service's readiness. |
| `FIELD_NOT_ALLOWED` or another target reason | The source supplied index input and the target did not publish the mutation. | Inspect `targetIndexReason` and the target's schema, policy, lifecycle, and audit evidence. |

For \(n\le256\) sources and source payload sizes \(p_i\), the current sequential loop performs up to \(n\) remote source calls and up to \(n\) target mutation attempts. Its work is approximately

\[
T(n) = \sum_{i=1}^{n}\bigl(T_{\mathrm{remote},i}+T_{\mathrm{decode},i}+T_{\mathrm{target},i}\bigr),
\]

with omitted target work for a denied source. This is an **operation decomposition**, not a latency guarantee: network timeout, source catalog lookup, analyzer work, and index publication determine the terms. The remote client bounds the response body and decodes each accepted payload into a byte array; plan transient memory against the configured response limit and the largest accepted source, not merely the number of source entries. Because writes are per source, a partial batch can leave earlier sources indexed when a later item fails. Use the per-item results and target readback before retrying.

## Verification boundary

The [source-to-index acceptance rehearsal](source-handoff-acceptance.md) verifies target admission denial, source-object denial, target field rejection after disclosure, and a successful handoff with search readback. The [classified restore](recovery-acceptance.md#observed-results-for-the-classified-witness) verifies direct current and historical reads after recovery. The [process restart and five-volume restore](backup-and-restore.md#executed-isolated-service-restart-and-five-volume-restore) verifies that existing cards remain materialized across those boundaries.

**Source trail:** `EgothorHttpApi`, `ServiceBackedHttpApplicationFacade`, `DocumentServerTokenIssuerService`, `SecurityAdministrationService`, `DocumentServerBackendIndexFromSourceService`, `DocumentMutationService`, current OpenAPI schemas, and their deterministic route/service tests.
