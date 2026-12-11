# Verify a standalone restart and index recovery

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

A server restart discards process-local index handles while preserving catalog state and published index files. This exercise creates two physical indexes, writes one synthetic document to each, and enables auto-start on one. It compares a restart with the manual index still cataloged as `OPEN` against a planned restart after explicitly closing it.

Use a disposable local state root. The fixture runs in production mode with required authentication, secure-cookie configuration, and bounded operational logs. It uses bearer authentication on loopback. For a real deployment, use the [deployment guide](deployment.md) to qualify reverse-proxy transport, monitoring, secrets, and service ownership.

## Bootstrap and start

Run the following blocks in the same Bash shell from the repository root. The fixture uses OpenSSL, jq, and curl 8.3 or later. Set `launcher` to the installed executable if your distribution is installed elsewhere. Use an unused port. If the launcher exits before readiness, inspect the protected daemon and operational logs.

```bash
set -euo pipefail
umask 077
launcher="$PWD/egothor-server/build/install/egothor-server/bin/egothor-server"
test -x "$launcher"
port=18874
origin="http://127.0.0.1:$port"
mkdir -p build
work=$(mktemp -d "$PWD/build/standalone-restart.XXXXXX")
mkdir "$work/log"
config="$work/server.properties"

cat > "$config" <<EOF_CONFIG
server.root=$work/state
server.bindHost=127.0.0.1
server.port=$port
server.runtimeMode=PRODUCTION
access.mode=REQUIRED
browserSession.secureCookies=true
operationalLogs.enabled=true
operationalLogs.filePattern=$work/log/runtime-%g.log
operationalLogs.maxFileBytes=1048576
operationalLogs.rotatedFileCount=3
EOF_CONFIG

EGOTHOR_ZEROECHO_KEYRING_PASSWORD=$(openssl rand -hex 32)
export EGOTHOR_ZEROECHO_KEYRING_PASSWORD
suffix=$(openssl rand -hex 32)
printf '%s\n' "$suffix" | "$launcher" --config "$config" \
  --init --bootstrap-token-stdin > "$work/bootstrap.out"
owner=$(sed -n 's/^rootSubjectId=//p' "$work/bootstrap.out")
credential=$(sed -n 's/^apiKeyCredentialId=//p' "$work/bootstrap.out")
test -n "$owner"
test -n "$credential"
EGOTHOR_REHEARSAL_TOKEN="$credential.$suffix"
export EGOTHOR_REHEARSAL_TOKEN
unset suffix

daemon_pid=
stop_daemon() {
  if [[ -z "$daemon_pid" ]]; then return 0; fi
  kill -TERM "$daemon_pid"
  local result=0
  wait "$daemon_pid" || result=$?
  daemon_pid=
  printf 'daemonStopExit=%s\n' "$result"
  [[ "$result" == 0 || "$result" == 143 ]]
}
trap 'stop_daemon' EXIT

start_daemon() {
  "$launcher" --config "$config" --daemon >> "$work/daemon.log" 2>&1 &
  daemon_pid=$!
  for ((attempt=0; attempt<100; attempt++)); do
    kill -0 "$daemon_pid" || return 1
    local state
    if state=$(curl -fs --max-time 1 "$origin/v1/health/ready" |
      jq -er '.readiness | select(. == "READY" or . == "DEGRADED")'); then
      printf 'daemonReadiness=%s\n' "$state"
      [[ "$state" == "$1" ]]
      return
    fi
    sleep 0.2
  done
  printf 'Daemon did not return READY or DEGRADED. Inspect %s/daemon.log\n' "$work" >&2
  return 1
}

api() {
  curl -fsS --variable %EGOTHOR_REHEARSAL_TOKEN \
    --expand-header 'Authorization: Bearer {{EGOTHOR_REHEARSAL_TOKEN}}' "$@"
}
post() {
  api -H 'Content-Type: application/json' --data-binary @- "$origin$1"
}

start_daemon READY
```

