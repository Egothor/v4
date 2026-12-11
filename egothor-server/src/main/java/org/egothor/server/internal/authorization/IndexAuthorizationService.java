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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.identity.IdentityGroupRecord;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Pure T7 index authorization evaluator.
 *
 * <p>The service evaluates a T6 {@link SubjectSession} against one cataloged index and returns a
 * redacted non-persistent decision. It does not authenticate callers, create sessions, persist audit
 * events, open kernel indexes, or execute search/document/index operations.</p>
 */
public final class IndexAuthorizationService {

    /**
     * Creates a stateless index authorization evaluator.
     */
    public IndexAuthorizationService() {
    }

    /**
     * Evaluates one authorization request.
     *
     * @param request authorization request containing session, identity snapshot, index metadata, and operation
     * @return redacted non-persistent authorization decision
     */
    public AuthorizationDecision authorize(final AuthorizationRequest request) {
        final ArrayList<String> applied = new ArrayList<>(9);
        applied.add("session");
        final IdentitySubjectRecord subject = validateSession(request);
        if (subject == null) {
            return deny(request, applied, AuthorizationReasonCode.SESSION_INVALID, null);
        }
        if (!subject.enabled()) {
            return deny(request, applied, AuthorizationReasonCode.SUBJECT_DISABLED, null);
        }
        applied.add("state");
        final AuthorizationReasonCode stateDenial = evaluateState(request.index().state(), request.operation());
        if (stateDenial != null) {
            return deny(request, applied, stateDenial, null);
        }
        applied.add("accepted-authentication");
        if (!isAuthenticationAccepted(request)) {
            return deny(request, applied, AuthorizationReasonCode.AUTHENTICATION_METHOD_DENIED, null);
        }
        applied.add("bell-lapadula");
        final AuthorizationReasonCode blpDenial = evaluateConfidentiality(request);
        applied.add("biba");
        final AuthorizationReasonCode bibaDenial = evaluateIntegrity(request);
        if (blpDenial != null) {
            return deny(request, applied, blpDenial, null);
        }
        if (bibaDenial != null) {
            return deny(request, applied, bibaDenial, null);
        }
        applied.add("chinese-wall");
        final ConflictDecision conflictDecision = evaluateConflict(request);
        if (conflictDecision.denied()) {
            return deny(request, applied, AuthorizationReasonCode.CHINESE_WALL_DENIED, null);
        }
        applied.add("acl-rbac-owner-admin");
        final AuthorizationReasonCode aclDecision = evaluateAclRbacOwnerAdmin(request);
        if (aclDecision == AuthorizationReasonCode.OWNER_ALLOWED
                || aclDecision == AuthorizationReasonCode.ADMIN_ALLOWED
                || aclDecision == AuthorizationReasonCode.ALLOWED) {
            applied.add("operation");
            return allow(request, applied, aclDecision, conflictDecision.update());
        }
        return deny(request, applied, aclDecision, null);
    }

    private static IdentitySubjectRecord validateSession(final AuthorizationRequest request) {
        final SubjectSession session = request.session();
        final Instant expiresAt = session.expiresAt();
        if (expiresAt != null && !expiresAt.isAfter(request.requestedAt())) {
            return null;
        }
        final IdentitySubjectRecord subject = request.identitySnapshot().subject(session.subjectId());
        if (subject == null) {
            return null;
        }
        if (!subject.roleIds().equals(session.roleIds()) || !subject.groupIds().equals(session.groupIds())) {
            return null;
        }
        return subject;
    }

