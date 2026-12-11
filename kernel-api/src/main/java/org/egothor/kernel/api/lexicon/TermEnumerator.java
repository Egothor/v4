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

package org.egothor.kernel.api.lexicon;

import org.egothor.kernel.api.term.FieldTermKey;

/**
 * Low-allocation cursor over terms enumerated from a barrel-local lexicon.
 *
 * <p>The enumerator is not required to be thread-safe. Implementations should avoid allocating a
 * new object per term and may reuse internal buffers between calls.
 */
public interface TermEnumerator extends AutoCloseable {

    /**
     * Advances to the next matching term.
     *
     * @return {@code true} if a term is available after the call
     */
    boolean next();

    /**
     * Returns the structural field-term key for the current term.
     *
     * @return current field-term key
     * @throws IllegalStateException if the enumerator is not positioned on a term
     */
    FieldTermKey fieldTermKey();

    /**
     * Copies the normalized term bytes for the current term into the supplied buffer.
     *
     * @param destination destination byte buffer
     * @param offset starting offset in the destination buffer
     * @return number of bytes copied
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IllegalArgumentException if {@code offset} is outside the destination buffer
     * @throws IllegalStateException if the enumerator is not positioned on a term
     */
    int copyNormalizedTerm(byte[] destination, int offset);

    /**
     * Releases resources owned by the enumerator.
     */
    @Override
    void close();
}
