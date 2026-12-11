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

package org.egothor.kernel.api.query;

import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;

/**
 * Scored public hit materialized after global top-N selection.
 *
 * <p>The {@code barrelId} and {@code localDocId} components are physical, barrel-local identifiers
 * scoped to the manifest snapshot that produced the result. They are useful for kernel diagnostics
 * and low-level result materialization, but they are not stable public document identities and must
 * not be stored as durable routing handles. A later replacement, compaction, or merge may assign a
 * different local document id to the same logical document. The optional {@code globalId} component
 * is logical identity evidence when available; a value of {@code -1} means that the barrel did not
 * expose a global-id mapping for this hit.</p>
 *
 * <p>The {@code documentKey} and {@code metadata} components are independently optional public
 * materialization payloads. For a valid current-format searchable document, at least one of them is
 * present. Metadata is opaque user data and is not an identity, lookup key, routing key, mutation
 * resolver input, candidate-pruning input, sorting input, or scoring input. Implementations must
 * materialize these values only after internal snapshot-local physical hits have passed global
 * top-N selection.</p>
 *
 * <p>Instances are immutable and thread-safe. {@link DocumentKey} and {@link DocumentMetadata} are
 * immutable value objects and do not expose mutable internal byte arrays.</p>
 *
 * @param barrelId source barrel identifier
 * @param localDocId local document identifier within the source barrel
 * @param globalId optional logical global identifier, or {@code -1} when unavailable
 * @param score final ranking score produced by the selected scoring model; {@code NaN} is not a
 *        valid public score, while finite values and infinities retain the selected scorer's
 *        {@code double} result
 * @param documentKey optional document key, or {@code null} when absent
 * @param metadata optional result metadata, or {@code null} when absent
 */
public record SearchHit(
        long barrelId,
        int localDocId,
        long globalId,
        double score,
        DocumentKey documentKey,
        DocumentMetadata metadata) {

    /**
     * Creates a validated immutable search hit.
     *
     * @throws IllegalArgumentException if {@code barrelId} or {@code localDocId} is negative,
     *         {@code globalId} is less than {@code -1}, or {@code score} is {@code NaN}
     */
    public SearchHit {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (localDocId < 0) {
            throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
        }
        if (globalId < -1L) {
            throw new IllegalArgumentException("globalId must be -1 or non-negative: " + globalId);
        }
        if (Double.isNaN(score)) {
            throw new IllegalArgumentException("score must not be NaN.");
        }
        if (documentKey == null && metadata == null) {
            throw new IllegalArgumentException("Search hit must carry a document key, document metadata, or both.");
        }
    }

    /**
     * Returns whether a document key is present.
     *
     * @return {@code true} when {@link #documentKey()} is non-{@code null}
     */
    public boolean hasDocumentKey() {
        return this.documentKey != null;
    }

    /**
     * Returns whether result metadata is present.
     *
     * @return {@code true} when {@link #metadata()} is non-{@code null}
     */
    public boolean hasMetadata() {
        return this.metadata != null;
    }
}
