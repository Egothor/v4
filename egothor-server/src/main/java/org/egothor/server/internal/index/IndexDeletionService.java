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

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.egothor.kernel.resident.ResidentPersistentFsckResult;
import org.egothor.server.internal.authorization.PhysicalIndexExecutionContext;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Narrow T10 whole-index deletion facade for T15 operational control.
 *
 * <p>The service delegates destructive deletion to {@link IndexLifecycleService} so authorization,
 * index-local locks, catalog consistency, runtime handle closure, resident storage destruction, and
 * audit warning behavior remain owned by the index lifecycle layer.</p>
 */
final class IndexDeletionService {

    private final IndexLifecycleService lifecycleService;
    private final Clock clock;

    IndexDeletionService(
            final IndexLifecycleService lifecycleService,
            final Clock clock) {
        this.lifecycleService = Objects.requireNonNull(lifecycleService, "lifecycleService");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Deletes an index through T10 lifecycle rules.
     *
     * @param indexId index identifier
     * @param session authenticated actor session
     * @param identitySnapshot active identity snapshot
     * @return safe deletion result
     */
    IndexDeletionResult deleteIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot) {
        return deleteIndex(indexId, session, identitySnapshot, PhysicalIndexExecutionContext.unbound());
    }

    IndexDeletionResult deleteIndex(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot,
            final PhysicalIndexExecutionContext execution) {
        final IndexOperationContext context = new IndexOperationContext(
                Objects.requireNonNull(session, "session"),
                Objects.requireNonNull(identitySnapshot, "identitySnapshot"),
                execution.authenticationContext(),
                execution.conflictContext(),
                Instant.now(clock),
                execution.permit());
        return lifecycleService.deleteIndex(indexId, context);
    }

    /**
     * Returns whether the runtime handle registry currently has an open handle for the index.
     *
     * @param indexId index identifier
     * @return {@code true} if the facade has an open runtime handle
     */
    boolean isOpen(final String indexId) {
        return lifecycleService.isOpen(indexId);
    }

    /**
     * Returns whether the actor may read diagnostics for the index through T7 policy.
     *
     * @param indexId index identifier
     * @param session authenticated actor session
     * @param identitySnapshot active identity snapshot
     * @return {@code true} when index diagnostics are authorized
     */
    boolean isIndexDiagnosticsAuthorized(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot) {
        return isIndexDiagnosticsAuthorized(indexId, session, identitySnapshot,
                PhysicalIndexExecutionContext.unbound());
    }

    boolean isIndexDiagnosticsAuthorized(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot,
            final PhysicalIndexExecutionContext execution) {
        final IndexOperationContext context = new IndexOperationContext(
                Objects.requireNonNull(session, "session"),
                Objects.requireNonNull(identitySnapshot, "identitySnapshot"),
                execution.authenticationContext(),
                execution.conflictContext(),
                Instant.now(clock),
                execution.permit());
        return lifecycleService.isIndexDiagnosticsAuthorized(indexId, context);
    }

    /**
     * Runs resident persistent fsck through lifecycle authorization and state orchestration.
     *
     * @param indexId index identifier
     * @param session authenticated actor session
     * @param identitySnapshot active identity snapshot
     * @return aggregate resident fsck result
     * @throws IOException if resident fsck cannot complete
     */
    ResidentPersistentFsckResult fsckPersistent(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot) throws IOException {
        return fsckPersistent(indexId, session, identitySnapshot, PhysicalIndexExecutionContext.unbound());
    }

    ResidentPersistentFsckResult fsckPersistent(
            final String indexId,
            final SubjectSession session,
            final IdentityRepositorySnapshot identitySnapshot,
            final PhysicalIndexExecutionContext execution) throws IOException {
        final IndexOperationContext context = new IndexOperationContext(
                Objects.requireNonNull(session, "session"),
                Objects.requireNonNull(identitySnapshot, "identitySnapshot"),
                execution.authenticationContext(),
                execution.conflictContext(),
                Instant.now(clock),
                execution.permit());
        return lifecycleService.fsckPersistent(indexId, context);
    }

    /**
     * Returns the number of currently registered runtime handles.
     *
     * @return open runtime handle count
     */
    int openHandleCount() {
        return lifecycleService.openHandleCount();
    }
}