The root bearer and the keyring password remain in the shell environment. Use the same values for the restart. Keep the fixture files owner-only and avoid shell tracing while credentials are in scope. In routine operation, a service manager should own the process and wait for shutdown.

## Create and populate the two indexes

The bootstrap subject owns both fixture indexes. Each index receives the token `rehearsal` in its `body` field. The initial inventory and queries establish the state to expect after restart.

```bash
auto=idx-rehearsal-auto
manual=idx-rehearsal-manual

inventory() {
  api "$origin/v1/indexes" |
    jq -r '.indexes | sort_by(.indexId)[] | [.indexId,.state,.maySearch,(.searchUnavailableReason // "-")] | @tsv'
}

search_hits() {
  printf '%s\n' '{"query":"rehearsal","defaultField":"body","offset":0,"limit":10}' |
    post "/v1/indexes/$1/search" | jq -er '.returnedCount | select(. == 1)'
}

for index in "$auto" "$manual"; do
  jq -nc --arg id "$index" --arg owner "$owner" \
    '{indexId:$id, displayName:$id, ownerSubjectId:$owner, preset:"STANDARD_PLAIN_TEXT_V1"}' |
    post /v1/indexes | jq -er '.status | select(. == "CREATED")'
  api -X POST "$origin/v1/indexes/$index:open" | jq -er '.status | select(. == "OPENED")'
  printf '%s\n' '{"externalId":"sample","documentKey":"sample","fields":[{"name":"body","type":"TEXT","value":"rehearsal"}]}' |
    post "/v1/indexes/$index/documents:put" | jq -e '.acceptedCount == 1'
done
printf '%s\n' '{"autoStart":true}' |
  post "/v1/indexes/$auto/auto-start" | jq -er '.status | select(. == "AUTOSTART_ENABLED")'
printf '%s\n' '{"autoStart":false}' |
  post "/v1/indexes/$manual/auto-start" | jq -er '.status | select(. == "AUTOSTART_DISABLED")'
inventory
search_hits "$auto"
search_hits "$manual"

group=meta-rehearsal
definition=$(printf '%s\n' '{"id":"meta-rehearsal","name":"Restart rehearsal"}' |
  post /v1/admin/metaindexes)
for index in "$auto" "$manual"; do
  definition=$(printf '%s\n' "$definition" |
    jq -c --arg index "$index" '{revision,incarnationId,physicalIndexId:$index,weight:"1"}' |
    post "/v1/admin/metaindexes/$group/members")
done
```

