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
 * Resolves a key reference through the explicit provider registry and applies verification.
 */
public final class SecretResolutionService {

    private final SecretProviderRegistry registry;
    private final VerificationOperation verificationOperation;

    /**
     * Creates a resolution service.
     *
     * @param registry provider registry
     */
    public SecretResolutionService(final SecretProviderRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.verificationOperation = KeyVerificationRecord::verify;
    }

    SecretResolutionService(
            final SecretProviderRegistry registry,
            final VerificationOperation verificationOperation) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.verificationOperation = Objects.requireNonNull(verificationOperation, "verificationOperation");
    }

    /**
     * Resolves and verifies a key reference.
     *
     * @param keyReferenceId non-secret catalog key-reference id
     * @param reference key reference
     * @param verification verification metadata
     * @return availability result; available results transfer secret ownership to the caller
     */
    public KeyAvailability resolve(
            final String keyReferenceId,
            final KeyReference reference,
            final KeyVerificationRecord verification) {
        final String validatedKeyReferenceId = SecretValidation.requireBoundedText(
                keyReferenceId,
                "keyReferenceId",
                64);
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(verification, "verification");
        final SecretProvider provider;
        try {
            provider = registry.provider(reference.kind());
        } catch (final SecretProviderException exception) {
            return KeyAvailability.unavailable(
                    validatedKeyReferenceId,
                    reference,
                    KeyAvailabilityStatus.UNSUPPORTED_PROVIDER,
                    KeyAvailabilityDiagnostic.PROVIDER_UNSUPPORTED);
        }
        final KeyAvailability loaded = provider.resolve(validatedKeyReferenceId, reference);
        if (loaded.status() != KeyAvailabilityStatus.AVAILABLE) {
            return loaded;
        }
        boolean transferOwnership = false;
        try {
            final KeyAvailabilityStatus verificationStatus = verificationOperation.verify(
                    verification,
                    validatedKeyReferenceId,
                    loaded.secret());
            if (verificationStatus == KeyAvailabilityStatus.AVAILABLE) {
                transferOwnership = true;
                return loaded;
            }
            return KeyAvailability.unavailable(
                    validatedKeyReferenceId,
                    reference,
                    verificationStatus,
                    verificationStatus == KeyAvailabilityStatus.INCORRECT
                            ? KeyAvailabilityDiagnostic.VERIFICATION_FAILED
                            : KeyAvailabilityDiagnostic.VERIFICATION_UNSUPPORTED);
        } catch (final SecretProviderException exception) {
            return KeyAvailability.unavailable(
                    validatedKeyReferenceId,
                    reference,
                    KeyAvailabilityStatus.VERIFICATION_UNSUPPORTED,
                    KeyAvailabilityDiagnostic.VERIFICATION_UNSUPPORTED);
        } finally {
            if (!transferOwnership) {
                closeLoaded(loaded);
            }
        }
    }

    private static void closeLoaded(final KeyAvailability loaded) {
        loaded.close();
    }

    @FunctionalInterface
    interface VerificationOperation {

        KeyAvailabilityStatus verify(
                KeyVerificationRecord verification,
                String keyReferenceId,
                WipeableSecret secret);
    }
}
