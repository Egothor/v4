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

package org.egothor.kernel.analysis.text;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Stable charset candidates supported by the byte-oriented text charset tracker.
 *
 * <p>The enum names and declaration order are stable API identifiers for candidate masks and
 * deterministic ranking tie-breaks. They are not persistent index identities and must not be used
 * as analyzer identity. Each candidate resolves to a JDK {@link Charset}; construction fails during
 * class initialization if the current Java runtime does not provide one of the required charsets.</p>
 *
 * <p>The enum is immutable and thread-safe. It performs no I/O, owns no external resources, and
 * uses no process-global mutable state. Candidate ordinals are used only for the in-memory
 * {@link TextCharsetCandidateMask} bit layout.</p>
 */
public enum TextCharsetCandidate {

    /**
     * UTF-8, validated incrementally across chunk boundaries.
     */
    UTF_8("UTF-8", StandardCharsets.UTF_8),

    /**
     * Microsoft Windows Central-European single-byte charset.
     */
    WINDOWS_1250("windows-1250", Charset.forName("windows-1250")),

    /**
     * IBM code page 852, also commonly named {@code Cp852}.
     */
    IBM852("IBM852", Charset.forName("IBM852")),

    /**
     * ISO Latin-2 Central-European single-byte charset.
     */
    ISO_8859_2("ISO-8859-2", Charset.forName("ISO-8859-2")),

    /**
     * Microsoft Windows Western-European single-byte charset.
     */
    WINDOWS_1252("windows-1252", Charset.forName("windows-1252")),

    /**
     * ISO Latin-1 Western-European single-byte charset.
     */
    ISO_8859_1("ISO-8859-1", StandardCharsets.ISO_8859_1);

    private final String stableName;
    private final Charset charset;

    TextCharsetCandidate(final String stableName, final Charset charset) {
        this.stableName = stableName;
        this.charset = charset;
    }

    /**
     * Returns the stable canonical name used by diagnostics, tests, and deterministic profile
     * descriptions.
     *
     * @return stable charset name
     */
    public String stableName() {
        return this.stableName;
    }

    /**
     * Returns the JDK charset resolved for this candidate.
     *
     * <p>The returned {@link Charset} is immutable and thread-safe according to the JDK charset
     * contract. Callers must not infer final charset selection from this method; it is only the
     * candidate descriptor used by the tracker and by caller-owned decoding policy.</p>
     *
     * @return JDK charset for this candidate
     */
    public Charset charset() {
        return this.charset;
    }

    boolean isUtf8() {
        return this == UTF_8;
    }
}
