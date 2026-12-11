#!/usr/bin/env bash
# *****************************************************************************
# BSD 4-Clause License
#
# Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
# LinkedIn: https://www.linkedin.com/in/leo-galambos/
# All rights reserved.
#
# Redistribution and use in source and binary forms, with or without
# modification, are permitted provided that the following conditions are met:
#
# 1. Redistributions of source code must retain the above copyright notice, this
#    list of conditions and the following disclaimer.
#
# 2. Redistributions in binary form must reproduce the above copyright notice,
#    this list of conditions and the following disclaimer in the documentation
#    and/or other materials provided with the distribution.
#
# 3. All advertising materials mentioning features or use of this software must
#    display the following acknowledgement:
#    This product includes software developed by Leo Galambos.
#
# 4. Neither the name of the copyright holder nor the names of contributors may
#    be used to endorse or promote products derived from this software without
#    specific prior written permission.
#
# THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
# AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
# IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
# DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
# FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
# DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
# SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
# CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
# OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
# OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
# *****************************************************************************

# Exercise a stopped-writer copy of disposable Search Server state.
set -euo pipefail
umask 077
launcher=${EGOTHOR_CUSTODY_CHECK_LAUNCHER:-"$PWD/egothor-server/build/install/egothor-server/bin/egothor-server"}
test -x "$launcher"
port=${EGOTHOR_CUSTODY_CHECK_PORT:-18921}
if ! [[ "$port" =~ ^[1-9][0-9]{0,4}$ ]] || ((port < 1024 || port > 65535)); then
  printf 'Choose a loopback port between 1024 and 65535.\n' >&2
  exit 1
fi
if (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; then
  printf 'Loopback port %s already has a listener.\n' "$port" >&2
  exit 1
fi
origin="http://127.0.0.1:$port"
mkdir -p build
work=$(mktemp -d "$PWD/build/key-custody.XXXXXX")
mkdir "$work/log"
config="$work/server.properties"

write_config() {
  local state_root=$1 log_directory=$2
  cat <<EOF_CONFIG
server.root=$state_root
server.bindHost=127.0.0.1
server.port=$port
server.runtimeMode=PRODUCTION
access.mode=REQUIRED
browserSession.secureCookies=true
operationalLogs.enabled=true
operationalLogs.filePattern=$log_directory/runtime-%g.log
operationalLogs.maxFileBytes=1048576
operationalLogs.rotatedFileCount=3
EOF_CONFIG
}
write_config "$work/state" "$work/log" > "$config"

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
  if kill -0 "$daemon_pid" 2>/dev/null; then kill -TERM "$daemon_pid"; fi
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
    kill -0 "$daemon_pid" 2>/dev/null || return 1
    local state
    if state=$(curl -q --noproxy '*' -fs --max-time 1 "$origin/v1/health/ready" |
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
  curl -q --noproxy '*' -fsS --max-time 10 --variable %EGOTHOR_REHEARSAL_TOKEN \
    --expand-header 'Authorization: Bearer {{EGOTHOR_REHEARSAL_TOKEN}}' "$@"
}
post() {
  api -H 'Content-Type: application/json' --data-binary @- "$origin$1"
}

start_daemon READY

index=idx-custody-check
jq -nc --arg id "$index" --arg owner "$owner" \
  '{indexId:$id, displayName:$id, ownerSubjectId:$owner, preset:"STANDARD_PLAIN_TEXT_V1"}' |
  post /v1/indexes | jq -e '.status == "CREATED"' >/dev/null
api -X POST "$origin/v1/indexes/$index:open" | jq -e '.status == "OPENED"' >/dev/null
printf '%s\n' '{"externalId":"sample","documentKey":"sample","fields":[{"name":"body","type":"TEXT","value":"custodyexample"}]}' |
  post "/v1/indexes/$index/documents:put" | jq -e '.acceptedCount == 1' >/dev/null

jq -nc --arg owner "$owner" \
  '{ownerSubjectId:$owner,keyReferenceId:"api-key-custody-check-verifier",providerKind:"ZEROECHO",algorithmId:"AES-256"}' |
  post /v1/security/keys:generate | jq -e '.affectedCount == 1' >/dev/null
issued=$(jq -nc --arg owner "$owner" '{subjectId:$owner,verificationSecretRef:"api-key-custody-check-verifier"}' |
  post /v1/security/api-keys:issue | jq -er 'select(.custody == "DISPLAY_ONCE") | .oneTimeSecret')
test -n "$issued"

assert_issued_bearer() (
  EGOTHOR_REHEARSAL_TOKEN=$issued
  api -X POST "$origin/v1/auth/session" | jq -e --arg owner "$owner" '.subjectId == $owner' >/dev/null
)
assert_issued_bearer
printf 'issuedCredentialBeforeCopy=OK\n'
stop_daemon

mkdir "$work/restore-log"
cp -a "$work/state" "$work/restored-state"
config="$work/restored.properties"
write_config "$work/restored-state" "$work/restore-log" > "$config"
keyring="$work/restored-state/security/bootstrap-zeroecho.keyring"
for evidence in "$keyring" "$keyring.lock" "$keyring.nonce"; do test -f "$evidence"; done
cmp "$work/state/security/bootstrap-zeroecho.keyring" "$keyring"
cmp "$work/state/security/bootstrap-zeroecho.keyring.nonce" "$keyring.nonce"
printf 'copiedKeyringAndSidecars=3\n'

failed=0
(
  EGOTHOR_ZEROECHO_KEYRING_PASSWORD=$(openssl rand -hex 32)
  "$launcher" --config "$config"
) > "$work/wrong-password.out" 2>&1 || failed=$?
test "$failed" -ne 0
grep -qF 'ZeroEcho keyring could not be opened.' "$work/wrong-password.out"
cmp "$work/state/security/bootstrap-zeroecho.keyring" "$keyring"
cmp "$work/state/security/bootstrap-zeroecho.keyring.nonce" "$keyring.nonce"
printf 'wrongPasswordStartupExit=%s\n' "$failed"

start_daemon DEGRADED
assert_issued_bearer
printf 'issuedCredentialAfterRestore=OK\n'
api -X POST "$origin/v1/indexes/$index:open" | jq -er '.status | select(. == "OPENED")'
curl -q --noproxy '*' -fsS --max-time 1 "$origin/v1/health/ready" |
  jq -er '.readiness | select(. == "READY") | "afterIndexOpen=\(.)"'
printf '%s\n' '{"query":"custodyexample","defaultField":"body","offset":0,"limit":10}' |
  post "/v1/indexes/$index/search" | jq -er '.returnedCount | select(. == 1) | "restoredHits=\(.)"'
api "$origin/v1/security/audit-events?limit=1" |
  jq -er 'select(.chainValid) | "restoredAudit=\(.chainDiagnostic)"'
