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

import java.util.Map;
import java.util.Objects;

/**
 * Safe result for provider-owned key lifecycle operations.
 *
 * @param status terminal status
 * @param diagnostic safe diagnostic code
 * @param keyReferenceId non-secret key-reference id
 * @param reference provider-owned non-secret reference
 * @param metadata safe provider metadata
 */
public record SecretLifecycleResult(
        SecretLifecycleStatus status,
        SecretLifecycleDiagnostic diagnostic,
        String keyReferenceId,
        KeyReference reference,
        Map<String, String> metadata) {

    /**
     * Creates a validated lifecycle result.
     */
    public SecretLifecycleResult {
        status = Objects.requireNonNull(status, "status");
        diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
        keyReferenceId = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        reference = Objects.requireNonNull(reference, "reference");
        metadata = Map.copyOf(Objects.requireNonNull(metadata, "metadata"));
    }

    /**
     * Returns a successful lifecycle result.
     *
     * @param keyReferenceId non-secret key-reference id
     * @param reference provider-owned non-secret reference
     * @param metadata safe provider metadata
     * @return successful lifecycle result
     */
    public static SecretLifecycleResult success(
            final String keyReferenceId,
            final KeyReference reference,
            final Map<String, String> metadata) {
        return new SecretLifecycleResult(
                SecretLifecycleStatus.SUCCESS,
                SecretLifecycleDiagnostic.SUCCESS,
                keyReferenceId,
                reference,
                metadata);
    }

    /**
     * Returns an unsupported lifecycle result.
     *
     * @param keyReferenceId non-secret key-reference id
     * @param reference provider-owned non-secret reference
     * @param diagnostic safe unsupported diagnostic
     * @return unsupported lifecycle result
     */
    public static SecretLifecycleResult unsupported(
            final String keyReferenceId,
            final KeyReference reference,
            final SecretLifecycleDiagnostic diagnostic) {
        return new SecretLifecycleResult(
                SecretLifecycleStatus.UNSUPPORTED,
                diagnostic,
                keyReferenceId,
                reference,
                Map.of());
    }

    /**
     * Returns a failed lifecycle result.
     *
     * @param keyReferenceId non-secret key-reference id
     * @param reference provider-owned non-secret reference
     * @param diagnostic safe failure diagnostic
     * @return failed lifecycle result
     */
    public static SecretLifecycleResult failed(
            final String keyReferenceId,
            final KeyReference reference,
            final SecretLifecycleDiagnostic diagnostic) {
        return new SecretLifecycleResult(
                SecretLifecycleStatus.FAILED,
                diagnostic,
                keyReferenceId,
                reference,
                Map.of());
    }
}
