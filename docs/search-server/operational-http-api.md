# Server diagnostics and active requests

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Choose a route by authority and evidence

| Symptom | First check |
| --- | --- |
| The process appears unresponsive. | Probe [liveness](#probe-liveness-and-readiness) to see if the receiving process can serve the probe. |
| The process responds, but the service cannot serve traffic. | Check [aggregate readiness](#probe-liveness-and-readiness). Use authorized component diagnostics to narrow a dependency failure and check the affected index separately. |
| A write's outcome is uncertain after a lost response or cancellation probe. | [Read back the affected object or index](#probe-cancellation-and-verify-durable-state) before deciding whether to submit the write again. |

| Route | Product permission | Evidence returned |
| --- | --- | --- |
| `GET /v1/operations/diagnostics/server` | `DIAGNOSTICS_READ`, `SECURITY_ADMIN`, or `SERVER_ADMIN` | Aggregate and per-component readiness for the receiving backend. |
| `GET /v1/operations/requests/active` | `DIAGNOSTICS_READ`, `SECURITY_ADMIN`, or `SERVER_ADMIN` | A momentary view of that process's active HTTP requests. |
| `POST /v1/operations/requests:cancel` | `SERVER_ADMIN` | An audited probe against one transport request ID. |

An unauthenticated caller receives `401`. An authenticated caller missing the required permission receives `403 AUTHORIZATION_DENIED`. The detailed readiness route uses the same diagnostic permissions. A `503` from diagnostics reports an operational failure. Inventory and the probe can also return `429 CONCURRENCY_LIMIT` or `503 REQUEST_TIMEOUT` at transport admission. Use the same backend instance for inventory and any subsequent probe.

## Probe liveness and readiness

| Request | Successful response | Use |
| --- | --- | --- |
| `GET /v1/health/live` | `200`, `LIVENESS_READ`, one `PROCESS` summary. | Confirm that the receiving process can serve the probe. |
| `GET /v1/health/ready` | `200`, `READINESS_READ`, aggregate state and an empty `components` array. | Evaluate the aggregate without a monitoring credential. |
| `GET /v1/health/ready?details=true` | The same readiness action and aggregate, with component summaries. | Identify the failing dependency under `DIAGNOSTICS_READ`, `SECURITY_ADMIN`, or `SERVER_ADMIN`. |

Only the query value `details=true` selects detailed readiness. Missing authentication on that form returns `401 UNAUTHENTICATED`. An authenticated caller without diagnostic authority receives `403 AUTHORIZATION_DENIED`. The basic probes use an anonymous operational context. The liveness result describes the process and leaves dependency inspection to readiness. Both probes emit operational audit events when their service actions run. A failure writing a required audit event can prevent the normal probe response.

The aggregate reports the least healthy component. When every component is ready, the response is HTTP `200` with `status: SUCCESS` and `readiness: READY`. A degraded component without a not-ready component yields HTTP `200` with `status: DEGRADED`, `readiness: DEGRADED`, and `reason: LIFECYCLE_NOT_READY`. A not-ready component yields HTTP `503` with the closed `LIFECYCLE_NOT_READY` error envelope. Read the body of a successful readiness response before admitting traffic according to site policy. Check the target index separately even when aggregate readiness is `READY`.

These selected fields were observed on an isolated standalone server. The first two calls carried no credential, and the third used a monitoring-capable bearer. Repeating the detailed request without credentials exercised the authentication failure.

```console
{"probe":"live","http":200,"action":"LIVENESS_READ","readiness":"READY","componentCount":1}
{"probe":"aggregate","http":200,"action":"READINESS_READ","readiness":"READY","componentCount":0}
{"probe":"detailed","http":200,"action":"READINESS_READ","readiness":"READY","componentCount":6}
{"probe":"detailed without credentials","http":401,"error":"UNAUTHENTICATED"}
```

Use the [daily checks](operations.md#daily-checks) to make the requests and the [standalone restart rehearsal](standalone-restart.md) for a demonstrated `DEGRADED` response and recovery.

## Read the component states

The diagnostics response reports `action`, `status`, `reason`, `readiness`, `targetId`, `components` and `warnings`. Inspect the aggregate state and each component's `state` and `reason`. The current probes cover server lifecycle, catalog, identity, audit, secret provider and runtime. A component's `count` is specific to that probe. An HTTP `200` may carry `DEGRADED`, and the diagnostics action can report `reason: OK` even when its component states warrant attention. Validate each required index separately through its [lifecycle and diagnostics routes](physical-index-api.md). The [operations guide](operations.md#daily-checks) describes how to combine these checks with liveness and readiness.

## Interpret the active-request snapshot

The response envelope has the inventory call's `requestId` and `correlationId`, plus `activeRequests`. The array is sorted by start instant and then by request ID. Each row has its own generated `requestId`. It can include the inventory call itself. Requests can enter or leave while the server reads the registry, so a later lookup may differ from the list.

| Row fields | Interpretation |
| --- | --- |
| `principalId`, `authMechanism` | Safe subject ID and authentication classification after authentication is recorded. An entry can still show `none` and `UNAUTHENTICATED`. |
| `method`, `routeFamily`, `routeIdentifier` | Method, operation family and registered route template. The route can be `PENDING` or `UNMATCHED`. Index IDs in path parameters, query text and request bodies are absent. |
| `startedAt`, `elapsedMs` | Start instant and elapsed wall-clock milliseconds at snapshot time. |
| `state` | `RUNNING` during handling, `DRAINING` when a handler explicitly enters a drain phase, or `COMPLETING` as the response is written. |
| `deadlineClass` | Currently `TRANSPORT_BOUNDARY`. This classification does not indicate remaining time or interruptibility. |

The registry ends an entry when transport handling finishes. The list is local to the process, has no paging cursor, and provides no durable request history or commit status. Use [audit event inspection](audit-events-api.md) for historical evidence.

## Probe cancellation and verify durable state

Submit `{"requestId":"<active-request-id>"}` as JSON. Use a generated row ID from the same node. The server validates a safe identifier of at most 64 characters. An invalid shape or ID returns `400 MALFORMED_REQUEST`.

| HTTP `200` application status | Meaning |
| --- | --- |
| `NOT_FOUND_OR_ALREADY_COMPLETED` | No entry with that ID was present at probe time. This covers completion between inventory and the probe. The response cannot establish the target's outcome. |
| `NOT_CANCELLABLE` | The entry was present. Reason `CURRENT_TRANSPORT_HAS_NO_SAFE_PRECOMMIT_CANCELLATION` means the transport did not interrupt the request or change its state. |

The response body echoes the **target** `requestId`. The `X-Request-Id` response header identifies the **probe itself**. The probe does not signal a worker, interrupt durable operations or roll back an index generation. If a client disconnected during a write, use an authorized readback of the affected object or index before submitting it again. A transport deadline or lost response alone cannot establish whether the write committed.

The audit trail records the probe outcome using `ACTIVE_REQUEST_NOT_FOUND` or `ACTIVE_REQUEST_NOT_CANCELLABLE`. The operational audit bridge uses fixed identifiers. Match by actor, operation, reason and time, and retain the HTTP ID for separate transport diagnosis. The completed-request case below ran on a standalone server. The present-but-non-cancellable case is also covered by an existing transport test using a registered active request.

## Inspect a request that has just completed

Use a [disposable standalone daemon](operations.md#start-a-standalone-daemon-after-bootstrap) on `127.0.0.1:18873`. Supply `EGOTHOR_ADMIN_TOKEN` through a protected environment. This example uses Bash, jq and curl 8.3 or later. It probes a completed inventory call and sends no document or index mutation.

```bash
set -e -o pipefail
origin=http://127.0.0.1:18873
work=$(mktemp -d)
api() {
  curl -fsS --variable %EGOTHOR_ADMIN_TOKEN \
    --expand-header 'Authorization: Bearer {{EGOTHOR_ADMIN_TOKEN}}' "$@"
}

api "$origin/v1/operations/diagnostics/server" |
  jq -c '{action,status,reason,readiness,componentCount:(.components|length)}'

api "$origin/v1/operations/requests/active" > "$work/active.json"
target=$(jq -er '.requestId' "$work/active.json")
jq -c --arg target "$target" '.activeRequests[] | select(.requestId == $target) |
  {method,routeFamily,routeIdentifier,state,deadlineClass}' "$work/active.json"

jq -nc --arg target "$target" '{requestId:$target}' |
  api -H 'Content-Type: application/json' --data-binary @- \
    -D "$work/probe.headers" "$origin/v1/operations/requests:cancel" > "$work/probe.json"
jq -c --arg target "$target" '{status,reason,targetMatches:(.requestId == $target)}' "$work/probe.json"

api "$origin/v1/security/audit-events?limit=20" |
  jq -c '{chainValid,probeReasons:[.events[] | .reasonCode | select(. == "ACTIVE_REQUEST_NOT_FOUND")]}'
```

The standalone run produced these projections. The audit was read independently after the probe.

```console
{"action":"SERVER_DIAGNOSTICS_READ","status":"SUCCESS","reason":"OK","readiness":"READY","componentCount":6}
{"method":"GET","routeFamily":"OPERATIONS","routeIdentifier":"/v1/operations/requests/active","state":"RUNNING","deadlineClass":"TRANSPORT_BOUNDARY"}
{"status":"NOT_FOUND_OR_ALREADY_COMPLETED","reason":"NOT_FOUND_OR_ALREADY_COMPLETED","targetMatches":true}
{"chainValid":true,"probeReasons":["ACTIVE_REQUEST_NOT_FOUND"]}
```

The two request observations concern the same inventory call. It was running when it generated its own snapshot and had completed by the time the probe looked it up. Separate calls with an ordinary local subject received `403` on diagnostics, detailed readiness, request inventory and the cancellation probe. An administrator's probe with the target field omitted received `400`.

**Implementation trail** · `EgothorHttpApi`, `ActiveRequestRegistry`, `HttpTransportRouter`, `OperationalService`, `OperationalAuditBridge` and `HttpTransportServiceTest`.
