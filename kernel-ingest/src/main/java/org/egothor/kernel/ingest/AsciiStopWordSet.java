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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/**
 * Immutable ASCII-oriented stop-word set with allocation-free membership checks.
 *
 * <p>The set stores lower-cased UTF-8 byte arrays for the configured words and compares incoming
 * token slices directly against those arrays. The hot-path {@link #accept(byte[], int, int)} method
 * does not create temporary strings, wrapper objects, iterators, or collections.</p>
 *
 * <p>This implementation is suitable for small stop-word lists used by prototype analyzers and
 * benchmarks. Very large stop-word sets should use a specialized primitive hash table or trie-based
 * admission policy.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe after construction.</p>
 */
public final class AsciiStopWordSet implements TokenAdmissionPolicy {

    private final byte[][] words;

    /**
     * Creates a stop-word set from UTF-8 strings.
     *
     * @param stopWords non-empty list of stop words
     * @throws NullPointerException if {@code stopWords} or any element is {@code null}
     * @throws IllegalArgumentException if the list is empty or contains a blank word
     */
    public AsciiStopWordSet(final List<String> stopWords) {
        Objects.requireNonNull(stopWords, "stopWords");
        if (stopWords.isEmpty()) {
            throw new IllegalArgumentException("stopWords must not be empty.");
        }

        this.words = new byte[stopWords.size()][];
        for (int index = 0; index < stopWords.size(); index++) {
            final String word = Objects.requireNonNull(stopWords.get(index), "stopWords[" + index + "]");
            if (word.isBlank()) {
                throw new IllegalArgumentException("stopWords must not contain blank values.");
            }
            final byte[] bytes = word.getBytes(StandardCharsets.UTF_8);
            for (int byteIndex = 0; byteIndex < bytes.length; byteIndex++) {
                bytes[byteIndex] = lower(bytes[byteIndex]);
            }
            this.words[index] = bytes;
        }
    }

    /**
     * Returns whether the supplied token slice should be indexed.
     *
     * @param sourceBytes byte array containing the token slice
     * @param offset first byte of the token slice
     * @param length number of bytes in the token slice
     * @return {@code false} when the lower-cased slice is equal to a configured stop word;
     *         {@code true} otherwise
     * @throws NullPointerException if {@code sourceBytes} is {@code null}
     * @throws IndexOutOfBoundsException if the slice is outside {@code sourceBytes}
     */
    @Override
    public boolean accept(final byte[] sourceBytes, final int offset, final int length) {
        Objects.requireNonNull(sourceBytes, "sourceBytes");
        if (offset < 0 || length < 0 || offset > sourceBytes.length - length) {
            throw new IndexOutOfBoundsException("Token slice is outside the source byte array.");
        }
        for (byte[] word : this.words) {
            if (equalsLower(word, sourceBytes, offset, length)) {
                return false;
            }
        }
        return true;
    }

    private static boolean equalsLower(
            final byte[] word,
            final byte[] source,
            final int offset,
            final int length) {

        if (word.length != length) {
            return false;
        }
        for (int index = 0; index < length; index++) {
            if (word[index] != lower(source[offset + index])) {
                return false;
            }
        }
        return true;
    }

    private static byte lower(final byte value) {
        if (value >= 'A' && value <= 'Z') {
            return (byte) (value + ('a' - 'A'));
        }
        return value;
    }
}
