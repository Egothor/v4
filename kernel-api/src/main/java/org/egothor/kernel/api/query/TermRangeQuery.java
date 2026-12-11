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

import java.util.Arrays;
import java.util.Objects;

/**
 * Term range query over analyzer-normalized term bytes for one field.
 *
 * @param fieldId non-negative numeric field id
 * @param lowerInclusive lower inclusive normalized bound
 * @param upperExclusive upper exclusive normalized bound
 */
public record TermRangeQuery(int fieldId, byte[] lowerInclusive, byte[] upperExclusive) implements Query {

    /**
     * Creates a validated term range query.
     */
    public TermRangeQuery {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(lowerInclusive, "lowerInclusive");
        Objects.requireNonNull(upperExclusive, "upperExclusive");
        lowerInclusive = Arrays.copyOf(lowerInclusive, lowerInclusive.length);
        upperExclusive = Arrays.copyOf(upperExclusive, upperExclusive.length);
    }

    /**
     * Returns a defensive copy of the lower bound.
     *
     * @return lower bound bytes owned by the caller
     */
    @Override
    public byte[] lowerInclusive() {
        return Arrays.copyOf(lowerInclusive, lowerInclusive.length);
    }

    /**
     * Returns a defensive copy of the upper bound.
     *
     * @return upper bound bytes owned by the caller
     */
    @Override
    public byte[] upperExclusive() {
        return Arrays.copyOf(upperExclusive, upperExclusive.length);
    }
}
