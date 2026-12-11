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

package org.egothor.kernel.ingest;

import java.util.Objects;

/**
 * Lexical variant producer that emits the source token bytes unchanged as one primary variant.
 *
 * <p>This producer is useful for keyword-like analyzers, tests, and benchmarks. It does not copy
 * token bytes and does not allocate in the hot path.</p>
 */
public enum IdentityVariantProducer implements LexicalVariantProducer {

    /** Singleton instance of the identity producer. */
    INSTANCE;

    /**
     * Emits the supplied token byte slice as a primary variant with full evidence weight.
     *
     * @param workspace reusable workspace; not used by this implementation
     * @param sourceBytes byte array containing the source token
     * @param offset first byte of the token
     * @param length number of bytes in the token
     * @param maxEvidenceWeight maximum configured evidence weight
     * @param sink variant sink
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IndexOutOfBoundsException if the token slice is outside {@code sourceBytes}
     * @throws IllegalArgumentException if {@code length} or {@code maxEvidenceWeight} is not positive
     */
    @Override
    public void produceVariants(
            final IngestWorkspace workspace,
            final byte[] sourceBytes,
            final int offset,
            final int length,
            final int maxEvidenceWeight,
            final LexicalVariantSink sink) {

        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(sourceBytes, "sourceBytes");
        Objects.requireNonNull(sink, "sink");
        if (offset < 0 || length <= 0 || offset > sourceBytes.length - length) {
            throw new IndexOutOfBoundsException("Token slice is outside the source byte array or empty.");
        }
        if (maxEvidenceWeight <= 0) {
            throw new IllegalArgumentException("maxEvidenceWeight must be positive: " + maxEvidenceWeight);
        }
        sink.acceptVariant(
                sourceBytes,
                offset,
                length,
                LexicalVariantKind.PRIMARY.ordinal(),
                maxEvidenceWeight,
                WeightSemantics.EXACT.ordinal());
    }
}