    private static AuthorizationReasonCode evaluateState(
            final CatalogIndexState state,
            final IndexOperation operation) {
        if (state == CatalogIndexState.OPEN) {
            return null;
        }
        if (state == CatalogIndexState.CLOSED) {
            if (operation == IndexOperation.INDEX_OPEN
                    || operation == IndexOperation.INDEX_DELETE_INDEX
                    || operation == IndexOperation.INDEX_MANAGE
                    || operation == IndexOperation.INDEX_CONFIGURE_SECURITY
                    || operation == IndexOperation.INDEX_CONFIGURE_PIPELINE
                    || operation == IndexOperation.INDEX_CONFIGURE_AUTOSTART
                    || operation == IndexOperation.INDEX_READ_METADATA
                    || operation == IndexOperation.INDEX_READ_DIAGNOSTICS) {
                return null;
            }
            return AuthorizationReasonCode.INDEX_STATE_DENIED;
        }
        if (state == CatalogIndexState.OFFLINE) {
            if (operation == IndexOperation.INDEX_MANAGE
                    || operation == IndexOperation.INDEX_DELETE_INDEX
                    || operation == IndexOperation.INDEX_CONFIGURE_SECURITY
                    || operation == IndexOperation.INDEX_CONFIGURE_AUTOSTART
                    || operation == IndexOperation.INDEX_READ_METADATA
                    || operation == IndexOperation.INDEX_READ_DIAGNOSTICS) {
                return null;
            }
            return AuthorizationReasonCode.INDEX_STATE_DENIED;
        }
        if (state == CatalogIndexState.ARCHIVED) {
            if (operation == IndexOperation.INDEX_RESTORE
                    || operation == IndexOperation.INDEX_DELETE_INDEX
                    || operation == IndexOperation.INDEX_MANAGE
                    || operation == IndexOperation.INDEX_CONFIGURE_SECURITY
                    || operation == IndexOperation.INDEX_CONFIGURE_PIPELINE
                    || operation == IndexOperation.INDEX_CONFIGURE_AUTOSTART
                    || operation == IndexOperation.INDEX_READ_METADATA) {
                return null;
            }
            return AuthorizationReasonCode.INDEX_STATE_DENIED;
        }
        return null;
    }

    private static boolean isAuthenticationAccepted(final AuthorizationRequest request) {
        final AcceptedAuthenticationPolicy policy = request.index()
                .security()
                .authorization()
                .acceptedAuthenticationPolicy();
        final AuthorizationAuthenticationContext context = request.authenticationContext();
        if (!policy.allowedProviderIds().isEmpty()
                && !policy.allowedProviderIds().contains(request.session().providerId())) {
            return false;
        }
        if (!policy.allowedProviderKindIds().isEmpty()
                && (context.providerKindId() == null
                || !policy.allowedProviderKindIds().contains(context.providerKindId()))) {
            return false;
        }
        if (!policy.allowedAuthenticationMethods().isEmpty()
                && !policy.allowedAuthenticationMethods().contains(request.session().authenticationMethod())) {
            return false;
        }
        if (!policy.allowedEvidenceSchemaIds().isEmpty()
                && (context.evidenceSchemaId() == null
                || !policy.allowedEvidenceSchemaIds().contains(context.evidenceSchemaId()))) {
            return false;
        }
        if (context.assuranceRank() < policy.minimumAssuranceRank()) {
            return false;
        }
        if (policy.requireMfa() && !context.mfaSatisfied()) {
            return false;
        }
        if (!policy.allowDevelopmentProviders() && context.developmentProvider()) {
            return false;
        }
        if (policy.requireProductionEligibleProvider() && !context.productionEligibleProvider()) {
            return false;
        }
        if (policy.rejectPublicProviders() && context.publicProvider()) {
            return false;
        }
        return !policy.serviceOnly() || context.servicePrincipal();
    }

    private static AuthorizationReasonCode evaluateConfidentiality(final AuthorizationRequest request) {
        final ConfidentialityPolicy policy = request.index().security().authorization().confidentialityPolicy();
        if (!policy.enabled()) {
            return null;
        }
        final AuthorizationLevelRegistry registry = request.index()
                .security()
                .authorization()
                .confidentialityLevelRegistry();
        final int sessionRank = registry.resolveRank(request.session().activeClearanceLabel());
        final int indexRank = registry.resolveRank(policy.classificationLabel());
        if (policy.compartmentRule() == CompartmentRule.REQUIRE_ALL
                && !request.session().activeCompartments().containsAll(policy.compartments())) {
            return AuthorizationReasonCode.BLP_READ_DENIED;
        }
        if (isReadLike(request.operation())) {
            if (policy.readRule() == ConfidentialityReadRule.READ_DISABLED) {
                return AuthorizationReasonCode.BLP_READ_DENIED;
            }
            if (policy.readRule() == ConfidentialityReadRule.NO_READ_UP
                    && sessionRank < indexRank) {
                return AuthorizationReasonCode.BLP_READ_DENIED;
            }
            if (policy.readRule() == ConfidentialityReadRule.SAME_LEVEL_READ
                    && sessionRank != indexRank) {
                return AuthorizationReasonCode.BLP_READ_DENIED;
            }
        }
        if (isWriteLike(request.operation())) {
            if (policy.writeRule() == ConfidentialityWriteRule.WRITE_DISABLED) {
                return AuthorizationReasonCode.BLP_WRITE_DENIED;
            }
            if (policy.writeRule() == ConfidentialityWriteRule.TRUSTED_WRITE_ONLY
                    && !request.trustedWriteContext()) {
                return AuthorizationReasonCode.BLP_WRITE_DENIED;
            }
            if (policy.writeRule() == ConfidentialityWriteRule.SAME_LEVEL_WRITE
                    && sessionRank != indexRank) {
                return AuthorizationReasonCode.BLP_WRITE_DENIED;
            }
            if (policy.writeRule() == ConfidentialityWriteRule.NO_WRITE_DOWN) {
                if (request.sourceClassificationRank() == null) {
                    return AuthorizationReasonCode.BLP_WRITE_DENIED;
                }
                if (request.sourceClassificationRank() > indexRank) {
                    return AuthorizationReasonCode.BLP_WRITE_DENIED;
                }
            }
        }
        return null;
    }

