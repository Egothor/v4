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

package org.egothor.kernel.api.identity;

/**
 * Control-plane contract for resolving document-key mutations against a manifest snapshot.
 *
 * <p>A resolver returns a {@link DocumentMutationResolution} containing snapshot-bound physical
 * candidates and diagnostics. It must not mutate manifests, barrels, liveDocs, postings, persistent
 * files, or cleanup state. The returned candidates are not stable public document identifiers and
 * must be revalidated before publication. Implementations must also avoid registry lookup,
 * reflection, or allocation-heavy plugin dispatch inside posting and scoring hot loops.</p>
 *
 * <p>The resolver contract is intentionally weaker than a routing contract. A successful result
 * identifies candidate barrel-local locations observed in one manifest generation; it does not
 * reserve those locations, pin future generations, or make the physical identity durable across
 * barrel rebuild, merge, split, replacement, cleanup, or reopen. Missing keys, deleted candidates,
 * stale candidates, duplicate live candidates, and collision failures must be represented by the
 * returned {@linkplain DocumentMutationResolution#status() status} and diagnostics rather than by
 * synthetic candidates.</p>
 *
 * <p><strong>Thread safety:</strong> implementations must document whether resolver instances are
 * immutable and thread-safe. A production resolver should be safe to share across concurrent
 * readers when its implementation-private lookup services are snapshot-safe. Implementations that
 * own closeable lookup resources must document that lifecycle on the implementation type; this
 * interface does not transfer resource ownership to callers.</p>
 */
public interface DocumentMutationResolver {

    /**
     * Resolves a document key for the supplied manifest snapshot.
     *
     * <p>The returned result is a snapshot artifact. Callers that publish a delete or update must
     * validate the candidate generation, active barrel membership, live-document state, and key
     * verification state again against the generation they are about to publish from. A resolver
     * may return no candidates for a missing key, deleted candidates for diagnostics, or a bounded
     * rejection when the configured candidate limit would be exceeded.</p>
     *
     * @implSpec Implementations must not update liveDocs, publish manifests, create persistent
     *           files, install caches with hidden lifecycle, or depend on a tanker-level global
     *           physical routing map. Any exact-keyword fallback must be enabled by the resolver
     *           profile and reported in diagnostics.
     * @param context manifest snapshot and public resolver context; the resolver must treat it as
     *        read-only
     * @param key canonical logical document key to resolve
     * @return immutable resolution result describing status, snapshot-bound candidates, and
     *         diagnostics
     * @throws NullPointerException if {@code context} or {@code key} is {@code null}
     */
    DocumentMutationResolution resolve(DocumentMutationResolverContext context, DocumentKey key);
}
