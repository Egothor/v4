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
 * Internal secret provider contract for T5 key-reference resolution.
 */
public interface SecretProvider {

    /**
     * Returns the provider kind handled by this provider.
     *
     * @return provider kind
     */
    KeyReferenceKind kind();

    /**
     * Resolves a key reference.
     *
     * @param keyReferenceId non-secret catalog key-reference id
     * @param reference validated key reference
     * @return availability result; available results transfer secret ownership to the caller
     */
    KeyAvailability resolve(String keyReferenceId, KeyReference reference);

    /**
     * Describes lifecycle operations supported by this provider.
     *
     * @return provider lifecycle capability descriptor
     */
    default SecretLifecycleCapabilities lifecycleCapabilities() {
        return SecretLifecycleCapabilities.unsupported(kind());
    }

    /**
     * Generates key material under provider ownership.
     *
     * @param keyReferenceId non-secret key reference id to bind to the generated material
     * @param algorithmId non-secret algorithm or provider specification id
     * @return lifecycle result containing only safe reference metadata
     */
    default SecretLifecycleResult generate(final String keyReferenceId, final String algorithmId) {
        return SecretLifecycleResult.unsupported(
                keyReferenceId,
                KeyReference.parse(kind().scheme() + ':' + keyReferenceId),
                SecretLifecycleDiagnostic.GENERATE_UNSUPPORTED);
    }

    /**
     * Imports caller-owned key material into provider ownership.
     *
     * @param keyReferenceId non-secret key reference id to bind to the imported material
     * @param algorithmId non-secret algorithm or provider specification id
     * @param secret temporary wipeable secret material; ownership remains with the caller
     * @return lifecycle result containing only safe reference metadata
     */
    default SecretLifecycleResult importSecret(
            final String keyReferenceId,
            final String algorithmId,
            final WipeableSecret secret) {
        return SecretLifecycleResult.unsupported(
                keyReferenceId,
                KeyReference.parse(kind().scheme() + ':' + keyReferenceId),
                SecretLifecycleDiagnostic.IMPORT_UNSUPPORTED);
    }

    /**
     * Disables a key reference when the provider supports non-destructive disablement.
     *
     * @param keyReferenceId non-secret key reference id
     * @param reference validated key reference
     * @return lifecycle result containing only safe reference metadata
     */
    default SecretLifecycleResult disable(final String keyReferenceId, final KeyReference reference) {
        return SecretLifecycleResult.unsupported(
                keyReferenceId,
                reference,
                SecretLifecycleDiagnostic.DISABLE_UNSUPPORTED);
    }

    /**
     * Deletes a key reference when the provider supports provider-owned deletion.
     *
     * @param keyReferenceId non-secret key reference id
     * @param reference validated key reference
     * @return lifecycle result containing only safe reference metadata
     */
    default SecretLifecycleResult delete(final String keyReferenceId, final KeyReference reference) {
        return SecretLifecycleResult.unsupported(
                keyReferenceId,
                reference,
                SecretLifecycleDiagnostic.DELETE_UNSUPPORTED);
    }

    /**
     * Returns provider-owned safe metadata for a key reference.
     *
     * @param keyReferenceId non-secret key reference id
     * @param reference validated key reference
     * @return lifecycle result containing only safe reference metadata
     */
    default SecretLifecycleResult describe(final String keyReferenceId, final KeyReference reference) {
        return SecretLifecycleResult.unsupported(
                keyReferenceId,
                reference,
                SecretLifecycleDiagnostic.METADATA_UNSUPPORTED);
    }
}