    private static AuthorizationReasonCode evaluateIntegrity(final AuthorizationRequest request) {
        final IntegrityPolicy policy = request.index().security().authorization().integrityPolicy();
        if (!policy.enabled()) {
            return null;
        }
        final AuthorizationLevelRegistry registry = request.index().security().authorization().integrityLevelRegistry();
        final int sessionRank = registry.resolveRank(request.session().integrityLabel());
        final int indexRank = registry.resolveRank(policy.integrityLabel());
        if (isReadLike(request.operation())) {
            if (policy.readRule() == IntegrityReadRule.NO_READ_DOWN
                    && sessionRank > indexRank) {
                return AuthorizationReasonCode.BIBA_READ_DENIED;
            }
            if (policy.readRule() == IntegrityReadRule.SAME_LEVEL_READ
                    && sessionRank != indexRank) {
                return AuthorizationReasonCode.BIBA_READ_DENIED;
            }
        }
        if (isWriteLike(request.operation())) {
            if (policy.writeRule() == IntegrityWriteRule.WRITE_DISABLED) {
                return AuthorizationReasonCode.BIBA_WRITE_DENIED;
            }
            if (policy.writeRule() == IntegrityWriteRule.TRUSTED_WRITE_ONLY
                    && !request.trustedWriteContext()) {
                return AuthorizationReasonCode.BIBA_WRITE_DENIED;
            }
            if (policy.writeRule() == IntegrityWriteRule.SAME_LEVEL_WRITE
                    && sessionRank != indexRank) {
                return AuthorizationReasonCode.BIBA_WRITE_DENIED;
            }
            if (policy.writeRule() == IntegrityWriteRule.NO_WRITE_UP
                    && sessionRank < indexRank) {
                return AuthorizationReasonCode.BIBA_WRITE_DENIED;
            }
            if (policy.trustedIngestRequired() && !request.trustedIngestContext()) {
                return AuthorizationReasonCode.BIBA_WRITE_DENIED;
            }
            if (!policy.allowedIngestProfiles().isEmpty()
                    && (request.ingestTrustProfile() == null
                    || !policy.allowedIngestProfiles().contains(request.ingestTrustProfile()))) {
                return AuthorizationReasonCode.BIBA_WRITE_DENIED;
            }
        }
        return null;
    }

    private static ConflictDecision evaluateConflict(final AuthorizationRequest request) {
        final ConflictPolicy policy = request.index().security().authorization().conflictPolicy();
        if (!policy.enabled()) {
            return new ConflictDecision(false, null);
        }
        final String priorGroup = request.conflictContext().activeAssignments().get(policy.conflictClass());
        if (priorGroup == null) {
            return new ConflictDecision(false, new ConflictStateUpdate(policy.conflictClass(), policy.conflictGroup()));
        }
        if (priorGroup.equals(policy.conflictGroup())) {
            return new ConflictDecision(false, null);
        }
        return new ConflictDecision(true, null);
    }

    private static AuthorizationReasonCode evaluateAclRbacOwnerAdmin(final AuthorizationRequest request) {
        final IndexAclPermission required = requiredAclPermission(request.operation());
        if (request.operation() == IndexOperation.INDEX_DELETE_BY_QUERY) {
            if (hasAclPermission(request, required)
                    || request.session().identityPermissions().contains(IdentityPermission.INDEX_DELETE_BY_QUERY)) {
                return AuthorizationReasonCode.ALLOWED;
            }
            return AuthorizationReasonCode.DELETE_BY_QUERY_PERMISSION_REQUIRED;
        }
        if (request.index().ownerSubjectId().equals(request.session().subjectId())
                && request.operation() != IndexOperation.INDEX_CONFIGURE_AUTOSTART) {
            return AuthorizationReasonCode.OWNER_ALLOWED;
        }
        if (isAdminAllowed(request)) {
            return AuthorizationReasonCode.ADMIN_ALLOWED;
        }
        if (hasAclPermission(request, required)) {
            return AuthorizationReasonCode.ALLOWED;
        }
        if (hasIdentityPermission(request.session().identityPermissions(), request.operation())) {
            return AuthorizationReasonCode.ALLOWED;
        }
        return AuthorizationReasonCode.OPERATION_PERMISSION_DENIED;
    }

