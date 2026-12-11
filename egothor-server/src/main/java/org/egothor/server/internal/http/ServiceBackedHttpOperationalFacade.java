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

package org.egothor.server.internal.http;

import org.egothor.server.internal.authorization.PhysicalIndexExecutionContext;
import java.util.Objects;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.index.OperationalReason;
import org.egothor.server.internal.index.OperationalResult;
import org.egothor.server.internal.index.OperationalService;

final class ServiceBackedHttpOperationalFacade implements HttpOperationalFacade {

    private final OperationalService operationalService;

    ServiceBackedHttpOperationalFacade(final OperationalService operationalService) {
        this.operationalService = Objects.requireNonNull(operationalService, "operationalService");
    }

    @Override
    public OperationalResult liveness(final SubjectSession session) {
        return operationalService.liveness(session);
    }

    @Override
    public OperationalResult readiness(final SubjectSession session, final boolean detailed) {
        return operationalService.readiness(session, detailed);
    }

    @Override
    public OperationalResult serverDiagnostics(final SubjectSession session) {
        return operationalService.serverDiagnostics(session);
    }

    @Override
    public OperationalResult indexDiagnostics(final SubjectSession session, final String indexId) {
        return operationalService.indexDiagnostics(session, indexId);
    }

    @Override
    public OperationalResult indexDiagnostics(
            final SubjectSession session,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        return operationalService.indexDiagnostics(session, indexId, execution);
    }

    @Override
    public OperationalResult fsck(final SubjectSession session, final String indexId) {
        return operationalService.fsck(session, indexId);
    }

    @Override
    public OperationalResult fsck(
            final SubjectSession session,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        return operationalService.fsck(session, indexId, execution);
    }

    @Override
    public OperationalResult deleteIndex(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final String indexId) {
        return operationalService.deleteIndex(session, snapshot, indexId);
    }

    @Override
    public OperationalResult deleteIndex(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        return operationalService.deleteIndex(session, snapshot, indexId, execution);
    }

    @Override
    public OperationalResult activeRequestCancellation(
            final SubjectSession session,
            final String requestId,
            final OperationalReason reason) {
        return operationalService.activeRequestCancellation(session, requestId, reason);
    }
}
