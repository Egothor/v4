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

# Run from the repository root with the installed Search Server distribution.
set -euo pipefail
umask 077

launcher=${EGOTHOR_LOG_CHECK_LAUNCHER:-"$PWD/egothor-server/build/install/egothor-server/bin/egothor-server"}
port=${EGOTHOR_LOG_CHECK_PORT:-18891}
if ! [[ "$port" =~ ^[1-9][0-9]{0,4}$ ]] || ((port < 1024 || port > 65535)); then
  printf 'Choose a loopback port between 1024 and 65535.\n' >&2
  exit 1
fi
if (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; then
  printf 'Loopback port %s already has a listener.\n' "$port" >&2
  exit 1
fi
origin="http://127.0.0.1:$port"
test -x "$launcher"
mkdir -p build
work=$(mktemp -d "$PWD/build/log-separation.XXXXXX")
mkdir "$work/log"
config="$work/server.properties"
write_config() {
  local log_directory=$1
  cat <<EOF_CONFIG
server.root=$work/state
server.bindHost=127.0.0.1
server.port=$port
server.runtimeMode=PRODUCTION
access.mode=REQUIRED
browserSession.secureCookies=true
operationalLogs.enabled=true
operationalLogs.filePattern=$log_directory/runtime-%g.log
operationalLogs.maxFileBytes=4096
operationalLogs.rotatedFileCount=2
operationalLogs.append=false
EOF_CONFIG
}
write_config "$work/log" > "$config"

EGOTHOR_ZEROECHO_KEYRING_PASSWORD=$(openssl rand -hex 32)
export EGOTHOR_ZEROECHO_KEYRING_PASSWORD
suffix=$(openssl rand -hex 32)
printf '%s\n' "$suffix" | "$launcher" --config "$config" \
  --init --bootstrap-token-stdin > "$work/bootstrap.out"
credential=$(sed -n 's/^apiKeyCredentialId=//p' "$work/bootstrap.out")
test -n "$credential"
EGOTHOR_LOG_CHECK_TOKEN="$credential.$suffix"
export EGOTHOR_LOG_CHECK_TOKEN
unset suffix

# Use a regular file as the prospective log directory in a separate configuration.
touch "$work/log-parent-file"
write_config "$work/log-parent-file" > "$work/bad-log.properties"
failed=0
"$launcher" --config "$work/bad-log.properties" > "$work/invalid-start.out" 2>&1 || failed=$?
test "$failed" -ne 0
grep -qF 'Failed to initialize bounded operational log rotation.' "$work/invalid-start.out"
printf 'unusableLogDirectoryExit=%s\n' "$failed"

daemon_pid=
stop_daemon() {
  if [[ -z "$daemon_pid" ]]; then return 0; fi
  local result=0
  if kill -0 "$daemon_pid" 2>/dev/null; then kill -TERM "$daemon_pid"; fi
  wait "$daemon_pid" || result=$?
  daemon_pid=
  [[ "$result" == 0 || "$result" == 143 ]]
}
trap stop_daemon EXIT

start_daemon() {
  "$launcher" --config "$config" --daemon >> "$work/daemon.out" 2>&1 &
  daemon_pid=$!
  for ((attempt=0; attempt<100; attempt++)); do
    kill -0 "$daemon_pid" 2>/dev/null || break
    if curl -q --noproxy '*' -fs --max-time 1 "$origin/v1/health/ready" |
      jq -e '.readiness == "READY"' >/dev/null; then
      return 0
    fi
    sleep 0.2
  done
  printf 'Server did not become ready. Inspect the protected fixture directory.\n' >&2
  return 1
}
read_audit() {
  curl -q --noproxy '*' -fsS --max-time 10 --variable %EGOTHOR_LOG_CHECK_TOKEN \
    --expand-header 'Authorization: Bearer {{EGOTHOR_LOG_CHECK_TOKEN}}' \
    "$origin/v1/security/audit-events?limit=1"
}

start_daemon
read_audit > "$work/audit-first.json"
stop_daemon
test -s "$work/log/runtime-0.log"
cp "$work/log/runtime-0.log" "$work/log-first.snapshot"
audit_segment="$work/state/audit/segments/audit-000001.jsonl"
test -s "$audit_segment"
cp "$audit_segment" "$work/audit-first.snapshot"
audit_prefix_bytes=$(wc -c < "$work/audit-first.snapshot")

start_daemon
read_audit > "$work/audit-second.json"
stop_daemon
cmp "$work/log-first.snapshot" "$work/log/runtime-1.log"
test -s "$work/log/runtime-0.log"
test -f "$work/state/audit/chain-state.json"
cmp "$work/audit-first.snapshot" <(head -c "$audit_prefix_bytes" "$audit_segment")
jq -es '.[0].chainValid and .[1].chainValid
  and (.[1].totalEventCount > .[0].totalEventCount)' \
  "$work/audit-first.json" "$work/audit-second.json" >/dev/null
printf 'rotation=previous active log preserved as runtime-1.log\n'
printf 'auditPrefix=preserved\n'
jq -cs 'map({chainDiagnostic, totalEventCount})' \
  "$work/audit-first.json" "$work/audit-second.json"
