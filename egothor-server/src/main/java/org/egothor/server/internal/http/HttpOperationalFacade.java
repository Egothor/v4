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
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.index.OperationalReason;
import org.egothor.server.internal.index.OperationalResult;

interface HttpOperationalFacade {

    /** @param session authenticated caller @return bounded liveness result */
    OperationalResult liveness(SubjectSession session);

    /** @param session authenticated caller @param detailed whether details are requested @return readiness result */
    OperationalResult readiness(SubjectSession session, boolean detailed);

    /** @param session authenticated caller @return bounded server diagnostic result */
    OperationalResult serverDiagnostics(SubjectSession session);

    /** @param session authenticated caller @param indexId physical ID @return diagnostic result */
    OperationalResult indexDiagnostics(SubjectSession session, String indexId);

    /**
     * Reads index diagnostics with current physical execution evidence.
     *
     * @param session authenticated caller
     * @param indexId physical index ID
     * @param execution current authentication and conflict evidence
     * @return bounded diagnostic result
     */
    default OperationalResult indexDiagnostics(
            final SubjectSession session,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        return indexDiagnostics(session, indexId);
    }

    /** @param session authenticated caller @param indexId physical ID @return fsck result */
    OperationalResult fsck(SubjectSession session, String indexId);

    /**
     * Runs fsck with current physical execution evidence.
     *
     * @param session authenticated caller
     * @param indexId physical index ID
     * @param execution current authentication and conflict evidence
     * @return bounded fsck result
     */
    default OperationalResult fsck(
            final SubjectSession session,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        return fsck(session, indexId);
    }

    /**
     * Deletes one physical index.
     *
     * @param session authenticated caller
     * @param snapshot current identity snapshot
     * @param indexId physical index ID
     * @return bounded deletion result
     */
    OperationalResult deleteIndex(SubjectSession session, IdentityRepositorySnapshot snapshot, String indexId);

    /**
     * Deletes one physical index with current execution evidence.
     *
     * @param session authenticated caller
     * @param snapshot current identity snapshot
     * @param indexId physical index ID
     * @param execution current authentication and conflict evidence
     * @return bounded deletion result
     */
    default OperationalResult deleteIndex(
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final String indexId,
            final PhysicalIndexExecutionContext execution) {
        return deleteIndex(session, snapshot, indexId);
    }

    /**
     * Records a bounded active-request cancellation decision.
     *
     * @param session authenticated caller
     * @param requestId safe request ID
     * @param reason cancellation reason
     * @return bounded cancellation result
     */
    OperationalResult activeRequestCancellation(SubjectSession session, String requestId, OperationalReason reason);
}
