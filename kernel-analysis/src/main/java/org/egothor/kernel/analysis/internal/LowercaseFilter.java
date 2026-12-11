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

package org.egothor.kernel.analysis.internal;

/**
 * Deterministic locale-independent lowercase filter used by the G2 analyzer runtime.
 *
 * <p>The implementation uses {@link Character#toLowerCase(int)} and therefore does not consult the
 * JVM default locale. It does not perform language-specific expansion or full case folding; G2b
 * rejects language-aware Unicode policy at plan compilation time.</p>
 */
public final class LowercaseFilter implements CompiledTokenFilter {

    private final int maxTokenUtf8Bytes;

    /**
     * Creates a lowercase filter.
     *
     * @param maxTokenUtf8Bytes maximum normalized token length in UTF-8 bytes
     */
    public LowercaseFilter(final int maxTokenUtf8Bytes) {
        this.maxTokenUtf8Bytes = maxTokenUtf8Bytes;
    }

    @Override
    public boolean apply(final AnalyzerTokenWorkspace workspace) {
        workspace.lowercaseNormalizedTerm(this.maxTokenUtf8Bytes);
        return true;
    }

    /**
     * Applies deterministic lowercase normalization when enabled.
     *
     * @param codePoint input Unicode code point
     * @param lowercase whether lowercase normalization should be applied
     * @return normalized code point, or {@code codePoint} when lowercase is disabled
     */
    static int normalize(final int codePoint, final boolean lowercase) {
        if (lowercase) {
            return Character.toLowerCase(codePoint);
        }
        return codePoint;
    }
}
