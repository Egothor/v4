#!/bin/sh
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

# Compile and run the public-API resident lifecycle example from the repository root.
set -eu

if [ "$#" -ne 1 ]; then
    printf 'Usage: sh docs/kernel/examples/run-lifecycle.sh NEW_INDEX_ROOT\n' >&2
    exit 2
fi
if [ ! -f settings.gradle ]; then
    printf 'Run this script from the repository root.\n' >&2
    exit 2
fi

./gradlew --no-daemon -q :kernel-resident:classes
mkdir -p build/docs-samples/classes

kernel_doc_cp=kernel-api/build/classes/java/main
kernel_doc_cp=$kernel_doc_cp:kernel-ingest/build/classes/java/main
kernel_doc_cp=$kernel_doc_cp:kernel-resident/build/classes/java/main
kernel_doc_cp=$kernel_doc_cp:kernel-query-execution/build/classes/java/main
kernel_doc_cp=$kernel_doc_cp:kernel-query-parser/build/classes/java/main

javac -cp "$kernel_doc_cp" -d build/docs-samples/classes \
    docs/kernel/examples/ResidentLifecycleExample.java
java -cp "build/docs-samples/classes:$kernel_doc_cp" \
    org.egothor.docs.kernel.ResidentLifecycleExample "$1"
