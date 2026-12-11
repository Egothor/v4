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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Deterministic JSON codec for the T6a local identity repository.
 *
 * <p>This class is intentionally not a general JSON framework. It encodes and decodes only the
 * version 2 identity repository format and rejects unknown fields.</p>
 */
final class IdentityRepositoryCodec {

    private static final String CHECKSUM_PREFIX = "sha256:";

    String encode(final IdentityRepositorySnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        final String payload = encodePayload(snapshot);
        final String checksum = checksum(encodeChecksumMaterial(snapshot, payload));
        final StringBuilder builder = new StringBuilder(payload.length() + 256);
        builder.append('{');
        appendStringField(builder, "format", IdentityRepositorySnapshot.FORMAT);
        builder.append(',');
        appendNumberField(builder, "version", IdentityRepositorySnapshot.VERSION);
        builder.append(',');
        appendStringField(builder, "repositoryId", snapshot.repositoryId());
        builder.append(',');
        appendNumberField(builder, "sequence", snapshot.sequence());
        builder.append(',');
        appendFieldName(builder, "payload");
        builder.append(payload).append(',');
        appendStringField(builder, "checksum", checksum);
        builder.append("}\n");
        return builder.toString();
    }

    IdentityRepositorySnapshot decode(final String text) {
        final JsonObject root = new JsonParser(text).parseObjectDocument();
        rejectUnknownFields(root, Set.of("format", "version", "repositoryId", "sequence", "payload", "checksum"));
        final String format = requireString(root, "format");
        if (!IdentityRepositorySnapshot.FORMAT.equals(format)) {
            throw new IdentityRepositoryFormatException("Identity repository format is unsupported.");
        }
        final int version = requireInt(root, "version");
        if (version != IdentityRepositorySnapshot.VERSION) {
            throw new IdentityRepositoryFormatException("Identity repository version is unsupported.");
        }
        final String repositoryId = requireString(root, "repositoryId");
        final long sequence = requireLong(root, "sequence");
        final JsonObject payload = requireObject(root, "payload");
        final String checksum = requireString(root, "checksum");
        final IdentityRepositorySnapshot snapshot = decodePayload(repositoryId, sequence, payload);
        final boolean includeRecoveries = payload.values().containsKey("localAccountRecoveries");
        final boolean includeEnrollment = payload.values().containsKey("externalEnrollmentPolicies");
        final boolean includeDocumentServerPolicies =
                payload.values().containsKey("documentServerDomainPermissionPolicies");
        final String expectedPayload = encodePayload(
                snapshot,
                includeRecoveries,
                includeEnrollment,
                includeDocumentServerPolicies);
        final String expectedChecksum = checksum(encodeChecksumMaterial(snapshot, expectedPayload));
        if (!expectedChecksum.equals(checksum)) {
            throw new IdentityRepositoryFormatException("Identity repository checksum does not match canonical content.");
        }
        return snapshot;
    }

    private static String encodeChecksumMaterial(
            final IdentityRepositorySnapshot snapshot,
            final String payload) {
        final StringBuilder builder = new StringBuilder(payload.length() + 192);
        builder.append('{');
        appendStringField(builder, "format", IdentityRepositorySnapshot.FORMAT);
        builder.append(',');
        appendNumberField(builder, "version", IdentityRepositorySnapshot.VERSION);
        builder.append(',');
        appendStringField(builder, "repositoryId", snapshot.repositoryId());
        builder.append(',');
        appendNumberField(builder, "sequence", snapshot.sequence());
        builder.append(',');
        appendFieldName(builder, "payload");
        builder.append(payload).append('}');
        return builder.toString();
    }

    private static String encodePayload(final IdentityRepositorySnapshot snapshot) {
        return encodePayload(snapshot, true, true, true);
    }

    private static String encodePayload(
            final IdentityRepositorySnapshot snapshot,
            final boolean includeRecoveries,
            final boolean includeEnrollment,
            final boolean includeDocumentServerPolicies) {
        final StringBuilder builder = new StringBuilder(4096);
        builder.append('{');
        appendFieldName(builder, "apiKeyCredentials");
        appendApiKeyCredentials(builder, snapshot.apiKeyCredentials());
        builder.append(',');
        appendFieldName(builder, "externalMappings");
        appendExternalMappings(builder, snapshot.externalMappings());
        builder.append(',');
        appendFieldName(builder, "externalProviders");
        appendExternalProviders(builder, snapshot.externalProviders());
        builder.append(',');
        appendFieldName(builder, "localPasswordCredentials");
        appendLocalPasswordCredentials(builder, snapshot.localPasswordCredentials());
        if (includeRecoveries) {
            builder.append(',');
            appendFieldName(builder, "localAccountRecoveries");
            appendLocalAccountRecoveries(builder, snapshot.localAccountRecoveries());
        }
        builder.append(',');
        appendFieldName(builder, "groups");
        appendGroups(builder, snapshot.groups());
        builder.append(',');
        appendFieldName(builder, "roles");
        appendRoles(builder, snapshot.roles());
        builder.append(',');
        appendFieldName(builder, "sessionAssurancePolicies");
        appendSessionAssurancePolicies(builder, snapshot.sessionAssurancePolicies());
        if (includeEnrollment) {
            builder.append(',');
            appendFieldName(builder, "externalEnrollmentPolicies");
            appendExternalEnrollmentPolicies(builder, snapshot.externalEnrollmentPolicies());
            builder.append(',');
            appendFieldName(builder, "pendingExternalEnrollments");
            appendPendingExternalEnrollments(builder, snapshot.pendingExternalEnrollments());
        }
        if (includeDocumentServerPolicies) {
            builder.append(',');
            appendFieldName(builder, "documentServerDomainPermissionPolicies");
            appendDocumentServerDomainPermissionPolicies(
                    builder,
                    snapshot.documentServerDomainPermissionPolicies());
        }
        builder.append(',');
        appendFieldName(builder, "subjects");
        appendSubjects(builder, snapshot.subjects());
        builder.append('}');
        return builder.toString();
    }

    private static IdentityRepositorySnapshot decodePayload(
            final String repositoryId,
            final long sequence,
            final JsonObject payload) {
        rejectUnknownFields(payload, Set.of(
                "subjects",
                "groups",
                "roles",
                "apiKeyCredentials",
                "localPasswordCredentials",
                "localAccountRecoveries",
                "externalProviders",
                "externalMappings",
                "sessionAssurancePolicies",
                "externalEnrollmentPolicies",
                "pendingExternalEnrollments",
                "documentServerDomainPermissionPolicies"));
        final List<SessionAssurancePolicyRecord> policies = payload.values().containsKey("sessionAssurancePolicies")
                ? decodeSessionAssurancePolicies(requireArray(payload, "sessionAssurancePolicies"))
                : List.of();
        return new IdentityRepositorySnapshot(
                repositoryId,
                sequence,
                decodeSubjects(requireArray(payload, "subjects")),
                decodeGroups(requireArray(payload, "groups")),
                decodeRoles(requireArray(payload, "roles")),
                decodeApiKeyCredentials(requireArray(payload, "apiKeyCredentials")),
                decodeLocalPasswordCredentials(requireArray(payload, "localPasswordCredentials")),
                decodeExternalProviders(requireArray(payload, "externalProviders")),
                decodeExternalMappings(requireArray(payload, "externalMappings")),
                policies,
                payload.values().containsKey("localAccountRecoveries")
                        ? decodeLocalAccountRecoveries(requireArray(payload, "localAccountRecoveries"))
                        : List.of(),
                payload.values().containsKey("externalEnrollmentPolicies")
                        ? decodeExternalEnrollmentPolicies(requireArray(payload, "externalEnrollmentPolicies"))
                        : List.of(),
                payload.values().containsKey("pendingExternalEnrollments")
                        ? decodePendingExternalEnrollments(requireArray(payload, "pendingExternalEnrollments"))
                        : List.of(),
                payload.values().containsKey("documentServerDomainPermissionPolicies")
                        ? decodeDocumentServerDomainPermissionPolicies(
                                requireArray(payload, "documentServerDomainPermissionPolicies"))
                        : List.of());
    }

