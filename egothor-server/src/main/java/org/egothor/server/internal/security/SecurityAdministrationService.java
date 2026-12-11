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

package org.egothor.server.internal.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.egothor.server.internal.audit.BoundedAuditReadResult;
import org.egothor.server.internal.audit.BoundedAuditReadService;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.AuthorizationRequest;
import org.egothor.server.internal.authorization.AuthorizationLevelRecord;
import org.egothor.server.internal.authorization.AuthorizationLevelRegistry;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.IndexAclEntry;
import org.egothor.server.internal.authorization.IndexAclPermission;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.authorization.PhysicalIndexExecutionContext;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogKeyReferenceRecord;
import org.egothor.server.internal.catalog.CatalogKeyReferenceState;
import org.egothor.server.internal.catalog.CatalogKeyUsageReference;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.catalog.ServerCatalogFormatException;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.ApiKeyCredentialSummary;
import org.egothor.server.internal.identity.DocumentServerDomainPermissionPolicyRecord;
import org.egothor.server.internal.identity.DocumentServerPermissionGrantRecord;
import org.egothor.server.internal.identity.IdentityGroupRecord;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.IdentityRepository;
import org.egothor.server.internal.identity.IdentityRepositoryFormatException;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.IdentityRoleRecord;
import org.egothor.server.internal.identity.IdentitySubjectRecord;
import org.egothor.server.internal.identity.SessionAssurancePolicyRecord;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.identity.TransportAuthenticationFacade;
import org.egothor.server.internal.identity.ExternalIdentityBindingAdministrationRequest;
import org.egothor.server.internal.identity.ExternalIdentityBindingAdministrationService;
import org.egothor.server.internal.identity.ExternalIdentityBindingAdministrationSummary;
import org.egothor.server.internal.identity.ExternalEnrollmentAdministrationResult;
import org.egothor.server.internal.identity.ExternalEnrollmentAdministrationStatus;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyAdministrationRequest;
import org.egothor.server.internal.identity.ExternalEnrollmentPolicyAdministrationSummary;
import org.egothor.server.internal.identity.ExternalEnrollmentService;
import org.egothor.server.internal.identity.ExternalEnrollmentSimulationSummary;
import org.egothor.server.internal.identity.PendingExternalEnrollmentAdministrationSummary;
import org.egothor.server.internal.index.IndexOwnerAdministrationService;
import org.egothor.server.internal.index.PhysicalIndexAccessDeniedException;
import org.egothor.server.internal.index.IndexSecurityMutationAccess;
import org.egothor.server.internal.metaindex.SearchTargetAccess;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.KeyReference;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;
import org.egothor.server.internal.secrets.MonitoredKeyImportDiagnostic;
import org.egothor.server.internal.secrets.MonitoredKeyImportResult;
import org.egothor.server.internal.secrets.MonitoredKeyImportService;
import org.egothor.server.internal.secrets.MonitoredKeyImportStatus;
import org.egothor.server.internal.secrets.SecretLifecycleResult;
import org.egothor.server.internal.secrets.SecretLifecycleCapabilities;
import org.egothor.server.internal.secrets.SecretLifecycleStatus;
import org.egothor.server.internal.secrets.SecretProvider;
import org.egothor.server.internal.secrets.SecretProviderException;
import org.egothor.server.internal.secrets.SecretProviderRegistry;

/**
 * Internal T14 service substrate for security administration.
 *
 * <p>The service is a product/control-plane component only. It does not expose HTTP endpoints,
 * transport DTOs, OpenAPI contracts, frontend behavior, key material, raw audit segments, kernel
 * internals, resident internals, or persistent-file parsing. All mutating operations first verify
 * that the caller has {@link IdentityPermission#SECURITY_ADMIN} or
 * {@link IdentityPermission#SERVER_ADMIN}; target lookup happens only after that authorization gate
 * so unauthorized callers do not learn whether a subject, role, group, index, or policy object
 * exists.</p>
 */
public final class SecurityAdministrationService {

    private static final String API_KEY_VERIFIER_REFERENCE_PREFIX = "api-key-";
    private static final String LOCAL_TOTP_REFERENCE_PREFIX = "mfa-totp-";

    private final IdentityRepository identityRepository;
    private final IndexCatalogRegistry catalogRegistry;
    private final IndexSecurityMutationAccess indexSecurityMutationAccess;
    private final IndexAuthorizationService indexAuthorizationService = new IndexAuthorizationService();
    private final SecurityAdministrationAuditSink auditSink;
    private final Clock clock;
    private final IndexOwnerAdministrationService ownerAdministrationService;
    private final SecretProviderRegistry secretProviderRegistry;
    private final MonitoredKeyImportService keyImportService;
    private final BoundedAuditReadService auditReadService;
    private final ExternalIdentityBindingAdministrationService externalBindingService;
    private final ExternalEnrollmentService externalEnrollmentService;
    private final TransportAuthenticationFacade transportAuthenticationFacade;

    /**
     * Creates a security-administration service.
     *
     * @param identityRepository identity repository used for subject, role, and clearance metadata
     * @param catalogRegistry catalog registry used for index ACL and security metadata
     * @param auditSink redacted audit sink, or {@code null} for an explicit no-op sink
     * @param clock event clock
     * @param indexSecurityMutationAccess physical index lock and catalog publication access
     */
    public SecurityAdministrationService(
            final IdentityRepository identityRepository,
            final IndexCatalogRegistry catalogRegistry,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock,
            final IndexSecurityMutationAccess indexSecurityMutationAccess) {
        this.identityRepository = Objects.requireNonNull(identityRepository, "identityRepository");
        this.catalogRegistry = Objects.requireNonNull(catalogRegistry, "catalogRegistry");
        this.indexSecurityMutationAccess = Objects.requireNonNull(indexSecurityMutationAccess,
                "indexSecurityMutationAccess");
        this.auditSink = auditSink == null ? SecurityAdministrationAuditSink.noOp() : auditSink;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.ownerAdministrationService = null;
        this.secretProviderRegistry = null;
        this.keyImportService = null;
        this.auditReadService = null;
        this.externalBindingService = new ExternalIdentityBindingAdministrationService(
                this.identityRepository,
                this.clock);
        this.externalEnrollmentService = new ExternalEnrollmentService(
                this.identityRepository,
                this.clock,
                this.auditSink);
        this.transportAuthenticationFacade = null;
    }

    /**
     * Creates a security-administration service with operational earlier-layer substrates.
     *
     * @param identityRepository identity repository used for subject, role, and clearance metadata
     * @param catalogRegistry catalog registry used for index ACL and security metadata
     * @param auditSink redacted audit sink, or {@code null} for an explicit no-op sink
     * @param clock event clock
     * @param ownerAdministrationService T10 owner-transfer facade, or {@code null}
     * @param secretProviderRegistry T5 provider registry, or {@code null}
     * @param keyImportService monitored import service, or {@code null}
     * @param auditReadService bounded T8 read service, or {@code null}
     * @param indexSecurityMutationAccess physical index lock and catalog publication access
     */
    public SecurityAdministrationService(
            final IdentityRepository identityRepository,
            final IndexCatalogRegistry catalogRegistry,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock,
            final IndexOwnerAdministrationService ownerAdministrationService,
            final SecretProviderRegistry secretProviderRegistry,
            final MonitoredKeyImportService keyImportService,
            final BoundedAuditReadService auditReadService,
            final IndexSecurityMutationAccess indexSecurityMutationAccess) {
        this(
                identityRepository,
                catalogRegistry,
                auditSink,
                clock,
                ownerAdministrationService,
                secretProviderRegistry,
                keyImportService,
                auditReadService,
                null,
                indexSecurityMutationAccess);
    }

    /**
     * Creates a security-administration service with operational earlier-layer substrates and
     * route-backed API-key lifecycle issuance support.
     *
     * @param identityRepository identity repository used for subject, role, and clearance metadata
     * @param catalogRegistry catalog registry used for index ACL and security metadata
     * @param auditSink redacted audit sink, or {@code null} for an explicit no-op sink
     * @param clock event clock
     * @param ownerAdministrationService T10 owner-transfer facade, or {@code null}
     * @param secretProviderRegistry T5 provider registry, or {@code null}
     * @param keyImportService monitored import service, or {@code null}
     * @param auditReadService bounded T8 read service, or {@code null}
     * @param transportAuthenticationFacade transport authentication facade for API-key issuance
     * @param indexSecurityMutationAccess physical index lock and catalog publication access
     */
    public SecurityAdministrationService(
            final IdentityRepository identityRepository,
            final IndexCatalogRegistry catalogRegistry,
            final SecurityAdministrationAuditSink auditSink,
            final Clock clock,
            final IndexOwnerAdministrationService ownerAdministrationService,
            final SecretProviderRegistry secretProviderRegistry,
            final MonitoredKeyImportService keyImportService,
            final BoundedAuditReadService auditReadService,
            final TransportAuthenticationFacade transportAuthenticationFacade,
            final IndexSecurityMutationAccess indexSecurityMutationAccess) {
        this.identityRepository = Objects.requireNonNull(identityRepository, "identityRepository");
        this.catalogRegistry = Objects.requireNonNull(catalogRegistry, "catalogRegistry");
        this.indexSecurityMutationAccess = Objects.requireNonNull(indexSecurityMutationAccess,
                "indexSecurityMutationAccess");
        this.auditSink = auditSink == null ? SecurityAdministrationAuditSink.noOp() : auditSink;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.ownerAdministrationService = ownerAdministrationService;
        this.secretProviderRegistry = secretProviderRegistry;
        this.keyImportService = keyImportService;
        this.auditReadService = auditReadService;
        this.externalBindingService = new ExternalIdentityBindingAdministrationService(
                this.identityRepository,
                this.clock);
        this.externalEnrollmentService = new ExternalEnrollmentService(
                this.identityRepository,
                this.clock,
                this.auditSink);
        this.transportAuthenticationFacade = transportAuthenticationFacade;
    }