The two-member metaindex checks that discovery reflects availability for the complete eligible set. Ordinary and delegated callers may have different eligible sets. See the [metaindex reference](metaindex-api.md#add-one-member) for revision handling and authority.

## Restart with the manual index still cataloged as open

Stop the daemon before starting another process over the same state root. The manual index retains its catalog state `OPEN`, but startup opens only eligible auto-start targets. The runtime component reports `DEGRADED` while the open catalog count and the live-handle count differ. The management inventory reports the manual index as `OPEN` with `maySearch: false`, and target discovery omits it. The two-member metaindex is also absent for this caller while an eligible branch lacks its runtime handle. Check these signals before choosing which index to reopen.

```bash
runtime() {
  api "$origin/v1/health/ready?details=true" |
    jq -ce '[.components[] | select(.component == "INDEX_RUNTIME")][0]'
}

stop_daemon
start_daemon DEGRADED
runtime
inventory
search_hits "$auto"

targets() {
  api "$origin/v1/search-targets" |
    jq -ce --argjson expected "$1" '[.targets[] | .id] | sort | select(. == $expected)'
}
targets '["idx-rehearsal-auto"]'
status=$(curl -sS --variable %EGOTHOR_REHEARSAL_TOKEN \
  --expand-header 'Authorization: Bearer {{EGOTHOR_REHEARSAL_TOKEN}}' \
  -H 'Content-Type: application/json' --data '{"query":"rehearsal","defaultField":"body"}' \
  -o "$work/manual-probe.json" -w '%{http_code}' "$origin/v1/indexes/$manual/search")
test "$status" = 404
printf 'manualSearchHttp=%s\n' "$status"
jq -er '.error.code | select(. == "INDEX_NOT_OPEN")' "$work/manual-probe.json"

api -X POST "$origin/v1/indexes/$manual:open" | jq -er '.status | select(. == "OPENED")'
search_hits "$manual"
inventory
targets '["idx-rehearsal-auto","idx-rehearsal-manual","meta-rehearsal"]'
runtime
```

The standalone run produced this output from the restart and recovery block. Inventory columns show ID, catalog state, `maySearch`, and the unavailability reason. Tabs are aligned here for readability. Each isolated `1` is the returned hit count.

```console
daemonStopExit=143
daemonReadiness=DEGRADED
{"component":"INDEX_RUNTIME","state":"DEGRADED","reason":"RUNTIME_DEGRADED","count":1}
idx-rehearsal-auto    OPEN  true   -
idx-rehearsal-manual  OPEN  false  SEARCH_NOT_AVAILABLE
1
["idx-rehearsal-auto"]
manualSearchHttp=404
INDEX_NOT_OPEN
OPENED
1
idx-rehearsal-auto    OPEN  true   -
idx-rehearsal-manual  OPEN  true   -
["idx-rehearsal-auto","idx-rehearsal-manual","meta-rehearsal"]
{"component":"INDEX_RUNTIME","state":"READY","reason":"OK","count":2}
```

The supported `:open` call can restore a missing runtime handle for a persisted `OPEN` index. It validates the existing published kernel and preserves the indexed document. No new document upload is required.

## Compare a planned restart after closing the manual index

For a planned outage, explicitly close any manually managed index whose intended startup state is `CLOSED`. Keep the auto-start target available for the automatic recovery test. The next restart should return `READY` with the manual index still closed.

```bash
api -X POST "$origin/v1/indexes/$manual:close" | jq -er '.status | select(. == "CLOSED")'
stop_daemon
start_daemon READY
inventory
search_hits "$auto"

api -X POST "$origin/v1/indexes/$manual:open" | jq -er '.status | select(. == "OPENED")'
search_hits "$manual"
api "$origin/v1/security/audit-events?limit=100" |
  jq -ce '{chainValid,chainDiagnostic,manualRuntimeRestored:(.events | any(.reasonCode == "RESTORED_OPEN"))} |
    select(.chainValid and .manualRuntimeRestored)'
stop_daemon
unset EGOTHOR_REHEARSAL_TOKEN EGOTHOR_ZEROECHO_KEYRING_PASSWORD
```

The planned restart produced the following output. The entire rehearsal exited with status `0`.

```console
CLOSED
daemonStopExit=143
daemonReadiness=READY
idx-rehearsal-auto    OPEN    true   -
idx-rehearsal-manual  CLOSED  false  INDEX_NOT_OPEN
1
OPENED
1
{"chainValid":true,"chainDiagnostic":"VALID","manualRuntimeRestored":true}
daemonStopExit=143
```

The JVM can report status `143` after SIGTERM. Verify that the previous process has stopped and the replacement acquired the listener before trusting any health response.

## Interpret discrepancies

| Observation | Operator action |
| --- | --- |
| Listener does not answer | Check process status and startup logs. Verify bind address, port ownership, state ownership and keyring unlock. |
| Expected auto-start target closed or offline | Check the durable auto-start setting, per-owner and global quotas, target diagnostics and audit. Establish why the target was skipped or failed before opening it. |
| Open index returns zero hits for the fixture query | Check the selected index, field and exact query. Reconcile preserved state and the original write outcome before attempting another ingest. |
| Audit chain cannot be verified | Preserve audit data and report the closed verification diagnostic. The search result alone does not establish evidence continuity. |

This exercise covers process restart with intact local state. A [backup and restore rehearsal](../document-store/backup-and-restore.md) exercises a different recovery boundary.
