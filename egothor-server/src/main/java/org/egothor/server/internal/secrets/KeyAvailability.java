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

import java.util.Objects;

/**
 * Result of resolving and optionally verifying one key reference.
 *
 * @param status safe status code
 * @param keyReferenceId non-secret catalog key-reference id
 * @param reference redacted key reference
 * @param secret resolved secret when available; caller owns and must close it
 * @param diagnostic safe diagnostic code
 */
public record KeyAvailability(
        KeyAvailabilityStatus status,
        String keyReferenceId,
        KeyReference reference,
        WipeableSecret secret,
        KeyAvailabilityDiagnostic diagnostic) implements AutoCloseable {

    /**
     * Creates an availability result.
     *
     * @param status safe status code
     * @param keyReferenceId non-secret catalog key-reference id
     * @param reference redacted key reference
     * @param secret resolved secret when available; caller owns and must close it
     * @param diagnostic safe diagnostic code
     */
    public KeyAvailability {
        status = Objects.requireNonNull(status, "status");
        if (keyReferenceId != null) {
            keyReferenceId = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        }
        diagnostic = diagnostic == null ? KeyAvailabilityDiagnostic.fromStatus(status) : diagnostic;
        if (status == KeyAvailabilityStatus.AVAILABLE && secret == null) {
            throw new SecretProviderException("Available key status requires a resolved secret.");
        }
        if (status != KeyAvailabilityStatus.AVAILABLE && secret != null) {
            throw new SecretProviderException("Unavailable key status must not retain a resolved secret.");
        }
    }

    static KeyAvailability available(
            final String keyReferenceId,
            final KeyReference reference,
            final WipeableSecret secret) {
        return new KeyAvailability(
                KeyAvailabilityStatus.AVAILABLE,
                keyReferenceId,
                reference,
                secret,
                KeyAvailabilityDiagnostic.AVAILABLE);
    }

    static KeyAvailability unavailable(
            final String keyReferenceId,
            final KeyReference reference,
            final KeyAvailabilityStatus status,
            final KeyAvailabilityDiagnostic diagnostic) {
        return new KeyAvailability(status, keyReferenceId, reference, null, diagnostic);
    }

    /**
     * Closes and wipes the resolved secret when one is present.
     */
    @Override
    public void close() {
        if (secret != null) {
            secret.close();
        }
    }

    @Override
    public String toString() {
        final String safeReference = reference == null ? "absent" : reference.redactedDisplay();
        return "KeyAvailability[status=" + status + ",keyReferenceId="
                + (keyReferenceId == null ? "absent" : keyReferenceId)
                + ",reference=" + safeReference + "]";
    }
}
