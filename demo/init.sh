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

# Purpose: build and start the local backend and frontend gateway through Podman Compose.
# Usage: EGOTHOR_ZEROECHO_KEYRING_PASSWORD=... EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX=... demo/init.sh
# Inputs: demo/config.json, demo/compose.yaml, and two operator-owned environment secrets.
# Outputs: running containers and named state/log volumes; exit 0 on success, nonzero on failure.
set -euo pipefail

repository_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repository_root"

: "${EGOTHOR_ZEROECHO_KEYRING_PASSWORD:?Set a private keyring password before starting.}"
: "${EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX:?Set a fresh private bootstrap token suffix before first start.}"
command -v podman-compose >/dev/null
command -v node >/dev/null

export EGOTHOR_DEMO_PORT
export EGOTHOR_DEMO_PROJECT
EGOTHOR_DEMO_PORT="$(node -p "require('./demo/config.json').deployment.port")"
EGOTHOR_DEMO_PROJECT="$(node -p "require('./demo/config.json').deployment.projectName")"
node --input-type=module -e "import {loadConfig} from './demo/lib.mjs'; loadConfig();"

podman-compose -f demo/compose.yaml up --build -d
node demo/capture-bootstrap.mjs
printf 'Demo started at http://127.0.0.1:%s/\n' "$EGOTHOR_DEMO_PORT"
printf 'Next: run node demo/configure.mjs with the same bootstrap suffix and keyring password.\n'
