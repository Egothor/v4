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

/**
 * Immutable result of normalizing one exact query-string atom.
 *
 * <p>A successful result owns a defensive copy of one canonical normalized term byte sequence.
 * Failure results carry no bytes. The object is created outside posting traversal and is not part
 * of the per-document scoring loop.</p>
 *
 * @param status terminal normalization status
 * @param canonicalTermBytes owned canonical normalized term bytes, or an empty array for failure
 */
public record ExactTermNormalizationResult(
        ExactTermNormalizationStatus status,
        byte[] canonicalTermBytes) {

    /**
     * Creates a validated immutable normalization result.
     *
     * @throws NullPointerException if {@code status} or {@code canonicalTermBytes} is {@code null}
     * @throws IllegalArgumentException if bytes are inconsistent with {@code status}
     */
    public ExactTermNormalizationResult {
        status = Objects.requireNonNull(status, "status");
        canonicalTermBytes = Objects.requireNonNull(canonicalTermBytes, "canonicalTermBytes");
        if (status == ExactTermNormalizationStatus.SUCCESS && canonicalTermBytes.length == 0) {
            throw new IllegalArgumentException("Successful normalization requires non-empty canonical bytes.");
        }
        if (status != ExactTermNormalizationStatus.SUCCESS && canonicalTermBytes.length != 0) {
            throw new IllegalArgumentException("Failed normalization must not carry canonical bytes.");
        }
        canonicalTermBytes = Arrays.copyOf(canonicalTermBytes, canonicalTermBytes.length);
    }

    /**
     * Creates a successful normalization result.
     *
     * @param canonicalTermBytes canonical normalized term bytes; must be non-empty
     * @return immutable success result
     */
    public static ExactTermNormalizationResult success(final byte[] canonicalTermBytes) {
        return new ExactTermNormalizationResult(ExactTermNormalizationStatus.SUCCESS, canonicalTermBytes);
    }

    /**
     * Creates a fail-closed normalization result with no canonical bytes.
     *
     * @param status failure status
     * @return immutable failure result
     * @throws IllegalArgumentException if {@code status} is {@link ExactTermNormalizationStatus#SUCCESS}
     */
    public static ExactTermNormalizationResult failure(final ExactTermNormalizationStatus status) {
        if (status == ExactTermNormalizationStatus.SUCCESS) {
            throw new IllegalArgumentException("Use success(byte[]) for successful normalization.");
        }
        return new ExactTermNormalizationResult(status, new byte[0]);
    }

    /**
     * Returns a defensive copy of the canonical normalized term bytes.
     *
     * @return canonical term bytes, or an empty array for failure
     */
    @Override
    public byte[] canonicalTermBytes() {
        return Arrays.copyOf(this.canonicalTermBytes, this.canonicalTermBytes.length);
    }
}
