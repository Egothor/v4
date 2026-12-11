# HTTP API and request boundaries

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Transport and identity

The backend exposes `/v1` routes. The [operational reference](operational-http-api.md#probe-liveness-and-readiness) distinguishes minimal process liveness, anonymous aggregate readiness and authority-gated component readiness. The [authentication and session reference](authentication-http-api.md) specifies pre-login capability discovery, current-session inspection, transport authentication, local login and logout. The browser uses same-origin requests and an opaque server-side session cookie. Keep backend API keys in service clients outside the browser.

The server is designed to sit behind a trusted reverse proxy for TLS/mTLS and same-origin static assets. The application listener itself is not a general TLS terminator. Requests carry bounded bodies and correlation identifiers; error responses must remain closed and redacted. A `401` indicates authentication failure or anonymous status, while a resource denial may be `403` or a policy-selected hidden `404`. Do not derive resource existence from a denial body.

## Route-family map

The registered route set includes optional service families. This map helps locate the correct contract; it does not assert that every optional family is enabled in a given deployment.

| Task | Route family | Authority and notes |
| --- | --- | --- |
| Health and readiness | `GET /v1/health/live`, `GET /v1/health/ready` | Bounded status; detailed readiness may require authority. |
| Session and login | `/v1/auth/*`, `GET /v1/session/current` | API key, browser session, recovery, or configured trusted proxy. |
| Index inventory and lifecycle | `GET/POST /v1/indexes`, `POST /v1/indexes/{indexId}:open`, `:close`, `/auto-start` | Owner, admin, ACL, quotas, state. |
| Search | `POST /v1/indexes/{indexId}/search` | Search permission plus index-level policy before execution. |
| Document mutation | `/v1/indexes/{indexId}/documents:put`, `documents:stream`, `document-sources:stream` | Distinct JSON/prepared/raw-source contracts; do not interchange media types. |
| Source-backed indexing | `POST /v1/indexes/{indexId}/documents:index-from-source` | Backend target-index authority and separate document-server source authority. |
| Security administration | `/v1/security/subjects`, `/groups`, `/roles`, `/indexes:*`, `/keys`, `/api-keys` | Privileged, audited, bounded. |
| Pipeline administration | `/v1/pipelines/components`, `/templates`, index template binding | Code-free component catalog and materialized index-local binding. |
| Operations | `/v1/operations/diagnostics/server`, `/requests/active`, index diagnostics and `fsck` | Safe metadata; not raw index-file access. |
| Document-server token policy | `/v1/document-server/domains/{id}/permission-policy`, `/v1/document-server/tokens` | Backend issues scoped token authority for source operations. |
| Federated search targets | `GET /v1/search-targets`, `POST /v1/search` | Registered only when the corresponding services are configured; evaluate target authorization independently. |

## Use the machine-readable contract

The Search Server distribution carries `openapi/egothor-t16-openapi.yaml` as a classpath resource. Use its method, path, request media type, and response schemas as inputs to a client generator. The resource includes routes that the application can register. Registration of metaindex administration, search-target discovery, and federated search depends on the corresponding services.

| Client question | Where to verify |
| --- | --- |
| Which credentials should this call carry? | Read the operation's OpenAPI security alternatives and the route reference. An empty alternative means that an anonymous request is supported for a documented use, such as aggregate readiness. Detailed readiness still requires both authentication and a diagnostic permission. |
| Can a successful response have a different shape? | Check the status, media type and schema alternatives. For example, transport authentication returns a small transport summary or, when the configured external exchange creates a session, a session-status object with `Set-Cookie`. |
| Does this deployment expose the operation? | Check the relevant service assembly and route reference. At the Search Server listener, `404 ROUTE_NOT_FOUND` denotes an unmatched method and path. A resource-specific closed `404` must not be used to infer object existence. |
| Which interface serves persisted source bytes and versions? | Use the separate [Document Server source-key reference](../document-store/source-key-route-reference.md). The Search Server routes [issue scoped tokens, administer domain grants and hand off sources for indexing](../document-store/backend-handoff.md). |

The [physical-index route reference](physical-index-api.md) resolves the inventory, lifecycle, diagnostics, prepared document mutation, streaming NDJSON, direct search, and governed exact-selector deletion contracts route by route. It distinguishes management discovery from authorized search-target discovery.

The [raw-source ingestion reference](raw-source-ingestion-api.md) specifies EGDS framing, descriptor validation, per-document commitment, and mixed results. It includes a verified DOC, DOCX and ODT upload with independent search readback.

The [metaindex route reference](metaindex-api.md) resolves targeted definition and membership edits, safe search-target discovery, federated search, and cached versus independent pagination. The server selects authorized members and weights; client requests cannot supply them.

The [pipeline route reference](pipeline-api.md) resolves component discovery, template state transitions, bounded simulation, and index-local snapshot binding. It identifies the current built-in components and explains why a simulation response is not a production tokenizer or reindexing test.

The [index security route reference](index-security-api.md) resolves the current owner, ACL, confidentiality, integrity, conflict, level-registry, and accepted-authentication mutations. It distinguishes global security-administrator identity permission from the per-index `INDEX_CONFIGURE_SECURITY` gate.

The [local identity route reference](identity-administration-api.md) resolves 17 subject, group, role, product-permission, and session-assurance operations. It distinguishes durable subject attributes and assignments from permissions and active labels derived for a new session.

The [operational HTTP reference](operational-http-api.md) specifies component diagnostics, active-request snapshots and the audit-only cancellation probe.

The [browser-session administration reference](browser-session-api.md) specifies bounded inventory, single-handle and subject-wide invalidation, and audit and access readback.

The [local account recovery reference](account-recovery-api.md) resolves administrator contact/secret/state operations and the anonymous request, confirmation, password-reset, and optional TOTP-rebind operations. It distinguishes a generic public request acknowledgement from actual secret delivery and a recovery token from an ordinary session.

The [credential and key reference](credential-and-key-api.md) resolves all eleven API-credential and provider-key routes, including redacted inventory, one-time bearer issuance, capability discovery, monitored import, ownership, usage checks, and safe retirement.

The [external identity reference](external-enrollment-api.md) covers bindings, enrollment policies, decisions and simulation. The [audit event reference](audit-events-api.md) specifies the verification and paging contract for the bounded audit reader.

For the four backend routes that issue document-server tokens, administer domain grants, and index current sources, use the [backend authority and handoff reference](../document-store/backend-handoff.md). It distinguishes source disclosure from the later target-index mutation and documents the `207` per-source response.

## Check capabilities in the receiving deployment

| Integration | What to check | What the response establishes |
| --- | --- | --- |
| Browser login and recovery | Anonymous `GET /v1/auth/capabilities` | `localLogin.enabled` and `browserSession.enabled` describe browser session support. `recovery.selfServiceRequestState` reports the delivery state separately from administrator-issued recovery and completion. A disabled local login route still returns the generic `401 AUTHENTICATION_FAILED` for a well-formed login request. |
| External identity | `externalIdentity` in the same capability response | Enabled descriptors advertise their login paths. Verify the callback and identity mapping separately in the [external sign-in acceptance procedure](external-provider-acceptance.md). |
| Search targets | Authenticated `GET /v1/search-targets` | The stock route-backed server assembles search-target selection and federation, including in its standalone deployment. Discovery returns the caller's authorized targets that are available at that point. An empty inventory does not establish that the feature is absent. |
| Source-to-index handoff | Backend setting `document-server.index-from-source.enabled` and the [Document Server readiness procedure](deployment.md#readiness-and-failure-handling) | The route is registered even when integration is disabled. A request that passes the target gate and request validation then returns `503 DOCUMENT_SERVER_INDEX_FROM_SOURCE_DISABLED` with `retryable: false`. In an enabled profile, a remote failure can instead appear within the `207` per-source result. |

## Search request

A bounded search request uses `query`, `offset`, and `limit`:

```http
POST /v1/indexes/idx-docs-demo/search HTTP/1.1
Authorization: Bearer <REDACTED_BACKEND_API_KEY>
Content-Type: application/json

{"query":"rendered","offset":0,"limit":10}
```

This is an illustrative request shape; it is not a captured live response. `maxHits` remains a compatibility alias for `limit`, but new clients should use the window fields and respect the configured maximum window. Negative offsets, conflicting aliases, and over-limit windows are rejected. Search hits may contain safe fallback display data or an authorized metadata/result-card projection. They do not expose barrel-local IDs as stable client handles. In the configured default-domain path, ordinary search can request backend-held result-card materialization without a caller-supplied document-server token or file-entry ID.

## Error handling and retry

Read the HTTP status, then use the closed `error.code` when the response has an error envelope. Some routes return an operation-specific aggregate or per-item report. Dispatch by the declared status and shape before evaluating those item outcomes. A gateway or client timeout can also prevent the Search Server envelope from reaching the caller.

| Outcome | Client action |
| --- | --- |
| `400 MALFORMED_REQUEST`, `415 UNSUPPORTED_MEDIA_TYPE`, or `422 SEARCH_WINDOW_INVALID` | Correct the JSON shape, content type, or window before resubmitting. For EGDS use the dedicated [raw-source media type and framing](raw-source-ingestion-api.md). |
| `401 UNAUTHENTICATED` or `401 AUTHENTICATION_FAILED` | Obtain or recover the intended credential through the configured authentication path. Do not retry the same rejected login automatically. |
| `404 ROUTE_NOT_FOUND` | Check method and path, proxy routing and server assembly. The backend router uses this code for an unmatched method and path, including a wrong method on a known path. |
| Resource-specific closed `404` | Treat the resource as unavailable to the caller. Use an authorized inventory or status call for follow-up. |
| `413 BODY_TOO_LARGE` | Reduce the submission to the supported limit. The declared-length transport gate can set `retryable: true`, so interpret the code before deciding whether to repeat the request. |
| `429 CONCURRENCY_LIMIT` or `429 WRITE_BUSY` | Use bounded backoff or reduce parallelism. These codes identify admission failures. Apply operation-specific retry rules. |
| `503 DOCUMENT_SERVER_INDEX_FROM_SOURCE_DISABLED` | Enable and verify the intended integration or use a different ingestion interface. Waiting alone cannot enable the route's downstream service. |
| Timeout, closed connection, or server error on a write | Check the durable outcome before repeating the operation. Use stable document keys and the route's replay or idempotence contract. |

Size rejection depends on where the limit is detected. The router returns `413 BODY_TOO_LARGE` for an oversized declared length. If the common JSON body reader discovers the overrun while reading the body, the router returns `400 MALFORMED_REQUEST`. The EGDS reader has its own streaming limits and can return `413` while consuming the stream. See the [admission limits](../analysis/admission-and-failures.md) for encoded, decoded, and per-document bounds.

Use the returned `X-Request-Id` to investigate one request. A client can supply a bounded `X-Correlation-Id` reused across related calls. The backend uses identifiers made of ASCII letters, digits, dot, underscore and hyphen, up to 128 characters for correlation. It omits the response correlation header when the normalized value is `none`. Keep diagnostic identifiers and closed codes in support logs. Keep credentials, raw query text, source keys and document bodies out of those records.

### Observed standalone error responses

The [standalone setup](standalone-restart.md#bootstrap-and-start) was run with `browserSession.enabled=false` and `document-server.index-from-source.enabled=false`. A bootstrap bearer created and opened one synthetic physical index. Authorized search-target discovery returned that index. The test read capability metadata anonymously and exercised the following cases. Protected requests used the fixture bearer unless the row says otherwise.

| Request against the standalone listener | HTTP | Closed code | `retryable` |
| --- | ---: | --- | --- |
| `POST /v1/health/live` | 404 | `ROUTE_NOT_FOUND` | `false` |
| Direct search without credentials | 401 | `UNAUTHENTICATED` | `false` |
| Direct search with an incomplete JSON object | 400 | `MALFORMED_REQUEST` | `false` |
| Direct search with `offset: -1` | 422 | `SEARCH_WINDOW_INVALID` | `false` |
| Raw-source streaming with `Content-Type: application/json` | 415 | `UNSUPPORTED_MEDIA_TYPE` | `false` |
| Well-formed local login with browser sessions disabled | 401 | `AUTHENTICATION_FAILED` | `false` |
| Well-formed source-to-index request with the handoff disabled | 503 | `DOCUMENT_SERVER_INDEX_FROM_SOURCE_DISABLED` | `false` |

The capability response reported local login, browser sessions and external identity disabled. It reported recovery delivery as `UNAVAILABLE_MISSING_DELIVERY`. The requests with an error envelope echoed the synthetic correlation ID in the body.

After [creating and opening the standalone fixture indexes](standalone-restart.md#create-and-populate-the-two-indexes), submit an invalid window from the same shell. Curl reads the bootstrap bearer from the fixture environment.

```bash
curl -q --noproxy '*' -sS --variable %EGOTHOR_REHEARSAL_TOKEN \
  --expand-header 'Authorization: Bearer {{EGOTHOR_REHEARSAL_TOKEN}}' \
  -H 'Content-Type: application/json' -H 'X-Correlation-Id: docs.api.profile' \
  --data-binary '{"query":"example","offset":-1,"limit":10}' \
  --write-out '\nHTTP %{http_code}\n' "$origin/v1/indexes/idx-rehearsal-auto/search"
```

Expect HTTP `422`, code `SEARCH_WINDOW_INVALID`, correlation ID `docs.api.profile` and `retryable: false`. Use the full envelope for diagnosis and keep the bearer out of command history. The command uses curl 8.3 or later.

**Implementation trail:** `EgothorHttpApi.register`, route handlers and tests, `egothor-t16-openapi.yaml`, frontend generated DTOs, and deployment smoke scripts. Optional service registration and the active deployment configuration determine whether a route can be called.
