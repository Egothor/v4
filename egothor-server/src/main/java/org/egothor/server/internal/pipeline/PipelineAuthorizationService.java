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

package org.egothor.server.internal.pipeline;

import java.time.Clock;
import java.util.Objects;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Authorizes server-level global pipeline registry operations using T6 subject sessions.
 *
 * <p>This service does not call T7 index authorization. Index permissions such as {@code
 * INDEX_CONFIGURE_PIPELINE} authorize future index-local configuration only and are not sufficient
 * for global template registry mutations.</p>
 */
final class PipelineAuthorizationService {

    private final Clock clock;

    PipelineAuthorizationService(final Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    PipelineOperationAuthorization authorize(final SubjectSession session, final PipelineOperation operation) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(operation, "operation");
        if (session.identityPermissions().contains(IdentityPermission.SERVER_ADMIN)
                || session.identityPermissions().contains(IdentityPermission.PIPELINE_MANAGE)
                || isReadOrValidate(operation)
                        && session.identityPermissions().contains(IdentityPermission.SECURITY_ADMIN)) {
            return new PipelineOperationAuthorization(operation, session.subjectId(), clock.instant());
        }
        throw new PipelineRegistryFormatException("Subject is not authorized for the pipeline registry operation.");
    }

    private static boolean isReadOrValidate(final PipelineOperation operation) {
        return operation == PipelineOperation.PIPELINE_CATALOG_READ
                || operation == PipelineOperation.PIPELINE_CATALOG_VALIDATE;
    }
}
