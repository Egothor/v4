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
 * Resident barrel read path, exact-query execution, direct-prefix execution,
 * trailing wildcard prefix sugar, volatile lifecycle support, and public
 * persistent-open facade support.
 *
 * <p>The package contains runtime adapters for immutable resident barrels produced
 * by the ingestion module or reopened from validated compact persistent barrel
 * files. Exact lookup is resolved through numeric structural field-term keys and
 * does not require a global term lexicon or a barrel-local term enumerator.
 * Resident search supports exact term roots, direct prefix roots, and only the
 * unambiguous {@code abc*} wildcard form that translates to direct prefix
 * execution. Resident delete and update selectors still support exact term roots
 * only; non-exact mutation selectors are rejected by the resident facade. The
 * volatile resident tanker implementation publishes immutable in-memory manifest
 * generations, applies delete through query fan-out, and represents update as
 * delete plus add without mutating posting payloads. Persistent open validates
 * {@code CURRENT}, manifest, barrel, and liveDocs files, then eagerly loads the
 * active resident state into heap memory.</p>
 *
 * <p>Persistent resident kernels validate explicit compatibility metadata for
 * metadata-bearing manifests and support durable add, liveDocs-only
 * {@code deleteByQuery}, ordered mixed mutation publication, and resident-internal
 * replacement publication. Update is delete plus add in one durable generation.
 * Successful persistent mutation and replacement calls publish and reopen-validate
 * a new generation before returning. Legacy metadata-less persistent storage may
 * reopen for search where supported, but it is not mutation-eligible unless a
 * future explicit upgrade path is implemented. Cleanup, mmap storage, aligned
 * storage, storage SPI, global routing, persistent lexicons, stored fields, and
 * caches remain out of scope.</p>
 *
 * <p>Resident add still intentionally publishes every added document as a
 * separate newly sealed resident barrel in this alpha vertical slice. This
 * in-memory lifecycle simplification preserves ordered mutation-batch semantics
 * and reader snapshot correctness while delete, update, persistence, and
 * replacement behavior are validated. M5 adds resident-internal posting-evidence
 * compaction, bounded merge, zero-live retirement, and minimal deterministic
 * candidate selection. Those operations are available to the resident
 * implementation, but there is no public dynamization control API in alpha.</p>
 *
 * <p>{@link org.egothor.kernel.resident.ResidentTankerKernel#diagnostics()}
 * returns immutable on-demand alpha diagnostics for manifest state, active
 * barrels, exact and prefix-oriented query behavior, compact layout utilization,
 * storage policy, checksum policy, atomic posting boundaries, and
 * replacement/dynamization status. Diagnostics are control-plane snapshots and
 * do not participate in the posting or query hot path. They do not expose a
 * public prefix or wildcard expansion diagnostics shape.</p>
 */
package org.egothor.kernel.resident;