    private static void appendDocumentServerDomainPermissionPolicies(
            final StringBuilder builder,
            final List<DocumentServerDomainPermissionPolicyRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final DocumentServerDomainPermissionPolicyRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "domainId", record.domainId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendNumberField(builder, "generation", record.generation());
            builder.append(',');
            appendStringField(builder, "policyFingerprint", record.policyFingerprint());
            builder.append(',');
            appendFieldName(builder, "grants");
            appendDocumentServerPermissionGrants(builder, record.grants());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<DocumentServerDomainPermissionPolicyRecord> decodeDocumentServerDomainPermissionPolicies(
            final JsonArray array) {
        validateArrayLength(array, "documentServerDomainPermissionPolicies",
                IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<DocumentServerDomainPermissionPolicyRecord> records =
                new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "documentServerDomainPermissionPolicies");
            rejectUnknownFields(object, Set.of(
                    "domainId",
                    "enabled",
                    "generation",
                    "policyFingerprint",
                    "grants"));
            records.add(new DocumentServerDomainPermissionPolicyRecord(
                    requireString(object, "domainId"),
                    requireBoolean(object, "enabled"),
                    requireLong(object, "generation"),
                    requireString(object, "policyFingerprint"),
                    decodeDocumentServerPermissionGrants(requireArray(object, "grants"))));
        }
        return records;
    }

    private static void appendDocumentServerPermissionGrants(
            final StringBuilder builder,
            final List<DocumentServerPermissionGrantRecord> grants) {
        builder.append('[');
        for (int index = 0; index < grants.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final DocumentServerPermissionGrantRecord grant = grants.get(index);
            builder.append('{');
            appendStringField(builder, "principalKind", grant.principalKind().name());
            builder.append(',');
            appendStringField(builder, "principalId", grant.principalId());
            builder.append(',');
            appendBooleanField(builder, "enabled", grant.enabled());
            builder.append(',');
            appendFieldName(builder, "permissions");
            appendPermissionArray(builder, grant.permissions());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<DocumentServerPermissionGrantRecord> decodeDocumentServerPermissionGrants(
            final JsonArray array) {
        validateArrayLength(array, "grants", 256);
        final ArrayList<DocumentServerPermissionGrantRecord> grants = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "grants");
            rejectUnknownFields(object, Set.of("principalKind", "principalId", "enabled", "permissions"));
            grants.add(new DocumentServerPermissionGrantRecord(
                    enumValue(DocumentServerPermissionPrincipalKind.class,
                            requireString(object, "principalKind"),
                            "principalKind"),
                    requireString(object, "principalId"),
                    decodePermissions(requireArray(object, "permissions")),
                    requireBoolean(object, "enabled")));
        }
        return grants;
    }

    private static void appendSessionAssurancePolicies(
            final StringBuilder builder,
            final List<SessionAssurancePolicyRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final SessionAssurancePolicyRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "policyId", record.policyId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendFieldName(builder, "authenticationMethods");
            appendAuthenticationMethods(builder, record.authenticationMethods());
            builder.append(',');
            appendFieldName(builder, "providerIds");
            appendStringArray(builder, record.providerIds());
            builder.append(',');
            appendStringField(builder, "maxClearanceLabel", record.maxClearanceLabel());
            builder.append(',');
            appendNumberField(builder, "maxClearanceRank", record.maxClearanceRank());
            builder.append(',');
            appendFieldName(builder, "allowedCompartments");
            appendStringArray(builder, record.allowedCompartments());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<SessionAssurancePolicyRecord> decodeSessionAssurancePolicies(final JsonArray array) {
        validateArrayLength(array, "sessionAssurancePolicies", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<SessionAssurancePolicyRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "sessionAssurancePolicies");
            rejectUnknownFields(object, Set.of(
                    "policyId",
                    "enabled",
                    "authenticationMethods",
                    "providerIds",
                    "maxClearanceLabel",
                    "maxClearanceRank",
                    "allowedCompartments"));
            records.add(new SessionAssurancePolicyRecord(
                    requireString(object, "policyId"),
                    requireBoolean(object, "enabled"),
                    decodeAuthenticationMethods(requireArray(object, "authenticationMethods")),
                    decodeStringArray(requireArray(object, "providerIds"), "providerIds"),
                    requireString(object, "maxClearanceLabel"),
                    requireInt(object, "maxClearanceRank"),
                    decodeStringArray(requireArray(object, "allowedCompartments"), "allowedCompartments")));
        }
        return records;
    }

