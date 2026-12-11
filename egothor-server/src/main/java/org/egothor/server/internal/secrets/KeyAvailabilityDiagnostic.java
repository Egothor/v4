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

package org.egothor.server.internal.secrets;

/**
 * Safe diagnostic code for secret-provider availability results.
 *
 * <p>The code is intentionally closed and does not carry provider-controlled free-form text, file
 * paths, key-reference payloads, verification tags, or secret material.</p>
 */
enum KeyAvailabilityDiagnostic {

    /**
     * The key reference resolved successfully.
     */
    AVAILABLE,

    /**
     * The provider kind attached to the reference did not match the selected provider.
     */
    PROVIDER_KIND_MISMATCH,

    /**
     * The key reference provider is unsupported.
     */
    PROVIDER_UNSUPPORTED,

    /**
     * The referenced secret was not available.
     */
    SECRET_UNAVAILABLE,

    /**
     * The reference syntax or provider-specific reference payload was invalid.
     */
    INVALID_REFERENCE,

    /**
     * The local secret file exceeded the configured maximum size.
     */
    LOCAL_FILE_OVERSIZED,

    /**
     * The local secret file was empty or blank after the selected trimming policy.
     */
    LOCAL_FILE_EMPTY,

    /**
     * The local secret file could not be read.
     */
    LOCAL_FILE_UNREADABLE,

    /**
     * The verification configuration is unsupported.
     */
    VERIFICATION_UNSUPPORTED,

    /**
     * The resolved secret did not match the configured verification metadata.
     */
    VERIFICATION_FAILED;

    static KeyAvailabilityDiagnostic fromStatus(final KeyAvailabilityStatus status) {
        return switch (status) {
            case AVAILABLE -> AVAILABLE;
            case UNAVAILABLE -> SECRET_UNAVAILABLE;
            case INCORRECT -> VERIFICATION_FAILED;
            case INVALID_REFERENCE -> INVALID_REFERENCE;
            case UNSUPPORTED_PROVIDER -> PROVIDER_UNSUPPORTED;
            case VERIFICATION_UNSUPPORTED -> VERIFICATION_UNSUPPORTED;
        };
    }
}
