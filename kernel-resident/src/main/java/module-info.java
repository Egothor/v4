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
 * Provides resident barrel readers, exact query execution, direct-prefix query
 * execution, trailing wildcard prefix sugar, volatile lifecycle support, and
 * public persistent-open facade support for the Egothor dynamic barrel search
 * kernel.
 *
 * <p>The module adapts immutable resident build artifacts and validated compact
 * persistent barrel files into barrel readers. Volatile kernels publish
 * in-memory manifest generations for alpha lifecycle validation. Persistent
 * kernels open through the internal generation-pointer contract
 * ({@code CURRENT -> manifest -> referenced .gdbb/.gdbld} plus selected
 * manifest-referenced sidecars such as {@code .gdbdk}, {@code .gdblx},
 * {@code .gdbpos}, and {@code .gdbsk*}). Owner-bound auxiliary files such as
 * {@code .gdbkf} candidate filters and {@code .gdbftk} field-term lookup
 * sidecars are optional derived accelerators activated through validated
 * file-backed descriptors when structurally trusted for normal reopen. Explicit
 * internal diagnostics, dump, and fsck commands may perform deeper validation,
 * but those diagnostics are not exported as a public module API. Metadata-bearing
 * persistent kernels support durable add, liveDocs-only {@code deleteByQuery}, and
 * ordered mixed mutation publication in this module slice. Update is delete plus add
 * in one durable generation. M5
 * resident-internal replacement publication can compact or merge already indexed
 * posting evidence and publish a replacement manifest generation without
 * re-reading source documents. Live replacement and merge of reopened
 * persistent positional barrels preserve source positions through the internal
 * G5b3f2 streaming source-reader path. Legacy
 * metadata-less persistent storage may reopen for search where supported, but it
 * is not mutation-eligible unless a future explicit upgrade path is
 * implemented.
 * Publication requires atomic moves and file force by default; directory
 * synchronization is best-effort in the default robust profile unless a stricter
 * internal policy is selected. Explicit persistent cleanup is available as
 * maintenance only and is not part of commit success. Search supports exact
 * roots, direct {@code PrefixQuery} roots, unambiguous {@code abc*}
 * {@code WildcardQuery} roots that translate to prefix query, and G7f exact
 * plus prefix Boolean query-string roots through {@code kernel-query-execution}. G8e1 public
 * query-string execution also supports multi-term phrase and ordered two-term proximity clauses
 * for positional fields by supplying pinned resident positional adapters to the query-execution
 * Boolean engine. General wildcard, regex, automaton, range, unordered/span proximity, and
 * pure-negative query-string roots remain unsupported. mmap
 * storage, aligned storage, storage SPI, global
 * document routing, public persistent lexicon APIs, stored fields, caches, and
 * public dynamization controls are not implemented. Internal persistent local
 * lexicon artifacts exist only as barrel-owned support for resident prefix
 * expansion.</p>
 *
 * <p>In the M2 lifecycle slice, volatile resident add publishes each added
 * document as its own newly sealed resident barrel so ordered mutation-batch
 * semantics and snapshot correctness can be proven without introducing the final
 * placement machinery. This is not the production ingest placement or
 * performance target; resident add batching and append-and-seal placement remain
 * deferred. Minimal resident-internal dynamization exists for posting-evidence
 * compaction and merge, but public dynamization control remains deferred.</p>
 */
module org.egothor.kernel.resident {
    requires java.logging;
    requires transitive org.egothor.kernel.api;
    requires transitive org.egothor.kernel.ingest;
    requires org.egothor.kernel.analysis;
    requires org.egothor.kernel.query.execution;

    exports org.egothor.kernel.resident;
}
