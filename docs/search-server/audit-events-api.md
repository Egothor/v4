# Inspect the server audit trail

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-clipboard-check-outline:</span> Assessors</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## Request and authority

Use `GET /v1/security/audit-events` with an effective `AUDIT_READ`, `SECURITY_ADMIN` or `SERVER_ADMIN` permission. This route reads the Search Server's durable audit store. The Document Store has a separate source disclosure trail. Request IDs and correlation IDs can help associate activity across those boundaries when recorded by both components.

For file locations, restart behavior, and preservation of the backend and source audit trails, see [logging and audit retention](logging-and-audit-retention.md).

| Input or outcome | Contract |
| --- | --- |
| `limit` | Defaults to 20. Decimal integer in the range 1–100, with up to three digits. |
| `offset` | Defaults to 0. Up to nine decimal digits, giving a maximum of 999,999,999. Counts entries skipped from the newest end of the chain. |
| `200` | Safe page and verification state. Inspect `chainValid` independently of HTTP status. |
| `401` | Authentication required. |
| Hidden `404 AUDITOR_REQUIRED` | The authenticated subject lacks audit read authority. |
| `422 AUDIT_READ_LIMIT_INVALID` | Invalid pagination input. This code covers both limit and offset. |
| `422 AUDIT_READ_UNSUPPORTED` | The bounded audit reader is unavailable in this configuration. |

The following template requests the first page. Keep bearer handling inside a protected client.

```http
GET /v1/security/audit-events?limit=20&offset=0 HTTP/1.1
Authorization: Bearer <REDACTED_AUDIT_CREDENTIAL>
```

A successful response contains `status: "SUCCESS"`, `chainValid`, `chainDiagnostic`, `eventCount` for the returned page, `totalEventCount` from verification, the effective `limit` and `offset`, `hasNewer`, `hasOlder`, and `events`. Each event summary contains `eventTime`, `eventType`, `requestId`, `correlationId`, `actor`, `outcome`, `reasonCode`, and `redactionProfile`. The response excludes raw audit payloads, document text, credentials, provider artifacts and filesystem paths. The actor and correlation fields are bounded metadata and still warrant protected handling.

For a fixed verified trail of 47 events, `limit=20&offset=20` returns positions 21–40 in newest-first order. Expect `eventCount: 20`, `totalEventCount: 47` and both page flags true. Offset 40 returns seven summaries with `hasOlder: false`. An offset beyond the verified count produces an empty page. The implementation sets `hasNewer` whenever the offset is positive. These figures are calculated from the page contract.

Page offsets are relative to the trail as read for each request. New appends can shift positions between calls, including a recorded audit read itself. Use offsets for interactive inspection. For event producers that propagate request and correlation identifiers, use those identifiers to follow an operation. The regulated security administration bridge uses fixed identifiers, so narrow those events by actor, timestamp, type and outcome. Treat coincident events as ambiguous when their summaries cannot distinguish them. The HTTP surface does not offer a pinned snapshot, a cursor, or an evidence export.

## Interpret chain verification

On every request the reader verifies the canonical local audit trail before collecting at most the requested number of summaries. Verification walks segments in order and checks canonical records, event continuity, each previous-event link, each event hash and the persisted chain state. The bounded response controls response size. Verification and page selection still perform local reads proportional to the trail in the ordinary full scan. Increasing poll frequency can increase storage work, even at a small page limit.

| Observation | Operator interpretation |
| --- | --- |
| `chainValid: true`, `chainDiagnostic: "VALID"` | The local data passed verification at read time. A count of zero can represent an empty trail. |
| `chainValid: false` | Treat the summaries and count as unsuitable for conclusions about event history. The verifier returns zero verified events on failure. Preserve the audit files and chain state for investigation. |
| `SEGMENT_SEQUENCE_GAP`, `CHAIN_STATE_MISSING`, `CHAIN_STATE_MISMATCH` | Segment continuity or the persisted chain state failed verification. Compare the retained state with the expected deployment and backup boundary. |
| `CHAIN_MISMATCH`, `EVENT_HASH_MISMATCH`, `MALFORMED_UTF8` or `INVALID_AUDIT_LOG` | Verification encountered invalid event linkage, data or encoding. Capture the bounded diagnostic and follow the incident procedure. |
| `SEGMENT_TOO_LARGE` or `TOO_MANY_EVENTS` | Verification encountered a segment beyond its default 32 MiB or 65,536-event bound. Review the stored segment against the supported audit configuration. |
| Error response or transport failure | The request yielded no verification result. Check service and audit availability through the operations procedure before retrying. |

Hash chaining detects inconsistencies within the retained local data. The guarantee depends on control of the audit directory and its chain state. An actor able to replace both can remove evidence beyond what local verification can independently attest. For stronger retention assurance, qualify protected backups or an independent retention system in the deployment. Keep event outcomes distinct from the service's execution state. An audit page or request timeout alone cannot determine whether a mutation took effect.

The service records an audit-read outcome after reading the page when its configured audit sink records the operation. For incident inspection, record the original operation's time, actor, request ID, expected durable effect and observed outcome. Inspect the event type and reason, then verify the affected resource through its supported status route.

## Observed recovery check

The isolated restore drill exercised this route with an authenticated backend client before and after restoring five service volumes. The sanitized run recorded `VALID` with 19 verified backend events before copying, and `VALID` with 28 after restart, index reopen and the additional acceptance operations. The Document Store audit trail had its own prefix preservation check. These counts describe that run. Use the protected pre-copy record as the baseline for a new drill. The procedure and complete output are in the [restored service acceptance guide](../document-store/recovery-acceptance.md#observed-isolated-five-volume-extension).

**Implementation trail:** `EgothorHttpApi`, `ServiceBackedHttpApplicationFacade`, `SecurityAdministrationService`, `BoundedAuditReadService`, `AuditLogVerifier`, `HttpTransportServiceTest` and `AuditLogStoreTest`.
