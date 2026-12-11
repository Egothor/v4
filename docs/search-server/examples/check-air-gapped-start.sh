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

# Run inside the disposable JRE container with a verified distribution mounted at /bundle.
set -euo pipefail
umask 077
work=$(mktemp -d)
mkdir "$work/install"
tar -xf /bundle/search-server.tar -C "$work/install"
shopt -s nullglob
launchers=("$work"/install/*/bin/egothor-server)
test "${#launchers[@]}" -eq 1
launcher=${launchers[0]}
test -x "$launcher"

cat > "$work/server.properties" <<EOF_CONFIG
server.root=$work/state
server.bindHost=127.0.0.1
server.port=8080
server.runtimeMode=PRODUCTION
access.mode=REQUIRED
browserSession.secureCookies=true
EOF_CONFIG
EGOTHOR_ZEROECHO_KEYRING_PASSWORD=$(od -An -N32 -tx1 /dev/urandom | tr -d '[:space:]')
export EGOTHOR_ZEROECHO_KEYRING_PASSWORD
suffix=$(od -An -N32 -tx1 /dev/urandom | tr -d '[:space:]')
printf '%s\n' "$suffix" | "$launcher" --config "$work/server.properties" \
  --init --bootstrap-token-stdin > "$work/bootstrap.out"
credential=$(sed -n 's/^apiKeyCredentialId=//p' "$work/bootstrap.out")
test -n "$credential"
token="$credential.$suffix"
unset suffix
printf 'bootstrap=completed\n'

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

request() (
  local path=$1 auth=${2:-} status
  exec 3<>/dev/tcp/127.0.0.1/8080 || return 1
  printf 'GET %s HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n' "$path" >&3 || return 1
  if [[ -n "$auth" ]]; then printf 'Authorization: Bearer %s\r\n' "$auth" >&3 || return 1; fi
  printf '\r\n' >&3 || return 1
  IFS= read -r -t 3 status <&3 || return 1
  [[ "$status" == HTTP/1.1\ 200\ * ]] || return 1
  # Reading through EOF ensures we inspect the complete response, including the body.
  timeout 3 cat <&3
)

start_and_check() {
  local attempt response
  "$launcher" --config "$work/server.properties" --daemon >> "$work/daemon.log" 2>&1 &
  daemon_pid=$!
  for ((attempt=0; attempt<100; attempt++)); do
    kill -0 "$daemon_pid" 2>/dev/null || break
    if response=$(request /v1/health/ready 2>/dev/null) &&
        [[ "$response" == *'"readiness":"READY"'* ]]; then
      printf '%sReadiness=READY\n' "$1"
      return 0
    fi
    sleep 0.2
  done
  printf 'The disposable Search Server did not reach readiness.\n' >&2
  return 1
}
start_and_check initial
first_audit=$(request '/v1/security/audit-events?limit=1' "$token")
[[ "$first_audit" == *'"chainValid":true'* ]]
stop_daemon
start_and_check restart
second_audit=$(request '/v1/security/audit-events?limit=1' "$token")
[[ "$second_audit" == *'"chainValid":true'* ]]
printf 'postRestartAuthenticatedAudit=VALID\n'
stop_daemon
