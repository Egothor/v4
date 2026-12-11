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
import org.egothor.kernel.api.term.TermHash;

/**
 * Public diagnostic representation of one accepted expanded prefix term.
 *
 * <p>The {@link #termHash()} value is the deterministic 128-bit term identity used by the execution
 * engine for exact posting lookup after expansion. The {@link #normalizedTerm()} bytes, when
 * present, are analyzer-normalized vocabulary evidence. They are not raw document text,
 * stored-field content, credentials, or document payloads, but they can still disclose indexed
 * vocabulary and therefore are exposed only under an explicit disclosure policy.</p>
 *
 * <p>The normalized term bytes are defensively copied on input and output. Instances are immutable,
 * thread-safe, own no I/O resources, and may be retained by callers after the associated search
 * result is processed. Creating or reading this record is {@code O(n)} in the normalized term byte
 * length because of defensive copying.</p>
 *
 * @param termHash deterministic 128-bit term identity used for exact posting lookup; must not be
 *        {@code null}
 * @param normalizedTerm non-empty analyzer-normalized term bytes; must not be {@code null}
 */
public record PrefixExpandedTerm(TermHash termHash, byte[] normalizedTerm) {

    /**
     * Creates a validated immutable accepted-term diagnostic.
     *
     * @param termHash deterministic 128-bit term identity used for exact posting lookup; must not
     *        be {@code null}
     * @param normalizedTerm non-empty analyzer-normalized term bytes owned by the caller; must not
     *        be {@code null}
     * @throws NullPointerException if a component is {@code null}
     * @throws IllegalArgumentException if {@code normalizedTerm} is empty
     */
    public PrefixExpandedTerm {
        termHash = Objects.requireNonNull(termHash, "termHash");
        Objects.requireNonNull(normalizedTerm, "normalizedTerm");
        if (normalizedTerm.length == 0) {
            throw new IllegalArgumentException("normalizedTerm must not be empty.");
        }
        normalizedTerm = Arrays.copyOf(normalizedTerm, normalizedTerm.length);
    }

    /**
     * Returns a defensive copy of the analyzer-normalized term bytes.
     *
     * <p>The returned array is owned by the caller and may be mutated without affecting this
     * diagnostic object.</p>
     *
     * @return normalized term bytes owned by the caller
     */
    @Override
    public byte[] normalizedTerm() {
        return Arrays.copyOf(this.normalizedTerm, this.normalizedTerm.length);
    }
}