    private static void appendExternalEnrollmentPolicies(
            final StringBuilder builder,
            final List<ExternalEnrollmentPolicyRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final ExternalEnrollmentPolicyRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "policyId", record.policyId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendStringField(builder, "mode", record.mode().name());
            builder.append(',');
            appendStringField(builder, "providerId", record.providerId());
            builder.append(',');
            appendStringField(builder, "providerKindId", record.providerKindId());
            builder.append(',');
            appendStringField(builder, "evidenceKindId", record.evidenceKindId());
            builder.append(',');
            appendStringField(builder, "evidenceSchemaId", record.evidenceSchemaId());
            appendOptionalStringField(builder, "issuer", record.issuer());
            appendOptionalStringField(builder, "audience", record.audience());
            appendOptionalStringField(builder, "verificationComponentId", record.verificationComponentId());
            appendOptionalStringField(builder, "trustAnchorFingerprintSummary", record.trustAnchorFingerprintSummary());
            appendOptionalStringField(builder, "certificateFingerprintSummary", record.certificateFingerprintSummary());
            builder.append(',');
            appendStringField(builder, "matchMode", record.matchMode().name());
            appendOptionalStringField(builder, "externalSubjectHash", record.externalSubjectHash());
            builder.append(',');
            appendFieldName(builder, "claimNames");
            appendStringArray(builder, record.claimNames());
            builder.append(',');
            appendStringField(builder, "defaultSecurityDomainId", record.defaultSecurityDomainId());
            builder.append(',');
            appendStringField(builder, "defaultClearanceLabel", record.defaultClearanceLabel());
            builder.append(',');
            appendNumberField(builder, "defaultClearanceRank", record.defaultClearanceRank());
            builder.append(',');
            appendStringField(builder, "defaultIntegrityLabel", record.defaultIntegrityLabel());
            builder.append(',');
            appendNumberField(builder, "defaultIntegrityRank", record.defaultIntegrityRank());
            builder.append(',');
            appendFieldName(builder, "defaultCompartments");
            appendStringArray(builder, record.defaultCompartments());
            builder.append(',');
            appendFieldName(builder, "defaultGroupIds");
            appendStringArray(builder, record.defaultGroupIds());
            builder.append(',');
            appendFieldName(builder, "defaultRoleIds");
            appendStringArray(builder, record.defaultRoleIds());
            appendOptionalStringField(builder, "targetSubjectId", record.targetSubjectId());
            builder.append(',');
            appendBooleanField(builder, "fallbackToPending", record.fallbackToPending());
            builder.append(',');
            appendNumberField(builder, "pendingTtlMinutes", record.pendingTtlMinutes());
            builder.append(',');
            appendStringField(builder, "createdAt", record.createdAt());
            builder.append(',');
            appendStringField(builder, "updatedAt", record.updatedAt());
            builder.append(',');
            appendStringField(builder, "createdBy", record.createdBy());
            builder.append(',');
            appendStringField(builder, "updatedBy", record.updatedBy());
            builder.append(',');
            appendStringField(builder, "policyFingerprint", record.policyFingerprint());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<ExternalEnrollmentPolicyRecord> decodeExternalEnrollmentPolicies(final JsonArray array) {
        validateArrayLength(array, "externalEnrollmentPolicies", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<ExternalEnrollmentPolicyRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "externalEnrollmentPolicies");
            rejectUnknownFields(object, Set.of(
                    "policyId",
                    "enabled",
                    "mode",
                    "providerId",
                    "providerKindId",
                    "evidenceKindId",
                    "evidenceSchemaId",
                    "issuer",
                    "audience",
                    "verificationComponentId",
                    "trustAnchorFingerprintSummary",
                    "certificateFingerprintSummary",
                    "matchMode",
                    "externalSubjectHash",
                    "claimNames",
                    "defaultSecurityDomainId",
                    "defaultClearanceLabel",
                    "defaultClearanceRank",
                    "defaultIntegrityLabel",
                    "defaultIntegrityRank",
                    "defaultCompartments",
                    "defaultGroupIds",
                    "defaultRoleIds",
                    "targetSubjectId",
                    "fallbackToPending",
                    "pendingTtlMinutes",
                    "createdAt",
                    "updatedAt",
                    "createdBy",
                    "updatedBy",
                    "policyFingerprint"));
            records.add(new ExternalEnrollmentPolicyRecord(
                    requireString(object, "policyId"),
                    requireBoolean(object, "enabled"),
                    enumValue(ExternalEnrollmentPolicyMode.class, requireString(object, "mode"), "mode"),
                    requireString(object, "providerId"),
                    requireString(object, "providerKindId"),
                    requireString(object, "evidenceKindId"),
                    requireString(object, "evidenceSchemaId"),
                    optionalString(object, "issuer"),
                    optionalString(object, "audience"),
                    optionalString(object, "verificationComponentId"),
                    optionalString(object, "trustAnchorFingerprintSummary"),
                    optionalString(object, "certificateFingerprintSummary"),
                    enumValue(ExternalEnrollmentMatchMode.class, requireString(object, "matchMode"), "matchMode"),
                    optionalString(object, "externalSubjectHash"),
                    decodeStringArray(requireArray(object, "claimNames"), "claimNames"),
                    requireString(object, "defaultSecurityDomainId"),
                    requireString(object, "defaultClearanceLabel"),
                    requireInt(object, "defaultClearanceRank"),
                    requireString(object, "defaultIntegrityLabel"),
                    requireInt(object, "defaultIntegrityRank"),
                    decodeStringArray(requireArray(object, "defaultCompartments"), "defaultCompartments"),
                    decodeStringArray(requireArray(object, "defaultGroupIds"), "defaultGroupIds"),
                    decodeStringArray(requireArray(object, "defaultRoleIds"), "defaultRoleIds"),
                    optionalString(object, "targetSubjectId"),
                    requireBoolean(object, "fallbackToPending"),
                    requireInt(object, "pendingTtlMinutes"),
                    requireString(object, "createdAt"),
                    requireString(object, "updatedAt"),
                    requireString(object, "createdBy"),
                    requireString(object, "updatedBy"),
                    requireString(object, "policyFingerprint")));
        }
        return records;
    }

