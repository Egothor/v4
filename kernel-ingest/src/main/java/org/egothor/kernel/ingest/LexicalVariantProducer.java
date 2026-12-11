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

/**
 * Produces normalized lexical variants for one accepted projected token.
 *
 * <p>The producer is a hot-path component. Implementations should write temporary bytes to the
 * supplied {@link IngestWorkspace} and emit variants through the supplied {@link LexicalVariantSink}
 * without constructing per-token candidate objects, collections, or strings.</p>
 */
public interface LexicalVariantProducer {

    /**
     * Produces one or more lexical variants for a token byte slice.
     *
     * @param workspace reusable workspace owned by the current compiler
     * @param sourceBytes byte array containing the source token bytes
     * @param offset first byte of the source token
     * @param length number of bytes in the source token
     * @param maxEvidenceWeight maximum configured evidence weight for the active profile
     * @param sink receiver for produced variants
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IndexOutOfBoundsException if the source slice is outside {@code sourceBytes}
     * @throws IllegalArgumentException if the source slice is empty or a produced value is invalid
     */
    void produceVariants(
            IngestWorkspace workspace,
            byte[] sourceBytes,
            int offset,
            int length,
            int maxEvidenceWeight,
            LexicalVariantSink sink);
}
