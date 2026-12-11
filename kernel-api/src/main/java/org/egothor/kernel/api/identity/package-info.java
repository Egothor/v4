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
 * Public document identity and document-key mutation resolver contracts.
 *
 * <p>This package defines the B1 API surface for stable external document keys, document-key
 * uniqueness and collision policy, resolver configuration, snapshot-bound physical candidates,
 * immutable resolution results, and resolver diagnostics. A document key is a logical identity
 * input for delete and update planning. It is not a physical document identifier, and no type in
 * this package makes a barrel id or local document id stable across manifest generations.</p>
 *
 * <p>Resolution is deliberately a control-plane operation. A resolver may use implementation-owned
 * barrel-local indexes or explicit exact-keyword query fallback, but the tanker must not own a
 * central {@code globalId -> barrel/localDocId} routing map. Exact-keyword fallback is available
 * only when a caller configures it explicitly; it is not a hidden default and it does not create a
 * persistent document-key format by itself.</p>
 *
 * <p>All immutable values in this package are safe to share between threads. Snapshot-bound
 * candidates remain valid only for the manifest generation recorded on each candidate and must be
 * revalidated immediately before mutation publication. Deleted, stale, missing, duplicate, and
 * collision states are reported as resolver outcomes rather than being silently converted into
 * successful physical locations.</p>
 */
package org.egothor.kernel.api.identity;
