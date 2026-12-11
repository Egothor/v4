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

package org.egothor.server.internal.identity;

import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;

/**
 * Development-only trusted-name provider.
 */
final class DevelopmentTrustedNameAuthenticationProvider implements AuthenticationProvider {

    private final AuthenticationProviderDescriptor descriptor;

    DevelopmentTrustedNameAuthenticationProvider(final String providerId) {
        final String descriptorFingerprint = AuthenticationProviderDescriptor.fingerprint(
                "development-trusted-name",
                "org.egothor.server.auth.development-trusted-name",
                "1",
                "development-trusted-name-v1",
                false,
                true);
        this.descriptor = new AuthenticationProviderDescriptor(
                providerId,
                "development-trusted-name",
                "org.egothor.server.auth.development-trusted-name",
                "1",
                "development-trusted-name-v1",
                false,
                true,
                descriptorFingerprint,
                descriptorFingerprint);
    }

    @Override
    public AuthenticationProviderDescriptor descriptor() {
        return descriptor;
    }

    @Override
    public AuthenticationMethod method() {
        return AuthenticationMethod.DEVELOPMENT_TRUSTED_NAME;
    }

    @Override
    public ProviderAuthenticationResult authenticate(
            final AuthenticationRequest request,
            final IdentityRepositorySnapshot snapshot,
            final AuthenticationRuntimeContext context) {
        if (context.runtimeMode() != EgothorServerRuntimeMode.DEVELOPMENT
                || context.accessControlMode() != EgothorAccessControlMode.DEVELOPMENT_INSECURE) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.ACCESS_MODE_REJECTED,
                    "DEVELOPMENT_PROVIDER_REJECTED");
        }
        if (request.trustedName() == null) {
            return ProviderAuthenticationResult.failure(
                    AuthenticationFailureReason.MISSING_CREDENTIAL,
                    "DEVELOPMENT_NAME_MISSING");
        }
        for (final IdentitySubjectRecord subject : snapshot.subjects()) {
            if (subject.enabled() && subject.principalAliases().contains(request.trustedName())) {
                return ProviderAuthenticationResult.success(subject.subjectId(), null);
            }
        }
        return ProviderAuthenticationResult.failure(
                AuthenticationFailureReason.INVALID_CREDENTIAL,
                "DEVELOPMENT_NAME_INVALID");
    }
}
