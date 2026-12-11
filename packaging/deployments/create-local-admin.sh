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

set -euo pipefail

if [ "$#" -gt 1 ]; then
  printf 'usage: %s [username]\n' "$0" >&2
  exit 2
fi

username="${1:-admin}"
compose_file="packaging/deployments/egothor-v4.compose.yaml"

if [ ! -f "$compose_file" ]; then
  printf 'Run this helper from the repository root.\n' >&2
  exit 2
fi

if [ -t 0 ]; then
  printf 'Enter the local administrator password on stdin, for example:\n' >&2
  printf "  printf 'change-this-password\\n' | %s %s\n" "$0" "$username" >&2
  exit 2
fi

podman-compose -f "$compose_file" --profile frontend-backend exec -T egothor-backend \
  /opt/egothor/bin/egothor-server \
    --config /etc/egothor/server.properties \
    --create-local-admin \
    --local-admin-username "$username" \
    --local-admin-password-stdin

printf 'Restarting egothor-backend and egothor-gateway so the running deployment loads the new local-admin key reference...\n' >&2
podman-compose -f "$compose_file" --profile frontend-backend restart egothor-backend egothor-gateway
