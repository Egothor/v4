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

package org.egothor.documentstore.security;

import java.util.List;
import java.util.Objects;

/**
 * Immutable effective security context for one authenticated subject/session.
 *
 * <p>The context is access evidence accepted by the caller's authority layer. It is not persistent
 * Kappa storage truth. Future document-server authorization code must compare it against durable
 * stored-object labels instead of deriving labels from source keys, metadata, file names, URLs, MIME
 * types, paths, or payload text.</p>
 *
 * @param clearanceLevel resolved confidentiality clearance evidence
 * @param activeCompartments active subject/session compartments
 * @param integrityLevel resolved Biba integrity/trust evidence
 * @param trustedWriteContext whether the operation has accepted trusted-write context
 * @param trustedIngestContext whether the operation has accepted trusted-ingest context
 * @param ingestTrustProfiles accepted ingest trust profile references for this operation
 */
public record DocumentSecuritySubjectContext(
        DocumentSecurityLevel clearanceLevel,
        DocumentSecurityCompartmentSet activeCompartments,
        DocumentSecurityLevel integrityLevel,
        boolean trustedWriteContext,
        boolean trustedIngestContext,
        List<String> ingestTrustProfiles) {

    /**
     * Creates a validated subject context.
     */
    public DocumentSecuritySubjectContext {
        clearanceLevel = Objects.requireNonNull(clearanceLevel, "clearanceLevel");
        activeCompartments = Objects.requireNonNull(activeCompartments, "activeCompartments");
        integrityLevel = Objects.requireNonNull(integrityLevel, "integrityLevel");
        ingestTrustProfiles = DocumentSecurityValidation.validateSortedReferences(
                ingestTrustProfiles,
                "ingestTrustProfiles");
    }
}
