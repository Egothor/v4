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

/**
 * Stable diagnostic codes emitted by byte-oriented charset candidate tracking.
 *
 * <p>Codes are deterministic and safe to expose to operators. They do not contain raw input bytes,
 * decoded text, file paths, or producer lifecycle state.</p>
 */
public enum TextCharsetDiagnosticCode {

    /**
     * A UTF-8 byte sequence is malformed and the UTF-8 candidate was eliminated.
     */
    INVALID_UTF8_SEQUENCE,

    /**
     * End of input was declared while a UTF-8 multibyte sequence was still incomplete.
     */
    INCOMPLETE_UTF8_SEQUENCE,

    /**
     * A candidate was eliminated by deterministic byte validation.
     */
    CANDIDATE_ELIMINATED,

    /**
     * Observed bytes do not provide enough evidence for a unique best candidate.
     */
    AMBIGUOUS_INPUT,

    /**
     * All configured candidates were eliminated.
     */
    NO_ACTIVE_CANDIDATES,

    /**
     * Additional diagnostics were discarded because the configured diagnostic bound was reached.
     */
    DIAGNOSTIC_LIMIT_REACHED
}
