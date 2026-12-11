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
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashCompatibilityDescriptor;
import org.egothor.kernel.api.term.TermHashFunction;

/**
 * Deterministic non-cryptographic 128-bit baseline term hash function.
 *
 * <p>This implementation is intended as a compact built-in baseline for tests, prototypes, and
 * repeatable benchmarks. It is not a cryptographic hash and does not provide adversarial collision
 * resistance. High-assurance deployments should use a stronger hash implementation and an explicit
 * collision policy.</p>
 */
public final class Fnv1aTermHashFunction implements TermHashFunction {

    private static final long BASIS = 0xcbf29ce484222325L;
    private static final long PRIME = 0x00000100000001b3L;
    private static final long SEED = 0x9e3779b97f4a7c15L;
    private static final String COMPATIBILITY_FUNCTION_ID = "fnv1a-128";
    private static final int COMPATIBILITY_FUNCTION_VERSION = 0;
    private static final String COMPATIBILITY_CONFIG_FINGERPRINT = "fnv1a-default";

    /** Creates a deterministic baseline term hash function. */
    public Fnv1aTermHashFunction() {
        // No instance state.
    }

    /**
     * Returns the built-in compatibility descriptor for this deterministic unkeyed term hash
     * function.
     *
     * <p>The descriptor is secret-free and stable across JVM runs. It exists only for persistent
     * compatibility checks; this FNV-1a implementation remains non-cryptographic and is not a
     * high-assurance or keyed derivation primitive.</p>
     *
     * @return stable built-in compatibility descriptor for this function
     */
    public static TermHashCompatibilityDescriptor compatibilityDescriptor() {
        return TermHashCompatibilityDescriptor.builtIn(
                COMPATIBILITY_FUNCTION_ID,
                COMPATIBILITY_FUNCTION_VERSION,
                COMPATIBILITY_CONFIG_FINGERPRINT);
    }

    /**
     * Computes a deterministic 128-bit term hash over analyzer identity and normalized term bytes.
     *
     * @param analyzerId full deterministic analyzer identity
     * @param bytes byte array containing normalized term bytes
     * @param offset first byte to hash
     * @param length number of bytes to hash; must be positive
     * @return deterministic 128-bit term hash
     * @throws NullPointerException if {@code analyzerId} or {@code bytes} is {@code null}
     * @throws IndexOutOfBoundsException if the byte slice is outside {@code bytes} or empty
     */
    @Override
    public TermHash hash(final AnalyzerId analyzerId, final byte[] bytes, final int offset, final int length) {
        final long[] destination = new long[2];
        hashInto(analyzerId, bytes, offset, length, destination);
        return new TermHash(destination[0], destination[1]);
    }

    /**
     * Computes a deterministic 128-bit term hash into a caller-owned primitive buffer.
     *
     * @param analyzerId full deterministic analyzer identity
     * @param bytes byte array containing normalized term bytes
     * @param offset first byte to hash
     * @param length number of bytes to hash; must be positive
     * @param destination caller-owned buffer receiving the high and low hash words
     * @throws NullPointerException if {@code analyzerId}, {@code bytes}, or {@code destination} is
     *         {@code null}
     * @throws IndexOutOfBoundsException if the byte slice is outside {@code bytes}, empty, or
     *         {@code destination} has fewer than two slots
     */
    @Override
    public void hashInto(
            final AnalyzerId analyzerId,
            final byte[] bytes,
            final int offset,
            final int length,
            final long[] destination) {
        Objects.requireNonNull(analyzerId, "analyzerId");
        Objects.requireNonNull(bytes, "bytes");
        TermHashFunction.requireTermSlice(bytes, offset, length);
        TermHashFunction.requireHashDestination(destination);
        long high = BASIS;
        high = mixAnalyzerId(high, analyzerId);
        long low = BASIS ^ SEED;
        low = mixAnalyzerId(low, analyzerId);
        final int end = offset + length;
        for (int index = offset; index < end; index++) {
            final long value = bytes[index] & 0xffL;
            final int localIndex = index - offset;
            high ^= value;
            high *= PRIME;
            low ^= Long.rotateLeft(value, localIndex & 63);
            low *= PRIME;
        }
        destination[0] = high;
        destination[1] = low ^ Long.rotateLeft(high, 31);
    }

    private static long mixAnalyzerId(final long seed, final AnalyzerId analyzerId) {
        long result = seed;
        result = mixLongBigEndian(result, analyzerId.highHigh());
        result = mixLongBigEndian(result, analyzerId.highLow());
        result = mixLongBigEndian(result, analyzerId.lowHigh());
        return mixLongBigEndian(result, analyzerId.lowLow());
    }

    private static long mixLongBigEndian(final long seed, final long value) {
        long result = seed;
        for (int shift = Long.SIZE - Byte.SIZE; shift >= 0; shift -= Byte.SIZE) {
            result ^= (value >>> shift) & 0xffL;
            result *= PRIME;
        }
        return result;
    }
}
