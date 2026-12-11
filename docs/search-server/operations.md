# Operate, inspect, and recover the service

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## Start a standalone daemon after bootstrap

The [bootstrap procedure](administration.md#bootstrap-is-a-one-time-cli-operation) creates the durable state root and initial root credential. A later start must **reuse** that root and the same protected keyring password. The supported launcher form is:

~~~console
$ egothor-server --config /etc/egothor/server.properties --daemon
~~~

The path is an operator-supplied example, not a file shipped by the project. The command runs in the foreground until shutdown; use a service manager to own restart and signal handling. The properties file must name the existing state root, listener, access mode, and relevant provider settings. A minimal shape to adapt is:

~~~properties
server.root=/var/lib/egothor
server.runtimeMode=PRODUCTION
server.bindHost=127.0.0.1
server.port=8080
access.mode=REQUIRED
index.maxAutoStartedIndexes=32
index.maxOwnedIndexesPerSubject=128
index.maxAutoStartedOwnedIndexesPerSubject=16
~~~

This excerpt alone is **not** a complete production properties file: production configuration also requires bounded operational log rotation and secure browser-session cookies, plus the selected provider and proxy settings. Use the deployment template and validate every property before service start. The normal production listener is loopback-only behind the trusted reverse proxy. The code permits a wildcard bind in a specifically configured **container trusted-proxy** deployment with explicit trusted source boundaries; do not infer that any non-loopback listener is generally accepted. The application does not itself terminate TLS/mTLS.

The launcher validates configuration, opens durable services, performs bounded startup auto-start selection, binds the HTTP listener, and waits for shutdown. Failure to unlock the keyring, invalid configuration, a port conflict, or state corruption is a failed start. Do not initialize a new root over the old one or edit persistent files to make readiness pass. The [standalone restart rehearsal](standalone-restart.md) includes an executed configuration, startup and shutdown commands, and verified automatic and manual index reopen.

## Daily checks

Start with the gateway and backend health routes. `GET /v1/health/live` means the process can respond; `GET /v1/health/ready` reports the aggregate of bounded dependency checks. Inspect its `readiness` field because HTTP `200` can accompany `DEGRADED`. A document-server token-protected route can remain unavailable until the public verification descriptor is loaded, even if a process is live. Check the backend's safe server diagnostics, index inventory, and each required index's open state with an authorized account. Keep monitoring credentials outside dashboards and shell logs.

```bash
curl -fsS http://127.0.0.1:8443/v1/health/live
curl -fsS http://127.0.0.1:8443/v1/health/ready
curl -fsS -H 'Authorization: Bearer <REDACTED_OPERATOR_KEY>' \
  'http://127.0.0.1:8443/v1/health/ready?details=true'
curl -fsS -H 'Authorization: Bearer <REDACTED_OPERATOR_KEY>' \
  http://127.0.0.1:8443/v1/operations/diagnostics/server
```

These are command templates for the local compose topology. `8443` is HTTP in that topology; a production proxy should use HTTPS and its own hostname. The unauthenticated readiness form returns bounded information; `details=true` requires an authenticated session. Inspect HTTP status and closed response fields rather than assuming a `200` from the gateway proves search readiness. The [operational HTTP reference](operational-http-api.md#probe-liveness-and-readiness) includes actual response fields from a standalone Search Server. Detailed readiness and server diagnostics require a diagnostics-capable role.

## Audit and request correlation

The backend's security audit is distinct from rotated operational logs, and document-server source disclosure audit is distinct from both. Search, mutation, security administration, denial, and source disclosure have different audit owners. Use the safe request/correlation ID, operation family, outcome, and reason code to connect events. Do not copy raw queries, source bytes, credentials, protected index metadata, private file paths, or provider evidence into tickets. If strict audit persistence is required for an operation and audit writing fails, the operation must not be reported as a successful authorized disclosure.

An authorized auditor or security administrator can inspect bounded event summaries and verification state. See the [audit event reference](audit-events-api.md) for request limits, pagination and diagnostics. The [active-request reference](operational-http-api.md#interpret-the-active-request-snapshot) explains the process-local snapshot, audited probe and durable-state checks to perform before retrying.

Use the [logging and audit retention guide](logging-and-audit-retention.md) to set rotation, resolve an unusable log directory, and preserve the backend and source audit stores independently.

## Index and source-store maintenance

The kernel's manifest generation names the active barrel set; the source store's catalog generation names active source objects. Both use explicit publication, but their cleanup and backup boundaries are independent. `fsck` and diagnostics report supported validation states. Cleanup is maintenance, not a logical commit, a rollback, or a repair of missing authoritative files. Do not select active data by scanning `.gdb*` files or source segments. Preserve reader-snapshot safety and audit retention when retiring obsolete artifacts.

A backup plan must capture mutually consistent catalog, index, security identity, keyring/sidecars, pipeline registry, document-store catalog/segments, and audit state according to a validated procedure. The local functional smoke does **not** validate backup/restore or disaster recovery. Before upgrading or migrating a deployment, execute a separate restore rehearsal on a non-production copy and verify query, source access, and policy decisions. Do not assume POSIX rename/fsync semantics on every filesystem.

The [state and key-custody recovery guide](backup-key-custody.md) lists the required keyring files and walks through authentication, index reopen, search, and audit after a stopped-writer copy.

After a backend restart, inspect runtime availability as well as the catalog state. A manually managed index can retain catalog state `OPEN` with `maySearch: false` until an authorized `:open` restores its runtime handle. Confirm the result with a bounded query. After a **document-server** restart, verify result cards as well as hits. Durable source mappings under the document-store root keep cards available across a coherent restart or restore; the [isolated five-volume exercise](../document-store/backup-and-restore.md#executed-isolated-service-restart-and-five-volume-restore) returned ten materialized cards after each boundary. Do not interpret an unavailable card alone as an object-label failure or remedy it by broadening permissions.

## Incident decision table

| Symptom | First safe check | Do not do |
| --- | --- | --- |
| Gateway live, backend not ready | Backend readiness, keyring availability, catalog and provider diagnostics | Delete state root or copy a new keyring over it. |
| Index search denied | Session, index state, accepted authentication, BLP, Biba, conflict, ACL | Grant owner/admin privilege as a blanket bypass. |
| Source result card unavailable | Document-server readiness, token policy, stable internal service address, closed card status, and mapping-file presence/validation | Fetch raw source into the browser as a fallback. |
| Corrupt posting or source segment | Supported validation/`fsck`, exact generation and artifact reference | Edit binary files or infer active state by mtime. |
| Audit write failure | Audit volume, permissions, capacity, service health | Report the protected operation as a clean success. |
| High query latency | Query mix, barrel count, live fractions, cache state, posting/position work | Claim a codec regression from one unrepeatable timing. |

## Diagnose query latency

Identify whether the delay is in ingest, extraction, kernel query, result-card source access, or the gateway. If a configuration change is under consideration, compare the affected phase on the same corpus and workload, with the same concurrency and cache conditions. The [configuration and capacity guide](../kernel/performance-methodology.md) explains how to select metrics and interpret the comparison.

**Evidence trail:** health/diagnostic route handlers, kernel and source-store publication contracts, packaging smoke and release record. Validate site-specific paths, provider settings, and retention policy before using this runbook in production.
