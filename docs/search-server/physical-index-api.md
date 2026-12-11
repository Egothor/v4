# Physical-index HTTP routes

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

This reference covers the **physical-index management, prepared-ingest, direct-search, and governed-deletion routes** registered by `EgothorHttpApi`. The [raw-source ingestion reference](raw-source-ingestion-api.md) and [Document Store handoff reference](../document-store/backend-handoff.md) cover the other ingestion contracts. A physical index is a managed target, not a document-store item or a metaindex. The path parameter `{indexId}` is its catalog identifier. The server authenticates and authorizes each operation; index ownership alone is not a general override of ACL, confidentiality, integrity, conflict, accepted-authentication, state, or operation-specific permission checks. A hidden `404` is a closed outcome and must not be used to infer whether a target exists. [Search-target discovery](#inventory-and-search-targets) is a separate, deliberately narrower projection.

## Inventory and search targets

### `GET /v1/indexes`

This is the **management inventory**. It returns `200` with `{"indexes":[...]}`. Each visible entry has `indexId`, persisted catalog `state`, `maySearch`, and optionally `searchUnavailableReason` (`INDEX_NOT_OPEN` or `SEARCH_NOT_AVAILABLE`). `maySearch` combines the caller’s catalog search decision with a local open runtime handle. A persisted `OPEN` index can be unavailable after a restart. Follow the [standalone restart rehearsal](standalone-restart.md#restart-with-the-manual-index-still-cataloged-as-open) for the readback and manual open sequence. An anonymous caller without credential evidence receives an empty list. When metaindex selection is active, an authenticated caller lacking physical-management inspection authority also receives an empty list. Invalid credential evidence yields `401`.

### `GET /v1/search-targets`

This route lists authorized **search choices** and is registered only when the corresponding selection service is configured. It returns `200` with `targets` entries containing `kind` (`META_INDEX` or `PHYSICAL_INDEX`), `id`, and `label`; `401` requires authentication. Physical targets require direct-search delegation, search authority, and an open runtime handle on the receiving server. Discovery neither opens an index nor reserves a conflict-of-interest assignment.

Use `/v1/indexes` for administration and `/v1/search-targets` to populate a search selector. Do not copy a management inventory into an end-user search menu: visibility and authority differ. The target list deliberately omits metaindex members and weights. See the [security model](security-model.md) for the protected index-level decision.

## Lifecycle and operational routes

The supported HTTP creation preset is `STANDARD_PLAIN_TEXT_V1`. The server constructs the actual index descriptor with one searchable `body` field and a built-in plain-text pipeline snapshot. The route does not accept a generic user-supplied kernel descriptor. The creator needs index-creation authority; subsequent operations are checked against the selected index and effective subject.

### `POST /v1/indexes`

Send JSON with `indexId` (≤96 characters), `displayName` (≤256), `ownerSubjectId` (≤64), and `preset: "STANDARD_PLAIN_TEXT_V1"`. Success is `201` with `status: CREATED`, `indexId`, and `state`. Invalid descriptor or preset is `422`; unauthenticated is `401`.

### `POST /v1/indexes/{indexId}:open`

No body. Requires an `INDEX_OPEN` decision at the physical target. Success is `200` with `status: OPENED`, `indexId`, and `state`; a hidden or unavailable target is `404`.

### `POST /v1/indexes/{indexId}:close`

No body. Requires `INDEX_CLOSE` and drains active operations under the configured timeout before closing. Success is `200` with `status: CLOSED`; a busy drain can return `409 OPERATION_BUSY`, and interruption can return `503 REQUEST_TIMEOUT` before mutation.

### `POST /v1/indexes/{indexId}/auto-start`

Send JSON `{"autoStart":true}` or `false`. The route requires dedicated auto-start authority or an administrative equivalent; ownership alone is insufficient. Success is `200` with `AUTOSTART_ENABLED` or `AUTOSTART_DISABLED`; an unavailable target may be hidden as `404`, and rejected configuration is `422`.

### `GET /v1/indexes/{indexId}/diagnostics`

Requires an `INDEX_READ_DIAGNOSTICS` decision. Success is `200` with a bounded `OperationalResult`; a hidden target is `404`. This route is not raw index-file access.

### `POST /v1/indexes/{indexId}/fsck`

Runs authorized aggregate validation without a body. A pass returns `200` with a bounded `OperationalResult` and reason `FSCK_PASSED`. The server takes the index out of service for the check. A pass on an open index leaves it closed and eligible for a separate open. A blocking validation outcome returns `503 FSCK_FAILED` and can leave the index `OFFLINE`; check the management inventory and audit. Confirmed absence of the optional full-hash accelerator is informational in the resident check. A conflicting operation can return `409 OPERATION_BUSY`, and an interrupted drain can return `503 REQUEST_TIMEOUT`.

### `DELETE /v1/indexes/{indexId}`

This is destructive whole-index deletion with separate authorization. Success is `200` with a bounded `OperationalResult`; a hidden target is `404`, and conflicting state can be `409`. Use it only after the installation's retention and recovery procedure has approved deletion.

For `POST /v1/indexes`, the following is a **request template**, not a captured live response:

```http
POST /v1/indexes HTTP/1.1
Authorization: Bearer <REDACTED_BACKEND_API_KEY>
Content-Type: application/json

{"indexId":"idx-example","displayName":"Example documents","ownerSubjectId":"<EXISTING_SUBJECT_ID>","preset":"STANDARD_PLAIN_TEXT_V1"}
```

Replace `<EXISTING_SUBJECT_ID>` with the identifier of an enabled subject that the creator is authorized to name as owner; a login name is not necessarily a subject ID. A successful lifecycle response has the closed shape `{"status":"CREATED","indexId":"idx-example","state":"..."}`. Read the actual returned `state`; do not infer that creation also opened a serving handle. For `:open`, `:close`, and `/auto-start`, the `status` values are `OPENED`, `CLOSED`, and the two `AUTOSTART_*` outcomes respectively. A change to durable auto-start affects future startup behavior; it is not a substitute for the current `:open` call. The [administration guide](administration.md) places these calls in an operating sequence.

## Document mutation and search

### `POST /v1/indexes/{indexId}/documents:put`

This route submits one prepared JSON document. The body requires `externalId` and a nonempty `fields` array; it also requires **at least one** of `documentKey` or `metadata`. Both may be present. Each field has `name`, `type` (`TEXT`, `KEYWORD`, or `METADATA`), and a UTF-8 `value`. The route's built-in standard preset has one searchable `body` field; other fields must be supported by the actual index descriptor. HTTP limits include a 128-character `externalId` and `documentKey`, 96-character field names, and a 1,048,576-character field value ceiling in the transport schema. `metadata` has `format: "UTF8"` and a bounded nonempty `value`.

The request below is an **illustrative template** for the standard preset:

```http
POST /v1/indexes/idx-example/documents:put HTTP/1.1
Authorization: Bearer <REDACTED_BACKEND_API_KEY>
Content-Type: application/json

{"externalId":"demo-1","documentKey":"demo-1","fields":[{"name":"body","type":"TEXT","value":"blue oak"}]}
```

The handler requires authentication, target write eligibility, add/update authorization, and an index writer lease before passing the parsed document to the mutation service. A successful operation returns `202` with `status`, `acceptedCount`, and `failedCount`; a service rejection can return a safe aggregate with `404`, while an authorization denial returns the closed `INDEX_UNAVAILABLE` envelope. Malformed input, body limits, and writer contention can produce `400`, `413`, and `429` respectively. The response never returns raw document keys, field values, or metadata. A `202` is the HTTP route's accepted mutation outcome; use a readback query or catalog generation check appropriate to the workflow before claiming the document is searchable.

### `POST /v1/indexes/{indexId}/documents:stream`

For batches, send one `DocumentPutRequest`-shaped JSON object per line with media type `application/x-ndjson`. The route supports whole-request gzip. Its **commit unit is one document**: records committed before a later malformed or rejected record remain committed. It returns `202` for an accepted stream or `207` when one or more records fail, with `acceptedCount`, `failedCount`, `commitUnit: "PER_DOCUMENT"`, bounded `resultRecords`, and `resultRecordsTruncated`. Treat `207` as a partial outcome, not a network retry cue; reconcile by stable document key and record number. Raw-source `document-sources:stream` uses a different binary media type and descriptor/frame format, so an NDJSON client must not send its body to that route. The [raw-source ingestion reference](raw-source-ingestion-api.md) specifies the binary layout and result contract.

### `POST /v1/indexes/{indexId}/search`

The body requires a nonblank `query` of at most 16,384 characters. Optional `defaultField` has a 96-character ceiling. `offset` is zero-based (default 0); OpenAPI declares `limit` as 1–100 (default 10), while an installation may impose a lower effective maximum through HTTP and search-service limits. `maxHits` is a deprecated alias for `limit`; when both are given they must agree. The backend also enforces a configured bound on `offset + limit`, so even an accepted page size does not promise arbitrarily deep pages. There is no cursor or `searchAfter` contract on this route. Optional document-server materialization selectors are specified in OpenAPI; they do not grant source disclosure on their own.

The response is `200` and includes `requestId`, `correlationId`, `indexId`, `offset`, `limit`, `returnedCount`, `resultWindowLimit`, `totalCountDisclosure`, and `hits`. `totalCount` is present only for the applicable `REPORTED`, `CAPPED`, or `BUCKETED` disclosure states; `NOT_DISCLOSED` must not be treated as zero. Each hit's `rank` is absolute and one-based. Display metadata is a server-produced safe projection, not raw stored metadata. The [HTTP API overview](http-api.md#search-request) gives a minimal request; [query language](../kernel/query-language.md) explains the underlying syntax boundary.

The route requires a visible, authorized physical target and, when metaindex selection is configured, explicit **direct-search delegation**. The backend captures and rechecks direct-search disclosure authority around result-card materialization. A rejected window is `422 SEARCH_WINDOW_INVALID`; unsupported or invalid query shapes are closed `422` errors; hidden or unauthorized targets use `404`; internal search, redaction, or audit failures return a closed `500` rather than a partial hit list. Do not interpret a missing or unavailable document-server card as permission to request raw source bytes through another route.

### `POST /v1/indexes/{indexId}/delete-by-query`

This is a governed deletion operation, **not** a text-query endpoint. Its JSON selector is the exact numeric `FieldTermKey`: `fieldId` (nonnegative signed-int range), `termHashHigh`, and `termHashLow` (signed 64-bit words). The transport currently defaults omitted members to zero; callers should supply all three explicitly and obtain the hash from the same analyzer/term-hash identity used by the index. Do not guess or derive a hash from an unverified string normalization profile. The exact selector may match many live documents, so use a separately reviewed authorization and retention procedure before execution.

The handler authenticates the subject, checks delete-by-query authority and index-level policy, reserves an index writer lease, then calls the governance service. Success is `200` with `status` and aggregate `deletedDocuments`; it does not return document IDs. Denial or governed failure is a closed `404` outcome; writer contention can return `429 WRITE_BUSY`. A connection failure after submission does not prove that no generation was published. Inspect durable state and the audit record before considering a retry.

## Reading status codes safely

The statuses above are the declared or directly handled outcomes for this route family, not a promise that every error is listed on every endpoint's OpenAPI entry. The common transport can also reject malformed bodies, excessive sizes, concurrency limits, and timeouts. `401` concerns authentication; `404` can deliberately combine hidden denial with missing/unavailable state; `409` indicates a state or drain conflict; `422` is a bounded validation rejection; `429` is a capacity or writer-admission rejection; `500` is a closed server-side failure. Preserve `requestId` and `correlationId` for authorized operational diagnosis, without logging tokens, raw source bytes, query text, or document metadata.

**Evidence trail:** `EgothorHttpApi.register` and its physical-index handlers; `ServiceBackedHttpApplicationFacade`; `IndexLifecycleHttpFacade`; `HttpSearchRequest`; `egothor-t16-openapi.yaml` route and schema definitions; `HttpTransportServiceTest` and route-contract tests. Request examples above are schema-guided templates; this chapter has not run a new end-to-end HTTP transcript and does not present them as observed output.