    private static boolean isAdminAllowed(final AuthorizationRequest request) {
        if (!isAdministrativeOperation(request.operation())) {
            return false;
        }
        final Set<IdentityPermission> permissions = request.session().identityPermissions();
        if (request.operation() == IndexOperation.INDEX_CONFIGURE_SECURITY) {
            return permissions.contains(IdentityPermission.SECURITY_ADMIN)
                    || permissions.contains(IdentityPermission.SERVER_ADMIN);
        }
        return permissions.contains(IdentityPermission.SERVER_ADMIN)
                || permissions.contains(IdentityPermission.SECURITY_ADMIN)
                || permissions.contains(IdentityPermission.INDEX_MANAGE);
    }

    private static boolean isAdministrativeOperation(final IndexOperation operation) {
        return operation == IndexOperation.INDEX_OPEN
                || operation == IndexOperation.INDEX_CLOSE
                || operation == IndexOperation.INDEX_ARCHIVE
                || operation == IndexOperation.INDEX_DELETE_INDEX
                || operation == IndexOperation.INDEX_RESTORE
                || operation == IndexOperation.INDEX_MANAGE
                || operation == IndexOperation.INDEX_CONFIGURE_SECURITY
                || operation == IndexOperation.INDEX_CONFIGURE_PIPELINE
                || operation == IndexOperation.INDEX_CONFIGURE_AUTOSTART
                || operation == IndexOperation.INDEX_READ_DIAGNOSTICS
                || operation == IndexOperation.INDEX_EXPORT_SUPPORT_BUNDLE;
    }

