# Browser-session administration API

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Authority and scope

The three routes operate on the receiving Search Server's in-process browser-session store. This includes local sessions and externally authenticated sessions represented by a local browser cookie. Cookie authentication uses the normal same-origin checks for mutations. A backend API bearer can also authenticate an administrator for these calls. The target of a mutation is still a stored browser session. Manage API credentials through the [credential API](credential-and-key-api.md) and subject eligibility through the [identity administration API](identity-administration-api.md).

Invalidation removes the local session and releases its associated conflict context. The same browser cookie cannot restore the removed session. If the account and credentials remain eligible, a later login can create a new session. An external provider or proxy may still have its own session. For an incident that requires ending sign-in eligibility, coordinate the account, application session, and upstream identity actions separately.

## Inventory and mutation contracts

| Request | Input | Successful result |
| --- | --- | --- |
| `GET /v1/security/browser-sessions` | Optional decimal `limit` from 1 through 100. Omission defaults to 50. | `200 SUCCESS` with reason `BROWSER_SESSION_INVENTORY_READ`, `sessionCount`, and `sessions`. |
| `POST /v1/security/browser-sessions:invalidate` | JSON body with `sessionId` copied from an authorized inventory. | `200 SUCCESS`, reason `BROWSER_SESSION_INVALIDATED`, `affectedCount: 1`. |
| `POST /v1/security/browser-sessions:invalidate-subject` | JSON body with `subjectId` from the account inventory or a confirmed session row. | `200 SUCCESS`, reason `BROWSER_SESSION_INVALIDATED`, `affectedCount` equal to the number of matching stored records removed. |

Inventory removes expired entries before assembling its result. Every row reports `sessionId`, `subjectId`, `authenticationMethod`, `providerId`, `issuedAt`, `expiresAt`, and `state` (`ACTIVE` for returned rows). The timestamps are UTC instants. `ACTIVE` indicates an unexpired store entry at inventory time. Later authentication can still reject the session if its subject or external binding is no longer eligible. The response omits cookies, token digests, credentials and provider claims. Treat subject IDs and session handles as protected operational metadata. The bounded list has no paging cursor, total count, or guarantee that a given subject appears. `sessionCount` counts returned rows. The list is empty when browser sessions are disabled.

Both mutation IDs accept up to 64 characters, start with an ASCII letter, and use only ASCII letters, digits and hyphens. Copy the exact ID returned by the server. An administrative `sessionId` is an opaque handle independent of the cookie. A subject invalidation is evaluated against the current store at mutation time. It can remove stored expired entries that have yet to be cleaned up, and a new sign-in after the mutation can add a new record. The affected count therefore describes removed records, with a separate readback required to assess current access. Every success or no-match mutation returns `requestId` and `correlationId` alongside `status`, `reason`, and `affectedCount`.

| HTTP outcome | Interpretation |
| --- | --- |
| `400 MALFORMED_REQUEST` | The request body or identifier was invalid. Correct its shape and retry only if the operation is still authorized. |
| `401` | Authentication is unavailable or invalid for the request. |
| `403 SERVER_ADMIN_REQUIRED` | The authenticated caller lacks `SERVER_ADMIN`. The `SECURITY_ADMIN` permission alone is insufficient. |
| `404` mutation response with `REJECTED`, `BROWSER_SESSION_NOT_FOUND`, and count zero | No matching stored entry was removed. A repeat of the same handle can reach this outcome after the first request succeeded. A subject-wide repeat can match sessions created after the first request. Recheck the intended scope before repeating it. |
| `422 BROWSER_SESSION_LIMIT_INVALID` | The inventory limit was invalid. This response applies to inventory. |
| `429 CONCURRENCY_LIMIT` or `503 REQUEST_TIMEOUT` | The guarded route did not enter the store operation because it could not acquire request capacity or its deadline elapsed before the call. For a generic timeout outside the backend, inspect current state before retrying. |

## Verify an invalidation on a disposable server

Use the [standalone daemon procedure](operations.md#start-a-standalone-daemon-after-bootstrap). In the fixture, run the daemon on port `18872` with local browser login enabled. Sign in as a disposable ordinary subject in three **independent browser contexts**. Confirm that each context initially receives HTTP `200` on `GET /v1/search-targets`. In a Bash terminal with jq and curl 8.3 or later, set `EGOTHOR_ADMIN_TOKEN` through a protected environment and set `target_subject` to the disposable subject's ID. Use the same backend for all requests.

The commands below scope the inventory to the test account and select the first matching row for the single-session operation. In an incident, identify the exact target from incident evidence and the inventory before submitting a mutation.

```bash
set -e -o pipefail
origin=http://127.0.0.1:18872
base=/v1/security/browser-sessions
work=$(mktemp -d)
api() {
  curl -sS --variable %EGOTHOR_ADMIN_TOKEN \
    --expand-header 'Authorization: Bearer {{EGOTHOR_ADMIN_TOKEN}}' "$@"
}

inventory() {
  api --fail "$origin$base?limit=100" |
    jq --arg subject "$target_subject" '[.sessions[] | select(.subjectId == $subject)]'
}

mutate() {
  api -H 'Content-Type: application/json' --data-binary @- \
    -o "$work/result.json" -w '%{http_code}\n' "$origin$base:$1"
  jq -r '[.status,.reason,.affectedCount] | @tsv' "$work/result.json"
}

inventory | jq -e 'length | select(. == 3)'
session_id=$(inventory | jq -er '.[0].sessionId')
jq -nc --arg id "$session_id" '{sessionId:$id}' | mutate invalidate
inventory | jq 'length'
jq -nc --arg id "$session_id" '{sessionId:$id}' | mutate invalidate
jq -nc --arg id "$target_subject" '{subjectId:$id}' | mutate invalidate-subject
inventory | jq 'length'
```

An isolated standalone run used three separate live cookie contexts for the same ordinary account. The commands exited with status `0` and produced the following output. The TSV columns are aligned here for readability.

```console
3
200
SUCCESS   BROWSER_SESSION_INVALIDATED  1
2
404
REJECTED  BROWSER_SESSION_NOT_FOUND    0
200
SUCCESS   BROWSER_SESSION_INVALIDATED  2
0
```

The first and last lines are inventory counts. The first mutation removed one session, the repeated handle removed none, and the subject-wide operation removed the other two. All three original cookies subsequently received HTTP `401` from `GET /v1/search-targets`. Before invalidation, the ordinary caller received `403` on administrative inventory. The administrator received `422` for `limit=101` and `400` for a missing mutation ID. A separate audit read verified a valid chain, two successful removals and one no-match outcome.

Record HTTP status together with the response projection. The example uses curl without `--fail` for mutations so the intentional repeat preserves its response body. Use the verified [audit reader](audit-events-api.md) to corroborate committed administrative actions. Correlate these security administration audit events by actor, operation, reason and time. The audit bridge uses fixed identifiers, while the HTTP response IDs are for transport-side diagnosis. Invalidation removes records before appending its audit outcomes. If the response is lost or an audit append fails, verify the current session state before repeating a mutation. A successful removal produces an administrator outcome with reason `BROWSER_SESSION_INVALIDATED` and a target-session event with `LOCAL_SESSION_INVALIDATED` or `EXTERNAL_SESSION_INVALIDATED` according to its origin.

**Implementation trail** · `EgothorHttpApi`, `BrowserSessionStore`, `HttpTransportRouter`, the browser-session schemas in OpenAPI and `HttpTransportServiceTest`.
