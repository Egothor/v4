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

package org.egothor.kernel.api.term;

import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Computes deterministic term identities from analyzer identity and normalized term bytes.
 *
 * <p>Implementations must be deterministic across JVM processes, operating systems, and CPU
 * architectures for the same algorithm version. The API accepts byte-array slices so callers can
 * avoid creating temporary arrays while tokenizing or normalizing input.</p>
 *
 * <p>The hash preimage is the canonical 32-byte {@link AnalyzerId} encoding, in documented
 * big-endian word order, followed by exactly the normalized term byte slice
 * {@code normalizedTermBytes[offset, offset + length)}. Implementations must not hash bytes outside
 * that slice, retain the caller-owned byte array, or mutate the caller-owned byte array.</p>
 *
 * <p><strong>Thread safety:</strong> implementations should be immutable and thread-safe unless
 * they explicitly document a different contract.
 */
public interface TermHashFunction {

    /**
     * Computes a 128-bit term hash from analyzer identity and normalized term bytes.
     *
     * @implSpec Implementations must hash the canonical 32-byte analyzer id encoding followed by
     *           exactly the supplied normalized term byte slice. They must not retain
     *           {@code normalizedTermBytes}, mutate it, materialize a {@link String}, or traverse
     *           analyzer descriptors during the term hash operation.
     *
     * @param analyzerId full deterministic analyzer identity
     * @param normalizedTermBytes byte array containing normalized term bytes
     * @param offset first byte offset in {@code normalizedTermBytes}
     * @param length number of bytes to hash
     * @return deterministic 128-bit term hash
     * @throws NullPointerException if {@code analyzerId} or {@code normalizedTermBytes} is
     *         {@code null}
     * @throws IndexOutOfBoundsException if the slice is outside the supplied array or empty
     */
    TermHash hash(AnalyzerId analyzerId, byte[] normalizedTermBytes, int offset, int length);

    /**
     * Computes a 128-bit term hash into a caller-owned two-slot primitive buffer.
     *
     * <p>Production implementations used in ingestion, analyzer, prefix, or query hot paths must
     * implement this method without allocating one Java object per term. The interface does not
     * provide a copying fallback because allocation-free term hashing is part of the public
     * hot-path contract.</p>
     *
     * @implSpec Implementations must hash the canonical 32-byte analyzer id encoding followed by
     *           exactly the supplied normalized term byte slice. They must not retain
     *           {@code normalizedTermBytes}, mutate it, materialize a {@link String}, traverse
     *           analyzer descriptors, or allocate one Java object per term during steady-state
     *           processing.
     *
     * @param analyzerId full deterministic analyzer identity
     * @param normalizedTermBytes byte array containing normalized term bytes
     * @param offset first byte offset in {@code normalizedTermBytes}
     * @param length number of bytes to hash
     * @param destination caller-owned buffer receiving the high 64 bits at index {@code 0} and the
     *        low 64 bits at index {@code 1}
     * @throws NullPointerException if {@code analyzerId}, {@code normalizedTermBytes}, or
     *         {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if the term slice is outside the supplied byte array or
     *         empty, or if {@code destination} has fewer than two slots
     */
    void hashInto(
            AnalyzerId analyzerId,
            byte[] normalizedTermBytes,
            int offset,
            int length,
            long[] destination);

    /**
     * Validates the caller-owned destination buffer used by primitive hash methods.
     *
     * @param destination destination buffer
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if {@code destination} has fewer than two slots
     */
    static void requireHashDestination(final long[] destination) {
        Objects.requireNonNull(destination, "destination");
        if (destination.length < 2) {
            throw new IndexOutOfBoundsException("destination must contain at least two long slots.");
        }
    }

    /**
     * Validates the normalized term byte slice used by term hashing.
     *
     * @param normalizedTermBytes byte array containing normalized term bytes
     * @param offset first byte offset
     * @param length number of bytes to hash
     * @throws NullPointerException if {@code normalizedTermBytes} is {@code null}
     * @throws IndexOutOfBoundsException if the byte slice is outside the supplied array or empty
     */
    static void requireTermSlice(
            final byte[] normalizedTermBytes,
            final int offset,
            final int length) {
        Objects.requireNonNull(normalizedTermBytes, "normalizedTermBytes");
        if (offset < 0 || length <= 0 || offset > normalizedTermBytes.length - length) {
            throw new IndexOutOfBoundsException("Term byte slice is outside the supplied byte array or empty.");
        }
    }
}
