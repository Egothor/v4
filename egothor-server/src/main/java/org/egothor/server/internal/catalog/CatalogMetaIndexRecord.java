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

package org.egothor.server.internal.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Immutable named, read-only group of physical indexes in the server catalog.
 *
 * <p>A definition has no document storage, barrel, manifest or ingest pipeline. The owner and
 * revision govern administrative changes; the incarnation prevents a deleted and recreated group
 * with the same machine ID from inheriting an in-flight query or cached result.</p>
 *
 * @param metaIndexId stable group machine ID
 * @param incarnationId immutable identity of this group incarnation
 * @param ownerSubjectId owning subject ID
 * @param displayName safe bounded name visible to users who may search one member
 * @param description safe bounded optional description
 * @param revision monotonic group definition revision
 * @param prefetchPages number of UI pages requested in the bounded candidate window, 1–10
 * @param members sorted unique physical memberships, at most 64
 */
public record CatalogMetaIndexRecord(
        String metaIndexId,
        String incarnationId,
        String ownerSubjectId,
        String displayName,
        String description,
        long revision,
        int prefetchPages,
        List<CatalogMetaIndexMember> members) {

    private static final int MAX_MEMBERS = 64;
    private static final int MAX_DESCRIPTION_LENGTH = 1_024;

    /**
     * Creates a validated, detached definition. Cross-record physical references are checked by
     * the enclosing catalog during publication and decoding.
     */
    public CatalogMetaIndexRecord {
        metaIndexId = CatalogValidation.validateMachineId(metaIndexId, "metaIndexId");
        incarnationId = CatalogValidation.validateReference(incarnationId, "incarnationId");
        ownerSubjectId = CatalogValidation.validateReference(ownerSubjectId, "ownerSubjectId");
        displayName = CatalogValidation.validateDisplayName(displayName, "displayName");
        CatalogValidation.rejectSecretMaterial(displayName, "displayName");
        description = Objects.requireNonNull(description, "description").trim();
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new ServerCatalogFormatException("Metaindex description exceeds the maximum length.");
        }
        for (int position = 0; position < description.length(); position++) {
            if (Character.isISOControl(description.charAt(position))) {
                throw new ServerCatalogFormatException("Metaindex description contains control characters.");
            }
        }
        CatalogValidation.rejectSecretMaterial(description, "description");
        revision = CatalogValidation.validateNonNegativeLong(revision, "revision");
        if (prefetchPages < 1 || prefetchPages > 10) {
            throw new ServerCatalogFormatException("prefetchPages must be between 1 and 10.");
        }
        Objects.requireNonNull(members, "members");
        if (members.size() > MAX_MEMBERS) {
            throw new ServerCatalogFormatException("Metaindex member limit exceeded.");
        }
        final ArrayList<CatalogMetaIndexMember> copy = new ArrayList<>(members);
        copy.sort(Comparator.comparing(CatalogMetaIndexMember::indexId));
        for (int position = 1; position < copy.size(); position++) {
            if (copy.get(position - 1).indexId().equals(copy.get(position).indexId())) {
                throw new ServerCatalogFormatException("Metaindex contains duplicate physical members.");
            }
        }
        members = List.copyOf(copy);
    }

    /**
     * Returns a new definition with the next revision and the supplied targeted membership list.
     *
     * @param replacementMembers complete new member list
     * @return definition with incremented revision
     * @throws ArithmeticException if the revision would overflow
     */
    public CatalogMetaIndexRecord withMembers(final List<CatalogMetaIndexMember> replacementMembers) {
        return new CatalogMetaIndexRecord(metaIndexId, incarnationId, ownerSubjectId,
                displayName, description, Math.addExact(revision, 1L), prefetchPages, replacementMembers);
    }

    /**
     * Returns a diagnostic summary without the owner, member identities, weights, or description.
     *
     * @return bounded redacted diagnostic text
     */
    @Override
    public String toString() {
        return "CatalogMetaIndexRecord[metaIndexId=" + metaIndexId
                + ",revision=" + revision + ",memberCount=" + members.size() + "]";
    }
}
