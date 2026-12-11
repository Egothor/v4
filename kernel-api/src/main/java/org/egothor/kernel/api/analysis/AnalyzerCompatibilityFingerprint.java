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

package org.egothor.kernel.api.analysis;

import java.util.Objects;

/**
 * Compatibility identity wrapper backed by the full analyzer id.
 *
 * <p>This type remains as an explicit compatibility vocabulary for query-time checks, but it is not
 * an independent analyzer identity model. Its sole authority is the wrapped {@link AnalyzerId}.
 * Persisted compatibility metadata, schema analyzer assignment, and term-hash preimages must use
 * the same full deterministic analyzer id value.</p>
 *
 * <p>Instances are immutable and thread-safe, own no resources, perform no I/O, and have constant
 * memory footprint. Equality and {@link #equivalentTo(AnalyzerCompatibilityFingerprint)} compare
 * the full 256-bit analyzer identity.</p>
 *
 * @param analyzerId full deterministic analyzer identity
 */
public record AnalyzerCompatibilityFingerprint(AnalyzerId analyzerId) {

    /**
     * Creates an analyzer compatibility fingerprint wrapper.
     *
     * @param analyzerId full deterministic analyzer identity
     * @throws NullPointerException if {@code analyzerId} is {@code null}
     */
    public AnalyzerCompatibilityFingerprint {
        analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
    }

    /**
     * Returns whether this compatibility identity is equivalent to another value.
     *
     * <p>This method performs a constant amount of in-memory work and accepts {@code null} as a
     * non-equivalent value.</p>
     *
     * @param other fingerprint to compare with this value
     * @return {@code true} when both wrapped full analyzer identities are equal; otherwise
     *         {@code false}
     */
    public boolean equivalentTo(final AnalyzerCompatibilityFingerprint other) {
        return other != null && analyzerId.equals(other.analyzerId);
    }
}
