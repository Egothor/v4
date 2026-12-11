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

package org.egothor.server.internal.authorization;

import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;

/**
 * Per-index T7 authorization and regulated policy metadata.
 *
 * @param aclEntries per-index ACL entries
 * @param existenceHidingMode denial disclosure mode
 * @param acceptedAuthenticationPolicy accepted authentication policy
 * @param confidentialityLevelRegistry active confidentiality/classification levels
 * @param integrityLevelRegistry active integrity/trustworthiness levels
 * @param confidentialityPolicy index-level Bell-LaPadula policy
 * @param integrityPolicy index-level Biba policy
 * @param conflictPolicy index-level Chinese Wall policy
 */
public record IndexAuthorizationDescriptor(
        List<IndexAclEntry> aclEntries,
        ExistenceHidingMode existenceHidingMode,
        AcceptedAuthenticationPolicy acceptedAuthenticationPolicy,
        AuthorizationLevelRegistry confidentialityLevelRegistry,
        AuthorizationLevelRegistry integrityLevelRegistry,
        ConfidentialityPolicy confidentialityPolicy,
        IntegrityPolicy integrityPolicy,
        ConflictPolicy conflictPolicy) {

    /**
     * Creates a validated authorization descriptor.
     */
    public IndexAuthorizationDescriptor {
        Objects.requireNonNull(aclEntries, "aclEntries");
        if (aclEntries.size() > AuthorizationValidation.MAX_LIST_VALUES) {
            throw new ServerCatalogFormatException("aclEntries exceeds the maximum supported count.");
        }
        final TreeSet<String> principals = new TreeSet<>();
        for (final IndexAclEntry entry : aclEntries) {
            final String key = entry.principalKind().name() + '\u0000' + entry.principalId();
            if (!principals.add(key)) {
                throw new ServerCatalogFormatException("aclEntries contains duplicate principals.");
            }
        }
        aclEntries = List.copyOf(aclEntries);
        existenceHidingMode = Objects.requireNonNull(existenceHidingMode, "existenceHidingMode");
        acceptedAuthenticationPolicy = Objects.requireNonNull(
                acceptedAuthenticationPolicy,
                "acceptedAuthenticationPolicy");
        confidentialityLevelRegistry = Objects.requireNonNull(
                confidentialityLevelRegistry,
                "confidentialityLevelRegistry");
        integrityLevelRegistry = Objects.requireNonNull(integrityLevelRegistry, "integrityLevelRegistry");
        confidentialityPolicy = Objects.requireNonNull(confidentialityPolicy, "confidentialityPolicy");
        integrityPolicy = Objects.requireNonNull(integrityPolicy, "integrityPolicy");
        conflictPolicy = Objects.requireNonNull(conflictPolicy, "conflictPolicy");
    }

    /**
     * Creates an authorization descriptor with the default independent level registries.
     *
     * @param aclEntries per-index ACL entries
     * @param existenceHidingMode denial disclosure mode
     * @param acceptedAuthenticationPolicy accepted authentication policy
     * @param confidentialityPolicy index-level Bell-LaPadula policy
     * @param integrityPolicy index-level Biba policy
     * @param conflictPolicy index-level Chinese Wall policy
     */
    public IndexAuthorizationDescriptor(
            final List<IndexAclEntry> aclEntries,
            final ExistenceHidingMode existenceHidingMode,
            final AcceptedAuthenticationPolicy acceptedAuthenticationPolicy,
            final ConfidentialityPolicy confidentialityPolicy,
            final IntegrityPolicy integrityPolicy,
            final ConflictPolicy conflictPolicy) {
        this(
                aclEntries,
                existenceHidingMode,
                acceptedAuthenticationPolicy,
                AuthorizationLevelRegistry.defaultConfidentiality(),
                AuthorizationLevelRegistry.defaultIntegrity(),
                confidentialityPolicy,
                integrityPolicy,
                conflictPolicy);
    }

    /**
     * Returns a descriptor that grants no index ACL permissions by default.
     *
     * @return deny-by-default authorization descriptor
     */
    public static IndexAuthorizationDescriptor denyByDefault() {
        return new IndexAuthorizationDescriptor(
                List.of(),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                AuthorizationLevelRegistry.defaultConfidentiality(),
                AuthorizationLevelRegistry.defaultIntegrity(),
                ConfidentialityPolicy.disabled(),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled());
    }

    @Override
    public String toString() {
        return "IndexAuthorizationDescriptor[aclEntryCount=" + aclEntries.size()
                + ",existenceHidingMode=" + existenceHidingMode
                + ",confidentialityEnabled=" + confidentialityPolicy.enabled()
                + ",integrityEnabled=" + integrityPolicy.enabled()
                + ",conflictEnabled=" + conflictPolicy.enabled() + "]";
    }
}