    private static void appendPendingExternalEnrollments(
            final StringBuilder builder,
            final List<PendingExternalEnrollmentRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final PendingExternalEnrollmentRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "enrollmentId", record.enrollmentId());
            builder.append(',');
            appendStringField(builder, "policyId", record.policyId());
            builder.append(',');
            appendStringField(builder, "state", record.state().name());
            builder.append(',');
            appendStringField(builder, "providerId", record.providerId());
            builder.append(',');
            appendStringField(builder, "evidenceKindId", record.evidenceKindId());
            builder.append(',');
            appendStringField(builder, "evidenceSchemaId", record.evidenceSchemaId());
            builder.append(',');
            appendStringField(builder, "externalSubjectHash", record.externalSubjectHash());
            builder.append(',');
            appendStringField(builder, "evidenceFingerprint", record.evidenceFingerprint());
            appendOptionalStringField(builder, "claimsDigest", record.claimsDigest());
            builder.append(',');
            appendFieldName(builder, "claimNames");
            appendStringArray(builder, record.claimNames());
            builder.append(',');
            appendStringField(builder, "createdAt", record.createdAt());
            builder.append(',');
            appendStringField(builder, "lastSeenAt", record.lastSeenAt());
            builder.append(',');
            appendStringField(builder, "expiresAt", record.expiresAt());
            builder.append(',');
            appendNumberField(builder, "attemptCount", record.attemptCount());
            appendOptionalStringField(builder, "decidedAt", record.decidedAt());
            appendOptionalStringField(builder, "decidedBy", record.decidedBy());
            appendOptionalStringField(builder, "decisionReason", record.decisionReason());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<PendingExternalEnrollmentRecord> decodePendingExternalEnrollments(final JsonArray array) {
        validateArrayLength(array, "pendingExternalEnrollments", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<PendingExternalEnrollmentRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "pendingExternalEnrollments");
            rejectUnknownFields(object, Set.of(
                    "enrollmentId",
                    "policyId",
                    "state",
                    "providerId",
                    "evidenceKindId",
                    "evidenceSchemaId",
                    "externalSubjectHash",
                    "evidenceFingerprint",
                    "claimsDigest",
                    "claimNames",
                    "createdAt",
                    "lastSeenAt",
                    "expiresAt",
                    "attemptCount",
                    "decidedAt",
                    "decidedBy",
                    "decisionReason"));
            records.add(new PendingExternalEnrollmentRecord(
                    requireString(object, "enrollmentId"),
                    requireString(object, "policyId"),
                    enumValue(PendingExternalEnrollmentState.class, requireString(object, "state"), "state"),
                    requireString(object, "providerId"),
                    requireString(object, "evidenceKindId"),
                    requireString(object, "evidenceSchemaId"),
                    requireString(object, "externalSubjectHash"),
                    requireString(object, "evidenceFingerprint"),
                    optionalString(object, "claimsDigest"),
                    decodeStringArray(requireArray(object, "claimNames"), "claimNames"),
                    requireString(object, "createdAt"),
                    requireString(object, "lastSeenAt"),
                    requireString(object, "expiresAt"),
                    requireInt(object, "attemptCount"),
                    optionalString(object, "decidedAt"),
                    optionalString(object, "decidedBy"),
                    optionalString(object, "decisionReason")));
        }
        return records;
    }

    private static void appendSubjects(final StringBuilder builder, final List<IdentitySubjectRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final IdentitySubjectRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "subjectId", record.subjectId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendStringField(builder, "displayName", record.displayName());
            appendOptionalStringField(builder, "description", record.description());
            appendOptionalStringField(builder, "contactValue", record.contactValue());
            builder.append(',');
            appendStringField(builder, "securityDomainId", record.securityDomainId());
            builder.append(',');
            appendStringField(builder, "maxClearanceLabel", record.maxClearanceLabel());
            builder.append(',');
            appendNumberField(builder, "maxClearanceRank", record.maxClearanceRank());
            builder.append(',');
            appendFieldName(builder, "compartments");
            appendStringArray(builder, record.compartments());
            builder.append(',');
            appendStringField(builder, "integrityLabel", record.integrityLabel());
            builder.append(',');
            appendNumberField(builder, "integrityRank", record.integrityRank());
            builder.append(',');
            appendFieldName(builder, "roleIds");
            appendStringArray(builder, record.roleIds());
            builder.append(',');
            appendFieldName(builder, "groupIds");
            appendStringArray(builder, record.groupIds());
            builder.append(',');
            appendFieldName(builder, "principalAliases");
            appendStringArray(builder, record.principalAliases());
            builder.append(',');
            appendFieldName(builder, "extensionAttributes");
            appendStringMap(builder, record.extensionAttributes());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<IdentitySubjectRecord> decodeSubjects(final JsonArray array) {
        validateArrayLength(array, "subjects", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<IdentitySubjectRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "subjects");
            rejectUnknownFields(object, Set.of(
                    "subjectId",
                    "enabled",
                    "displayName",
                    "description",
                    "contactValue",
                    "securityDomainId",
                    "maxClearanceLabel",
                    "maxClearanceRank",
                    "compartments",
                    "integrityLabel",
                    "integrityRank",
                    "roleIds",
                    "groupIds",
                    "principalAliases",
                    "extensionAttributes"));
            records.add(new IdentitySubjectRecord(
                    requireString(object, "subjectId"),
                    requireBoolean(object, "enabled"),
                    requireString(object, "displayName"),
                    optionalString(object, "description"),
                    requireString(object, "securityDomainId"),
                    requireString(object, "maxClearanceLabel"),
                    requireInt(object, "maxClearanceRank"),
                    decodeStringArray(requireArray(object, "compartments"), "compartments"),
                    requireString(object, "integrityLabel"),
                    requireInt(object, "integrityRank"),
                    decodeStringArray(requireArray(object, "roleIds"), "roleIds"),
                    decodeStringArray(requireArray(object, "groupIds"), "groupIds"),
                    decodeStringArray(requireArray(object, "principalAliases"), "principalAliases"),
                    optionalString(object, "contactValue"),
                    decodeStringMap(requireObject(object, "extensionAttributes"))));
        }
        return records;
    }

    private static void appendGroups(final StringBuilder builder, final List<IdentityGroupRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final IdentityGroupRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "groupId", record.groupId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendStringField(builder, "displayName", record.displayName());
            appendOptionalStringField(builder, "description", record.description());
            builder.append(',');
            appendFieldName(builder, "extensionAttributes");
            appendStringMap(builder, record.extensionAttributes());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<IdentityGroupRecord> decodeGroups(final JsonArray array) {
        validateArrayLength(array, "groups", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<IdentityGroupRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "groups");
            rejectUnknownFields(object, Set.of("groupId", "enabled", "displayName", "description",
                    "extensionAttributes"));
            records.add(new IdentityGroupRecord(
                    requireString(object, "groupId"),
                    requireBoolean(object, "enabled"),
                    requireString(object, "displayName"),
                    optionalString(object, "description"),
                    decodeStringMap(requireObject(object, "extensionAttributes"))));
        }
        return records;
    }

    private static void appendRoles(final StringBuilder builder, final List<IdentityRoleRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final IdentityRoleRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "roleId", record.roleId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendStringField(builder, "displayName", record.displayName());
            appendOptionalStringField(builder, "description", record.description());
            builder.append(',');
            appendFieldName(builder, "permissions");
            appendPermissionArray(builder, record.permissions());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<IdentityRoleRecord> decodeRoles(final JsonArray array) {
        validateArrayLength(array, "roles", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<IdentityRoleRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "roles");
            rejectUnknownFields(object, Set.of("roleId", "enabled", "displayName", "description", "permissions"));
            records.add(new IdentityRoleRecord(
                    requireString(object, "roleId"),
                    requireBoolean(object, "enabled"),
                    requireString(object, "displayName"),
                    optionalString(object, "description"),
                    decodePermissions(requireArray(object, "permissions"))));
        }
        return records;
    }

    private static void appendApiKeyCredentials(
            final StringBuilder builder,
            final List<ApiKeyCredentialRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final ApiKeyCredentialRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "credentialId", record.credentialId());
            builder.append(',');
            appendStringField(builder, "subjectId", record.subjectId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            appendOptionalStringField(builder, "notBefore", record.notBefore());
            appendOptionalStringField(builder, "notAfter", record.notAfter());
            builder.append(',');
            appendStringField(builder, "verificationAlgorithm", record.verificationAlgorithm());
            builder.append(',');
            appendNumberField(builder, "verificationVersion", record.verificationVersion());
            builder.append(',');
            appendStringField(builder, "verificationSecretRef", record.verificationSecretRef());
            builder.append(',');
            appendStringField(builder, "salt", record.salt());
            builder.append(',');
            appendStringField(builder, "verifierValue", record.verifierValue());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<ApiKeyCredentialRecord> decodeApiKeyCredentials(final JsonArray array) {
        validateArrayLength(array, "apiKeyCredentials", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<ApiKeyCredentialRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "apiKeyCredentials");
            rejectUnknownFields(object, Set.of(
                    "credentialId",
                    "subjectId",
                    "enabled",
                    "notBefore",
                    "notAfter",
                    "verificationAlgorithm",
                    "verificationVersion",
                    "verificationSecretRef",
                    "salt",
                    "verifierValue"));
            records.add(new ApiKeyCredentialRecord(
                    requireString(object, "credentialId"),
                    requireString(object, "subjectId"),
                    requireBoolean(object, "enabled"),
                    optionalString(object, "notBefore"),
                    optionalString(object, "notAfter"),
                    requireString(object, "verificationAlgorithm"),
                    requireInt(object, "verificationVersion"),
                    requireString(object, "verificationSecretRef"),
                    requireString(object, "salt"),
                    requireString(object, "verifierValue")));
        }
        return records;
    }

    private static void appendLocalPasswordCredentials(
            final StringBuilder builder,
            final List<LocalPasswordCredentialRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final LocalPasswordCredentialRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "credentialId", record.credentialId());
            builder.append(',');
            appendStringField(builder, "providerId", record.providerId());
            builder.append(',');
            appendStringField(builder, "username", record.username());
            builder.append(',');
            appendStringField(builder, "subjectId", record.subjectId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            appendOptionalStringField(builder, "notBefore", record.notBefore());
            appendOptionalStringField(builder, "notAfter", record.notAfter());
            builder.append(',');
            appendStringField(builder, "passwordAlgorithm", record.passwordAlgorithm());
            builder.append(',');
            appendNumberField(builder, "passwordVersion", record.passwordVersion());
            builder.append(',');
            appendNumberField(builder, "passwordIterations", record.passwordIterations());
            builder.append(',');
            appendStringField(builder, "passwordSalt", record.passwordSalt());
            builder.append(',');
            appendStringField(builder, "passwordVerifier", record.passwordVerifier());
            builder.append(',');
            appendStringField(builder, "mfaKind", record.mfaKind());
            builder.append(',');
            appendStringField(builder, "mfaSecretRef", record.mfaSecretRef());
            appendOptionalStringField(builder, "mfaSecretSource", record.mfaSecretSource());
            if (!LocalPasswordCredentialRecord.MFA_STATE_ACTIVE.equals(record.mfaRecoveryState())) {
                appendOptionalStringField(builder, "mfaRecoveryState", record.mfaRecoveryState());
            }
            builder.append(',');
            appendStringField(builder, "mfaAlgorithm", record.mfaAlgorithm());
            builder.append(',');
            appendNumberField(builder, "mfaDigits", record.mfaDigits());
            builder.append(',');
            appendNumberField(builder, "mfaTimeStepSeconds", record.mfaTimeStepSeconds());
            builder.append(',');
            appendNumberField(builder, "mfaAllowedSkewSteps", record.mfaAllowedSkewSteps());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<LocalPasswordCredentialRecord> decodeLocalPasswordCredentials(final JsonArray array) {
        validateArrayLength(array, "localPasswordCredentials", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<LocalPasswordCredentialRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "localPasswordCredentials");
            final String mfaRecoveryState = optionalString(object, "mfaRecoveryState");
            rejectUnknownFields(object, Set.of(
                    "credentialId",
                    "providerId",
                    "username",
                    "subjectId",
                    "enabled",
                    "notBefore",
                    "notAfter",
                    "passwordAlgorithm",
                    "passwordVersion",
                    "passwordIterations",
                    "passwordSalt",
                    "passwordVerifier",
                    "mfaKind",
                    "mfaSecretRef",
                    "mfaSecretSource",
                    "mfaRecoveryState",
                    "mfaAlgorithm",
                    "mfaDigits",
                    "mfaTimeStepSeconds",
                    "mfaAllowedSkewSteps"));
            records.add(new LocalPasswordCredentialRecord(
                    requireString(object, "credentialId"),
                    requireString(object, "providerId"),
                    requireString(object, "username"),
                    requireString(object, "subjectId"),
                    requireBoolean(object, "enabled"),
                    optionalString(object, "notBefore"),
                    optionalString(object, "notAfter"),
                    requireString(object, "passwordAlgorithm"),
                    requireInt(object, "passwordVersion"),
                    requireInt(object, "passwordIterations"),
                    requireString(object, "passwordSalt"),
                    requireString(object, "passwordVerifier"),
                    requireString(object, "mfaKind"),
                    requireString(object, "mfaSecretRef"),
                    optionalString(object, "mfaSecretSource"),
                    mfaRecoveryState == null ? LocalPasswordCredentialRecord.MFA_STATE_ACTIVE : mfaRecoveryState,
                    requireString(object, "mfaAlgorithm"),
                    requireInt(object, "mfaDigits"),
                    requireInt(object, "mfaTimeStepSeconds"),
                    requireInt(object, "mfaAllowedSkewSteps")));
        }
        return records;
    }

    private static void appendLocalAccountRecoveries(
            final StringBuilder builder,
            final List<LocalAccountRecoveryRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final LocalAccountRecoveryRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "recoveryId", record.recoveryId());
            builder.append(',');
            appendStringField(builder, "subjectId", record.subjectId());
            builder.append(',');
            appendStringField(builder, "credentialId", record.credentialId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendStringField(builder, "issuedAt", record.issuedAt());
            builder.append(',');
            appendStringField(builder, "expiresAt", record.expiresAt());
            builder.append(',');
            appendStringField(builder, "recoverySalt", record.recoverySalt());
            builder.append(',');
            appendStringField(builder, "recoveryVerifier", record.recoveryVerifier());
            builder.append(',');
            appendBooleanField(builder, "recoverySecretConsumed", record.recoverySecretConsumed());
            appendOptionalStringField(builder, "passwordTransactionSalt", record.passwordTransactionSalt());
            appendOptionalStringField(builder, "passwordTransactionVerifier", record.passwordTransactionVerifier());
            builder.append(',');
            appendBooleanField(builder, "passwordTransactionConsumed", record.passwordTransactionConsumed());
            appendOptionalStringField(builder, "totpTransactionSalt", record.totpTransactionSalt());
            appendOptionalStringField(builder, "totpTransactionVerifier", record.totpTransactionVerifier());
            builder.append(',');
            appendBooleanField(builder, "totpTransactionConsumed", record.totpTransactionConsumed());
            builder.append(',');
            appendBooleanField(builder, "totpRebindRequired", record.totpRebindRequired());
            appendOptionalStringField(builder, "invalidatedAt", record.invalidatedAt());
            appendOptionalStringField(builder, "completedAt", record.completedAt());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<LocalAccountRecoveryRecord> decodeLocalAccountRecoveries(final JsonArray array) {
        validateArrayLength(array, "localAccountRecoveries", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<LocalAccountRecoveryRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "localAccountRecoveries");
            rejectUnknownFields(object, Set.of(
                    "recoveryId",
                    "subjectId",
                    "credentialId",
                    "enabled",
                    "issuedAt",
                    "expiresAt",
                    "recoverySalt",
                    "recoveryVerifier",
                    "recoverySecretConsumed",
                    "passwordTransactionSalt",
                    "passwordTransactionVerifier",
                    "passwordTransactionConsumed",
                    "totpTransactionSalt",
                    "totpTransactionVerifier",
                    "totpTransactionConsumed",
                    "totpRebindRequired",
                    "invalidatedAt",
                    "completedAt"));
            records.add(new LocalAccountRecoveryRecord(
                    requireString(object, "recoveryId"),
                    requireString(object, "subjectId"),
                    requireString(object, "credentialId"),
                    requireBoolean(object, "enabled"),
                    requireString(object, "issuedAt"),
                    requireString(object, "expiresAt"),
                    requireString(object, "recoverySalt"),
                    requireString(object, "recoveryVerifier"),
                    requireBoolean(object, "recoverySecretConsumed"),
                    optionalString(object, "passwordTransactionSalt"),
                    optionalString(object, "passwordTransactionVerifier"),
                    requireBoolean(object, "passwordTransactionConsumed"),
                    optionalString(object, "totpTransactionSalt"),
                    optionalString(object, "totpTransactionVerifier"),
                    requireBoolean(object, "totpTransactionConsumed"),
                    requireBoolean(object, "totpRebindRequired"),
                    optionalString(object, "invalidatedAt"),
                    optionalString(object, "completedAt")));
        }
        return records;
    }

    private static void appendExternalProviders(
            final StringBuilder builder,
            final List<ExternalProviderDescriptorRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final ExternalProviderDescriptorRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "providerId", record.providerId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendStringField(builder, "implementationId", record.implementationId());
            appendOptionalStringField(builder, "implementationVersion", record.implementationVersion());
            builder.append(',');
            appendStringField(builder, "providerKindId", record.providerKindId());
            builder.append(',');
            appendStringField(builder, "evidenceSchemaId", record.evidenceSchemaId());
            builder.append(',');
            appendBooleanField(builder, "productionEligible", record.productionEligible());
            builder.append(',');
            appendBooleanField(builder, "developmentOnly", record.developmentOnly());
            builder.append(',');
            appendFieldName(builder, "policyAttributes");
            appendStringMap(builder, record.policyAttributes());
            builder.append(',');
            appendStringField(builder, "descriptorFingerprint", record.descriptorFingerprint());
            builder.append(',');
            appendStringField(builder, "implementationFingerprint", record.implementationFingerprint());
            builder.append(',');
            appendFieldName(builder, "supportedEvidenceTypes");
            appendStringArray(builder, record.supportedEvidenceTypes());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<ExternalProviderDescriptorRecord> decodeExternalProviders(final JsonArray array) {
        validateArrayLength(array, "externalProviders", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<ExternalProviderDescriptorRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "externalProviders");
            rejectUnknownFields(object, Set.of(
                    "providerId",
                    "enabled",
                    "implementationId",
                    "implementationVersion",
                    "providerKindId",
                    "evidenceSchemaId",
                    "productionEligible",
                    "developmentOnly",
                    "policyAttributes",
                    "descriptorFingerprint",
                    "implementationFingerprint",
                    "supportedEvidenceTypes"));
            records.add(new ExternalProviderDescriptorRecord(
                    requireString(object, "providerId"),
                    requireBoolean(object, "enabled"),
                    requireString(object, "implementationId"),
                    optionalString(object, "implementationVersion"),
                    requireString(object, "providerKindId"),
                    requireString(object, "evidenceSchemaId"),
                    requireBoolean(object, "productionEligible"),
                    requireBoolean(object, "developmentOnly"),
                    decodeStringMap(requireObject(object, "policyAttributes")),
                    requireString(object, "descriptorFingerprint"),
                    requireString(object, "implementationFingerprint"),
                    decodeStringArray(requireArray(object, "supportedEvidenceTypes"), "supportedEvidenceTypes")));
        }
        return records;
    }

    private static void appendExternalMappings(
            final StringBuilder builder,
            final List<ExternalIdentityMappingRecord> records) {
        builder.append('[');
        for (int index = 0; index < records.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final ExternalIdentityMappingRecord record = records.get(index);
            builder.append('{');
            appendStringField(builder, "mappingId", record.mappingId());
            builder.append(',');
            appendStringField(builder, "providerId", record.providerId());
            builder.append(',');
            appendStringField(builder, "stableExternalSubjectId", record.stableExternalSubjectId());
            builder.append(',');
            appendStringField(builder, "subjectId", record.subjectId());
            builder.append(',');
            appendBooleanField(builder, "enabled", record.enabled());
            builder.append(',');
            appendStringField(builder, "bindingMode", record.bindingMode());
            builder.append(',');
            appendFieldName(builder, "evidenceSummary");
            appendEvidenceSummary(builder, record.evidenceSummary());
            builder.append(',');
            appendStringField(builder, "evidenceFingerprint", record.evidenceFingerprint());
            builder.append(',');
            appendStringField(builder, "verifiedAt", record.verifiedAt());
            builder.append(',');
            appendStringField(builder, "verifiedBy", record.verifiedBy());
            appendOptionalStringField(builder, "expiresAt", record.expiresAt());
            builder.append(',');
            appendFieldName(builder, "authorizationSummary");
            appendAuthorizationSummary(builder, record.authorizationSummary());
            builder.append('}');
        }
        builder.append(']');
    }

    private static List<ExternalIdentityMappingRecord> decodeExternalMappings(final JsonArray array) {
        validateArrayLength(array, "externalMappings", IdentityValidation.MAX_RECORDS_PER_SECTION);
        final ArrayList<ExternalIdentityMappingRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "externalMappings");
            rejectUnknownFields(object, Set.of(
                    "mappingId",
                    "providerId",
                    "stableExternalSubjectId",
                    "subjectId",
                    "enabled",
                    "bindingMode",
                    "evidenceSummary",
                    "evidenceFingerprint",
                    "verifiedAt",
                    "verifiedBy",
                    "expiresAt",
                    "authorizationSummary"));
            records.add(new ExternalIdentityMappingRecord(
                    requireString(object, "mappingId"),
                    requireString(object, "providerId"),
                    requireString(object, "stableExternalSubjectId"),
                    requireString(object, "subjectId"),
                    requireBoolean(object, "enabled"),
                    requireString(object, "bindingMode"),
                    decodeEvidenceSummary(requireObject(object, "evidenceSummary")),
                    requireString(object, "evidenceFingerprint"),
                    requireString(object, "verifiedAt"),
                    requireString(object, "verifiedBy"),
                    optionalString(object, "expiresAt"),
                    decodeAuthorizationSummary(requireObject(object, "authorizationSummary"))));
        }
        return records;
    }

    private static void appendEvidenceSummary(final StringBuilder builder, final BindingEvidenceSummary summary) {
        builder.append('{');
        appendStringField(builder, "evidenceKindId", summary.evidenceKindId());
        builder.append(',');
        appendStringField(builder, "evidenceSchemaId", summary.evidenceSchemaId());
        builder.append(',');
        appendStringField(builder, "providerId", summary.providerId());
        appendOptionalStringField(builder, "issuer", summary.issuer());
        appendOptionalStringField(builder, "audience", summary.audience());
        builder.append(',');
        appendStringField(builder, "stableExternalSubjectId", summary.stableExternalSubjectId());
        builder.append(',');
        appendStringField(builder, "proofFingerprint", summary.proofFingerprint());
        builder.append(',');
        appendStringField(builder, "verificationComponentId", summary.verificationComponentId());
        builder.append(',');
        appendStringField(builder, "verificationTime", summary.verificationTime());
        appendOptionalStringField(builder, "expiresAt", summary.expiresAt());
        appendOptionalStringField(builder, "challengeOrNonceStatus", summary.challengeOrNonceStatus());
        appendOptionalStringField(builder, "trustAnchorFingerprintSummary", summary.trustAnchorFingerprintSummary());
        appendOptionalStringField(builder, "certificateFingerprintSummary", summary.certificateFingerprintSummary());
        appendOptionalStringField(builder, "claimsDigest", summary.claimsDigest());
        builder.append('}');
    }

    private static BindingEvidenceSummary decodeEvidenceSummary(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "evidenceKindId",
                "evidenceSchemaId",
                "providerId",
                "issuer",
                "audience",
                "stableExternalSubjectId",
                "proofFingerprint",
                "verificationComponentId",
                "verificationTime",
                "expiresAt",
                "challengeOrNonceStatus",
                "trustAnchorFingerprintSummary",
                "certificateFingerprintSummary",
                "claimsDigest"));
        return new BindingEvidenceSummary(
                requireString(object, "evidenceKindId"),
                requireString(object, "evidenceSchemaId"),
                requireString(object, "providerId"),
                optionalString(object, "issuer"),
                optionalString(object, "audience"),
                requireString(object, "stableExternalSubjectId"),
                requireString(object, "proofFingerprint"),
                requireString(object, "verificationComponentId"),
                requireString(object, "verificationTime"),
                optionalString(object, "expiresAt"),
                optionalString(object, "challengeOrNonceStatus"),
                optionalString(object, "trustAnchorFingerprintSummary"),
                optionalString(object, "certificateFingerprintSummary"),
                optionalString(object, "claimsDigest"));
    }

    private static void appendAuthorizationSummary(
            final StringBuilder builder,
            final BindingAuthorizationSummary summary) {
        builder.append('{');
        appendStringField(builder, "kind", summary.kind().name());
        builder.append(',');
        appendStringField(builder, "authorizedBy", summary.authorizedBy());
        appendOptionalStringField(builder, "authorizationFingerprint", summary.authorizationFingerprint());
        builder.append('}');
    }

    private static BindingAuthorizationSummary decodeAuthorizationSummary(final JsonObject object) {
        rejectUnknownFields(object, Set.of("kind", "authorizedBy", "authorizationFingerprint"));
        return new BindingAuthorizationSummary(
                enumValue(BindingAuthorizationKind.class, requireString(object, "kind"), "kind"),
                requireString(object, "authorizedBy"),
                optionalString(object, "authorizationFingerprint"));
    }

    private static void appendPermissionArray(
            final StringBuilder builder,
            final List<IdentityPermission> permissions) {
        builder.append('[');
        for (int index = 0; index < permissions.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendEscapedString(builder, permissions.get(index).name());
        }
        builder.append(']');
    }

    private static List<IdentityPermission> decodePermissions(final JsonArray array) {
        final ArrayList<IdentityPermission> permissions = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            if (value instanceof JsonString jsonString) {
                permissions.add(enumValue(IdentityPermission.class, jsonString.value(), "permissions"));
            } else {
                throw new IdentityRepositoryFormatException("permissions must contain only strings.");
            }
        }
        return permissions;
    }

    private static void appendAuthenticationMethods(
            final StringBuilder builder,
            final List<AuthenticationMethod> methods) {
        builder.append('[');
        for (int index = 0; index < methods.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendEscapedString(builder, methods.get(index).name());
        }
        builder.append(']');
    }

    private static List<AuthenticationMethod> decodeAuthenticationMethods(final JsonArray array) {
        final ArrayList<AuthenticationMethod> methods = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            if (value instanceof JsonString jsonString) {
                methods.add(enumValue(AuthenticationMethod.class, jsonString.value(), "authenticationMethods"));
            } else {
                throw new IdentityRepositoryFormatException("authenticationMethods must contain only strings.");
            }
        }
        return methods;
    }

    private static void appendStringArray(final StringBuilder builder, final List<String> values) {
        builder.append('[');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendEscapedString(builder, values.get(index));
        }
        builder.append(']');
    }

    private static List<String> decodeStringArray(final JsonArray array, final String fieldName) {
        final ArrayList<String> values = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            if (value instanceof JsonString jsonString) {
                values.add(jsonString.value());
            } else {
                throw new IdentityRepositoryFormatException(fieldName + " must contain only strings.");
            }
        }
        return values;
    }

    private static void appendStringMap(final StringBuilder builder, final Map<String, String> values) {
        builder.append('{');
        int index = 0;
        final TreeMap<String, String> sorted = new TreeMap<>(values);
        for (final Map.Entry<String, String> entry : sorted.entrySet()) {
            if (index > 0) {
                builder.append(',');
            }
            appendStringField(builder, entry.getKey(), entry.getValue());
            index++;
        }
        builder.append('}');
    }

    private static Map<String, String> decodeStringMap(final JsonObject object) {
        validateObjectLength(object, "extensionAttributes", IdentityValidation.MAX_EXTENSION_ATTRIBUTES);
        final TreeMap<String, String> values = new TreeMap<>();
        for (final Map.Entry<String, JsonValue> entry : object.values().entrySet()) {
            if (entry.getValue() instanceof JsonString jsonString) {
                values.put(entry.getKey(), jsonString.value());
            } else {
                throw new IdentityRepositoryFormatException("Identity repository attribute values must be strings.");
            }
        }
        return Map.copyOf(values);
    }

    private static void appendOptionalStringField(
            final StringBuilder builder,
            final String name,
            final String value) {
        if (value != null) {
            builder.append(',');
            appendStringField(builder, name, value);
        }
    }

    private static void appendStringField(final StringBuilder builder, final String name, final String value) {
        appendFieldName(builder, name);
        appendEscapedString(builder, value);
    }

    private static void appendNumberField(final StringBuilder builder, final String name, final long value) {
        appendFieldName(builder, name);
        builder.append(value);
    }

    private static void appendBooleanField(final StringBuilder builder, final String name, final boolean value) {
        appendFieldName(builder, name);
        builder.append(value);
    }

    private static void appendFieldName(final StringBuilder builder, final String name) {
        appendEscapedString(builder, name);
        builder.append(':');
    }

    private static void appendEscapedString(final StringBuilder builder, final String value) {
        builder.append('"');
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            switch (character) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (character < 0x20) {
                        builder.append("\\u");
                        final String hex = Integer.toHexString(character);
                        for (int pad = hex.length(); pad < 4; pad++) {
                            builder.append('0');
                        }
                        builder.append(hex);
                    } else {
                        builder.append(character);
                    }
                }
            }
        }
        builder.append('"');
    }

    private static String checksum(final String payload) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return CHECKSUM_PREFIX + HexFormat.of().formatHex(hash);
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 message digest is unavailable.", exception);
        }
    }

    private static JsonValue required(final JsonObject object, final String fieldName) {
        final JsonValue value = object.values().get(fieldName);
        if (value == null) {
            throw new IdentityRepositoryFormatException("Identity repository is missing a required field.");
        }
        return value;
    }

    private static String optionalString(final JsonObject object, final String fieldName) {
        final JsonValue value = object.values().get(fieldName);
        if (value == null) {
            return null;
        }
        if (value instanceof JsonString jsonString) {
            return jsonString.value();
        }
        throw new IdentityRepositoryFormatException(fieldName + " must be a string.");
    }

    private static String requireString(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonString jsonString) {
            return jsonString.value();
        }
        throw new IdentityRepositoryFormatException(fieldName + " must be a string.");
    }

    private static boolean requireBoolean(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonBoolean jsonBoolean) {
            return jsonBoolean.value();
        }
        throw new IdentityRepositoryFormatException(fieldName + " must be a boolean.");
    }

    private static int requireInt(final JsonObject object, final String fieldName) {
        final long value = requireLong(object, fieldName);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IdentityRepositoryFormatException(fieldName + " is outside the integer range.");
        }
        return (int) value;
    }

    private static long requireLong(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonNumber jsonNumber) {
            return jsonNumber.value();
        }
        throw new IdentityRepositoryFormatException(fieldName + " must be an integer.");
    }

    private static JsonObject requireObject(final JsonObject object, final String fieldName) {
        return asObject(required(object, fieldName), fieldName);
    }

    private static JsonArray requireArray(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonArray jsonArray) {
            return jsonArray;
        }
        throw new IdentityRepositoryFormatException(fieldName + " must be an array.");
    }

    private static JsonObject asObject(final JsonValue value, final String fieldName) {
        if (value instanceof JsonObject jsonObject) {
            return jsonObject;
        }
        throw new IdentityRepositoryFormatException(fieldName + " must be an object.");
    }

    private static <E extends Enum<E>> E enumValue(
            final Class<E> type,
            final String value,
            final String fieldName) {
        try {
            return Enum.valueOf(type, value);
        } catch (final IllegalArgumentException exception) {
            throw new IdentityRepositoryFormatException(fieldName + " contains an unsupported value.", exception);
        }
    }

    private static void rejectUnknownFields(final JsonObject object, final Set<String> allowed) {
        for (final String fieldName : object.values().keySet()) {
            if (!allowed.contains(fieldName)) {
                throw new IdentityRepositoryFormatException("Identity repository contains an unknown field.");
            }
        }
    }

    private static void validateArrayLength(
            final JsonArray array,
            final String fieldName,
            final int maximumSize) {
        if (array.values().size() > maximumSize) {
            throw new IdentityRepositoryFormatException(fieldName + " exceeds the maximum supported count.");
        }
    }

    private static void validateObjectLength(
            final JsonObject object,
            final String fieldName,
            final int maximumSize) {
        if (object.values().size() > maximumSize) {
            throw new IdentityRepositoryFormatException(fieldName + " exceeds the maximum supported count.");
        }
    }

    private sealed interface JsonValue permits JsonObject, JsonArray, JsonString, JsonNumber, JsonBoolean {
    }

    private record JsonObject(Map<String, JsonValue> values) implements JsonValue {
    }

    private record JsonArray(List<JsonValue> values) implements JsonValue {
    }

    private record JsonString(String value) implements JsonValue {
    }

    private record JsonNumber(long value) implements JsonValue {
    }

    private record JsonBoolean(boolean value) implements JsonValue {
    }

    private static final class JsonParser {

        private final String text;
        private int index;

        JsonParser(final String text) {
            this.text = Objects.requireNonNull(text, "text");
        }

        JsonObject parseObjectDocument() {
            skipWhitespace();
            final JsonObject object = parseObject(0);
            skipWhitespace();
            if (index != text.length()) {
                throw new IdentityRepositoryFormatException("Identity repository JSON has trailing content.");
            }
            return object;
        }

        private JsonValue parseValue(final int depth) {
            validateNestingDepth(depth);
            skipWhitespace();
            if (index >= text.length()) {
                throw new IdentityRepositoryFormatException("Identity repository JSON is truncated.");
            }
            final char character = text.charAt(index);
            return switch (character) {
                case '{' -> parseObject(depth);
                case '[' -> parseArray(depth);
                case '"' -> new JsonString(parseString());
                case 't' -> parseLiteral("true", new JsonBoolean(true));
                case 'f' -> parseLiteral("false", new JsonBoolean(false));
                default -> {
                    if (character == '-' || (character >= '0' && character <= '9')) {
                        yield parseNumber();
                    }
                    throw new IdentityRepositoryFormatException(
                            "Identity repository JSON contains an unsupported value.");
                }
            };
        }

        private JsonObject parseObject(final int depth) {
            validateNestingDepth(depth);
            expect('{');
            final LinkedHashMap<String, JsonValue> values = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                index++;
                return new JsonObject(Map.copyOf(values));
            }
            while (true) {
                skipWhitespace();
                final String name = parseString();
                if (values.containsKey(name)) {
                    throw new IdentityRepositoryFormatException(
                            "Identity repository JSON contains a duplicate object field.");
                }
                skipWhitespace();
                expect(':');
                values.put(name, parseValue(depth + 1));
                if (values.size() > IdentityValidation.MAX_JSON_OBJECT_FIELDS) {
                    throw new IdentityRepositoryFormatException(
                            "Identity repository JSON object exceeds the maximum supported field count.");
                }
                skipWhitespace();
                if (peek('}')) {
                    index++;
                    return new JsonObject(Map.copyOf(values));
                }
                expect(',');
            }
        }

        private JsonArray parseArray(final int depth) {
            validateNestingDepth(depth);
            expect('[');
            final ArrayList<JsonValue> values = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                index++;
                return new JsonArray(List.copyOf(values));
            }
            while (true) {
                values.add(parseValue(depth + 1));
                if (values.size() > IdentityValidation.MAX_JSON_ARRAY_VALUES) {
                    throw new IdentityRepositoryFormatException(
                            "Identity repository JSON array exceeds the maximum supported value count.");
                }
                skipWhitespace();
                if (peek(']')) {
                    index++;
                    return new JsonArray(List.copyOf(values));
                }
                expect(',');
            }
        }

        private static void validateNestingDepth(final int depth) {
            if (depth > IdentityValidation.MAX_JSON_NESTING_DEPTH) {
                throw new IdentityRepositoryFormatException(
                        "Identity repository JSON exceeds the maximum supported nesting depth.");
            }
        }

        private String parseString() {
            expect('"');
            final StringBuilder builder = new StringBuilder();
            while (index < text.length()) {
                final char character = text.charAt(index);
                index++;
                if (character == '"') {
                    return builder.toString();
                }
                if (character == '\\') {
                    builder.append(parseEscape());
                } else {
                    if (character < 0x20 || Character.isLowSurrogate(character)) {
                        throw new IdentityRepositoryFormatException(
                                "Identity repository JSON string contains an invalid character.");
                    }
                    if (Character.isHighSurrogate(character)) {
                        if (index >= text.length() || !Character.isLowSurrogate(text.charAt(index))) {
                            throw new IdentityRepositoryFormatException(
                                    "Identity repository JSON string contains an invalid character.");
                        }
                        builder.append(character).append(text.charAt(index));
                        index++;
                    } else {
                        builder.append(character);
                    }
                }
            }
            throw new IdentityRepositoryFormatException("Identity repository JSON string is truncated.");
        }

        private String parseEscape() {
            if (index >= text.length()) {
                throw new IdentityRepositoryFormatException("Identity repository JSON escape is truncated.");
            }
            final char escaped = text.charAt(index);
            index++;
            return switch (escaped) {
                case '"' -> "\"";
                case '\\' -> "\\";
                case '/' -> "/";
                case 'b' -> "\b";
                case 'f' -> "\f";
                case 'n' -> "\n";
                case 'r' -> "\r";
                case 't' -> "\t";
                case 'u' -> parseUnicodeEscape();
                default -> throw new IdentityRepositoryFormatException(
                        "Identity repository JSON escape is unsupported.");
            };
        }

        private String parseUnicodeEscape() {
            final char value = parseUnicodeCodeUnit();
            if (Character.isHighSurrogate(value)) {
                if (index + 6 > text.length() || text.charAt(index) != '\\' || text.charAt(index + 1) != 'u') {
                    throw new IdentityRepositoryFormatException(
                            "Identity repository JSON unicode escape contains an invalid surrogate pair.");
                }
                index += 2;
                final char lowSurrogate = parseUnicodeCodeUnit();
                if (!Character.isLowSurrogate(lowSurrogate)) {
                    throw new IdentityRepositoryFormatException(
                            "Identity repository JSON unicode escape contains an invalid surrogate pair.");
                }
                return new String(new char[] {value, lowSurrogate});
            }
            if (Character.isLowSurrogate(value)) {
                throw new IdentityRepositoryFormatException(
                        "Identity repository JSON unicode escape contains an invalid surrogate pair.");
            }
            return Character.toString(value);
        }

        private char parseUnicodeCodeUnit() {
            if (index + 4 > text.length()) {
                throw new IdentityRepositoryFormatException(
                        "Identity repository JSON unicode escape is truncated.");
            }
            int value = 0;
            for (int offset = 0; offset < 4; offset++) {
                value <<= 4;
                value += hexValue(text.charAt(index + offset));
            }
            index += 4;
            return (char) value;
        }

        private JsonNumber parseNumber() {
            final int start = index;
            if (peek('-')) {
                index++;
            }
            if (index >= text.length()) {
                throw new IdentityRepositoryFormatException("Identity repository JSON number is truncated.");
            }
            if (peek('0')) {
                index++;
            } else {
                parseDigits();
            }
            if (index < text.length() && (text.charAt(index) == '.' || text.charAt(index) == 'e'
                    || text.charAt(index) == 'E')) {
                throw new IdentityRepositoryFormatException("Identity repository JSON numbers must be integers.");
            }
            try {
                return new JsonNumber(Long.parseLong(text.substring(start, index)));
            } catch (final NumberFormatException exception) {
                throw new IdentityRepositoryFormatException(
                        "Identity repository JSON integer is out of range.",
                        exception);
            }
        }

        private void parseDigits() {
            final int start = index;
            while (index < text.length()) {
                final char character = text.charAt(index);
                if (character < '0' || character > '9') {
                    break;
                }
                index++;
            }
            if (index == start) {
                throw new IdentityRepositoryFormatException("Identity repository JSON number is malformed.");
            }
        }

        private JsonBoolean parseLiteral(final String literal, final JsonBoolean value) {
            if (!text.startsWith(literal, index)) {
                throw new IdentityRepositoryFormatException("Identity repository JSON literal is malformed.");
            }
            index += literal.length();
            return value;
        }

        private void skipWhitespace() {
            while (index < text.length()) {
                final char character = text.charAt(index);
                if (character != ' ' && character != '\n' && character != '\r' && character != '\t') {
                    return;
                }
                index++;
            }
        }

        private void expect(final char expected) {
            skipWhitespace();
            if (index >= text.length() || text.charAt(index) != expected) {
                throw new IdentityRepositoryFormatException("Identity repository JSON is malformed.");
            }
            index++;
        }

        private boolean peek(final char expected) {
            return index < text.length() && text.charAt(index) == expected;
        }

        private static int hexValue(final char character) {
            if (character >= '0' && character <= '9') {
                return character - '0';
            }
            if (character >= 'a' && character <= 'f') {
                return character - 'a' + 10;
            }
            if (character >= 'A' && character <= 'F') {
                return character - 'A' + 10;
            }
            throw new IdentityRepositoryFormatException(
                    "Identity repository JSON unicode escape is malformed.");
        }
    }
}
