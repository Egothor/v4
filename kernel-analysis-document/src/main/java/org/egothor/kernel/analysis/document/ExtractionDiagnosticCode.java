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

package org.egothor.kernel.analysis.document;

/**
 * Closed diagnostic codes emitted by baseline document-source extraction.
 */
public enum ExtractionDiagnosticCode {

    /**
     * The declared source format does not match the detected byte-level format.
     */
    DECLARED_ACTUAL_FORMAT_MISMATCH,

    /**
     * The selected extractor does not support the declared or detected format.
     */
    UNSUPPORTED_FORMAT,

    /**
     * The source exceeded a configured resource limit.
     */
    RESOURCE_LIMIT_EXCEEDED,

    /**
     * The source is malformed.
     */
    MALFORMED_INPUT,

    /**
     * The source is encrypted or password-protected.
     */
    ENCRYPTED_OR_PASSWORD_PROTECTED,

    /**
     * The source contains macros, scripts, actions, OLE objects, or similar active content.
     */
    ACTIVE_CONTENT_REJECTED,

    /**
     * The source references an external resource that extraction must not fetch.
     */
    EXTERNAL_RESOURCE_REJECTED,

    /**
     * The extraction output was deterministically truncated to configured limits.
     */
    OUTPUT_TRUNCATED,

    /**
     * Extraction was cancelled before safe completion.
     */
    CANCELLED,

    /**
     * The configured deadline had expired before extraction could safely complete.
     */
    DEADLINE_EXPIRED,

    /**
     * A parser failure was isolated and mapped to a safe result.
     */
    PARSER_FAILURE
}
