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

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import org.egothor.server.internal.secrets.WipeableSecret;

/**
 * Test-only support for installing deterministic local password credentials.
 */
public final class LocalPasswordAuthenticationTestSupport {

    private static final String PROVIDER_ID = "local-provider";
    private static final String SHA_A = "sha256:" + "a".repeat(64);
    private static final String SHA_B = "sha256:" + "b".repeat(64);

    private LocalPasswordAuthenticationTestSupport() {
        throw new AssertionError("No instances of LocalPasswordAuthenticationTestSupport are allowed.");
    }

    /**
     * Installs the local credential provider descriptor and a local password credential.
     *
     * @param repository identity repository to update
     * @param subjectId subject that owns the local credential
     * @param username local username
     * @param password plaintext password used only to derive verifier material
     */
    public static String installLocalPasswordCredential(
            final FileIdentityRepository repository,
            final String subjectId,
            final String username,
            final String password) {
        if (repository.load().externalProviders().stream()
                .noneMatch(provider -> PROVIDER_ID.equals(provider.providerId()))) {
            repository.createExternalProvider(localProvider());
        }
        final LocalPasswordMfaCredentialFactory factory = new LocalPasswordMfaCredentialFactory(new SecureRandom(
                new byte[] {11, 12, 13, 14}));
        final LocalPasswordCredentialRecord credential = factory.create(
                PROVIDER_ID,
                username,
                subjectId,
                WipeableSecret.copyOf(password.getBytes(StandardCharsets.UTF_8)),
                "mfa-totp-primary",
                "HmacSHA1",
                6,
                30,
                1,
                null,
                null);
        repository.createLocalPasswordCredential(credential);
        return credential.credentialId();
    }

    private static ExternalProviderDescriptorRecord localProvider() {
        return new ExternalProviderDescriptorRecord(
                PROVIDER_ID,
                true,
                "local-credential-mfa",
                "1",
                "local-credential-mfa",
                "local-credential-mfa-v1",
                true,
                false,
                Map.of(),
                SHA_A,
                SHA_B,
                List.of("LOCAL_CREDENTIAL_MFA"));
    }
}