    private static boolean hasAclPermission(
            final AuthorizationRequest request,
            final IndexAclPermission required) {
        final IdentityRepositorySnapshot snapshot = request.identitySnapshot();
        final SubjectSession session = request.session();
        for (final IndexAclEntry entry : request.index().security().authorization().aclEntries()) {
            if (entry.enabled() && entry.permissions().contains(required)) {
                if (!principalExists(snapshot, entry)) {
                    return false;
                }
                if (matches(session, entry)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean principalExists(final IdentityRepositorySnapshot snapshot, final IndexAclEntry entry) {
        if (entry.principalKind() == AclPrincipalKind.SUBJECT) {
            final IdentitySubjectRecord subject = snapshot.subject(entry.principalId());
            return subject != null && subject.enabled();
        }
        if (entry.principalKind() == AclPrincipalKind.GROUP) {
            for (final IdentityGroupRecord group : snapshot.groups()) {
                if (group.groupId().equals(entry.principalId())) {
                    return group.enabled();
                }
            }
            return false;
        }
        for (final IdentityRoleRecord role : snapshot.roles()) {
            if (role.roleId().equals(entry.principalId())) {
                return role.enabled();
            }
        }
        return false;
    }

    private static boolean matches(final SubjectSession session, final IndexAclEntry entry) {
        if (entry.principalKind() == AclPrincipalKind.SUBJECT) {
            return session.subjectId().equals(entry.principalId());
        }
        if (entry.principalKind() == AclPrincipalKind.GROUP) {
            return session.groupIds().contains(entry.principalId());
        }
        return session.roleIds().contains(entry.principalId());
    }

    private static boolean hasIdentityPermission(
            final Set<IdentityPermission> permissions,
            final IndexOperation operation) {
        return switch (operation) {
            case INDEX_SEARCH, INDEX_READ_METADATA, INDEX_READ_DOCUMENT -> permissions.contains(IdentityPermission.INDEX_READ);
            case INDEX_ADD_DOCUMENT, INDEX_UPDATE_DOCUMENT -> permissions.contains(IdentityPermission.INDEX_WRITE);
            case INDEX_DELETE_DOCUMENT -> permissions.contains(IdentityPermission.INDEX_DELETE);
            case INDEX_DELETE_BY_QUERY -> permissions.contains(IdentityPermission.INDEX_DELETE_BY_QUERY);
            case INDEX_OPEN, INDEX_CLOSE, INDEX_ARCHIVE, INDEX_DELETE_INDEX, INDEX_RESTORE, INDEX_MANAGE ->
                    permissions.contains(IdentityPermission.INDEX_MANAGE);
            case INDEX_CONFIGURE_SECURITY -> permissions.contains(IdentityPermission.SECURITY_ADMIN);
            case INDEX_CONFIGURE_PIPELINE -> permissions.contains(IdentityPermission.PIPELINE_MANAGE)
                    || permissions.contains(IdentityPermission.INDEX_MANAGE);
            case INDEX_CONFIGURE_AUTOSTART -> permissions.contains(IdentityPermission.INDEX_CONFIGURE_AUTOSTART)
                    || permissions.contains(IdentityPermission.INDEX_MANAGE);
            case INDEX_READ_DIAGNOSTICS, INDEX_EXPORT_SUPPORT_BUNDLE ->
                    permissions.contains(IdentityPermission.DIAGNOSTICS_READ)
                            || permissions.contains(IdentityPermission.INDEX_READ);
        };
    }

    private static IndexAclPermission requiredAclPermission(final IndexOperation operation) {
        return IndexAclPermission.valueOf(operation.name());
    }

    private static boolean isReadLike(final IndexOperation operation) {
        return operation == IndexOperation.INDEX_SEARCH
                || operation == IndexOperation.INDEX_READ_METADATA
                || operation == IndexOperation.INDEX_READ_DOCUMENT
                || operation == IndexOperation.INDEX_READ_DIAGNOSTICS
                || operation == IndexOperation.INDEX_EXPORT_SUPPORT_BUNDLE;
    }

    private static boolean isWriteLike(final IndexOperation operation) {
        return operation == IndexOperation.INDEX_ADD_DOCUMENT
                || operation == IndexOperation.INDEX_UPDATE_DOCUMENT
                || operation == IndexOperation.INDEX_DELETE_DOCUMENT
                || operation == IndexOperation.INDEX_DELETE_BY_QUERY;
    }

    private static AuthorizationDecision allow(
            final AuthorizationRequest request,
            final List<String> applied,
            final AuthorizationReasonCode reasonCode,
            final ConflictStateUpdate update) {
        applied.add("decision-record");
        return new AuthorizationDecision(
                AuthorizationOutcome.ALLOW,
                reasonCode,
                applied,
                update,
                redactedRecord(request, AuthorizationOutcome.ALLOW, reasonCode));
    }

    private static AuthorizationDecision deny(
            final AuthorizationRequest request,
            final List<String> applied,
            final AuthorizationReasonCode reasonCode,
            final ConflictStateUpdate update) {
        applied.add("decision-record");
        final ExistenceHidingMode mode = request.index().security().authorization().existenceHidingMode();
        if (mode == ExistenceHidingMode.HIDE_AS_NOT_FOUND) {
            return new AuthorizationDecision(
                    AuthorizationOutcome.HIDE,
                    AuthorizationReasonCode.EXISTENCE_HIDDEN,
                    applied,
                    update,
                    redactedRecord(request, AuthorizationOutcome.HIDE, AuthorizationReasonCode.EXISTENCE_HIDDEN));
        }
        return new AuthorizationDecision(
                AuthorizationOutcome.DENY,
                reasonCode,
                applied,
                update,
                redactedRecord(request, AuthorizationOutcome.DENY, reasonCode));
    }

    private static String redactedRecord(
            final AuthorizationRequest request,
            final AuthorizationOutcome outcome,
            final AuthorizationReasonCode reasonCode) {
        final String requestId = request.requestId() == null ? "none" : request.requestId();
        return "az-v1-o-" + outcome.name().toLowerCase(java.util.Locale.ROOT)
                + "-r-" + reasonCode.name().toLowerCase(java.util.Locale.ROOT)
                + "-op-" + request.operation().name().toLowerCase(java.util.Locale.ROOT)
                + "-lf-" + (levelFallbackOccurred(request) ? "yes" : "no")
                + "-req-" + requestId;
    }

    private static boolean levelFallbackOccurred(final AuthorizationRequest request) {
        final IndexAuthorizationDescriptor descriptor = request.index().security().authorization();
        if (descriptor.confidentialityPolicy().enabled()) {
            final AuthorizationLevelRegistry registry = descriptor.confidentialityLevelRegistry();
            if (registry.resolvesToAnonymousFallback(request.session().activeClearanceLabel())
                    || registry.resolvesToAnonymousFallback(descriptor.confidentialityPolicy().classificationLabel())) {
                return true;
            }
        }
        if (descriptor.integrityPolicy().enabled()) {
            final AuthorizationLevelRegistry registry = descriptor.integrityLevelRegistry();
            return registry.resolvesToAnonymousFallback(request.session().integrityLabel())
                    || registry.resolvesToAnonymousFallback(descriptor.integrityPolicy().integrityLabel());
        }
        return false;
    }

    private record ConflictDecision(boolean denied, ConflictStateUpdate update) {
    }
}
