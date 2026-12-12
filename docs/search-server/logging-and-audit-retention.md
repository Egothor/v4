# Configure operational logs and retain audit records

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-clipboard-check-outline:</span> Assessors</span>
</div>

Use operational logs to diagnose the Search Server process. Use backend audit to establish which protected operations were recorded and whether the local audit chain verifies. Document Server maintains a separate trail for source-object operations. Each store has its own recovery boundary.

## Choose a log policy

| Evidence | Location in the shipped source-enabled Compose profile | Lifecycle |
| --- | --- | --- |
| Search Server operational log | `/var/log/egothor/egothor-runtime-%g.log` on the `egothor-logs` volume | Java logging rotates a fixed number of files. This is a bounded diagnostic history. |
| Search Server audit | `/var/lib/egothor/audit/` on the `egothor-state` volume | Canonical UTF-8 JSONL segments and a persisted chain state. The audit writer opens new segments as needed and preserves chain continuity. |
| Document Server source audit | `/var/log/egothor-document-server/document-server-audit.jsonl` on the `egothor-document-server-audit` volume | Local source-object and denial records. Its verification and backup are separate from the backend chain. |

For a standalone production process, omitting explicit operational log settings uses `<server.root>/logs/egothor-runtime-%g.log`. The shipped container properties use the dedicated log volume instead. A production configuration requires operational logging to be enabled.

```properties
operationalLogs.enabled=true
operationalLogs.filePattern=/var/log/egothor/egothor-runtime-%g.log
operationalLogs.maxFileBytes=16777216
operationalLogs.rotatedFileCount=8
operationalLogs.append=true
```

| Property | Operator meaning |
| --- | --- |
| `filePattern` | Give the service account a writable log directory. The file name must include the JUL generation token `%g`. Use an absolute path so that service-manager working directory changes cannot redirect the log. |
| `maxFileBytes` | Rotation threshold in bytes, from 4,096 to 1,073,741,824. A record can carry a file past the threshold before rotation occurs. |
| `rotatedFileCount` | Number of retained generation slots, including the active file. Valid values are 2 through 1,024. |
| `append` | With `true`, startup can continue the current log. With `false`, a new logging session starts a new active file and rotates any prior generations within the configured count. |

The example budgets approximately 128 MiB for eight 16 MiB operational log generations. Reserve additional filesystem headroom and monitor free space separately for all three stores. If the file handler cannot open its destination, the Search Server fails startup. Inspect the protected service-manager output, then check the log directory, mount, ownership, permissions and available space. Restart with the existing state root after correcting the log destination.

## Preserve and verify audit history

Keep the backend audit segments and `audit/chain-state.json` together in a coherent stopped-writer copy or a qualified consistent snapshot. The writer starts a new segment before appending an event that would push the current segment past 4 MiB. It also starts a new segment when an event arrives and the nonempty active segment is at least one hour old. Segment rollover keeps the prior segments. Operational log rotation does not remove audit records.

Use the [bounded audit API](audit-events-api.md) to check `chainValid` and `chainDiagnostic`. When the chain fails verification, preserve the affected files and state, record the diagnostic, and compare with a trusted recovery checkpoint. Deleting the oldest live segment or resetting the chain state as a disk-space remedy breaks the evidence boundary. Use the [source-store and backend recovery procedure](../document-store/backup-and-restore.md) to qualify backup and restore, including the separate source-disclosure trail.

The backend chain detects inconsistencies in the retained local evidence. Independent retention, write-once storage, external attestation and SIEM forwarding belong to the deployment. Set required retention and external custody separately for each store. Use request or correlation IDs, outcome and reason codes in shared incident records. Keep raw queries, source text, metadata values, secrets, internal paths, certificate material and raw logs under restricted handling.

## Rehearse startup and log rotation

Run the [log separation script](examples/check-log-separation.sh) from the repository root with the installed Search Server distribution, JDK 25, Bash, OpenSSL, jq, and curl 8.3 or later. It starts only a disposable loopback instance with a fresh state root and generated credentials. Use `EGOTHOR_LOG_CHECK_PORT` to select an unused port if the default is occupied. Set `EGOTHOR_LOG_CHECK_LAUNCHER` if the server is installed outside the repository build tree.

```console
$ bash docs/search-server/examples/check-log-separation.sh
unusableLogDirectoryExit=2
rotation=previous active log preserved as runtime-1.log
auditPrefix=preserved
[{"chainDiagnostic":"VALID","totalEventCount":1},{"chainDiagnostic":"VALID","totalEventCount":3}]
```

The script exits successfully after demonstrating three outcomes. A regular file in place of the log directory prevents startup. A second clean start with `append=false` places the previous active log in generation 1. The audit segment retains its original bytes as a prefix and both authenticated audit reads verify the chain, with more events present after the second start. The counts above describe the observed run. This exercises rotation on start. To qualify size-triggered rotation and retention on production storage, test those boundaries separately.

**Implementation trail.** `EgothorOperationalLogConfiguration`, `OperationalLogInstaller`, `AuditLogConfiguration`, `AuditLogStore`, `AuditLogVerifier`, and the shipped server and Document Server properties.
