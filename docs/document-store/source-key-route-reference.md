# Source-key route contracts and response states

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-clipboard-check-outline:</span> Assessors</span>
</div>

This reference describes the **document server's** source-key routes. It does not grant a browser direct access to stored source bytes. A backend API key and a document-server bearer token are different credentials. A source-token issuer must authorize the requested operation, and the document server must have ready public verification material, a configured source domain, and a working audit path. The default-domain route tests below are deterministic in-process integration tests. A narrower independent HTTP client check against the isolated local compose profile is recorded at the end of this chapter; neither is a transcript from a customer environment.

To build a client, select an operation and use a **document-server bearer token** scoped to it.

| Operation | Token operation | Identity to send |
| --- | --- | --- |
| [Store a version](#store-one-source-version) | `DOCUMENT_STORE` | Source key, new item-version ID, file-entry ID, and new file-version ID |
| [Read current bytes](#read-current-or-historical-bytes) | `DOCUMENT_READ_CURRENT` | Source key and file-entry ID |
| [Read historical bytes](#read-current-or-historical-bytes) | `DOCUMENT_READ_HISTORICAL` | Source key, file-entry ID, and item-version ID as `versionId` |
| [Request a snippet](#request-a-bounded-snippet-projection) | `DOCUMENT_READ_SNIPPET` | Source key and file-entry ID |

To assess the disclosure boundary, start with the [independent-client verification checklist](#verification-checklist-for-an-independent-client). Compare the expected and observed statuses in the deployment profile you are assessing.

## Common transport contract

All eight paths below accept a JSON request body of at most **131,072 bytes** and return `application/json; charset=utf-8`. The route parses JSON after UTF-8 conversion and validates required string lengths. Its 16,384-character `sourceKey` parser bound is wider than the source-key model's **8,192 canonical UTF-8 byte** bound; a string inside the former can fail at runtime with `422`. Deployment settings may impose further limits. Requests use `Authorization: Bearer <REDACTED_SOURCE_TOKEN>`. The bearer parser requires that exact prefix, trims the token, rejects an empty token, and enforces a 32,768-character bound. Do not copy tokens into examples, browser storage, request logs, or diagnostics.

`X-Request-Id` and `X-Correlation-Id` are optional diagnostic headers. Each is trimmed, limited to 128 characters, and replaced by an `*-unassigned` value if absent, blank, too long, or control-bearing. Supply opaque safe identifiers, not source keys or personal data. A successful runtime response always has `status`, `reason`, `authorityReason`, `authorizationReason`, `requestId`, and `correlationId`. Parser, method, and missing-bearer errors use a smaller four-field envelope: `status`, `reason`, `requestId`, and `correlationId`.

| Route response family | Additional fields and omission rule |
| --- | --- |
| Store, current read, historical read, version list, metadata, snippet | `payloadBase64` and `payloadBytes` appear only for a nonempty returned payload; `versionIds` and `truncated` appear together only for a nonempty list; `metadata` and `snippet` appear only when the runtime supplies those objects. |
| Index-current | `targetIndexReason` is **always** present in addition to the six common fields. `materializationToken` and `document` appear only when the operation reports an indexed `DocumentInput`. The `document` contains `externalId`, `indexFieldName`, `payloadBase64`, and `payloadBytes`. |
| Materialize-result | The six common fields are present; `metadata` appears only when the runtime supplies a result card. The route has no raw-payload response member. |

| Condition at the route boundary | HTTP status | What a client should infer |
| --- | ---: | --- |
| Successful store | `201` | A source version was accepted under its own authority and publication contract. It does not mean any search index changed. |
| Successful read, list, metadata, snippet, index-current, or materialization | `200` | Inspect the JSON operation status and conditional fields; a `200` is route-specific. |
| `COMMITTED_WITH_AUDIT_WARNING` on a source-key operation | `202` | The runtime reports a committed operation with an audit warning. Escalate according to audit policy; do not silently treat it as an ordinary success. |
| Malformed JSON, missing field, route-level field limit, over-limit request body, or unsupported materialization domain | `400` | Fix the request shape or configured route use. Later model validation has a separate status. |
| Missing, malformed, or insufficient bearer authority | `401` | Obtain a token scoped to the operation; do not retry with a backend API key. |
| Source-key store denied after authority evaluation | `403` | The write did not pass source-object policy. |
| Source read/list/metadata/snippet denied with no token-authority reason | `404` | The route hides existence; do not infer that the object is absent. Index-current and non-materialized result paths can also use `404`. |
| Wrong HTTP method | `405` | Use `PUT`/`POST` for store and `POST` for the other paths. |
| Existing `ds:` token conflicts with a different source/file identity | `409` | Treat as an identity collision or inconsistent record; the prior mapping and indexed card remain unchanged. Distinct file-entry IDs normally produce distinct version-2 tokens. |
| Payload or snippet-token limit selected by the runtime | `413` | Reduce payload or request selection. The whole-body parser's own size failure is `400`. |
| Audit or materialization mapping unavailable, or route runtime not configured | `503` | Treat as a fail-closed service/assurance condition. Inspect storage and mapping validation without exposing source bytes. |
| Model validation or other closed runtime failure | `422` | Inspect safe `status` and `reason`; a value accepted by the HTTP parser may still fail the narrower source-key model bound. Do not infer a storage path or hidden object detail. |

These mappings are branch behavior of the current handlers. A `401` from token authority and a `404` from hidden source-object policy are deliberately different. In the integration test, a `TOP_SECRET` source read with lower confidentiality, missing compartment, or lower integrity yields `404` without source detail; a token with the wrong operation permission yields `401`. A strict-audit store failure yields `503` before an accepted mutation. The exact policy decision is explained in [source-object security](security.md).

## Store one source version

**`PUT` or `POST /v1/documents/source-key` · token operation `DOCUMENT_STORE` · success `201`.**

```json
{
  "sourceKey": "synthetic/example",
  "itemVersionId": "ivn-example-v1",
  "fileEntryId": "fle-example-main",
  "fileVersionId": "fvn-example-v1",
  "payloadBase64": "YWxwaGE="
}
```

The example payload is the synthetic UTF-8 word `alpha`. `sourceKey` is limited to 16,384 characters at the route parser and 8,192 canonical UTF-8 bytes at the model; each version and file-entry ID is limited to 96 characters at the route. `payloadBase64` must be canonical: decoding and encoding again must yield the identical string. The request constructor rejects an empty decoded payload. The JSON body limit includes field names, quotes, and Base64 overhead, so it is **not** a 131,072-byte source-payload allowance. A stored version has both an **item version** and a **file version**; the historical read route addresses the item version by `versionId`. A second store with a new version can change which version is current without rewriting the earlier sealed payload in place.

The route returns the common status envelope; it does not return the source key or payload in an ordinary successful store response. A caller must treat the source-key string and the source bytes as sensitive even though the test confirms they are absent from this response and from its audit record.

## Read current or historical bytes

**`POST /v1/documents/source-key/current` · `DOCUMENT_READ_CURRENT` · success `200`.** Body: `{"sourceKey":"synthetic/example","fileEntryId":"fle-example-main"}`. The current item version's selected file entry is resolved under the source object's read policy. A nonempty successful payload adds `payloadBase64` and `payloadBytes` to the common response envelope. Decode that Base64 only inside an authorized client boundary; do not write it into logs or ordinary search results.

**`POST /v1/documents/source-key/versions/read` · `DOCUMENT_READ_HISTORICAL` · success `200`.** Body: `{"sourceKey":"synthetic/example","versionId":"ivn-example-v1","fileEntryId":"fle-example-main"}`. `versionId` is the opaque **item-version** token returned by the version-list route, not a file-version token or storage filename. It is limited to 96 characters. Historical read applies its own permission and object-policy decision; permission to read current bytes does not automatically grant historical disclosure.

The route integration test stores `alpha` as version `ivn-route-v1` and `bravo` as `ivn-route-v2`; current read returns the Base64 for `bravo`, while historical read of `ivn-route-v1` returns the Base64 for `alpha`. This demonstrates that current and historical selection are distinct. It does not establish a retention period or a cross-service transaction with the search index.

## List versions without reading the payload

**`POST /v1/documents/source-key/versions` · `DOCUMENT_LIST_VERSIONS` · success `200`.** Body: `{"sourceKey":"synthetic/example"}`. When the runtime returns one or more versions, the response adds `versionIds` and a Boolean `truncated` field. Both fields are omitted when the version list is empty. Do not use an absent `versionIds` field as proof that an unauthorized source does not exist: hidden policy decisions may yield `404`. The route test sees both `ivn-route-v1` and `ivn-route-v2` after two stores.

## Read safe metadata

**`POST /v1/documents/source-key/metadata` · `DOCUMENT_READ_METADATA` · success `200`.** Body: `{"sourceKey":"synthetic/example"}`. A successful response may add `metadata` with `sourceKeyFingerprint`, `rawPayloadRead`, and a `resultCard` object. The card has field-specific `{status, value?}` entries for title, URL, display URL, stored time, content type, source type, description, and snippet text, plus `snippetStatus` and `snippetReason`. The optional `value` appears only when the runtime provided one; a missing field value is not a request to derive it from a path or source bytes.

In the route test, metadata reports `rawPayloadRead:false`; title and URL are `UNAVAILABLE`, and snippet status is `UNAVAILABLE`. The response contains neither the raw source key nor the words stored in the payload. This is evidence for that fixture and profile, not a claim that every configured result card is empty.

## Request a bounded snippet projection

**`POST /v1/documents/source-key/snippet` · `DOCUMENT_READ_SNIPPET` · success `200` for the tested no-projection outcome.**

```json
{
  "sourceKey": "synthetic/example",
  "fileEntryId": "fle-example-main",
  "selectedTokens": ["alpha"]
}
```

`selectedTokens` is optional and limited to 128 strings of at most 128 characters each at the route parser. This route returns a `snippet` object with closed `status` and `reason`, and may return authorized result-card metadata. The baseline runtime does **not** promise to scan the raw source to construct a snippet. The integration test returns `NO_PROJECTION` and does not expose `alpha` or `bravo` as snippet text. The caller must display that state honestly rather than synthesizing a snippet from a file path or payload read.

## Internal index and materialization handoff

These two paths are part of the backend-mediated source-to-index/result-card flow. They are **not** alternate public search endpoints or permission to bypass target-index policy.

**`POST /v1/documents/source-key/index-current` · `DOCUMENT_INDEX_FROM_SOURCE`.** Required JSON strings: `sourceKey` (16,384), `fileEntryId` (96), `documentKeyPolicyId` (128), and `indexFieldName` (128). A successful response has the common authority/status fields and, when the runtime produced an indexable `DocumentInput`, a `materializationToken` plus a `document` object containing `externalId`, `indexFieldName`, `payloadBase64`, and `payloadBytes`. That payload is source-derived **index input** and remains sensitive. The route's capturing writer serializes this value for the source-token-authorized HTTP caller, normally the backend in the configured topology; this handler does not itself authenticate that caller as the backend or mutate kernel postings. The target-index operation is a separate backend authority check and publication step.

**`POST /v1/documents/source-key/materialize-result` · result-card authority.** Required fields are `documentKeyPolicyId` (128), `materializationToken` (64), signed 64-bit `documentKeyHashHigh`, and signed 64-bit `documentKeyHashLow`. `fileEntryId` (96) is optional; when supplied it must equal the file entry bound into the token and durable record, or the result closes as `DENIED`/HTTP `404`. `domainId` (128) is optional but, when supplied, must equal the configured baseline `default` domain; an unsupported value produces `400` without echoing it. A `MATERIALIZED` result requires a token scoped to **all three** operations: `DOCUMENT_MATERIALIZE_RESULT` for the initial materialization decision, then `DOCUMENT_READ_METADATA` and `DOCUMENT_READ_SNIPPET` for the adapter's card-building calls. A token with only the first permission does not suffice and closes with `404`. Success returns `MATERIALIZED` and optional safe `metadata`, not source bytes. The route test uses a token carrying all three permissions and confirms a materialized card without exposing the source key, raw `indexable` payload, or token. Do not infer from that one fixture that all requested card fields have values.

The materialization-token-to-source evidence is bounded and durably recorded in the source-store domain root before the prepared index input is returned. An [isolated restart and five-volume restore](backup-and-restore.md#executed-isolated-service-restart-and-five-volume-restore) preserved ten materialized cards. A version-2 token binds one canonical source key **and one file-entry ID**; distinct files receive distinct tokens. An explicit `fileEntryId` in a materialization request must match the durable binding. The token does not encode a file-version ID: card materialization reads the authorized **current/latest** source version. Keep target-index updates current when search-hit content and displayed card metadata must agree. The HTTP capturing writer still returns prepared input before the backend's separate target-index publication; its success is **not** proof that a backend index write succeeded. A missing or invalid card never calls for broader read authority or direct disclosure of source bytes.

## Verification checklist for an independent client

1. Obtain a short-lived source token for each required operation through the backend's authorized issuance path; do not reuse a backend API key as a document-server bearer.
2. Send canonical JSON with bounded source/version identifiers and opaque safe request/correlation IDs. For store, calculate Base64 from the intended bytes once and respect the whole-request limit.
3. Keep `201` source publication distinct from backend index publication. After authorized indexing, verify the target index's generation and query separately.
4. Branch on HTTP status **and** closed result status. Treat hidden `404`, audit `503`, no-projection snippet, and conditional metadata fields as first-class outcomes.
5. Test a valid version pair, wrong operation scope, denied confidentiality/compartment/integrity read, malformed body, and audit-unavailable case in the selected deployment profile. The deterministic route tests cover those categories; their local success does not qualify a production deployment.

### Observed local HTTP boundary

The document-server Compose smoke used an isolated private subnet chosen to avoid a host network collision. A separate Node HTTP client then addressed the document-server port directly with a freshly issued source token and synthetic request data. The client stored the 33-byte UTF-8 payload `egothor documentation route probe`, read it back, attempted a version list without that operation's permission, and read an absent key. Credential material and response payloads are omitted from this transcript:

```text
packagingSmoke=PASS
storeHttp=201; storeStatus=SUCCEEDED; storeReason=NONE
currentHttp=200; currentStatus=SUCCEEDED; payloadBytes=33; bytesMatch=true
versionsWithoutPermissionHttp=401; status=DENIED; authorityReason=REJECTED_NONE_INSUFFICIENT_PERMISSION
absentCurrentHttp=404; status=DENIED; payloadFieldPresent=false
independentHttpClient=PASS
isolatedComposeDown=true
```

The readback compared decoded bytes, not just the reported length. This **initial** check covers one direct transport path and two denial outcomes. A [later isolated five-volume restore](recovery-acceptance.md#observed-isolated-five-volume-extension) exercised two source versions through direct HTTP before and after the copy, plus wrong-operation-scope historical denial. Neither run exercised distinct-subject object-label denial, forced audit failure, or a complete external-client source-to-index policy transcript. The earlier in-process tests remain the evidence for those route branches.

**Source and test trail:** `DocumentServerSourceKeyHttpRoutes`, `DocumentServerIndexFromSourceHttpRoutes`, `DocumentServerSourceKeyRuntime`, `DocumentServerIndexFromSourceRuntime`, `EgothorDocumentServerApplicationTest`, and the local isolated HTTP run described above. The JSON snippets are syntactically valid request templates with synthetic identifiers; the observed run used the same route shapes with distinct synthetic identifiers.
