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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

/**
 * Domain-scoped document-server permission policy stored in the existing identity repository.
 *
 * @param domainId document-store domain identifier
 * @param enabled whether policy grants are active
 * @param generation monotonic policy generation
 * @param policyFingerprint deterministic safe policy fingerprint
 * @param grants principal grants for this domain
 */
public record DocumentServerDomainPermissionPolicyRecord(
        String domainId,
        boolean enabled,
        long generation,
        String policyFingerprint,
        List<DocumentServerPermissionGrantRecord> grants) {

    /**
     * Creates a validated domain policy record.
     */
    public DocumentServerDomainPermissionPolicyRecord {
        domainId = IdentityValidation.validateMachineId(domainId, "documentStoreDomainId");
        generation = IdentityValidation.validateNonNegativeLong(generation, "generation");
        policyFingerprint = IdentityValidation.validateReference(policyFingerprint, "policyFingerprint");
        grants = sortedGrants(grants);
        if (grants.isEmpty()) {
            throw new IdentityRepositoryFormatException("Document-server domain permission policy must contain grants.");
        }
    }

    private static List<DocumentServerPermissionGrantRecord> sortedGrants(
            final List<DocumentServerPermissionGrantRecord> values) {
        Objects.requireNonNull(values, "grants");
        IdentityValidation.validateCollectionSize(values.size(), "grants", 256);
        final ArrayList<DocumentServerPermissionGrantRecord> copy = new ArrayList<>(values);
        copy.sort(Comparator
                .comparing(DocumentServerPermissionGrantRecord::principalKind)
                .thenComparing(DocumentServerPermissionGrantRecord::principalId));
        final TreeSet<String> keys = new TreeSet<>();
        for (final DocumentServerPermissionGrantRecord grant : copy) {
            final String key = grant.principalKind().name() + '\u0000' + grant.principalId();
            if (!keys.add(key)) {
                throw new IdentityRepositoryFormatException(
                        "Document-server domain permission policy contains duplicate grants.");
            }
        }
        return List.copyOf(copy);
    }
}
