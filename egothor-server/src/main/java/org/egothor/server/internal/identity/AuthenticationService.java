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

import java.util.Objects;

/**
 * Orchestrates provider authentication and subject session creation.
 */
final class AuthenticationService {

    private final IdentityRepository repository;
    private final AuthenticationProviderRegistry providerRegistry;
    private final AuthenticationRuntimeContext runtimeContext;
    private final SubjectSessionFactory sessionFactory;

    AuthenticationService(
            final IdentityRepository repository,
            final AuthenticationProviderRegistry providerRegistry,
            final AuthenticationRuntimeContext runtimeContext) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.providerRegistry = Objects.requireNonNull(providerRegistry, "providerRegistry");
        this.runtimeContext = Objects.requireNonNull(runtimeContext, "runtimeContext");
        this.sessionFactory = new SubjectSessionFactory();
    }

    AuthenticationResult authenticate(final AuthenticationRequest request) {
        Objects.requireNonNull(request, "request");
        try (request) {
            final AuthenticationProvider provider = providerRegistry.provider(request.providerId());
            if (provider == null || provider.method() != request.method()) {
                return AuthenticationResult.failure(
                        request.method(),
                        request.providerId(),
                        AuthenticationFailureReason.PROVIDER_UNSUPPORTED,
                        "PROVIDER_UNSUPPORTED");
            }
            final IdentityRepositorySnapshot snapshot = repository.load();
            final ProviderAuthenticationResult providerResult = provider.authenticate(request, snapshot, runtimeContext);
            if (!providerResult.authenticated()) {
                return AuthenticationResult.failure(
                        request.method(),
                        request.providerId(),
                        providerResult.failureReason(),
                        providerResult.diagnosticCode());
            }
            IdentityRepositorySnapshot sessionSnapshot = snapshot;
            IdentitySubjectRecord subject = sessionSnapshot.subject(providerResult.subjectId());
            if (subject == null) {
                sessionSnapshot = repository.load();
                subject = sessionSnapshot.subject(providerResult.subjectId());
            }
            if (subject == null || !subject.enabled()) {
                return AuthenticationResult.failure(
                        request.method(),
                        request.providerId(),
                        AuthenticationFailureReason.SUBJECT_DISABLED,
                        "SUBJECT_DISABLED");
            }
            try {
                final SubjectSession session = sessionFactory.create(
                        sessionSnapshot,
                        subject,
                        request.method(),
                        request.providerId(),
                        providerResult.expiresAt(),
                        request,
                        runtimeContext.clock());
                return AuthenticationResult.success(
                        session,
                        request.method(),
                        request.providerId(),
                        "AUTHENTICATED");
            } catch (final SessionCreationException exception) {
                return AuthenticationResult.failure(
                        request.method(),
                        request.providerId(),
                        exception.reason(),
                        exception.reason().name());
            }
        }
    }
}
