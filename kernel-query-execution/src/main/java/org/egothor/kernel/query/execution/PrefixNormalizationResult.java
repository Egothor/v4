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

package org.egothor.kernel.query.execution;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Immutable result of normalizing one query-string prefix atom.
 *
 * <p>A successful result owns a defensive copy of one canonical normalized prefix byte sequence
 * and carries the target index analyzer identity under which the prefix must later be expanded.
 * Failure results carry the same target analyzer identity and no bytes. The object is created
 * outside posting traversal and is not part of the per-document scoring loop.</p>
 *
 * @param status terminal normalization status
 * @param analyzerId target field index analyzer identity for the prefix term space
 * @param canonicalPrefixBytes owned canonical normalized prefix bytes, or an empty array for
 *        failure
 */
public record PrefixNormalizationResult(
        PrefixNormalizationStatus status,
        AnalyzerId analyzerId,
        byte[] canonicalPrefixBytes) {

    /**
     * Creates a validated immutable prefix normalization result.
     *
     * @throws NullPointerException if {@code status}, {@code analyzerId}, or
     *         {@code canonicalPrefixBytes} is {@code null}
     * @throws IllegalArgumentException if bytes are inconsistent with {@code status}
     */
    public PrefixNormalizationResult {
        status = Objects.requireNonNull(status, "status");
        analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        canonicalPrefixBytes = Objects.requireNonNull(canonicalPrefixBytes, "canonicalPrefixBytes");
        if (status == PrefixNormalizationStatus.SUCCESS && canonicalPrefixBytes.length == 0) {
            throw new IllegalArgumentException("Successful prefix normalization requires non-empty canonical bytes.");
        }
        if (status != PrefixNormalizationStatus.SUCCESS && canonicalPrefixBytes.length != 0) {
            throw new IllegalArgumentException("Failed prefix normalization must not carry canonical bytes.");
        }
        canonicalPrefixBytes = Arrays.copyOf(canonicalPrefixBytes, canonicalPrefixBytes.length);
    }

    /**
     * Creates a successful prefix normalization result.
     *
     * @param analyzerId target field index analyzer identity for the prefix term space
     * @param canonicalPrefixBytes canonical normalized prefix bytes; must be non-empty
     * @return immutable success result
     * @throws NullPointerException if an argument is {@code null}
     */
    public static PrefixNormalizationResult success(
            final AnalyzerId analyzerId,
            final byte[] canonicalPrefixBytes) {
        return new PrefixNormalizationResult(PrefixNormalizationStatus.SUCCESS, analyzerId, canonicalPrefixBytes);
    }

    /**
     * Creates a fail-closed prefix normalization result with no canonical bytes.
     *
     * @param status failure status
     * @param analyzerId target field index analyzer identity for the prefix term space
     * @return immutable failure result
     * @throws NullPointerException if {@code analyzerId} is {@code null}
     * @throws IllegalArgumentException if {@code status} is {@link PrefixNormalizationStatus#SUCCESS}
     */
    public static PrefixNormalizationResult failure(
            final PrefixNormalizationStatus status,
            final AnalyzerId analyzerId) {
        if (status == PrefixNormalizationStatus.SUCCESS) {
            throw new IllegalArgumentException("Use success(AnalyzerId, byte[]) for successful normalization.");
        }
        return new PrefixNormalizationResult(status, analyzerId, new byte[0]);
    }

    /**
     * Returns a defensive copy of the canonical normalized prefix bytes.
     *
     * @return canonical prefix bytes, or an empty array for failure
     */
    @Override
    public byte[] canonicalPrefixBytes() {
        return Arrays.copyOf(this.canonicalPrefixBytes, this.canonicalPrefixBytes.length);
    }
}
