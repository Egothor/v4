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
 * Closed result status for one document-source extraction operation.
 *
 * <p>The status is deliberately parser-independent. It must be suitable for authorized callers,
 * audit summaries, and deterministic tests without exposing parser exception classes, stack traces,
 * local paths, raw document bytes, credentials, or parser internals.</p>
 */
public enum ExtractionStatus {

    /**
     * Extraction completed without retained diagnostics and without truncation.
     */
    EXTRACTED,

    /**
     * Extraction produced safe bounded output but also emitted diagnostics or truncation evidence.
     */
    PARTIAL_WITH_DIAGNOSTICS,

    /**
     * The declared or detected source format is unsupported by the selected extractor.
     */
    REJECTED_UNSUPPORTED_FORMAT,

    /**
     * A configured resource limit was exceeded before safe extraction could complete.
     */
    REJECTED_RESOURCE_LIMIT,

    /**
     * Extraction was cancelled before safe completion.
     */
    REJECTED_CANCELLED,

    /**
     * The source triggered a security policy rejection other than a more specific status.
     */
    REJECTED_SECURITY_RISK,

    /**
     * The source was malformed and could not be safely parsed.
     */
    REJECTED_MALFORMED_INPUT,

    /**
     * The source is encrypted or password-protected and no password-handling design is approved.
     */
    REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED,

    /**
     * The source contains active content that the baseline extractor rejects by default.
     */
    REJECTED_ACTIVE_CONTENT,

    /**
     * The extractor failed internally after mapping the failure to a safe closed result.
     */
    EXTRACTION_INTERNAL_FAILURE
}
