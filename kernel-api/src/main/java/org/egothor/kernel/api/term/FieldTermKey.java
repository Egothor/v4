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

/**
 * Numeric posting dictionary key composed from a schema field identifier and deterministic term
 * hash.
 *
 * <p>The key is structural. It must not be constructed by concatenating textual field names and
 * terms. Exact query execution can compute this key from analyzer-normalized term bytes and use it
 * directly for barrel-local numeric dictionary lookup.
 *
 * <p>Instances are immutable and thread-safe.
 *
 * @param fieldId numeric schema field identifier
 * @param termHashHigh high 64 bits of a deterministic 128-bit term hash
 * @param termHashLow low 64 bits of a deterministic 128-bit term hash
 */
public record FieldTermKey(int fieldId, long termHashHigh, long termHashLow) {

    /**
     * Creates a validated field-term key.
     */
    public FieldTermKey {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
    }

    /**
     * Creates a field-term key from a validated field id and term hash value.
     *
     * @param fieldId numeric schema field identifier
     * @param termHash deterministic 128-bit term hash
     * @return structural field-term key
     * @throws NullPointerException if {@code termHash} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public static FieldTermKey of(final int fieldId, final TermHash termHash) {
        Objects.requireNonNull(termHash, "termHash");
        return new FieldTermKey(fieldId, termHash.high(), termHash.low());
    }

    /**
     * Returns the term hash component as a value object.
     *
     * @return deterministic 128-bit term hash
     */
    public TermHash termHash() {
        return new TermHash(termHashHigh, termHashLow);
    }
}
