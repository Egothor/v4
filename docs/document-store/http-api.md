# Document-server source-key HTTP API

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

The document server uses its **own** `/v1/documents/source-key` routes. A backend API key is not a document-server source token. Obtain a token through the backend's authorized `/v1/document-server/tokens` lifecycle, pass it as `Authorization: Bearer <REDACTED_SOURCE_TOKEN>`, and keep it out of browser storage and logs. The document server must have a valid public verification descriptor before token-protected routes are ready. The backend's index-from-source route is a separate operation with target-index authorization.

For field-by-field requests, conditional JSON response members, operation permissions, and the exact `400`/`401`/`403`/hidden-`404`/`409`/`413`/`503` mapping, use the [source-key route contracts](source-key-route-reference.md). This page is the operation map and workflow entry point.

| Method and route | JSON request fields | Result meaning |
| --- | --- | --- |
| `PUT` or `POST /v1/documents/source-key` | `sourceKey`, `itemVersionId`, `fileEntryId`, `fileVersionId`, canonical `payloadBase64` | Store a source version under object policy; success uses HTTP `201`. |
| `POST /v1/documents/source-key/current` | `sourceKey`, `fileEntryId` | Read current version when token and object disclosure policy permit. |
| `POST /v1/documents/source-key/versions` | `sourceKey` | List permitted versions. |
| `POST /v1/documents/source-key/versions/read` | `sourceKey`, `versionId`, `fileEntryId` | Read one permitted historical version. |
| `POST /v1/documents/source-key/metadata` | `sourceKey` | Read bounded metadata under policy. |
| `POST /v1/documents/source-key/snippet` | `sourceKey`, `fileEntryId`, optional `selectedTokens` | Request a bounded snippet; at most 128 selected tokens of at most 128 characters each at the route parser. |
| `POST /v1/documents/source-key/index-current` | See the current route contract | Internal source-to-index use under its separate authority. |
| `POST /v1/documents/source-key/materialize-result` | See the current route contract | Internal result-card projection, not a general browser source-read grant. |

For `store`, `sourceKey` is limited by the route parser to 16,384 characters but by the source-key model to 8,192 canonical UTF-8 bytes; the latter can yield `422` after the parser accepts a request. Each version/file entry identifier is limited to 96 characters at the route. The JSON body limit is 131,072 bytes, including Base64 overhead, and the payload must be canonical Base64: decoding and re-encoding must produce exactly the supplied string. A normal JSON client can serialize source bytes once; do not insert an arbitrary whitespace-wrapped Base64 value. Deployment properties may impose narrower payload limits. Large sources should be handled through the intended backend raw-source stream or a bounded import plan, not an unreviewed increase in limits.

```http
POST /v1/documents/source-key/metadata HTTP/1.1
Authorization: Bearer <REDACTED_SOURCE_TOKEN>
Content-Type: application/json

{"sourceKey":"synthetic/example"}
```

This is an **illustrative request**; no token or response body is published. A `401` can mean missing or invalid bearer authority. `400` means malformed or over-limit request; `405` means wrong method; `503` can mean routes or verification material are unavailable. A policy denial or missing object may be represented by a closed operation status rather than an explanatory source detail. Preserve the request and correlation IDs for authorized diagnosis. Never use a raw storage path or guessed version ID to bypass a route status.

For an indexable workflow, store source bytes, then submit an authorized backend `documents:index-from-source` request. The backend calls the document server under source authority, then applies target-index mutation policy before index publication; the document server does not mutate kernel postings directly. The [backend authority and handoff reference](backend-handoff.md) specifies that ordering, the token and domain-policy routes, request bounds, and per-source results. Ordinary search result-card materialization is also backend-mediated. The [default-domain operations guide](operations.md) gives a safe helper sequence and the [architecture chapter](architecture.md) describes the two publications.

**Evidence trail:** `DocumentServerSourceKeyHttpRoutes`, `DocumentServerIndexFromSourceHttpRoutes`, `DocumentServerSourceKeyRuntime`, backend token issue and index-from-source handlers, and route tests. The source-checked current internal route shapes are documented in the [route contracts](source-key-route-reference.md); validate an independent client's deployed profile and authority before using them.
