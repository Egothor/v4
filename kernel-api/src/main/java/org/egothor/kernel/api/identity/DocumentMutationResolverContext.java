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

import java.util.Objects;
import org.egothor.kernel.api.manifest.ManifestSnapshot;

/**
 * Public context supplied to a document mutation resolver.
 *
 * <p>The context carries the manifest snapshot being resolved. Resolver implementations may own
 * additional implementation-private readers or lookup services, but those services must remain
 * outside the stable public API unless deliberately promoted later. The context does not expose a
 * global physical document routing table and does not expose mutable resident state.</p>
 *
 * <p>The context is a resolver input, not a lifecycle handle. It does not close resources, pin a
 * reader snapshot beyond the lifetime already owned by the supplied manifest snapshot, or grant a
 * mutation publication right. Resolver implementations must treat the snapshot as read-only and
 * must not infer stable physical identity from any barrel-local information visible through it.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe when the referenced
 * manifest snapshot is immutable, as required by the manifest API. The record performs no I/O and
 * allocates only the record instance itself.</p>
 *
 * @param manifestSnapshot manifest snapshot observed by the resolver
 */
public record DocumentMutationResolverContext(ManifestSnapshot manifestSnapshot) {

    /**
     * Creates a validated resolver context.
     *
     * @apiNote The constructor does not copy the manifest snapshot. Snapshot immutability and
     *          generation pinning are provided by the manifest API.
     * @throws NullPointerException if {@code manifestSnapshot} is {@code null}
     */
    public DocumentMutationResolverContext {
        manifestSnapshot = Objects.requireNonNull(manifestSnapshot, "manifestSnapshot");
    }
}
