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

package org.egothor.server.internal.index;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.egothor.server.configuration.EgothorIndexQuotaConfiguration;
import org.egothor.server.internal.authorization.PhysicalIndexExecutionContext;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Narrow T10 owner-administration facade for T14.
 *
 * <p>This facade delegates owner replacement to {@link IndexLifecycleService} so index-local
 * configuration, catalog summary, sequence handling, locking, checksums, authorization, and audit
 * behavior remain owned by T10.</p>
 */
public final class IndexOwnerAdministrationService implements AutoCloseable {

    private final IndexLifecycleService lifecycleService;
    private final IndexAutoStartQuotaPolicy quotaPolicy;
    private final Clock clock;

    /**
     * Creates an owner-administration facade.
     *
     * @param serverRoot server root directory
     * @param authorizationService index authorization service
     * @param auditSink index audit sink
     * @param clock deterministic clock
     */
    public IndexOwnerAdministrationService(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final Clock clock) {
        this(
                serverRoot,
                authorizationService,
                auditSink,
                EgothorIndexQuotaConfiguration.defaults(),
                clock);
    }

    /**
     * Creates an owner-administration facade with explicit deployment quotas.
     *
     * @param serverRoot server root directory
     * @param authorizationService index authorization service
     * @param auditSink index audit sink
     * @param quotaConfiguration index ownership and auto-start quota configuration
     * @param clock deterministic clock
     */
    public IndexOwnerAdministrationService(
            final Path serverRoot,
            final IndexAuthorizationService authorizationService,
            final IndexAuditSink auditSink,
            final EgothorIndexQuotaConfiguration quotaConfiguration,
            final Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.quotaPolicy = IndexAutoStartQuotaPolicy.from(Objects.requireNonNull(
                quotaConfiguration,
                "quotaConfiguration"));
        this.lifecycleService = new IndexLifecycleService(
                Objects.requireNonNull(serverRoot, "serverRoot"),
                Objects.requireNonNull(authorizationService, "authorizationService"),
                auditSink,
                this.clock);
    }

    /**
     * Replaces the owner of an existing index through T10 lifecycle rules.
     *
     * @param indexId index identifier
     * @param ownerSubjectId replacement owner subject id
     * @param session authenticated actor session
     * @param identitySnapshot active identity snapshot
     * @param cisoOverride whether the caller requests the accepted CISO override path
     * @return safe owner-transfer result
     */
    public IndexOwnerTransferResult transferOwner(
            final String indexId,
            final String ownerSubjectId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot,
            final boolean cisoOverride) {
        return transferOwner(indexId, ownerSubjectId, session, identitySnapshot, cisoOverride,
                PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Transfers physical ownership with current browser conflict and authentication evidence.
     *
     * @param indexId physical index ID
     * @param ownerSubjectId new enabled owner ID
     * @param session authenticated administrator
     * @param identitySnapshot current identity repository snapshot
     * @param cisoOverride whether the authorized CISO override was requested
     * @param execution current authentication and conflict evidence
     * @return the stored ownership summary
     */
    public IndexOwnerTransferResult transferOwner(
            final String indexId,
            final String ownerSubjectId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot,
            final boolean cisoOverride,
            final PhysicalIndexExecutionContext execution) {
        final IndexOperationContext context = new IndexOperationContext(
                Objects.requireNonNull(session, "session"),
                Objects.requireNonNull(identitySnapshot, "identitySnapshot"),
                execution.authenticationContext(),
                execution.conflictContext(),
                Instant.now(clock),
                execution.permit());
        final IndexLocalConfig stored = lifecycleService.replaceOwner(
                indexId,
                ownerSubjectId,
                context,
                cisoOverride,
                quotaPolicy);
        return new IndexOwnerTransferResult(
                stored.indexId(),
                stored.payload().ownerSubjectId(),
                stored.payload().state(),
                stored.payload().configFingerprint());
    }

    @Override
    public void close() {
        lifecycleService.close();
    }
}
