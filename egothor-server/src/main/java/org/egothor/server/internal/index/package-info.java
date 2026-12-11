/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

/**
 * Internal T10 index lifecycle and index-local configuration substrate.
 *
 * <p>The package owns product-layer index configuration under
 * {@code <serverRoot>/indexes/<indexId>/index-config.json}. It separates the product catalog and
 * index-local configuration from kernel persistent storage: T10 validates product descriptors,
 * materialized T9 pipeline snapshots, security metadata, retention/capability choices, and public
 * resident-kernel feature availability before creating an empty resident persistent index through
 * public kernel APIs.</p>
 *
 * <p>T10 does not implement document ingest, search, delete-by-query execution, HTTP endpoints,
 * OpenAPI, ServiceLoader discovery, runtime plugin discovery, protected term hashing, or kernel
 * internal access. Keyed/protected term derivation remains fail-closed or explicit offline metadata
 * until approved public kernel support exists.</p>
 *
 * <p>The local store uses deterministic JSON, checksums, same-directory atomic replacement, and a
 * per-index local lock. The lock is a single-host file coordination boundary only; it is not a
 * distributed or cluster lock.</p>
 */
package org.egothor.server.internal.index;