    /**
     * Creates a local subject if the current identity repository supports local subject metadata.
     *
     * @param actor authenticated caller
     * @param subject subject record to create
     * @return aggregate operation result
     */
    public SecurityAdministrationResult createSubject(
            final SubjectSession actor,
            final IdentitySubjectRecord subject) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.CREATE_SUBJECT, "subject", "hidden");
        }
        final IdentitySubjectRecord value = Objects.requireNonNull(subject, "subject");
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.CREATE_SUBJECT,
                "subject",
                value.subjectId(),
                () -> identityRepository.createSubject(value));
    }

    /**
     * Lists safe local subject metadata.
     *
     * @param actor authenticated caller
     * @return safe subject inventory
     */
    public SecurityAdministrationIdentityInventoryResult listSubjects(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.LIST_SUBJECTS,
                    "subject",
                    "hidden");
            return new SecurityAdministrationIdentityInventoryResult(result, List.of(), List.of(), List.of(), List.of());
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final ArrayList<SecurityAdministrationSubjectSummary> subjects = new ArrayList<>(snapshot.subjects().size());
        for (final IdentitySubjectRecord subject : snapshot.subjects()) {
            subjects.add(subjectSummary(subject));
        }
        subjects.sort(java.util.Comparator.comparing(SecurityAdministrationSubjectSummary::subjectId));
        audit(SecurityAdministrationOperation.LIST_SUBJECTS, actor, "subject", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(subjects.size())));
        return new SecurityAdministrationIdentityInventoryResult(
                SecurityAdministrationResult.success(subjects.size()),
                subjects,
                List.of(),
                List.of(),
                List.of());
    }

    /**
     * Disables a local subject.
     *
     * @param actor authenticated caller
     * @param subjectId subject identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult disableSubject(final SubjectSession actor, final String subjectId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.DISABLE_SUBJECT, "subject", "hidden");
        }
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.DISABLE_SUBJECT,
                "subject",
                subjectId,
                () -> identityRepository.disableSubject(subjectId));
    }

    /**
     * Creates a local group.
     *
     * @param actor authenticated caller
     * @param group group record to create
     * @return aggregate operation result
     */
    public SecurityAdministrationResult createGroup(final SubjectSession actor, final IdentityGroupRecord group) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.CREATE_GROUP, "group", "hidden");
        }
        final IdentityGroupRecord value = Objects.requireNonNull(group, "group");
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.CREATE_GROUP,
                "group",
                value.groupId(),
                () -> identityRepository.createGroup(value));
    }

    /**
     * Lists safe local group metadata and membership.
     *
     * @param actor authenticated caller
     * @return safe group inventory
     */
    public SecurityAdministrationIdentityInventoryResult listGroups(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.LIST_GROUPS,
                    "group",
                    "hidden");
            return new SecurityAdministrationIdentityInventoryResult(result, List.of(), List.of(), List.of(), List.of());
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final ArrayList<SecurityAdministrationGroupSummary> groups = new ArrayList<>(snapshot.groups().size());
        for (final IdentityGroupRecord group : snapshot.groups()) {
            groups.add(groupSummary(snapshot, group));
        }
        groups.sort(java.util.Comparator.comparing(SecurityAdministrationGroupSummary::groupId));
        audit(SecurityAdministrationOperation.LIST_GROUPS, actor, "group", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(groups.size())));
        return new SecurityAdministrationIdentityInventoryResult(
                SecurityAdministrationResult.success(groups.size()),
                List.of(),
                groups,
                List.of(),
                List.of());
    }

    /**
     * Disables a local group.
     *
     * @param actor authenticated caller
     * @param groupId group identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult disableGroup(final SubjectSession actor, final String groupId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.DISABLE_GROUP, "group", "hidden");
        }
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.DISABLE_GROUP,
                "group",
                groupId,
                () -> identityRepository.disableGroup(groupId));
    }

    /**
     * Adds an enabled subject to an enabled local group.
     *
     * @param actor authenticated caller
     * @param subjectId subject identifier
     * @param groupId group identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult addSubjectToGroup(
            final SubjectSession actor,
            final String subjectId,
            final String groupId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.ADD_SUBJECT_TO_GROUP, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        final IdentityGroupRecord group = group(snapshot, groupId);
        if (subject == null || !subject.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.ADD_SUBJECT_TO_GROUP, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        if (group == null || !group.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.ADD_SUBJECT_TO_GROUP, "group", "hidden",
                    SecurityAdministrationReason.GROUP_UNAVAILABLE);
        }
        if (subject.groupIds().contains(group.groupId())) {
            return success(actor, SecurityAdministrationOperation.ADD_SUBJECT_TO_GROUP, "subject", subject.subjectId(), 0);
        }
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.ADD_SUBJECT_TO_GROUP,
                "subject",
                subject.subjectId(),
                () -> identityRepository.assignSubjectToGroup(subject.subjectId(), group.groupId()));
    }

    /**
     * Removes a local group assignment from an enabled subject.
     *
     * @param actor authenticated caller
     * @param subjectId subject identifier
     * @param groupId group identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult removeSubjectFromGroup(
            final SubjectSession actor,
            final String subjectId,
            final String groupId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.REMOVE_SUBJECT_FROM_GROUP, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null || !subject.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.REMOVE_SUBJECT_FROM_GROUP, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        final ArrayList<String> nextGroups = new ArrayList<>(subject.groupIds());
        if (!nextGroups.remove(groupId)) {
            return success(
                    actor,
                    SecurityAdministrationOperation.REMOVE_SUBJECT_FROM_GROUP,
                    "subject",
                    subject.subjectId(),
                    0);
        }
        final IdentitySubjectRecord replacement = new IdentitySubjectRecord(
                subject.subjectId(),
                subject.enabled(),
                subject.displayName(),
                subject.description(),
                subject.securityDomainId(),
                subject.maxClearanceLabel(),
                subject.maxClearanceRank(),
                subject.compartments(),
                subject.integrityLabel(),
                subject.integrityRank(),
                subject.roleIds(),
                nextGroups,
                subject.principalAliases(),
                subject.contactValue(),
                subject.extensionAttributes());
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.REMOVE_SUBJECT_FROM_GROUP,
                "subject",
                subject.subjectId(),
                () -> identityRepository.updateSubject(replacement));
    }

    /**
     * Creates a role.
     *
     * @param actor authenticated caller
     * @param role role record
     * @return aggregate operation result
     */
    public SecurityAdministrationResult createRole(final SubjectSession actor, final IdentityRoleRecord role) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.CREATE_ROLE, "role", "hidden");
        }
        final IdentityRoleRecord value = Objects.requireNonNull(role, "role");
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.CREATE_ROLE,
                "role",
                value.roleId(),
                () -> identityRepository.createRole(value));
    }

    /**
     * Lists safe local role metadata.
     *
     * @param actor authenticated caller
     * @return safe role inventory
     */
    public SecurityAdministrationIdentityInventoryResult listRoles(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.LIST_ROLES,
                    "role",
                    "hidden");
            return new SecurityAdministrationIdentityInventoryResult(result, List.of(), List.of(), List.of(), List.of());
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final ArrayList<SecurityAdministrationRoleSummary> roles = new ArrayList<>(snapshot.roles().size());
        for (final IdentityRoleRecord role : snapshot.roles()) {
            roles.add(roleSummary(role));
        }
        roles.sort(java.util.Comparator.comparing(SecurityAdministrationRoleSummary::roleId));
        audit(SecurityAdministrationOperation.LIST_ROLES, actor, "role", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(roles.size())));
        return new SecurityAdministrationIdentityInventoryResult(
                SecurityAdministrationResult.success(roles.size()),
                List.of(),
                List.of(),
                roles,
                List.of());
    }

    /**
     * Lists the closed identity permission catalog.
     *
     * @param actor authenticated caller
     * @return safe permission catalog
     */
    public SecurityAdministrationIdentityInventoryResult listPermissionCatalog(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.LIST_PERMISSIONS,
                    "permission",
                    "hidden");
            return new SecurityAdministrationIdentityInventoryResult(result, List.of(), List.of(), List.of(), List.of());
        }
        final IdentityPermission[] values = IdentityPermission.values();
        final ArrayList<String> permissions = new ArrayList<>(values.length);
        for (final IdentityPermission permission : values) {
            permissions.add(permission.name());
        }
        permissions.sort(String::compareTo);
        audit(SecurityAdministrationOperation.LIST_PERMISSIONS, actor, "permission", "catalog",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(permissions.size())));
        return new SecurityAdministrationIdentityInventoryResult(
                SecurityAdministrationResult.success(permissions.size()),
                List.of(),
                List.of(),
                List.of(),
                permissions);
    }

    /**
     * Reads one document-server domain permission policy through the security-administration gate.
     *
     * @param actor authenticated administrator
     * @param domainId document-store domain identifier
     * @return safe policy result
     */
    public SecurityAdministrationDocumentServerPermissionPolicyResult readDocumentServerPermissionPolicy(
            final SubjectSession actor,
            final String domainId) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.READ_DOCUMENT_SERVER_PERMISSION_POLICY,
                    "documentServerPermissionPolicy",
                    "hidden");
            return new SecurityAdministrationDocumentServerPermissionPolicyResult(result, null);
        }
        try {
            final String validatedDomainId = validateDocumentStoreDomainId(domainId);
            final DocumentServerDomainPermissionPolicyRecord policy =
                    identityRepository.load().documentServerDomainPermissionPolicy(validatedDomainId);
            if (policy == null) {
                final SecurityAdministrationResult result = rejected(
                        actor,
                        SecurityAdministrationOperation.READ_DOCUMENT_SERVER_PERMISSION_POLICY,
                        "documentServerPermissionPolicy",
                        "hidden",
                        SecurityAdministrationReason.DOCUMENT_SERVER_PERMISSION_POLICY_UNAVAILABLE);
                return new SecurityAdministrationDocumentServerPermissionPolicyResult(result, null);
            }
            audit(
                    SecurityAdministrationOperation.READ_DOCUMENT_SERVER_PERMISSION_POLICY,
                    actor,
                    "documentServerPermissionPolicy",
                    policy.domainId(),
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS,
                    Map.of(
                            "grantCount", Integer.toString(policy.grants().size()),
                            "generation", Long.toString(policy.generation()),
                            "policyFingerprint", policy.policyFingerprint()));
            return new SecurityAdministrationDocumentServerPermissionPolicyResult(
                    SecurityAdministrationResult.success(1),
                    policy);
        } catch (final IllegalArgumentException | IdentityRepositoryFormatException exception) {
            final SecurityAdministrationResult result = rejected(
                    actor,
                    SecurityAdministrationOperation.READ_DOCUMENT_SERVER_PERMISSION_POLICY,
                    "documentServerPermissionPolicy",
                    "hidden",
                    SecurityAdministrationReason.DOCUMENT_SERVER_PERMISSION_POLICY_INVALID);
            return new SecurityAdministrationDocumentServerPermissionPolicyResult(result, null);
        }
    }

    /**
     * Replaces one document-server domain permission policy through the security-administration
     * gate.
     *
     * @param actor authenticated administrator
     * @param domainId document-store domain identifier
     * @param enabled whether the policy is enabled
     * @param grants bounded policy grants
     * @return safe policy result
     */
    public SecurityAdministrationDocumentServerPermissionPolicyResult updateDocumentServerPermissionPolicy(
            final SubjectSession actor,
            final String domainId,
            final boolean enabled,
            final List<DocumentServerPermissionGrantRecord> grants) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.UPDATE_DOCUMENT_SERVER_PERMISSION_POLICY,
                    "documentServerPermissionPolicy",
                    "hidden");
            return new SecurityAdministrationDocumentServerPermissionPolicyResult(result, null);
        }
        try {
            final String validatedDomainId = validateDocumentStoreDomainId(domainId);
            final List<DocumentServerPermissionGrantRecord> copiedGrants = List.copyOf(grants);
            final IdentityRepositorySnapshot snapshot = identityRepository.load();
            final DocumentServerDomainPermissionPolicyRecord existing =
                    snapshot.documentServerDomainPermissionPolicy(validatedDomainId);
            final long generation = existing == null ? 1L : Math.addExact(existing.generation(), 1L);
            final String fingerprint = documentServerPermissionPolicyFingerprint(
                    validatedDomainId,
                    enabled,
                    generation,
                    copiedGrants);
            final DocumentServerDomainPermissionPolicyRecord policy =
                    new DocumentServerDomainPermissionPolicyRecord(
                            validatedDomainId,
                            enabled,
                            generation,
                            fingerprint,
                            copiedGrants);
            audit(
                    SecurityAdministrationOperation.UPDATE_DOCUMENT_SERVER_PERMISSION_POLICY,
                    actor,
                    "documentServerPermissionPolicy",
                    policy.domainId(),
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS,
                    Map.of(
                            "precommit", "true",
                            "grantCount", Integer.toString(policy.grants().size()),
                            "generation", Long.toString(policy.generation()),
                            "policyFingerprint", policy.policyFingerprint()));
            identityRepository.updateDocumentServerDomainPermissionPolicy(policy);
            audit(
                    SecurityAdministrationOperation.UPDATE_DOCUMENT_SERVER_PERMISSION_POLICY,
                    actor,
                    "documentServerPermissionPolicy",
                    policy.domainId(),
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.DOCUMENT_SERVER_PERMISSION_POLICY_UPDATED,
                    Map.of(
                            "grantCount", Integer.toString(policy.grants().size()),
                            "generation", Long.toString(policy.generation()),
                            "policyFingerprint", policy.policyFingerprint()));
            return new SecurityAdministrationDocumentServerPermissionPolicyResult(
                    SecurityAdministrationResult.success(1),
                    policy);
        } catch (final ArithmeticException | IllegalArgumentException | IdentityRepositoryFormatException exception) {
            final SecurityAdministrationResult result = rejected(
                    actor,
                    SecurityAdministrationOperation.UPDATE_DOCUMENT_SERVER_PERMISSION_POLICY,
                    "documentServerPermissionPolicy",
                    "hidden",
                    SecurityAdministrationReason.DOCUMENT_SERVER_PERMISSION_POLICY_INVALID);
            return new SecurityAdministrationDocumentServerPermissionPolicyResult(result, null);
        }
    }

    /**
     * Lists safe index ownership and security policy metadata.
     *
     * @param actor authenticated caller
     * @return safe index security inventory
     */
    public SecurityAdministrationIndexSecurityInventoryResult listIndexSecurity(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.LIST_INDEX_SECURITY,
                    "index",
                    "hidden");
            return new SecurityAdministrationIndexSecurityInventoryResult(result, List.of());
        }
        final List<CatalogIndexRecord> records = catalogRegistry.listIndexes();
        final ArrayList<SecurityAdministrationIndexSecuritySummary> summaries = new ArrayList<>(records.size());
        for (final CatalogIndexRecord record : records) {
            summaries.add(indexSecuritySummary(record));
        }
        summaries.sort(java.util.Comparator.comparing(SecurityAdministrationIndexSecuritySummary::indexId));
        audit(SecurityAdministrationOperation.LIST_INDEX_SECURITY, actor, "index", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(summaries.size())));
        return new SecurityAdministrationIndexSecurityInventoryResult(
                SecurityAdministrationResult.success(summaries.size()),
                summaries);
    }

    /**
     * Lists safe external identity binding metadata without raw external evidence.
     *
     * @param actor authenticated caller
     * @return safe external binding inventory
     */
    public SecurityAdministrationExternalBindingResult listExternalBindings(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.LIST_EXTERNAL_BINDINGS,
                    "externalBinding",
                    "hidden");
            return new SecurityAdministrationExternalBindingResult(result, List.of(), null);
        }
        final List<ExternalIdentityBindingAdministrationSummary> bindings = externalBindingService.listBindings();
        audit(SecurityAdministrationOperation.LIST_EXTERNAL_BINDINGS, actor, "externalBinding", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(bindings.size())));
        return new SecurityAdministrationExternalBindingResult(
                SecurityAdministrationResult.success(bindings.size()),
                bindings,
                null);
    }

    /**
     * Creates an explicit external evidence binding for an enabled subject.
     *
     * @param actor authenticated caller
     * @param subjectId local subject identifier
     * @param request normalized external evidence request
     * @return safe binding mutation result
     */
    public SecurityAdministrationExternalBindingResult createExternalBinding(
            final SubjectSession actor,
            final String subjectId,
            final ExternalIdentityBindingAdministrationRequest request) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.CREATE_EXTERNAL_BINDING,
                    "externalBinding",
                    "hidden");
            return new SecurityAdministrationExternalBindingResult(result, List.of(), null);
        }
        if (!enabledSubject(subjectId)) {
            final SecurityAdministrationResult result = rejected(
                    actor,
                    SecurityAdministrationOperation.CREATE_EXTERNAL_BINDING,
                    "subject",
                    "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
            return new SecurityAdministrationExternalBindingResult(result, List.of(), null);
        }
        return externalBindingMutation(
                actor,
                SecurityAdministrationOperation.CREATE_EXTERNAL_BINDING,
                "externalBinding",
                () -> externalBindingService.createBinding(subjectId, request, actor.subjectId()));
    }

    /**
     * Replaces normalized evidence and local subject for an existing external binding.
     *
     * @param actor authenticated caller
     * @param mappingId binding identifier
     * @param subjectId local subject identifier
     * @param request replacement normalized evidence request
     * @return safe binding mutation result
     */
    public SecurityAdministrationExternalBindingResult updateExternalBinding(
            final SubjectSession actor,
            final String mappingId,
            final String subjectId,
            final ExternalIdentityBindingAdministrationRequest request) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.UPDATE_EXTERNAL_BINDING,
                    "externalBinding",
                    "hidden");
            return new SecurityAdministrationExternalBindingResult(result, List.of(), null);
        }
        if (!enabledSubject(subjectId)) {
            final SecurityAdministrationResult result = rejected(
                    actor,
                    SecurityAdministrationOperation.UPDATE_EXTERNAL_BINDING,
                    "subject",
                    "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
            return new SecurityAdministrationExternalBindingResult(result, List.of(), null);
        }
        return externalBindingMutation(
                actor,
                SecurityAdministrationOperation.UPDATE_EXTERNAL_BINDING,
                "externalBinding",
                () -> externalBindingService.updateBinding(mappingId, subjectId, request, actor.subjectId()));
    }

    /**
     * Disables an external identity binding.
     *
     * @param actor authenticated caller
     * @param mappingId binding identifier
     * @return safe binding mutation result
     */
    public SecurityAdministrationExternalBindingResult disableExternalBinding(
            final SubjectSession actor,
            final String mappingId) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.DISABLE_EXTERNAL_BINDING,
                    "externalBinding",
                    "hidden");
            return new SecurityAdministrationExternalBindingResult(result, List.of(), null);
        }
        return externalBindingMutation(
                actor,
                SecurityAdministrationOperation.DISABLE_EXTERNAL_BINDING,
                "externalBinding",
                () -> externalBindingService.disableBinding(mappingId, actor.subjectId()));
    }

    /**
     * Lists safe external enrollment policy metadata.
     *
     * @param actor authenticated caller
     * @return safe policy inventory
     */
    public ExternalEnrollmentAdministrationResult listExternalEnrollmentPolicies(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            denied(actor, SecurityAdministrationOperation.LIST_EXTERNAL_ENROLLMENT_POLICIES, "externalEnrollmentPolicy",
                    "hidden");
            return deniedEnrollment();
        }
        final List<ExternalEnrollmentPolicyAdministrationSummary> policies =
                externalEnrollmentService.listPolicies();
        audit(SecurityAdministrationOperation.LIST_EXTERNAL_ENROLLMENT_POLICIES, actor, "externalEnrollmentPolicy",
                "inventory", SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(policies.size())));
        return new ExternalEnrollmentAdministrationResult(
                ExternalEnrollmentAdministrationStatus.SUCCESS,
                org.egothor.server.internal.identity.ExternalEnrollmentReason.SUCCESS,
                policies.size(),
                policies,
                List.of(),
                null);
    }

    /**
     * Creates or updates an external enrollment policy.
     *
     * @param actor authenticated caller
     * @param request policy request
     * @param create whether this is the create route
     * @return safe policy mutation result
     */
    public ExternalEnrollmentAdministrationResult upsertExternalEnrollmentPolicy(
            final SubjectSession actor,
            final ExternalEnrollmentPolicyAdministrationRequest request,
            final boolean create) {
        final SecurityAdministrationOperation operation = create
                ? SecurityAdministrationOperation.CREATE_EXTERNAL_ENROLLMENT_POLICY
                : SecurityAdministrationOperation.UPDATE_EXTERNAL_ENROLLMENT_POLICY;
        if (!isSecurityAdmin(actor)) {
            denied(actor, operation, "externalEnrollmentPolicy", "hidden");
            return deniedEnrollment();
        }
        try {
            audit(operation, actor, "externalEnrollmentPolicy", "hidden", SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS, Map.of("precommit", "true"));
            final ExternalEnrollmentPolicyAdministrationSummary policy =
                    externalEnrollmentService.upsertPolicy(request, actor.subjectId());
            success(actor, operation, "externalEnrollmentPolicy", policy.policyId(), 1);
            return new ExternalEnrollmentAdministrationResult(
                    ExternalEnrollmentAdministrationStatus.SUCCESS,
                    org.egothor.server.internal.identity.ExternalEnrollmentReason.SUCCESS,
                    1,
                    List.of(policy),
                    List.of(),
                    null);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            rejected(actor, operation, "externalEnrollmentPolicy", "hidden",
                    SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED);
            return failedEnrollment(org.egothor.server.internal.identity.ExternalEnrollmentReason.POLICY_INVALID);
        }
    }

    /**
     * Disables an external enrollment policy.
     *
     * @param actor authenticated caller
     * @param policyId policy identifier
     * @return safe policy mutation result
     */
    public ExternalEnrollmentAdministrationResult disableExternalEnrollmentPolicy(
            final SubjectSession actor,
            final String policyId) {
        if (!isSecurityAdmin(actor)) {
            denied(actor, SecurityAdministrationOperation.DISABLE_EXTERNAL_ENROLLMENT_POLICY,
                    "externalEnrollmentPolicy", "hidden");
            return deniedEnrollment();
        }
        try {
            final ExternalEnrollmentPolicyAdministrationSummary policy =
                    externalEnrollmentService.disablePolicy(policyId, actor.subjectId());
            success(actor, SecurityAdministrationOperation.DISABLE_EXTERNAL_ENROLLMENT_POLICY,
                    "externalEnrollmentPolicy", policy.policyId(), 1);
            return new ExternalEnrollmentAdministrationResult(
                    ExternalEnrollmentAdministrationStatus.SUCCESS,
                    org.egothor.server.internal.identity.ExternalEnrollmentReason.SUCCESS,
                    1,
                    List.of(policy),
                    List.of(),
                    null);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            rejected(actor, SecurityAdministrationOperation.DISABLE_EXTERNAL_ENROLLMENT_POLICY,
                    "externalEnrollmentPolicy", "hidden", SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED);
            return failedEnrollment(org.egothor.server.internal.identity.ExternalEnrollmentReason.POLICY_INVALID);
        }
    }

    /**
     * Lists safe pending external enrollment metadata.
     *
     * @param actor authenticated caller
     * @return safe pending enrollment inventory
     */
    public ExternalEnrollmentAdministrationResult listExternalEnrollments(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            denied(actor, SecurityAdministrationOperation.LIST_EXTERNAL_ENROLLMENTS, "externalEnrollment", "hidden");
            return deniedEnrollment();
        }
        final List<PendingExternalEnrollmentAdministrationSummary> enrollments =
                externalEnrollmentService.listPendingEnrollments();
        audit(SecurityAdministrationOperation.LIST_EXTERNAL_ENROLLMENTS, actor, "externalEnrollment", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(enrollments.size())));
        return new ExternalEnrollmentAdministrationResult(
                ExternalEnrollmentAdministrationStatus.SUCCESS,
                org.egothor.server.internal.identity.ExternalEnrollmentReason.SUCCESS,
                enrollments.size(),
                List.of(),
                enrollments,
                null);
    }

    /**
     * Approves a pending external enrollment.
     *
     * @param actor authenticated caller
     * @param enrollmentId enrollment identifier
     * @param subjectId existing subject id for bind approval, or {@code null} to create low
     * @return safe enrollment mutation result
     */
    public ExternalEnrollmentAdministrationResult approveExternalEnrollment(
            final SubjectSession actor,
            final String enrollmentId,
            final String subjectId) {
        if (!isSecurityAdmin(actor)) {
            denied(actor, SecurityAdministrationOperation.APPROVE_EXTERNAL_ENROLLMENT, "externalEnrollment", "hidden");
            return deniedEnrollment();
        }
        try {
            final PendingExternalEnrollmentAdministrationSummary enrollment = subjectId == null
                    ? externalEnrollmentService.approveCreateLow(enrollmentId, actor.subjectId())
                    : externalEnrollmentService.approveBindExisting(enrollmentId, actor.subjectId(), subjectId);
            success(actor, SecurityAdministrationOperation.APPROVE_EXTERNAL_ENROLLMENT,
                    "externalEnrollment", enrollment.enrollmentId(), 1);
            return new ExternalEnrollmentAdministrationResult(
                    ExternalEnrollmentAdministrationStatus.SUCCESS,
                    org.egothor.server.internal.identity.ExternalEnrollmentReason.SUCCESS,
                    1,
                    List.of(),
                    List.of(enrollment),
                    null);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            rejected(actor, SecurityAdministrationOperation.APPROVE_EXTERNAL_ENROLLMENT,
                    "externalEnrollment", "hidden", SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED);
            return failedEnrollment(org.egothor.server.internal.identity.ExternalEnrollmentReason.ENROLLMENT_UNAVAILABLE);
        }
    }

    /**
     * Rejects or expires a pending external enrollment.
     *
     * @param actor authenticated caller
     * @param enrollmentId enrollment identifier
     * @param expire whether to expire instead of reject
     * @return safe enrollment mutation result
     */
    public ExternalEnrollmentAdministrationResult decideExternalEnrollment(
            final SubjectSession actor,
            final String enrollmentId,
            final boolean expire) {
        final SecurityAdministrationOperation operation = expire
                ? SecurityAdministrationOperation.EXPIRE_EXTERNAL_ENROLLMENT
                : SecurityAdministrationOperation.REJECT_EXTERNAL_ENROLLMENT;
        if (!isSecurityAdmin(actor)) {
            denied(actor, operation, "externalEnrollment", "hidden");
            return deniedEnrollment();
        }
        try {
            final PendingExternalEnrollmentAdministrationSummary enrollment = expire
                    ? externalEnrollmentService.expire(enrollmentId, actor.subjectId())
                    : externalEnrollmentService.reject(enrollmentId, actor.subjectId());
            success(actor, operation, "externalEnrollment", enrollment.enrollmentId(), 1);
            return new ExternalEnrollmentAdministrationResult(
                    ExternalEnrollmentAdministrationStatus.SUCCESS,
                    org.egothor.server.internal.identity.ExternalEnrollmentReason.SUCCESS,
                    1,
                    List.of(),
                    List.of(enrollment),
                    null);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            rejected(actor, operation, "externalEnrollment", "hidden",
                    SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED);
            return failedEnrollment(org.egothor.server.internal.identity.ExternalEnrollmentReason.ENROLLMENT_UNAVAILABLE);
        }
    }

    /**
     * Simulates external enrollment policy matching.
     *
     * @param actor authenticated caller
     * @param request normalized evidence request
     * @return safe simulation result
     */
    public ExternalEnrollmentAdministrationResult simulateExternalEnrollment(
            final SubjectSession actor,
            final ExternalIdentityBindingAdministrationRequest request) {
        if (!isSecurityAdmin(actor)) {
            denied(actor, SecurityAdministrationOperation.SIMULATE_EXTERNAL_ENROLLMENT,
                    "externalEnrollment", "hidden");
            return deniedEnrollment();
        }
        final ExternalEnrollmentSimulationSummary simulation = externalEnrollmentService.simulate(request);
        audit(SecurityAdministrationOperation.SIMULATE_EXTERNAL_ENROLLMENT, actor, "externalEnrollment",
                simulation.policyId() == null ? "none" : simulation.policyId(),
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("decision", simulation.decision().name(), "reason", simulation.reason().name()));
        return new ExternalEnrollmentAdministrationResult(
                ExternalEnrollmentAdministrationStatus.SUCCESS,
                org.egothor.server.internal.identity.ExternalEnrollmentReason.SUCCESS,
                0,
                List.of(),
                List.of(),
                simulation);
    }

    /**
     * Replaces the permission set of an existing role.
     *
     * @param actor authenticated caller
     * @param roleId role identifier
     * @param permissions replacement permissions
     * @return aggregate operation result
     */
    public SecurityAdministrationResult updateRolePermissions(
            final SubjectSession actor,
            final String roleId,
            final List<IdentityPermission> permissions) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_ROLE_PERMISSIONS, "role", "hidden");
        }
        final IdentityRoleRecord role = role(identityRepository.load(), roleId);
        if (role == null || !role.enabled()) {
            return rejected(
                    actor,
                    SecurityAdministrationOperation.UPDATE_ROLE_PERMISSIONS,
                    "role",
                    "hidden",
                    SecurityAdministrationReason.ROLE_UNAVAILABLE);
        }
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.UPDATE_ROLE_PERMISSIONS,
                "role",
                role.roleId(),
                () -> identityRepository.updateRole(new IdentityRoleRecord(
                        role.roleId(),
                        role.enabled(),
                        role.displayName(),
                        role.description(),
                        permissions)));
    }

    /**
     * Disables a role.
     *
     * @param actor authenticated caller
     * @param roleId role identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult disableRole(final SubjectSession actor, final String roleId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.DISABLE_ROLE, "role", "hidden");
        }
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.DISABLE_ROLE,
                "role",
                roleId,
                () -> identityRepository.disableRole(roleId));
    }

    /**
     * Assigns an enabled role to an enabled subject.
     *
     * @param actor authenticated caller
     * @param subjectId subject identifier
     * @param roleId role identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult assignRole(
            final SubjectSession actor,
            final String subjectId,
            final String roleId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.ASSIGN_ROLE, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        final IdentityRoleRecord role = role(snapshot, roleId);
        if (subject == null || !subject.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.ASSIGN_ROLE, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        if (role == null || !role.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.ASSIGN_ROLE, "role", "hidden",
                    SecurityAdministrationReason.ROLE_UNAVAILABLE);
        }
        if (subject.roleIds().contains(role.roleId())) {
            return success(actor, SecurityAdministrationOperation.ASSIGN_ROLE, "subject", subject.subjectId(), 0);
        }
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.ASSIGN_ROLE,
                "subject",
                subject.subjectId(),
                () -> identityRepository.assignRoleToSubject(subject.subjectId(), role.roleId()));
    }

    /**
     * Revokes a role from an enabled subject.
     *
     * @param actor authenticated caller
     * @param subjectId subject identifier
     * @param roleId role identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult revokeRole(
            final SubjectSession actor,
            final String subjectId,
            final String roleId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.REVOKE_ROLE, "subject", "hidden");
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final IdentitySubjectRecord subject = snapshot.subject(subjectId);
        if (subject == null || !subject.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.REVOKE_ROLE, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        final ArrayList<String> nextRoles = new ArrayList<>(subject.roleIds());
        if (!nextRoles.remove(roleId)) {
            return success(actor, SecurityAdministrationOperation.REVOKE_ROLE, "subject", subject.subjectId(), 0);
        }
        final IdentitySubjectRecord replacement = new IdentitySubjectRecord(
                subject.subjectId(),
                subject.enabled(),
                subject.displayName(),
                subject.description(),
                subject.securityDomainId(),
                subject.maxClearanceLabel(),
                subject.maxClearanceRank(),
                subject.compartments(),
                subject.integrityLabel(),
                subject.integrityRank(),
                nextRoles,
                subject.groupIds(),
                subject.principalAliases(),
                subject.contactValue(),
                subject.extensionAttributes());
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.REVOKE_ROLE,
                "subject",
                subject.subjectId(),
                () -> identityRepository.updateSubject(replacement));
    }

    /**
     * Updates identity maximum clearance, active compartments, and integrity metadata.
     *
     * @param actor authenticated caller
     * @param subjectId subject identifier
     * @param maxClearanceLabel maximum clearance label
     * @param maxClearanceRank maximum clearance rank
     * @param compartments maximum compartments
     * @param integrityLabel integrity label
     * @param integrityRank integrity rank
     * @return aggregate operation result; replacement record-format validation failures yield
     *         {@link SecurityAdministrationStatus#FAILED} with
     *         {@link SecurityAdministrationReason#STORE_REJECTED}
     * @throws NullPointerException if an authorized call supplies a {@code null} subject identifier,
     *         or a found subject is updated with a {@code null} clearance label, compartments list,
     *         compartment entry, or integrity label
     */
    public SecurityAdministrationResult updateIdentitySecurityLevels(
            final SubjectSession actor,
            final String subjectId,
            final String maxClearanceLabel,
            final int maxClearanceRank,
            final List<String> compartments,
            final String integrityLabel,
            final int integrityRank) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_IDENTITY_CLEARANCE, "subject", "hidden");
        }
        final IdentitySubjectRecord subject = identityRepository.load().subject(subjectId);
        if (subject == null || !subject.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.UPDATE_IDENTITY_CLEARANCE, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        final IdentitySubjectRecord replacement;
        try {
            replacement = new IdentitySubjectRecord(
                    subject.subjectId(),
                    subject.enabled(),
                    subject.displayName(),
                    subject.description(),
                    subject.securityDomainId(),
                    maxClearanceLabel,
                    maxClearanceRank,
                    compartments,
                    integrityLabel,
                    integrityRank,
                    subject.roleIds(),
                    subject.groupIds(),
                    subject.principalAliases(),
                    subject.contactValue(),
                    subject.extensionAttributes());
        } catch (final IdentityRepositoryFormatException exception) {
            return failed(actor, SecurityAdministrationOperation.UPDATE_IDENTITY_CLEARANCE, "subject", "hidden",
                    SecurityAdministrationReason.STORE_REJECTED);
        }
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.UPDATE_IDENTITY_CLEARANCE,
                "subject",
                subject.subjectId(),
                () -> identityRepository.updateSubject(replacement));
    }

    /**
     * Grants an ACL permission to an index principal.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param principalKind principal kind
     * @param principalId principal identifier
     * @param permission permission to grant
     * @return aggregate operation result
     */
    public SecurityAdministrationResult grantIndexAcl(
            final SubjectSession actor,
            final String indexId,
            final AclPrincipalKind principalKind,
            final String principalId,
            final IndexAclPermission permission) {
        return grantIndexAcl(actor, indexId, principalKind, principalId, permission,
                PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Grants an index ACL permission using a transport-verified physical execution context.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param principalKind principal kind
     * @param principalId principal ID
     * @param permission permission to grant
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult grantIndexAcl(
            final SubjectSession actor,
            final String indexId,
            final AclPrincipalKind principalKind,
            final String principalId,
            final IndexAclPermission permission,
            final PhysicalIndexExecutionContext execution) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.GRANT_INDEX_ACL, "index", "hidden");
        }
        if (!principalExists(identityRepository.load(), principalKind, principalId)) {
            return rejected(actor, SecurityAdministrationOperation.GRANT_INDEX_ACL, "principal", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        return storeIndex(
                actor,
                SecurityAdministrationOperation.GRANT_INDEX_ACL,
                indexId,
                record -> replaceAuthorization(record, grantAcl(
                        record.security().authorization(),
                        principalKind,
                        principalId,
                        permission)), execution);
    }

    /**
     * Revokes an ACL permission from an index principal.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param principalKind principal kind
     * @param principalId principal identifier
     * @param permission permission to revoke
     * @return aggregate operation result
     */
    public SecurityAdministrationResult revokeIndexAcl(
            final SubjectSession actor,
            final String indexId,
            final AclPrincipalKind principalKind,
            final String principalId,
            final IndexAclPermission permission) {
        return revokeIndexAcl(actor, indexId, principalKind, principalId, permission,
                PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Revokes an index ACL permission using current physical execution evidence.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param principalKind principal kind
     * @param principalId principal ID
     * @param permission permission to revoke
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult revokeIndexAcl(
            final SubjectSession actor,
            final String indexId,
            final AclPrincipalKind principalKind,
            final String principalId,
            final IndexAclPermission permission,
            final PhysicalIndexExecutionContext execution) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.REVOKE_INDEX_ACL, "index", "hidden");
        }
        return storeIndex(
                actor,
                SecurityAdministrationOperation.REVOKE_INDEX_ACL,
                indexId,
                record -> replaceAuthorization(record, revokeAcl(
                        record.security().authorization(),
                        principalKind,
                        principalId,
                        permission)), execution);
    }

    /**
     * Transfers index ownership to an enabled subject while preserving the exactly-one-owner field.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param newOwnerSubjectId new owner subject identifier
     * @return aggregate operation result
     */
    public SecurityAdministrationResult transferIndexOwner(
            final SubjectSession actor,
            final String indexId,
            final String newOwnerSubjectId) {
        return transferIndexOwner(actor, indexId, newOwnerSubjectId, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Transfers ownership with transport-verified physical execution evidence.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param newOwnerSubjectId new enabled owner ID
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult transferIndexOwner(
            final SubjectSession actor,
            final String indexId,
            final String newOwnerSubjectId,
            final PhysicalIndexExecutionContext execution) {
        Objects.requireNonNull(indexId, "indexId");
        Objects.requireNonNull(newOwnerSubjectId, "newOwnerSubjectId");
        if (!isOwnerTransferAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.TRANSFER_INDEX_OWNER, "index", "hidden");
        }
        if (ownerAdministrationService == null) {
            return unsupported(
                    actor,
                    SecurityAdministrationOperation.TRANSFER_INDEX_OWNER,
                    "index",
                    "owner",
                    SecurityAdministrationReason.OWNER_TRANSFER_STORE_UNSUPPORTED);
        }
        final IdentityRepositorySnapshot snapshot = identityRepository.load();
        final IdentitySubjectRecord newOwner = snapshot.subject(newOwnerSubjectId);
        if (newOwner == null || !newOwner.enabled()) {
            return rejected(actor, SecurityAdministrationOperation.TRANSFER_INDEX_OWNER, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        try {
            audit(SecurityAdministrationOperation.TRANSFER_INDEX_OWNER, actor, "index", indexId,
                    SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                    Map.of("precommit", "true"));
            ownerAdministrationService.transferOwner(
                    indexId,
                    newOwner.subjectId(),
                    actor,
                    snapshot,
                    actor.identityPermissions().contains(IdentityPermission.SECURITY_CISO_OVERRIDE),
                    execution);
            return success(actor, SecurityAdministrationOperation.TRANSFER_INDEX_OWNER, "index", indexId, 1);
        } catch (final PhysicalIndexAccessDeniedException exception) {
            return failed(actor, SecurityAdministrationOperation.TRANSFER_INDEX_OWNER, "index", "hidden",
                    SecurityAdministrationReason.INDEX_UNAVAILABLE);
        } catch (final IllegalArgumentException | IllegalStateException exception) {
            return failed(actor, SecurityAdministrationOperation.TRANSFER_INDEX_OWNER, "index", "hidden",
                    SecurityAdministrationReason.OWNER_INVALID);
        }
    }

    /**
     * Updates index confidentiality metadata and the matching T7 confidentiality policy fields.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param descriptor confidentiality descriptor
     * @param policy confidentiality policy
     * @return aggregate operation result
     */
    public SecurityAdministrationResult updateConfidentiality(
            final SubjectSession actor,
            final String indexId,
            final CatalogConfidentialityDescriptor descriptor,
            final ConfidentialityPolicy policy) {
        return updateConfidentiality(actor, indexId, descriptor, policy, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Updates confidentiality under current physical execution evidence.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param descriptor confidentiality descriptor
     * @param policy T7 confidentiality policy
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult updateConfidentiality(
            final SubjectSession actor,
            final String indexId,
            final CatalogConfidentialityDescriptor descriptor,
            final ConfidentialityPolicy policy,
            final PhysicalIndexExecutionContext execution) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_CONFIDENTIALITY, "index", "hidden");
        }
        return storeIndex(actor, SecurityAdministrationOperation.UPDATE_CONFIDENTIALITY, indexId, record -> {
            final CatalogSecurityDescriptor security = record.security();
            final IndexAuthorizationDescriptor authorization = security.authorization();
            final CatalogConfidentialityDescriptor safeDescriptor = Objects.requireNonNull(descriptor, "descriptor");
            final ConfidentialityPolicy safePolicy = Objects.requireNonNull(policy, "policy");
            validateLevelReference(
                    authorization.confidentialityLevelRegistry(),
                    safeDescriptor.classificationLevel(),
                    safeDescriptor.classificationRank(),
                    "confidentiality descriptor");
            if (safePolicy.enabled()) {
                validateLevelReference(
                        authorization.confidentialityLevelRegistry(),
                        safePolicy.classificationLabel(),
                        safePolicy.classificationRank(),
                        "confidentiality policy");
            }
            return replaceSecurity(record, new CatalogSecurityDescriptor(
                    safeDescriptor,
                    security.integrity(),
                    security.conflict(),
                    new IndexAuthorizationDescriptor(
                            authorization.aclEntries(),
                            authorization.existenceHidingMode(),
                            authorization.acceptedAuthenticationPolicy(),
                            authorization.confidentialityLevelRegistry(),
                            authorization.integrityLevelRegistry(),
                            safePolicy,
                            authorization.integrityPolicy(),
                            authorization.conflictPolicy())));
        }, execution);
    }

    /**
     * Updates index integrity metadata and the matching T7 integrity policy fields.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param descriptor integrity descriptor
     * @param policy integrity policy
     * @return aggregate operation result
     */
    public SecurityAdministrationResult updateIntegrity(
            final SubjectSession actor,
            final String indexId,
            final CatalogIntegrityDescriptor descriptor,
            final IntegrityPolicy policy) {
        return updateIntegrity(actor, indexId, descriptor, policy, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Updates integrity under current physical execution evidence.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param descriptor integrity descriptor
     * @param policy T7 integrity policy
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult updateIntegrity(
            final SubjectSession actor,
            final String indexId,
            final CatalogIntegrityDescriptor descriptor,
            final IntegrityPolicy policy,
            final PhysicalIndexExecutionContext execution) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_INTEGRITY, "index", "hidden");
        }
        return storeIndex(actor, SecurityAdministrationOperation.UPDATE_INTEGRITY, indexId, record -> {
            final CatalogSecurityDescriptor security = record.security();
            final IndexAuthorizationDescriptor authorization = security.authorization();
            final CatalogIntegrityDescriptor safeDescriptor = Objects.requireNonNull(descriptor, "descriptor");
            final IntegrityPolicy safePolicy = Objects.requireNonNull(policy, "policy");
            validateLevelReference(
                    authorization.integrityLevelRegistry(),
                    safeDescriptor.integrityLevel(),
                    safeDescriptor.integrityRank(),
                    "integrity descriptor");
            if (safePolicy.enabled()) {
                validateLevelReference(
                        authorization.integrityLevelRegistry(),
                        safePolicy.integrityLabel(),
                        safePolicy.integrityRank(),
                        "integrity policy");
            }
            return replaceSecurity(record, new CatalogSecurityDescriptor(
                    security.confidentiality(),
                    safeDescriptor,
                    security.conflict(),
                    new IndexAuthorizationDescriptor(
                            authorization.aclEntries(),
                            authorization.existenceHidingMode(),
                            authorization.acceptedAuthenticationPolicy(),
                            authorization.confidentialityLevelRegistry(),
                            authorization.integrityLevelRegistry(),
                            authorization.confidentialityPolicy(),
                            safePolicy,
                            authorization.conflictPolicy())));
        }, execution);
    }

    /**
     * Updates Chinese Wall metadata without changing T7 evaluator semantics.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param descriptor catalog conflict descriptor
     * @param policy T7 conflict policy
     * @return aggregate operation result
     */
    public SecurityAdministrationResult updateConflict(
            final SubjectSession actor,
            final String indexId,
            final CatalogConflictDescriptor descriptor,
            final ConflictPolicy policy) {
        return updateConflict(actor, indexId, descriptor, policy, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Updates Chinese Wall policy under current physical execution evidence.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param descriptor catalog conflict descriptor
     * @param policy T7 conflict policy
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult updateConflict(
            final SubjectSession actor,
            final String indexId,
            final CatalogConflictDescriptor descriptor,
            final ConflictPolicy policy,
            final PhysicalIndexExecutionContext execution) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_CONFLICT, "index", "hidden");
        }
        return storeIndex(actor, SecurityAdministrationOperation.UPDATE_CONFLICT, indexId, record -> {
            final CatalogSecurityDescriptor security = record.security();
            final IndexAuthorizationDescriptor authorization = security.authorization();
            return replaceSecurity(record, new CatalogSecurityDescriptor(
                    security.confidentiality(),
                    security.integrity(),
                    Objects.requireNonNull(descriptor, "descriptor"),
                    new IndexAuthorizationDescriptor(
                            authorization.aclEntries(),
                            authorization.existenceHidingMode(),
                            authorization.acceptedAuthenticationPolicy(),
                            authorization.confidentialityLevelRegistry(),
                            authorization.integrityLevelRegistry(),
                            authorization.confidentialityPolicy(),
                            authorization.integrityPolicy(),
                            Objects.requireNonNull(policy, "policy"))));
        }, execution);
    }

    /**
     * Replaces the index accepted-authentication policy.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param policy accepted-authentication policy
     * @return aggregate operation result
     */
    public SecurityAdministrationResult updateAcceptedAuthenticationPolicy(
            final SubjectSession actor,
            final String indexId,
            final AcceptedAuthenticationPolicy policy) {
        return updateAcceptedAuthenticationPolicy(actor, indexId, policy, PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Updates accepted authentication under current physical execution evidence.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param policy accepted-authentication policy
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult updateAcceptedAuthenticationPolicy(
            final SubjectSession actor,
            final String indexId,
            final AcceptedAuthenticationPolicy policy,
            final PhysicalIndexExecutionContext execution) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_ACCEPTED_AUTHENTICATION, "index", "hidden");
        }
        return storeIndex(
                actor,
                SecurityAdministrationOperation.UPDATE_ACCEPTED_AUTHENTICATION,
                indexId,
                record -> {
                    final IndexAuthorizationDescriptor authorization = record.security().authorization();
                    return replaceAuthorization(record, new IndexAuthorizationDescriptor(
                            authorization.aclEntries(),
                            authorization.existenceHidingMode(),
                            Objects.requireNonNull(policy, "policy"),
                            authorization.confidentialityLevelRegistry(),
                            authorization.integrityLevelRegistry(),
                            authorization.confidentialityPolicy(),
                            authorization.integrityPolicy(),
                            authorization.conflictPolicy()));
                }, execution);
    }

    /**
     * Replaces configured confidentiality and integrity level registries.
     *
     * @param actor authenticated caller
     * @param indexId index identifier
     * @param confidentialityLevels confidentiality level registry
     * @param integrityLevels integrity level registry
     * @return aggregate operation result
     */
    public SecurityAdministrationResult updateLevelRegistries(
            final SubjectSession actor,
            final String indexId,
            final AuthorizationLevelRegistry confidentialityLevels,
            final AuthorizationLevelRegistry integrityLevels) {
        return updateLevelRegistries(actor, indexId, confidentialityLevels, integrityLevels,
                PhysicalIndexExecutionContext.unbound());
    }

    /**
     * Replaces level registries under current physical execution evidence.
     *
     * @param actor authenticated caller
     * @param indexId physical index ID
     * @param confidentialityLevels confidentiality level registry
     * @param integrityLevels integrity level registry
     * @param execution current authentication and conflict evidence
     * @return redacted administration result
     */
    public SecurityAdministrationResult updateLevelRegistries(
            final SubjectSession actor,
            final String indexId,
            final AuthorizationLevelRegistry confidentialityLevels,
            final AuthorizationLevelRegistry integrityLevels,
            final PhysicalIndexExecutionContext execution) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_LEVEL_REGISTRIES, "index", "hidden");
        }
        return storeIndex(
                actor,
                SecurityAdministrationOperation.UPDATE_LEVEL_REGISTRIES,
                indexId,
                record -> {
                    final IndexAuthorizationDescriptor authorization = record.security().authorization();
                    validateLevelRegistryReplacement(record, confidentialityLevels, integrityLevels);
                    return replaceAuthorization(record, new IndexAuthorizationDescriptor(
                            authorization.aclEntries(),
                            authorization.existenceHidingMode(),
                            authorization.acceptedAuthenticationPolicy(),
                            Objects.requireNonNull(confidentialityLevels, "confidentialityLevels"),
                            Objects.requireNonNull(integrityLevels, "integrityLevels"),
                            authorization.confidentialityPolicy(),
                            authorization.integrityPolicy(),
                            authorization.conflictPolicy()));
                }, execution);
    }

    /**
     * Returns a one-way downgraded session value.
     *
     * <p>The existing T6 session model is immutable and non-persistent. This method therefore does
     * not mutate a live registry entry; it returns a replacement session value with clearance and
     * compartments no greater than the supplied current session. Runtime elevation is rejected.</p>
     *
     * @param actor current session
     * @param clearanceLabel requested lower or equal clearance label
     * @param clearanceRank requested lower or equal clearance rank
     * @param compartments requested subset of active compartments
     * @return downgraded session value
     */
    public SecurityAdministrationSessionResult downgradeCurrentSession(
            final SubjectSession actor,
            final String clearanceLabel,
            final int clearanceRank,
            final List<String> compartments) {
        final SubjectSession current = Objects.requireNonNull(actor, "actor");
        if (clearanceRank > current.activeClearanceRank()) {
            final SecurityAdministrationResult result = rejected(
                    current,
                    SecurityAdministrationOperation.DOWNGRADE_SESSION,
                    "session",
                    current.sessionId(),
                    SecurityAdministrationReason.SESSION_ELEVATION_REJECTED);
            return new SecurityAdministrationSessionResult(result, current);
        }
        for (final String compartment : Objects.requireNonNull(compartments, "compartments")) {
            if (!current.activeCompartments().contains(compartment)) {
                final SecurityAdministrationResult result = rejected(
                        current,
                        SecurityAdministrationOperation.DOWNGRADE_SESSION,
                        "session",
                        current.sessionId(),
                        SecurityAdministrationReason.SESSION_COMPARTMENT_ELEVATION_REJECTED);
                return new SecurityAdministrationSessionResult(result, current);
            }
        }
        final SubjectSession downgraded = new SubjectSession(
                current.sessionId(),
                current.subjectId(),
                current.securityDomainId(),
                current.authenticationMethod(),
                current.providerId(),
                current.startedAt(),
                current.expiresAt(),
                clearanceLabel,
                clearanceRank,
                compartments,
                current.integrityLabel(),
                current.integrityRank(),
                current.roleIds(),
                current.groupIds(),
                current.identityPermissions());
        audit(SecurityAdministrationOperation.DOWNGRADE_SESSION, current, "session", current.sessionId(),
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SESSION_DOWNGRADED, Map.of());
        return new SecurityAdministrationSessionResult(
                new SecurityAdministrationResult(
                        SecurityAdministrationStatus.SUCCESS,
                        SecurityAdministrationReason.SESSION_DOWNGRADED,
                        1,
                        Map.of("sessionRegistry", "UNSUPPORTED")),
                downgraded);
    }

    /**
     * Creates or replaces a durable T6 session assurance policy.
     *
     * @param actor authenticated caller
     * @param policy session assurance policy
     * @return aggregate operation result
     */
    public SecurityAdministrationResult updateSessionAssurancePolicy(
            final SubjectSession actor,
            final SessionAssurancePolicyRecord policy) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.UPDATE_SESSION_ASSURANCE_POLICY, "policy", "hidden");
        }
        final SessionAssurancePolicyRecord value = Objects.requireNonNull(policy, "policy");
        return storeIdentity(
                actor,
                SecurityAdministrationOperation.UPDATE_SESSION_ASSURANCE_POLICY,
                "policy",
                value.policyId(),
                () -> identityRepository.updateSessionAssurancePolicy(value));
    }

    /**
     * Lists redacted API-key credential lifecycle metadata.
     *
     * @param actor authenticated caller
     * @return safe API-key credential inventory
     */
    public SecurityAdministrationApiKeyInventoryResult listApiKeys(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.API_KEY_LIST,
                    "apiKey",
                    "hidden");
            return new SecurityAdministrationApiKeyInventoryResult(result, List.of());
        }
        final List<ApiKeyCredentialSummary> credentials = identityRepository.load().apiKeyCredentialSummaries();
        final ArrayList<SecurityAdministrationApiKeySummary> summaries = new ArrayList<>(credentials.size());
        for (final ApiKeyCredentialSummary credential : credentials) {
            summaries.add(apiKeySummary(credential));
        }
        audit(SecurityAdministrationOperation.API_KEY_LIST, actor, "apiKey", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(summaries.size())));
        return new SecurityAdministrationApiKeyInventoryResult(
                SecurityAdministrationResult.success(summaries.size()),
                summaries);
    }

    /**
     * Issues a one-time API-key credential for operator custody.
     *
     * @param actor authenticated caller
     * @param subjectId subject that owns the API-key credential
     * @param verificationSecretRef key-reference id for API-key verifier derivation
     * @param notBefore optional activation instant
     * @param notAfter optional expiration instant
     * @return safe issue result with one-time secret only on success
     */
    public SecurityAdministrationApiKeyIssueResult issueApiKey(
            final SubjectSession actor,
            final String subjectId,
            final String verificationSecretRef,
            final String notBefore,
            final String notAfter) {
        if (!isSecurityAdmin(actor)) {
            return SecurityAdministrationApiKeyIssueResult.notIssued(denied(
                    actor,
                    SecurityAdministrationOperation.API_KEY_ISSUE,
                    "apiKey",
                    "hidden"));
        }
        if (transportAuthenticationFacade == null) {
            return SecurityAdministrationApiKeyIssueResult.notIssued(unsupported(
                    actor,
                    SecurityAdministrationOperation.API_KEY_ISSUE,
                    "apiKey",
                    "issuer",
                    SecurityAdministrationReason.API_KEY_ISSUANCE_UNSUPPORTED));
        }
        if (!enabledSubject(subjectId)) {
            return SecurityAdministrationApiKeyIssueResult.notIssued(rejected(
                    actor,
                    SecurityAdministrationOperation.API_KEY_ISSUE,
                    "subject",
                    "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE));
        }
        try {
            final CatalogKeyReferenceRecord reference = keyReference(verificationSecretRef);
            if (reference.state() != CatalogKeyReferenceState.ACTIVE) {
                return SecurityAdministrationApiKeyIssueResult.notIssued(rejected(
                        actor,
                        SecurityAdministrationOperation.API_KEY_ISSUE,
                        "apiKey",
                        "hidden",
                        SecurityAdministrationReason.KEY_UNAVAILABLE));
            }
            final TransportAuthenticationFacade.IssuedTransportApiKey issued =
                    transportAuthenticationFacade.issueApiKey(
                            subjectId,
                            reference.keyReferenceId(),
                            KeyReference.parse(reference.source()),
                            parseOptionalInstant(notBefore),
                            parseOptionalInstant(notAfter),
                            actor);
            audit(SecurityAdministrationOperation.API_KEY_ISSUE, actor, "apiKey", issued.credentialId(),
                    SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                    Map.of("affectedCount", "1"));
            return SecurityAdministrationApiKeyIssueResult.success(
                    apiKeySummary(new ApiKeyCredentialSummary(
                            issued.credentialId(),
                            subjectId,
                            true,
                            notBefore,
                            notAfter)),
                    issued.plaintextToken());
        } catch (final ServerCatalogFormatException | IdentityRepositoryFormatException | IllegalArgumentException exception) {
            return SecurityAdministrationApiKeyIssueResult.notIssued(rejected(
                    actor,
                    SecurityAdministrationOperation.API_KEY_ISSUE,
                    "apiKey",
                    "hidden",
                    SecurityAdministrationReason.KEY_UNAVAILABLE));
        }
    }

    /**
     * Disables an API-key credential.
     *
     * @param actor authenticated caller
     * @param credentialId credential id to disable
     * @return aggregate operation result
     */
    public SecurityAdministrationResult disableApiKey(
            final SubjectSession actor,
            final String credentialId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.API_KEY_DISABLE, "apiKey", "hidden");
        }
        if (transportAuthenticationFacade == null) {
            return unsupported(
                    actor,
                    SecurityAdministrationOperation.API_KEY_DISABLE,
                    "apiKey",
                    "issuer",
                    SecurityAdministrationReason.API_KEY_ISSUANCE_UNSUPPORTED);
        }
        try {
            transportAuthenticationFacade.disableApiKey(credentialId, actor);
            return success(actor, SecurityAdministrationOperation.API_KEY_DISABLE, "apiKey", credentialId, 1);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            return rejected(
                    actor,
                    SecurityAdministrationOperation.API_KEY_DISABLE,
                    "apiKey",
                    "hidden",
                    SecurityAdministrationReason.API_KEY_UNAVAILABLE);
        }
    }

    /**
     * Reports that provider-owned key generation cannot run without an explicit provider, key id,
     * algorithm, and owner subject.
     *
     * <p>The parameterized overload performs generation through a configured T5 provider when that
     * provider supports lifecycle generation. This convenience overload remains a controlled
     * unsupported result for callers that have not supplied those required inputs.</p>
     *
     * @param actor authenticated caller
     * @return unsupported result
     */
    public SecurityAdministrationResult generateKey(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.KEY_GENERATE, "key", "hidden");
        }
        return unsupported(
                actor,
                SecurityAdministrationOperation.KEY_GENERATE,
                "key",
                "provider",
                SecurityAdministrationReason.PROVIDER_GENERATION_UNSUPPORTED);
    }

    /**
     * Lists safe provider lifecycle capabilities.
     *
     * @param actor authenticated caller
     * @return safe provider capability inventory
     */
    public SecurityAdministrationKeyProviderInventoryResult listKeyProviders(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.KEY_LIST_PROVIDERS,
                    "keyProvider",
                    "hidden");
            return new SecurityAdministrationKeyProviderInventoryResult(result, List.of());
        }
        final ArrayList<SecurityAdministrationKeyProviderSummary> providers =
                new ArrayList<>(KeyReferenceKind.values().length);
        for (final KeyReferenceKind kind : KeyReferenceKind.values()) {
            providers.add(keyProviderSummary(kind));
        }
        audit(SecurityAdministrationOperation.KEY_LIST_PROVIDERS, actor, "keyProvider", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(providers.size())));
        return new SecurityAdministrationKeyProviderInventoryResult(
                SecurityAdministrationResult.success(providers.size()),
                providers);
    }

    /**
     * Generates a provider-owned key and assigns the resulting key reference to exactly one subject.
     *
     * @param actor authenticated caller
     * @param ownerSubjectId owner subject id
     * @param keyReferenceId non-secret key-reference id
     * @param providerKind provider kind
     * @param algorithmId safe algorithm or provider specification id
     * @return aggregate operation result
     */
    public SecurityAdministrationResult generateKey(
            final SubjectSession actor,
            final String ownerSubjectId,
            final String keyReferenceId,
            final KeyReferenceKind providerKind,
            final String algorithmId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.KEY_GENERATE, "key", "hidden");
        }
        if (!enabledSubject(ownerSubjectId)) {
            return rejected(actor, SecurityAdministrationOperation.KEY_GENERATE, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        if (secretProviderRegistry == null) {
            return unsupported(actor, SecurityAdministrationOperation.KEY_GENERATE, "key", "provider",
                    SecurityAdministrationReason.PROVIDER_GENERATION_UNSUPPORTED);
        }
        final SecurityAdministrationResult duplicate = rejectExistingKeyReference(
                actor,
                SecurityAdministrationOperation.KEY_GENERATE,
                keyReferenceId);
        if (duplicate != null) {
            return duplicate;
        }
        try {
            final SecretProvider provider = secretProviderRegistry.provider(providerKind);
            final SecretLifecycleResult generated = provider.generate(keyReferenceId, algorithmId);
            if (generated.status() == SecretLifecycleStatus.UNSUPPORTED) {
                return unsupported(actor, SecurityAdministrationOperation.KEY_GENERATE, "key", keyReferenceId,
                        SecurityAdministrationReason.PROVIDER_GENERATION_UNSUPPORTED);
            }
            if (generated.status() != SecretLifecycleStatus.SUCCESS) {
                return failed(actor, SecurityAdministrationOperation.KEY_GENERATE, "key", keyReferenceId,
                        SecurityAdministrationReason.PROVIDER_LIFECYCLE_REJECTED);
            }
            return registerAssignedKey(
                    actor,
                    SecurityAdministrationOperation.KEY_GENERATE,
                    ownerSubjectId,
                    generated,
                    providerKind,
                    algorithmId);
        } catch (final SecretProviderException | IllegalArgumentException exception) {
            return failed(actor, SecurityAdministrationOperation.KEY_GENERATE, "key", "hidden",
                    SecurityAdministrationReason.PROVIDER_LIFECYCLE_REJECTED);
        }
    }

    /**
     * Reports that monitored-directory file import cannot run without an explicit provider, key id,
     * algorithm, and owner subject.
     *
     * <p>The parameterized overload performs monitored-directory import through the configured T14
     * import service and any configured supporting T5 provider, including ZeroEcho when the provider
     * registry is constructed with a ZeroEcho-backed provider and provider-owned keyring path. This
     * legacy overload remains a controlled unsupported result because it lacks the required provider,
     * key id, algorithm, and owner subject. T14 does not implement KMS/HSM integration or protected
     * term hashing.</p>
     *
     * @param actor authenticated caller
     * @param filename filename-only import request value, never returned in failure diagnostics
     * @return unsupported result
     */
    public SecurityAdministrationResult importKeyFromMonitoredFile(
            final SubjectSession actor,
            final String filename) {
        Objects.requireNonNull(filename, "filename");
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", "hidden");
        }
        return unsupported(
                actor,
                SecurityAdministrationOperation.KEY_IMPORT,
                "key",
                "provider",
                SecurityAdministrationReason.PROVIDER_IMPORT_UNSUPPORTED);
    }

    /**
     * Imports a monitored filename into provider ownership and assigns the key reference to one subject.
     *
     * @param actor authenticated caller
     * @param filename filename-only import request value
     * @param ownerSubjectId owner subject id
     * @param keyReferenceId non-secret key-reference id
     * @param providerKind provider kind
     * @param algorithmId safe algorithm or provider specification id
     * @return aggregate operation result
     */
    public SecurityAdministrationResult importKeyFromMonitoredFile(
            final SubjectSession actor,
            final String filename,
            final String ownerSubjectId,
            final String keyReferenceId,
            final KeyReferenceKind providerKind,
            final String algorithmId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", "hidden");
        }
        if (!enabledSubject(ownerSubjectId)) {
            return rejected(actor, SecurityAdministrationOperation.KEY_IMPORT, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        if (secretProviderRegistry == null || keyImportService == null) {
            return unsupported(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", "provider",
                    SecurityAdministrationReason.PROVIDER_IMPORT_UNSUPPORTED);
        }
        final SecurityAdministrationResult duplicate = rejectExistingKeyReference(
                actor,
                SecurityAdministrationOperation.KEY_IMPORT,
                keyReferenceId);
        if (duplicate != null) {
            return duplicate;
        }
        final SecretProvider provider;
        try {
            provider = secretProviderRegistry.provider(providerKind);
        } catch (final SecretProviderException exception) {
            return unsupported(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", "provider",
                    SecurityAdministrationReason.PROVIDER_IMPORT_UNSUPPORTED);
        }
        try {
            final MonitoredKeyImportResult imported =
                    keyImportService.importFile(filename, provider, keyReferenceId, algorithmId);
            if (imported.status() == MonitoredKeyImportStatus.REJECTED) {
                return rejected(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", imported.filename(),
                        importRejectedReason(imported.diagnostic()));
            }
            if (imported.status() == MonitoredKeyImportStatus.UNSUPPORTED) {
                return unsupported(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", imported.filename(),
                        importUnsupportedReason(imported.diagnostic()));
            }
            if (imported.status() != MonitoredKeyImportStatus.SUCCESS || imported.lifecycleResult() == null) {
                return failed(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", imported.filename(),
                        importFailedReason(imported.diagnostic()));
            }
            return registerAssignedKey(
                    actor,
                    SecurityAdministrationOperation.KEY_IMPORT,
                    ownerSubjectId,
                    imported.lifecycleResult(),
                    providerKind,
                    algorithmId);
        } catch (final SecretProviderException | IllegalArgumentException exception) {
            return rejected(actor, SecurityAdministrationOperation.KEY_IMPORT, "key", "hidden",
                    SecurityAdministrationReason.IMPORT_FILE_NAME_REJECTED);
        }
    }

    /**
     * Reports that key assignment cannot run without an explicit key reference id and owner
     * subject.
     *
     * <p>The parameterized overload assigns an unowned catalog key reference to exactly one enabled
     * subject and rejects later owner transfer attempts. This convenience overload remains a
     * controlled unsupported result for callers that have not supplied those required inputs.</p>
     *
     * @param actor authenticated caller
     * @return unsupported result
     */
    public SecurityAdministrationResult assignKeyToSubject(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.KEY_ASSIGN, "key", "hidden");
        }
        return unsupported(
                actor,
                SecurityAdministrationOperation.KEY_ASSIGN,
                "key",
                "metadata",
                SecurityAdministrationReason.KEY_OWNERSHIP_MODEL_UNSUPPORTED);
    }

    /**
     * Assigns an unassigned key reference to exactly one subject.
     *
     * @param actor authenticated caller
     * @param keyReferenceId key-reference id
     * @param ownerSubjectId owner subject id
     * @return aggregate operation result
     */
    public SecurityAdministrationResult assignKeyToSubject(
            final SubjectSession actor,
            final String keyReferenceId,
            final String ownerSubjectId) {
        if (!isSecurityAdmin(actor)) {
            return denied(actor, SecurityAdministrationOperation.KEY_ASSIGN, "key", "hidden");
        }
        if (!enabledSubject(ownerSubjectId)) {
            return rejected(actor, SecurityAdministrationOperation.KEY_ASSIGN, "subject", "hidden",
                    SecurityAdministrationReason.SUBJECT_UNAVAILABLE);
        }
        try {
            catalogRegistry.updateKeyReference(keyReferenceId, existing -> {
                if (existing.ownerSubjectId() != null) {
                    throw new IllegalStateException("Key owner transfer is not allowed.");
                }
                return new CatalogKeyReferenceRecord(
                        existing.keyReferenceId(),
                        existing.source(),
                        existing.providerKind(),
                        existing.scope(),
                        existing.verificationMethod(),
                        existing.verificationValue(),
                        existing.accessModel(),
                        ownerSubjectId,
                        CatalogKeyReferenceState.ACTIVE,
                        existing.algorithmId(),
                        actor.subjectId());
            });
            return success(actor, SecurityAdministrationOperation.KEY_ASSIGN, "key", keyReferenceId, 1);
        } catch (final ServerCatalogFormatException | IllegalArgumentException exception) {
            return failed(actor, SecurityAdministrationOperation.KEY_ASSIGN, "key", "hidden",
                    SecurityAdministrationReason.KEY_UNAVAILABLE);
        } catch (final IllegalStateException exception) {
            return rejected(actor, SecurityAdministrationOperation.KEY_ASSIGN, "key", "hidden",
                    SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED);
        }
    }

    /**
     * Lists the caller's own keys with safe metadata only.
     *
     * @param actor authenticated caller
     * @return safe inventory result
     */
    public SecurityAdministrationKeyInventoryResult listOwnKeys(final SubjectSession actor) {
        final SubjectSession session = Objects.requireNonNull(actor, "actor");
        final ArrayList<SecurityAdministrationKeySummary> keys = new ArrayList<>();
        for (final CatalogKeyReferenceRecord key : catalogRegistry.listKeyReferences()) {
            if (session.subjectId().equals(key.ownerSubjectId())) {
                keys.add(keySummary(key));
            }
        }
        audit(SecurityAdministrationOperation.KEY_LIST_OWN, session, "subject", session.subjectId(),
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(keys.size())));
        return new SecurityAdministrationKeyInventoryResult(SecurityAdministrationResult.success(keys.size()), keys);
    }

    /**
     * Lists administrator-safe key metadata for all cataloged key references.
     *
     * @param actor authenticated caller
     * @return safe key inventory result
     */
    public SecurityAdministrationKeyInventoryResult listAdminKeys(final SubjectSession actor) {
        if (!isSecurityAdmin(actor)) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.KEY_LIST_ADMIN,
                    "key",
                    "hidden");
            return new SecurityAdministrationKeyInventoryResult(result, List.of());
        }
        final List<CatalogKeyReferenceRecord> records = catalogRegistry.listKeyReferences();
        final ArrayList<SecurityAdministrationKeySummary> keys = new ArrayList<>(records.size());
        for (final CatalogKeyReferenceRecord key : records) {
            keys.add(keySummary(key));
        }
        audit(SecurityAdministrationOperation.KEY_LIST_ADMIN, actor, "key", "inventory",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.SUCCESS,
                Map.of("affectedCount", Integer.toString(keys.size())));
        return new SecurityAdministrationKeyInventoryResult(SecurityAdministrationResult.success(keys.size()), keys);
    }

    /**
     * Disables the caller's own unused key reference.
     *
     * <p>References reserved for API-key verifier or local TOTP use by the {@code api-key-} and
     * {@code mfa-totp-} prefixes are refused independently of the current identity repository
     * snapshot. Credential creation and provider retirement do not share an atomic store, so a
     * snapshot-only use check would race with creation.</p>
     *
     * @param actor authenticated caller
     * @param keyReferenceId key-reference id
     * @return aggregate operation result
     */
    public SecurityAdministrationResult disableOwnKey(final SubjectSession actor, final String keyReferenceId) {
        return retireOwnKey(actor, keyReferenceId, false);
    }

    /**
     * Deletes the caller's own unused key reference.
     *
     * <p>References reserved for API-key verifier or local TOTP use by the {@code api-key-} and
     * {@code mfa-totp-} prefixes are refused independently of the current identity repository
     * snapshot. Credential creation and provider retirement do not share an atomic store, so a
     * snapshot-only use check would race with creation.</p>
     *
     * @param actor authenticated caller
     * @param keyReferenceId key-reference id
     * @return aggregate operation result
     */
    public SecurityAdministrationResult deleteOwnKey(final SubjectSession actor, final String keyReferenceId) {
        return retireOwnKey(actor, keyReferenceId, true);
    }

    /**
     * Reports that bounded redacted audit read is unsupported by the current T8 audit store API.
     *
     * @param actor authenticated caller
     * @return unsupported or denied result
     */
    public SecurityAdministrationResult readAudit(final SubjectSession actor) {
        if (actor == null || (!actor.identityPermissions().contains(IdentityPermission.AUDIT_READ)
                && !isSecurityAdmin(actor))) {
            return denied(actor, SecurityAdministrationOperation.AUDIT_READ, "audit", "hidden",
                    SecurityAdministrationReason.AUDITOR_REQUIRED);
        }
        return unsupported(
                actor,
                SecurityAdministrationOperation.AUDIT_READ,
                "audit",
                "bounded",
                SecurityAdministrationReason.AUDIT_READ_UNSUPPORTED);
    }

    /**
     * Reads the newest bounded redacted audit summaries through the T8 safe read surface.
     *
     * @param actor authenticated auditor or security administrator
     * @param limit positive bounded event page size
     * @return safe audit-read result
     */
    public SecurityAdministrationAuditReadResult readAudit(final SubjectSession actor, final int limit) {
        return readAudit(actor, limit, 0);
    }

    /**
     * Reads bounded redacted audit summaries through the T8 safe read surface.
     *
     * @param actor authenticated auditor or security administrator
     * @param limit positive bounded event page size
     * @param offset non-negative newest-first page offset
     * @return safe audit-read result
     */
    public SecurityAdministrationAuditReadResult readAudit(final SubjectSession actor, final int limit, final int offset) {
        if (actor == null || (!actor.identityPermissions().contains(IdentityPermission.AUDIT_READ)
                && !isSecurityAdmin(actor))) {
            final SecurityAdministrationResult result = denied(
                    actor,
                    SecurityAdministrationOperation.AUDIT_READ,
                    "audit",
                    "hidden",
                    SecurityAdministrationReason.AUDITOR_REQUIRED);
            return new SecurityAdministrationAuditReadResult(result, List.of(), false, "DENIED", 0L, limit, offset);
        }
        if (auditReadService == null) {
            final SecurityAdministrationResult result = unsupported(
                    actor,
                    SecurityAdministrationOperation.AUDIT_READ,
                    "audit",
                    "bounded",
                    SecurityAdministrationReason.AUDIT_READ_UNSUPPORTED);
            return new SecurityAdministrationAuditReadResult(result, List.of(), false, "UNSUPPORTED", 0L, limit, offset);
        }
        final BoundedAuditReadResult read = auditReadService.read(limit, offset);
        audit(SecurityAdministrationOperation.AUDIT_READ, actor, "audit", "bounded",
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.AUDIT_READ_COMPLETED,
                Map.of("limit", Integer.toString(limit), "offset", Integer.toString(offset)));
        return new SecurityAdministrationAuditReadResult(
                new SecurityAdministrationResult(
                        SecurityAdministrationStatus.SUCCESS,
                        SecurityAdministrationReason.AUDIT_READ_COMPLETED,
                        read.summaries().size(),
                        Map.of("chainDiagnostic", read.chainDiagnostic())),
                read.summaries(),
                read.chainValid(),
                read.chainDiagnostic(),
                read.verifiedEventCount(),
                read.pageLimit(),
                read.pageOffset());
    }

    private SecurityAdministrationResult registerAssignedKey(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String ownerSubjectId,
            final SecretLifecycleResult lifecycleResult,
            final KeyReferenceKind providerKind,
            final String algorithmId) {
        try {
            final CatalogKeyReferenceRecord record = new CatalogKeyReferenceRecord(
                    lifecycleResult.keyReferenceId(),
                    lifecycleResult.reference().source(),
                    providerKind,
                    KeyReferenceScope.SECURITY_DOMAIN,
                    KeyVerificationMethod.NONE,
                    null,
                    KeyAccessModel.EXTERNAL_PROVIDER_MANAGED,
                    ownerSubjectId,
                    CatalogKeyReferenceState.ACTIVE,
                    algorithmId,
                    actor.subjectId());
            audit(operation, actor, "key", record.keyReferenceId(), SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS, Map.of("precommit", "true"));
            catalogRegistry.createKeyReferenceIfAbsent(record);
            return success(actor, operation, "key", record.keyReferenceId(), 1);
        } catch (final ServerCatalogFormatException | IllegalArgumentException exception) {
            return registrationRejectedAfterProviderSuccess(actor, operation, lifecycleResult, providerKind);
        }
    }

    private SecurityAdministrationResult rejectExistingKeyReference(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String keyReferenceId) {
        try {
            if (catalogRegistry.keyReferenceExists(keyReferenceId)) {
                return rejected(actor, operation, "key", "hidden",
                        SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED);
            }
            return null;
        } catch (final ServerCatalogFormatException | IllegalArgumentException exception) {
            return failed(actor, operation, "key", "hidden", SecurityAdministrationReason.STORE_REJECTED);
        }
    }

    private SecurityAdministrationResult registrationRejectedAfterProviderSuccess(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final SecretLifecycleResult lifecycleResult,
            final KeyReferenceKind providerKind) {
        if (keyReferenceExistsAfterProviderSuccess(lifecycleResult.keyReferenceId())) {
            audit(operation, actor, "key", "hidden", SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED,
                    Map.of("providerCleanup", "SKIPPED_EXISTING_REFERENCE"));
            return SecurityAdministrationResult.rejected(SecurityAdministrationReason.KEY_OWNER_TRANSFER_REJECTED);
        }
        final String cleanup = cleanupUnregisteredProviderKey(lifecycleResult, providerKind);
        audit(operation, actor, "key", "hidden", SecurityAdministrationStatus.FAILED,
                SecurityAdministrationReason.STORE_REJECTED, Map.of("providerCleanup", cleanup));
        return SecurityAdministrationResult.failed(SecurityAdministrationReason.STORE_REJECTED);
    }

    private boolean keyReferenceExistsAfterProviderSuccess(final String keyReferenceId) {
        try {
            return catalogRegistry.keyReferenceExists(keyReferenceId);
        } catch (final ServerCatalogFormatException | IllegalArgumentException exception) {
            return false;
        }
    }

    private String cleanupUnregisteredProviderKey(
            final SecretLifecycleResult lifecycleResult,
            final KeyReferenceKind providerKind) {
        if (secretProviderRegistry == null) {
            return "UNAVAILABLE";
        }
        try {
            final SecretProvider provider = secretProviderRegistry.provider(providerKind);
            final SecretLifecycleResult deleted =
                    provider.delete(lifecycleResult.keyReferenceId(), lifecycleResult.reference());
            if (deleted.status() == SecretLifecycleStatus.SUCCESS) {
                return "DELETE_SUCCESS";
            }
            if (deleted.status() == SecretLifecycleStatus.UNSUPPORTED) {
                return "DELETE_UNSUPPORTED";
            }
            return "DELETE_FAILED";
        } catch (final SecretProviderException | IllegalArgumentException exception) {
            return "DELETE_FAILED";
        }
    }

    private SecurityAdministrationKeyProviderSummary keyProviderSummary(final KeyReferenceKind kind) {
        if (secretProviderRegistry == null) {
            return unsupportedProviderSummary(kind, "UNCONFIGURED");
        }
        try {
            final SecretProvider provider = secretProviderRegistry.provider(kind);
            final SecretLifecycleCapabilities capabilities = provider.lifecycleCapabilities();
            final boolean unsupported = !capabilities.generateSupported()
                    && !capabilities.importSupported()
                    && !capabilities.disableSupported()
                    && !capabilities.deleteSupported()
                    && !capabilities.metadataSupported();
            return new SecurityAdministrationKeyProviderSummary(
                    kind.name(),
                    kind.scheme(),
                    true,
                    capabilities.generateSupported(),
                    capabilities.importSupported(),
                    capabilities.disableSupported(),
                    capabilities.deleteSupported(),
                    capabilities.metadataSupported(),
                    unsupported ? "CONFIGURED_UNSUPPORTED" : "CONFIGURED");
        } catch (final SecretProviderException exception) {
            return unsupportedProviderSummary(kind, "UNCONFIGURED");
        }
    }

    private static SecurityAdministrationKeyProviderSummary unsupportedProviderSummary(
            final KeyReferenceKind kind,
            final String status) {
        return new SecurityAdministrationKeyProviderSummary(
                kind.name(),
                kind.scheme(),
                false,
                false,
                false,
                false,
                false,
                false,
                status);
    }

    private SecurityAdministrationResult retireOwnKey(
            final SubjectSession actor,
            final String keyReferenceId,
            final boolean delete) {
        final SubjectSession session = Objects.requireNonNull(actor, "actor");
        final SecurityAdministrationOperation operation = delete
                ? SecurityAdministrationOperation.KEY_DELETE_OWN
                : SecurityAdministrationOperation.KEY_DISABLE_OWN;
        try {
            final CatalogKeyReferenceRecord key = keyReference(keyReferenceId);
            if (!session.subjectId().equals(key.ownerSubjectId()) || key.state() != CatalogKeyReferenceState.ACTIVE) {
                return rejected(session, operation, "key", "hidden", SecurityAdministrationReason.KEY_UNAVAILABLE);
            }
            // IdentityValidation reserves these prefixes for credentials. Their creation and
            // provider retirement are not atomic across the identity and catalog stores.
            if (key.keyReferenceId().startsWith(API_KEY_VERIFIER_REFERENCE_PREFIX)
                    || key.keyReferenceId().startsWith(LOCAL_TOTP_REFERENCE_PREFIX)) {
                return rejected(session, operation, "key", key.keyReferenceId(), SecurityAdministrationReason.KEY_IN_USE);
            }
            final List<CatalogKeyUsageReference> usage = catalogRegistry.keyUsageReferences(key.keyReferenceId());
            if (!usage.isEmpty()) {
                return rejected(session, operation, "key", key.keyReferenceId(), SecurityAdministrationReason.KEY_IN_USE);
            }
            if (secretProviderRegistry == null) {
                return failed(session, operation, "key", key.keyReferenceId(),
                        SecurityAdministrationReason.PROVIDER_LIFECYCLE_REJECTED);
            }
            final SecretProvider provider = secretProviderRegistry.provider(key.providerKind());
            final SecretLifecycleResult providerResult = delete
                    ? provider.delete(key.keyReferenceId(), org.egothor.server.internal.secrets.KeyReference.parse(key.source()))
                    : provider.disable(key.keyReferenceId(), org.egothor.server.internal.secrets.KeyReference.parse(key.source()));
            if (providerResult.status() == SecretLifecycleStatus.UNSUPPORTED) {
                return unsupported(session, operation, "key", key.keyReferenceId(),
                        SecurityAdministrationReason.PROVIDER_LIFECYCLE_REJECTED);
            }
            if (providerResult.status() != SecretLifecycleStatus.SUCCESS) {
                return failed(session, operation, "key", key.keyReferenceId(),
                        SecurityAdministrationReason.PROVIDER_LIFECYCLE_REJECTED);
            }
            audit(operation, session, "key", key.keyReferenceId(), SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS, Map.of("precommit", "true"));
            if (delete) {
                catalogRegistry.removeKeyReference(key.keyReferenceId());
            } else {
                catalogRegistry.updateKeyReference(key.keyReferenceId(), existing -> new CatalogKeyReferenceRecord(
                        existing.keyReferenceId(),
                        existing.source(),
                        existing.providerKind(),
                        existing.scope(),
                        existing.verificationMethod(),
                        existing.verificationValue(),
                        existing.accessModel(),
                        existing.ownerSubjectId(),
                        CatalogKeyReferenceState.DISABLED,
                        existing.algorithmId(),
                        existing.createdBySubjectId()));
            }
            return success(session, operation, "key", key.keyReferenceId(), 1);
        } catch (final ServerCatalogFormatException | SecretProviderException | IllegalArgumentException exception) {
            return failed(session, operation, "key", "hidden", SecurityAdministrationReason.KEY_USAGE_UNKNOWN);
        }
    }

    private CatalogKeyReferenceRecord keyReference(final String keyReferenceId) {
        for (final CatalogKeyReferenceRecord key : catalogRegistry.listKeyReferences()) {
            if (key.keyReferenceId().equals(keyReferenceId)) {
                return key;
            }
        }
        throw new ServerCatalogFormatException("Catalog key reference is missing.");
    }

    private SecurityAdministrationKeySummary keySummary(final CatalogKeyReferenceRecord key) {
        final List<CatalogKeyUsageReference> usages = catalogRegistry.keyUsageReferences(key.keyReferenceId());
        final ArrayList<String> safeUsages = new ArrayList<>(usages.size());
        for (final CatalogKeyUsageReference usage : usages) {
            safeUsages.add(usage.indexId() + '_' + usage.usageKind());
        }
        return new SecurityAdministrationKeySummary(
                key.keyReferenceId(),
                key.ownerSubjectId(),
                key.providerKind().name(),
                key.algorithmId(),
                key.state().name(),
                safeUsages);
    }

    private SecurityAdministrationApiKeySummary apiKeySummary(final ApiKeyCredentialSummary credential) {
        return new SecurityAdministrationApiKeySummary(
                credential.credentialId(),
                credential.subjectId(),
                apiKeyStatus(credential),
                credential.notBefore(),
                credential.notAfter());
    }

    private String apiKeyStatus(final ApiKeyCredentialSummary credential) {
        if (!credential.enabled()) {
            return "DISABLED";
        }
        final Instant now = clock.instant();
        if (credential.notBefore() != null && now.isBefore(Instant.parse(credential.notBefore()))) {
            return "NOT_ACTIVE";
        }
        if (credential.notAfter() != null && !now.isBefore(Instant.parse(credential.notAfter()))) {
            return "EXPIRED";
        }
        return "ACTIVE";
    }

    private static Instant parseOptionalInstant(final String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Instant.parse(value);
    }

    private static SecurityAdministrationIndexSecuritySummary indexSecuritySummary(final CatalogIndexRecord record) {
        final CatalogSecurityDescriptor security = record.security();
        final IndexAuthorizationDescriptor authorization = security.authorization();
        return new SecurityAdministrationIndexSecuritySummary(
                record.indexId(),
                record.ownerSubjectId(),
                record.state().name(),
                aclSummaries(authorization.aclEntries()),
                confidentialitySummary(security.confidentiality(), authorization.confidentialityPolicy()),
                integritySummary(security.integrity(), authorization.integrityPolicy()),
                conflictSummary(security.conflict(), authorization.conflictPolicy()),
                acceptedAuthenticationSummary(authorization.acceptedAuthenticationPolicy()),
                levelSummaries(authorization.confidentialityLevelRegistry()),
                levelSummaries(authorization.integrityLevelRegistry()));
    }

    private static List<SecurityAdministrationIndexSecuritySummary.AclSummary> aclSummaries(
            final List<IndexAclEntry> entries) {
        final ArrayList<SecurityAdministrationIndexSecuritySummary.AclSummary> summaries =
                new ArrayList<>(entries.size());
        for (final IndexAclEntry entry : entries) {
            summaries.add(new SecurityAdministrationIndexSecuritySummary.AclSummary(
                    entry.principalKind().name(),
                    entry.principalId(),
                    aclPermissionNames(entry.permissions()),
                    entry.enabled()));
        }
        return List.copyOf(summaries);
    }

    private static List<String> aclPermissionNames(final List<IndexAclPermission> permissions) {
        final ArrayList<String> names = new ArrayList<>(permissions.size());
        for (final IndexAclPermission permission : permissions) {
            names.add(permission.name());
        }
        return List.copyOf(names);
    }

    private static SecurityAdministrationIndexSecuritySummary.ConfidentialitySummary confidentialitySummary(
            final CatalogConfidentialityDescriptor descriptor,
            final ConfidentialityPolicy policy) {
        return new SecurityAdministrationIndexSecuritySummary.ConfidentialitySummary(
                descriptor.classificationLevel(),
                descriptor.classificationRank(),
                descriptor.compartments(),
                policy.enabled(),
                policy.readRule().name(),
                policy.writeRule().name(),
                policy.compartmentRule().name());
    }

    private static SecurityAdministrationIndexSecuritySummary.IntegritySummary integritySummary(
            final CatalogIntegrityDescriptor descriptor,
            final IntegrityPolicy policy) {
        return new SecurityAdministrationIndexSecuritySummary.IntegritySummary(
                descriptor.integrityLevel(),
                descriptor.integrityRank(),
                descriptor.trustedIngestRequired(),
                descriptor.allowedIngestProfiles(),
                policy.enabled(),
                policy.readRule().name(),
                policy.writeRule().name());
    }

    private static SecurityAdministrationIndexSecuritySummary.ConflictSummary conflictSummary(
            final CatalogConflictDescriptor descriptor,
            final ConflictPolicy policy) {
        return new SecurityAdministrationIndexSecuritySummary.ConflictSummary(
                descriptor.conflictClass(),
                descriptor.conflictGroup(),
                policy.enabled());
    }

    private static SecurityAdministrationIndexSecuritySummary.AcceptedAuthenticationSummary acceptedAuthenticationSummary(
            final AcceptedAuthenticationPolicy policy) {
        final ArrayList<String> methods = new ArrayList<>(policy.allowedAuthenticationMethods().size());
        for (final AuthenticationMethod method : policy.allowedAuthenticationMethods()) {
            methods.add(method.name());
        }
        return new SecurityAdministrationIndexSecuritySummary.AcceptedAuthenticationSummary(
                policy.allowedProviderIds(),
                policy.allowedProviderKindIds(),
                methods,
                policy.allowedEvidenceSchemaIds(),
                policy.minimumAssuranceRank(),
                policy.requireMfa(),
                policy.allowDevelopmentProviders(),
                policy.requireProductionEligibleProvider(),
                policy.rejectPublicProviders(),
                policy.serviceOnly());
    }

    private static List<SecurityAdministrationIndexSecuritySummary.LevelSummary> levelSummaries(
            final AuthorizationLevelRegistry registry) {
        final ArrayList<SecurityAdministrationIndexSecuritySummary.LevelSummary> summaries =
                new ArrayList<>(registry.levels().size());
        for (final AuthorizationLevelRecord level : registry.levels()) {
            summaries.add(new SecurityAdministrationIndexSecuritySummary.LevelSummary(
                    level.levelId(),
                    level.rank(),
                    level.enabled()));
        }
        return List.copyOf(summaries);
    }

    private boolean enabledSubject(final String subjectId) {
        final IdentitySubjectRecord subject = identityRepository.load().subject(subjectId);
        return subject != null && subject.enabled();
    }

    private static SecurityAdministrationReason importRejectedReason(final MonitoredKeyImportDiagnostic diagnostic) {
        if (diagnostic == MonitoredKeyImportDiagnostic.IMPORT_FILE_NAME_REJECTED
                || diagnostic == MonitoredKeyImportDiagnostic.IMPORT_FILE_OUTSIDE_IMPORT_DIRECTORY) {
            return SecurityAdministrationReason.IMPORT_FILE_NAME_REJECTED;
        }
        if (diagnostic == MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED) {
            return SecurityAdministrationReason.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED;
        }
        return SecurityAdministrationReason.IMPORT_FILE_CONTROL_REJECTED;
    }

    private static SecurityAdministrationReason importFailedReason(final MonitoredKeyImportDiagnostic diagnostic) {
        if (diagnostic == MonitoredKeyImportDiagnostic.IMPORT_FILE_DELETE_FAILED) {
            return SecurityAdministrationReason.IMPORT_FILE_DELETE_FAILED;
        }
        if (diagnostic == MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED) {
            return SecurityAdministrationReason.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED;
        }
        return SecurityAdministrationReason.PROVIDER_LIFECYCLE_REJECTED;
    }

    private static SecurityAdministrationReason importUnsupportedReason(final MonitoredKeyImportDiagnostic diagnostic) {
        if (diagnostic == MonitoredKeyImportDiagnostic.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED) {
            return SecurityAdministrationReason.IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED;
        }
        return SecurityAdministrationReason.PROVIDER_IMPORT_UNSUPPORTED;
    }

    private static void validateLevelRegistryReplacement(
            final CatalogIndexRecord record,
            final AuthorizationLevelRegistry confidentialityLevels,
            final AuthorizationLevelRegistry integrityLevels) {
        final CatalogSecurityDescriptor security = record.security();
        final IndexAuthorizationDescriptor authorization = security.authorization();
        validateLevelReference(
                Objects.requireNonNull(confidentialityLevels, "confidentialityLevels"),
                security.confidentiality().classificationLevel(),
                security.confidentiality().classificationRank(),
                "confidentiality descriptor");
        if (authorization.confidentialityPolicy().enabled()) {
            validateLevelReference(
                    confidentialityLevels,
                    authorization.confidentialityPolicy().classificationLabel(),
                    authorization.confidentialityPolicy().classificationRank(),
                    "confidentiality policy");
        }
        validateLevelReference(
                Objects.requireNonNull(integrityLevels, "integrityLevels"),
                security.integrity().integrityLevel(),
                security.integrity().integrityRank(),
                "integrity descriptor");
        if (authorization.integrityPolicy().enabled()) {
            validateLevelReference(
                    integrityLevels,
                    authorization.integrityPolicy().integrityLabel(),
                    authorization.integrityPolicy().integrityRank(),
                    "integrity policy");
        }
    }

    private static void validateLevelReference(
            final AuthorizationLevelRegistry registry,
            final String levelId,
            final int expectedRank,
            final String context) {
        if (registry.resolvesToAnonymousFallback(levelId) || registry.resolveRank(levelId) != expectedRank) {
            throw new ServerCatalogFormatException("Replacement " + context + " level reference is invalid.");
        }
    }

    private SecurityAdministrationResult storeIdentity(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final IdentityMutation mutation) {
        try {
            audit(operation, actor, targetKind, targetId, SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS, Map.of("precommit", "true"));
            mutation.apply();
            return success(actor, operation, targetKind, targetId, 1);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            return failed(actor, operation, targetKind, "hidden", SecurityAdministrationReason.STORE_REJECTED);
        }
    }

    private static ExternalEnrollmentAdministrationResult deniedEnrollment() {
        return new ExternalEnrollmentAdministrationResult(
                ExternalEnrollmentAdministrationStatus.DENIED,
                org.egothor.server.internal.identity.ExternalEnrollmentReason.SECURITY_ADMIN_REQUIRED,
                0,
                List.of(),
                List.of(),
                null);
    }

    private static ExternalEnrollmentAdministrationResult failedEnrollment(
            final org.egothor.server.internal.identity.ExternalEnrollmentReason reason) {
        return new ExternalEnrollmentAdministrationResult(
                ExternalEnrollmentAdministrationStatus.FAILED,
                reason,
                0,
                List.of(),
                List.of(),
                null);
    }

    private SecurityAdministrationExternalBindingResult externalBindingMutation(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final ExternalBindingMutation mutation) {
        try {
            audit(operation, actor, targetKind, "hidden", SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS, Map.of("precommit", "true"));
            final ExternalIdentityBindingAdministrationSummary binding = mutation.apply();
            return new SecurityAdministrationExternalBindingResult(
                    success(actor, operation, targetKind, binding.mappingId(), 1),
                    List.of(),
                    binding);
        } catch (final IdentityRepositoryFormatException | IllegalArgumentException exception) {
            final SecurityAdministrationReason reason = operation == SecurityAdministrationOperation.DISABLE_EXTERNAL_BINDING
                    ? SecurityAdministrationReason.EXTERNAL_BINDING_UNAVAILABLE
                    : SecurityAdministrationReason.EXTERNAL_EVIDENCE_REJECTED;
            final SecurityAdministrationResult result = rejected(actor, operation, targetKind, "hidden", reason);
            return new SecurityAdministrationExternalBindingResult(result, List.of(), null);
        }
    }

    private SecurityAdministrationResult storeIndex(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String indexId,
            final java.util.function.UnaryOperator<CatalogIndexRecord> mutation,
            final PhysicalIndexExecutionContext execution) {
        try {
            indexSecurityMutationAccess.updateIndex(indexId, current -> {
                final IdentityRepositorySnapshot snapshot = identityRepository.load();
                if (!SearchTargetAccess.currentSessionPermissionsMatch(actor, snapshot, clock.instant())
                        || execution.permit() != null
                            && !execution.permit().validFor(current, actor, clock.instant())
                        || execution.permit() == null
                            && current.security().authorization().conflictPolicy().enabled()
                        || !indexAuthorizationService.authorize(new AuthorizationRequest(actor, snapshot, current,
                                IndexOperation.INDEX_CONFIGURE_SECURITY, clock.instant(),
                                execution.authenticationContext(), null, null, false, false, null,
                                execution.conflictContext(), execution.requestId())).allowed()) {
                    throw new IllegalStateException("Physical security mutation is not authorized.");
                }
                audit(operation, actor, "index", current.indexId(), SecurityAdministrationStatus.SUCCESS,
                        SecurityAdministrationReason.SUCCESS, Map.of("precommit", "true"));
            }, mutation);
            return success(actor, operation, "index", indexId, 1);
        } catch (final ServerCatalogFormatException | IllegalArgumentException | IllegalStateException exception) {
            return failed(actor, operation, "index", "hidden", SecurityAdministrationReason.INDEX_UNAVAILABLE);
        }
    }

    private SecurityAdministrationResult denied(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId) {
        return denied(actor, operation, targetKind, targetId, SecurityAdministrationReason.SECURITY_ADMIN_REQUIRED);
    }

    private SecurityAdministrationResult denied(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final SecurityAdministrationReason reason) {
        audit(operation, actor, targetKind, targetId, SecurityAdministrationStatus.DENIED, reason, Map.of());
        return SecurityAdministrationResult.denied(reason);
    }

    private SecurityAdministrationResult rejected(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final SecurityAdministrationReason reason) {
        audit(operation, actor, targetKind, targetId, SecurityAdministrationStatus.REJECTED, reason, Map.of());
        return SecurityAdministrationResult.rejected(reason);
    }

    private SecurityAdministrationResult unsupported(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final SecurityAdministrationReason reason) {
        audit(operation, actor, targetKind, targetId, SecurityAdministrationStatus.UNSUPPORTED, reason, Map.of());
        return SecurityAdministrationResult.unsupported(reason);
    }

    private SecurityAdministrationResult failed(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final SecurityAdministrationReason reason) {
        audit(operation, actor, targetKind, targetId, SecurityAdministrationStatus.FAILED, reason, Map.of());
        return SecurityAdministrationResult.failed(reason);
    }

    private SecurityAdministrationResult success(
            final SubjectSession actor,
            final SecurityAdministrationOperation operation,
            final String targetKind,
            final String targetId,
            final int affectedCount) {
        try {
            audit(operation, actor, targetKind, targetId, SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS, Map.of());
            return SecurityAdministrationResult.success(affectedCount);
        } catch (final IllegalArgumentException
                | IllegalStateException
                | java.io.UncheckedIOException
                | SecurityException exception) {
            return new SecurityAdministrationResult(
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.SUCCESS,
                    affectedCount,
                    Map.of("postcommitAudit", "POSTCOMMIT_AUDIT_FAILED"));
        }
    }

    private void audit(
            final SecurityAdministrationOperation operation,
            final SubjectSession actor,
            final String targetKind,
            final String targetId,
            final SecurityAdministrationStatus status,
            final SecurityAdministrationReason reason,
            final Map<String, String> payload) {
        final String actorSubjectId = actor == null ? "anonymous" : actor.subjectId();
        auditSink.record(new SecurityAdministrationAuditEvent(
                clock.instant(),
                operation,
                actorSubjectId,
                targetKind,
                targetId,
                status,
                reason,
                payload));
    }

    private static boolean isSecurityAdmin(final SubjectSession session) {
        return session != null && (session.identityPermissions().contains(IdentityPermission.SECURITY_ADMIN)
                || session.identityPermissions().contains(IdentityPermission.SERVER_ADMIN));
    }

    private static boolean isOwnerTransferAdmin(final SubjectSession session) {
        return isSecurityAdmin(session)
                || (session != null
                && session.identityPermissions().contains(IdentityPermission.SECURITY_CISO_OVERRIDE));
    }

    private static String documentServerPermissionPolicyFingerprint(
            final String domainId,
            final boolean enabled,
            final long generation,
            final List<DocumentServerPermissionGrantRecord> grants) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final StringBuilder canonical = new StringBuilder(1024);
            canonical.append("egothor-k10d-document-server-domain-permission-policy-v1\n")
                    .append(domainId).append('\n')
                    .append(enabled).append('\n')
                    .append(generation).append('\n');
            for (final DocumentServerPermissionGrantRecord grant : grants) {
                canonical.append(grant.principalKind().name()).append('\u0000')
                        .append(grant.principalId()).append('\u0000')
                        .append(grant.enabled()).append('\u0000');
                for (final IdentityPermission permission : grant.permissions()) {
                    canonical.append(permission.name()).append(',');
                }
                canonical.append('\n');
            }
            return "sha256:" + HexFormat.of().formatHex(digest.digest(
                    canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private static String validateDocumentStoreDomainId(final String value) {
        Objects.requireNonNull(value, "documentStoreDomainId");
        final String text = value.trim();
        if (text.length() < 3 || text.length() > 64) {
            throw new IllegalArgumentException("documentStoreDomainId is outside the accepted bounds.");
        }
        final char first = text.charAt(0);
        if (first < 'a' || first > 'z') {
            throw new IllegalArgumentException("documentStoreDomainId must start with a lowercase letter.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new IllegalArgumentException("documentStoreDomainId contains an unsupported character.");
            }
        }
        return text;
    }

    private static IdentityRoleRecord role(final IdentityRepositorySnapshot snapshot, final String roleId) {
        for (final IdentityRoleRecord role : snapshot.roles()) {
            if (role.roleId().equals(roleId)) {
                return role;
            }
        }
        return null;
    }

    private static IdentityGroupRecord group(final IdentityRepositorySnapshot snapshot, final String groupId) {
        for (final IdentityGroupRecord group : snapshot.groups()) {
            if (group.groupId().equals(groupId)) {
                return group;
            }
        }
        return null;
    }

    private static SecurityAdministrationSubjectSummary subjectSummary(final IdentitySubjectRecord subject) {
        return new SecurityAdministrationSubjectSummary(
                subject.subjectId(),
                subject.enabled(),
                subject.displayName(),
                subject.securityDomainId(),
                subject.maxClearanceLabel(),
                subject.maxClearanceRank(),
                subject.compartments(),
                subject.integrityLabel(),
                subject.integrityRank(),
                subject.roleIds(),
                subject.groupIds());
    }

    private static SecurityAdministrationGroupSummary groupSummary(
            final IdentityRepositorySnapshot snapshot,
            final IdentityGroupRecord group) {
        final ArrayList<String> members = new ArrayList<>();
        for (final IdentitySubjectRecord subject : snapshot.subjects()) {
            if (subject.groupIds().contains(group.groupId())) {
                members.add(subject.subjectId());
            }
        }
        members.sort(String::compareTo);
        return new SecurityAdministrationGroupSummary(
                group.groupId(),
                group.enabled(),
                group.displayName(),
                members);
    }

    private static SecurityAdministrationRoleSummary roleSummary(final IdentityRoleRecord role) {
        return new SecurityAdministrationRoleSummary(
                role.roleId(),
                role.enabled(),
                role.displayName(),
                role.permissions());
    }

    private static boolean principalExists(
            final IdentityRepositorySnapshot snapshot,
            final AclPrincipalKind kind,
            final String principalId) {
        Objects.requireNonNull(kind, "kind");
        if (kind == AclPrincipalKind.SUBJECT) {
            final IdentitySubjectRecord subject = snapshot.subject(principalId);
            return subject != null && subject.enabled();
        }
        if (kind == AclPrincipalKind.ROLE) {
            final IdentityRoleRecord found = role(snapshot, principalId);
            return found != null && found.enabled();
        }
        for (final IdentityGroupRecord group : snapshot.groups()) {
            if (group.groupId().equals(principalId) && group.enabled()) {
                return true;
            }
        }
        return false;
    }

    private static IndexAuthorizationDescriptor grantAcl(
            final IndexAuthorizationDescriptor descriptor,
            final AclPrincipalKind principalKind,
            final String principalId,
            final IndexAclPermission permission) {
        final ArrayList<IndexAclEntry> entries = new ArrayList<>(descriptor.aclEntries().size() + 1);
        boolean replaced = false;
        for (final IndexAclEntry entry : descriptor.aclEntries()) {
            if (entry.principalKind() == principalKind && entry.principalId().equals(principalId)) {
                final EnumSet<IndexAclPermission> permissions = EnumSet.noneOf(IndexAclPermission.class);
                permissions.addAll(entry.permissions());
                permissions.add(Objects.requireNonNull(permission, "permission"));
                entries.add(new IndexAclEntry(principalKind, principalId, sortedPermissions(permissions), true));
                replaced = true;
            } else {
                entries.add(entry);
            }
        }
        if (!replaced) {
            entries.add(new IndexAclEntry(
                    principalKind,
                    principalId,
                    List.of(Objects.requireNonNull(permission, "permission")),
                    true));
        }
        return replaceAclEntries(descriptor, entries);
    }

    private static IndexAuthorizationDescriptor revokeAcl(
            final IndexAuthorizationDescriptor descriptor,
            final AclPrincipalKind principalKind,
            final String principalId,
            final IndexAclPermission permission) {
        final ArrayList<IndexAclEntry> entries = new ArrayList<>(descriptor.aclEntries().size());
        for (final IndexAclEntry entry : descriptor.aclEntries()) {
            if (entry.principalKind() == principalKind && entry.principalId().equals(principalId)) {
                final EnumSet<IndexAclPermission> permissions = EnumSet.noneOf(IndexAclPermission.class);
                permissions.addAll(entry.permissions());
                permissions.remove(Objects.requireNonNull(permission, "permission"));
                if (!permissions.isEmpty()) {
                    entries.add(new IndexAclEntry(principalKind, principalId, sortedPermissions(permissions), true));
                }
            } else {
                entries.add(entry);
            }
        }
        return replaceAclEntries(descriptor, entries);
    }

    private static List<IndexAclPermission> sortedPermissions(final Set<IndexAclPermission> permissions) {
        final ArrayList<IndexAclPermission> sorted = new ArrayList<>(permissions);
        sorted.sort(java.util.Comparator.comparing(Enum::name));
        return List.copyOf(sorted);
    }

    private static IndexAuthorizationDescriptor replaceAclEntries(
            final IndexAuthorizationDescriptor descriptor,
            final List<IndexAclEntry> entries) {
        return new IndexAuthorizationDescriptor(
                entries,
                descriptor.existenceHidingMode(),
                descriptor.acceptedAuthenticationPolicy(),
                descriptor.confidentialityLevelRegistry(),
                descriptor.integrityLevelRegistry(),
                descriptor.confidentialityPolicy(),
                descriptor.integrityPolicy(),
                descriptor.conflictPolicy());
    }

    private static CatalogIndexRecord replaceAuthorization(
            final CatalogIndexRecord record,
            final IndexAuthorizationDescriptor authorization) {
        final CatalogSecurityDescriptor security = record.security();
        return replaceSecurity(record, new CatalogSecurityDescriptor(
                security.confidentiality(),
                security.integrity(),
                security.conflict(),
                authorization));
    }

    private static CatalogIndexRecord replaceSecurity(
            final CatalogIndexRecord record,
            final CatalogSecurityDescriptor security) {
        return new CatalogIndexRecord(
                record.indexId(),
                record.displayName(),
                record.relativeStoragePath(),
                record.ownerSubjectId(),
                record.state(),
                record.offlineReason(),
                record.configFingerprint(),
                security,
                record.termHashDerivation(),
                record.profileRefs(),
                record.pipelineRefs());
    }

    @FunctionalInterface
    private interface IdentityMutation {
        IdentityRepositorySnapshot apply();
    }

    @FunctionalInterface
    private interface ExternalBindingMutation {
        ExternalIdentityBindingAdministrationSummary apply();
    }
}
