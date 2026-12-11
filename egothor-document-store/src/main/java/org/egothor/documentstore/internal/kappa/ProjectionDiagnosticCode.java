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

package org.egothor.documentstore.internal.kappa;

/**
 * Closed safe diagnostic code for Kappa projection records.
 */
enum ProjectionDiagnosticCode {
    /**
     * Projection was disabled by profile or policy.
     */
    PROJECTION_DISABLED,
    /**
     * The selected extractor did not support the source format.
     */
    UNSUPPORTED_FORMAT,
    /**
     * A configured resource limit was reached.
     */
    RESOURCE_LIMIT_EXCEEDED,
    /**
     * The source was malformed or could not be parsed safely.
     */
    MALFORMED_INPUT,
    /**
     * The source was encrypted or password protected.
     */
    ENCRYPTED_OR_PASSWORD_PROTECTED,
    /**
     * Active content was rejected.
     */
    ACTIVE_CONTENT_REJECTED,
    /**
     * An external resource reference was rejected.
     */
    EXTERNAL_RESOURCE_REJECTED,
    /**
     * Projection output was truncated to configured limits.
     */
    OUTPUT_TRUNCATED,
    /**
     * Projection compatibility evidence did not match the requested source or policy state.
     */
    COMPATIBILITY_MISMATCH,
    /**
     * A parser or extractor failure was mapped to a safe closed diagnostic.
     */
    EXTRACTOR_FAILURE,
    /**
     * A value was redacted by disclosure policy.
     */
    DISCLOSURE_REDACTED
}
