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

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Creates immutable non-persistent subject sessions.
 */
final class SubjectSessionFactory {

    SubjectSession create(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject,
            final AuthenticationMethod method,
            final String providerId,
            final Instant expiresAt,
            final AuthenticationRequest request,
            final Clock clock) {
        if (!subject.enabled()) {
            throw new SessionCreationException(AuthenticationFailureReason.SUBJECT_DISABLED);
        }
        int activeRank = request.requestedClearanceLabel() == null
                ? subject.maxClearanceRank()
                : request.requestedClearanceRank();
        String activeLabel = request.requestedClearanceLabel() == null
                ? subject.maxClearanceLabel()
                : request.requestedClearanceLabel();
        if (activeRank > subject.maxClearanceRank()) {
            throw new SessionCreationException(AuthenticationFailureReason.CLEARANCE_INVALID);
        }
        List<String> activeCompartments = request.requestedCompartments().isEmpty()
                ? subject.compartments()
                : request.requestedCompartments();
        for (final String compartment : activeCompartments) {
            if (!subject.compartments().contains(compartment)) {
                throw new SessionCreationException(AuthenticationFailureReason.CLEARANCE_INVALID);
            }
        }
        for (final SessionAssurancePolicyRecord policy : snapshot.sessionAssurancePolicies()) {
            if (policy.matches(method, providerId)) {
                if (policy.maxClearanceRank() < activeRank) {
                    activeRank = policy.maxClearanceRank();
                    activeLabel = policy.maxClearanceLabel();
                }
                if (!policy.allowedCompartments().isEmpty()) {
                    activeCompartments = intersection(activeCompartments, policy.allowedCompartments());
                }
            }
        }
        final Set<IdentityPermission> permissions = permissions(snapshot, subject);
        return new SubjectSession(
                "session-" + UUID.randomUUID(),
                subject.subjectId(),
                subject.securityDomainId(),
                method,
                providerId,
                Instant.now(clock),
                expiresAt,
                activeLabel,
                activeRank,
                activeCompartments,
                subject.integrityLabel(),
                subject.integrityRank(),
                subject.roleIds(),
                subject.groupIds(),
                permissions);
    }

    SubjectSession createDefault(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject,
            final AuthenticationMethod method,
            final String providerId,
            final Instant expiresAt,
            final Clock clock) {
        if (!subject.enabled()) {
            throw new SessionCreationException(AuthenticationFailureReason.SUBJECT_DISABLED);
        }
        int activeRank = subject.maxClearanceRank();
        String activeLabel = subject.maxClearanceLabel();
        List<String> activeCompartments = subject.compartments();
        for (final SessionAssurancePolicyRecord policy : snapshot.sessionAssurancePolicies()) {
            if (policy.matches(method, providerId)) {
                if (policy.maxClearanceRank() < activeRank) {
                    activeRank = policy.maxClearanceRank();
                    activeLabel = policy.maxClearanceLabel();
                }
                if (!policy.allowedCompartments().isEmpty()) {
                    activeCompartments = intersection(activeCompartments, policy.allowedCompartments());
                }
            }
        }
        return new SubjectSession(
                "session-" + UUID.randomUUID(),
                subject.subjectId(),
                subject.securityDomainId(),
                method,
                providerId,
                Instant.now(clock),
                expiresAt,
                activeLabel,
                activeRank,
                activeCompartments,
                subject.integrityLabel(),
                subject.integrityRank(),
                subject.roleIds(),
                subject.groupIds(),
                permissions(snapshot, subject));
    }

    static Set<IdentityPermission> permissions(
            final IdentityRepositorySnapshot snapshot,
            final IdentitySubjectRecord subject) {
        final EnumSet<IdentityPermission> permissions = EnumSet.noneOf(IdentityPermission.class);
        for (final String roleId : subject.roleIds()) {
            for (final IdentityRoleRecord role : snapshot.roles()) {
                if (role.enabled() && role.roleId().equals(roleId)) {
                    permissions.addAll(role.permissions());
                }
            }
        }
        return Set.copyOf(permissions);
    }

    private static List<String> intersection(
            final List<String> requested,
            final List<String> allowed) {
        final ArrayList<String> next = new ArrayList<>(requested.size());
        for (final String compartment : requested) {
            if (allowed.contains(compartment)) {
                next.add(compartment);
            }
        }
        return List.copyOf(next);
    }
}
