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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * Environment-variable secret provider.
 *
 * <p>The provider converts the environment variable value into a wipeable byte holder and clears
 * the temporary byte array it creates. The Java process cannot reliably erase inherited environment
 * variables, immutable {@link String} instances returned by the JVM, parent-process copies, or
 * operating-system environment blocks.</p>
 */
public final class EnvironmentSecretProvider implements SecretProvider {

    private final EnvironmentReader environmentReader;

    /**
     * Creates a provider with testable environment access.
     *
     * @param environmentReader environment reader
     */
    public EnvironmentSecretProvider(final EnvironmentReader environmentReader) {
        this.environmentReader = Objects.requireNonNull(environmentReader, "environmentReader");
    }

    @Override
    public KeyReferenceKind kind() {
        return KeyReferenceKind.ENVIRONMENT;
    }

    @Override
    public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
        if (reference.kind() != kind()) {
            return KeyAvailability.unavailable(
                    keyReferenceId,
                    reference,
                    KeyAvailabilityStatus.INVALID_REFERENCE,
                    KeyAvailabilityDiagnostic.PROVIDER_KIND_MISMATCH);
        }
        final String variable = SecretValidation.requireBoundedText(
                reference.payload(),
                "environment variable name",
                128);
        final String value = environmentReader.getenv(variable);
        if (value == null || value.isBlank()) {
            return KeyAvailability.unavailable(
                    keyReferenceId,
                    reference,
                    KeyAvailabilityStatus.UNAVAILABLE,
                    KeyAvailabilityDiagnostic.SECRET_UNAVAILABLE);
        }
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        try {
            return KeyAvailability.available(keyReferenceId, reference, WipeableSecret.copyOf(bytes));
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    /**
     * Testable environment access abstraction.
     */
    @FunctionalInterface
    public interface EnvironmentReader {

        /**
         * Returns an environment variable value.
         *
         * @param name variable name
         * @return variable value, or {@code null}
         */
        String getenv(String name);
    }
}
