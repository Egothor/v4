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

import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.AuthorizationLevelRecord;
import org.egothor.server.internal.authorization.AuthorizationLevelRegistry;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAclEntry;
import org.egothor.server.internal.authorization.IndexAclPermission;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.IntegrityReadRule;
import org.egothor.server.internal.authorization.IntegrityWriteRule;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;

/**
 * Deterministic catalog-only JSON codec.
 *
 * <p>This class is intentionally scoped to the T4 catalog schema. It is not a general JSON
 * framework, performs no reflection or object binding, and rejects unknown fields for the active
 * catalog version.</p>
 */
final class ServerCatalogCodec {

    private static final String CHECKSUM_PREFIX = "sha256:";

    static String fingerprintIndex(final CatalogIndexRecord record) {
        Objects.requireNonNull(record, "record");
        final StringBuilder builder = new StringBuilder(1024);
        appendIndexes(builder, List.of(record));
        return checksum(builder.toString());
    }

    String encode(final ServerCatalog catalog) {
        Objects.requireNonNull(catalog, "catalog");
        final String payload = encodePayload(catalog);
        final String checksum = checksum(payload);
        final StringBuilder builder = new StringBuilder(payload.length() + 256);
        builder.append('{');
        appendStringField(builder, "format", ServerCatalog.FORMAT);
        builder.append(',');
        appendNumberField(builder, "version", ServerCatalog.VERSION);
        builder.append(',');
        appendStringField(builder, "serverId", catalog.serverId());
        builder.append(',');
        appendNumberField(builder, "sequence", catalog.sequence());
        builder.append(',');
        appendFieldName(builder, "payload");
        builder.append(payload).append(',');
        appendStringField(builder, "checksum", checksum);
        builder.append("}\n");
        return builder.toString();
    }

    ServerCatalog decode(final String text) {
        final JsonObject root = new JsonParser(text).parseObjectDocument();
        rejectUnknownFields(root, Set.of("format", "version", "serverId", "sequence", "payload", "checksum"));
        final String format = requireString(root, "format");
        if (!ServerCatalog.FORMAT.equals(format)) {
            throw new ServerCatalogFormatException("Catalog format is unsupported.");
        }
        final int version = requireInt(root, "version");
        if (version != ServerCatalog.VERSION) {
            throw new ServerCatalogFormatException("Catalog version is unsupported.");
        }
        final String serverId = requireString(root, "serverId");
        final long sequence = requireLong(root, "sequence");
        final JsonObject payload = requireObject(root, "payload");
        final String checksum = requireString(root, "checksum");
        final ServerCatalog catalog = decodePayload(serverId, sequence, payload);
        final String expectedChecksum = checksum(encodePayload(catalog));
        if (!expectedChecksum.equals(checksum)) {
            throw new ServerCatalogFormatException("Catalog checksum does not match payload.");
        }
        return catalog;
    }

    private static String encodePayload(final ServerCatalog catalog) {
        final StringBuilder builder = new StringBuilder(1024);
        builder.append('{');
        appendFieldName(builder, "indexes");
        appendIndexes(builder, catalog.indexes());
        builder.append(',');
        appendFieldName(builder, "keyReferences");
        appendKeyReferences(builder, catalog.keyReferences());
        builder.append(',');
        appendFieldName(builder, "pipelines");
        appendPipelines(builder, catalog.pipelines());
        builder.append(',');
        appendFieldName(builder, "metaIndexes");
        appendMetaIndexes(builder, catalog.metaIndexes());
        builder.append('}');
        return builder.toString();
    }

    private static void appendMetaIndexes(
            final StringBuilder builder,
            final List<CatalogMetaIndexRecord> groups) {
        builder.append('[');
        for (int position = 0; position < groups.size(); position++) {
            if (position > 0) {
                builder.append(',');
            }
            final CatalogMetaIndexRecord group = groups.get(position);
            builder.append('{');
            appendStringField(builder, "metaIndexId", group.metaIndexId());
            builder.append(',');
            appendStringField(builder, "incarnationId", group.incarnationId());
            builder.append(',');
            appendStringField(builder, "ownerSubjectId", group.ownerSubjectId());
            builder.append(',');
            appendStringField(builder, "displayName", group.displayName());
            builder.append(',');
            appendStringField(builder, "description", group.description());
            builder.append(',');
            appendNumberField(builder, "revision", group.revision());
            builder.append(',');
            appendNumberField(builder, "prefetchPages", group.prefetchPages());
            builder.append(',');
            appendFieldName(builder, "members");
            builder.append('[');
            final List<CatalogMetaIndexMember> members = group.members();
            for (int memberPosition = 0; memberPosition < members.size(); memberPosition++) {
                if (memberPosition > 0) {
                    builder.append(',');
                }
                final CatalogMetaIndexMember member = members.get(memberPosition);
                builder.append('{');
                appendStringField(builder, "indexId", member.indexId());
                builder.append(',');
                appendStringField(builder, "physicalIncarnationId", member.physicalIncarnationId());
                builder.append(',');
                appendStringField(builder, "weight", member.weight().toPlainString());
                builder.append('}');
            }
            builder.append("]}");
        }
        builder.append(']');
    }

    private static void appendIndexes(final StringBuilder builder, final List<CatalogIndexRecord> indexes) {
        builder.append('[');
        for (int index = 0; index < indexes.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendIndex(builder, indexes.get(index));
        }
        builder.append(']');
    }

    private static void appendIndex(final StringBuilder builder, final CatalogIndexRecord record) {
        builder.append('{');
        appendStringField(builder, "indexId", record.indexId());
        builder.append(',');
        appendStringField(builder, "incarnationId", record.incarnationId());
        builder.append(',');
        appendStringField(builder, "displayName", record.displayName());
        builder.append(',');
        appendStringField(builder, "relativeStoragePath", record.relativeStoragePath());
        builder.append(',');
        appendStringField(builder, "ownerSubjectId", record.ownerSubjectId());
        builder.append(',');
        appendStringField(builder, "state", record.state().name());
        if (record.offlineReason() != null) {
            builder.append(',');
            appendStringField(builder, "offlineReason", record.offlineReason().name());
        }
        builder.append(',');
        appendStringField(builder, "configFingerprint", record.configFingerprint());
        builder.append(',');
        appendFieldName(builder, "security");
        appendSecurity(builder, record.security());
        builder.append(',');
        appendFieldName(builder, "termHashDerivation");
        appendTermHashDerivation(builder, record.termHashDerivation());
        builder.append(',');
        appendFieldName(builder, "profileRefs");
        appendProfileRefs(builder, record.profileRefs());
        builder.append(',');
        appendFieldName(builder, "pipelineRefs");
        appendStringArray(builder, record.pipelineRefs());
        builder.append('}');
    }

    private static void appendSecurity(final StringBuilder builder, final CatalogSecurityDescriptor descriptor) {
        builder.append('{');
        appendFieldName(builder, "confidentiality");
        appendConfidentiality(builder, descriptor.confidentiality());
        builder.append(',');
        appendFieldName(builder, "integrity");
        appendIntegrity(builder, descriptor.integrity());
        builder.append(',');
        appendFieldName(builder, "conflict");
        appendConflict(builder, descriptor.conflict());
        builder.append(',');
        appendFieldName(builder, "authorization");
        appendAuthorization(builder, descriptor.authorization());
        builder.append('}');
    }

    private static void appendAuthorization(
            final StringBuilder builder,
            final IndexAuthorizationDescriptor descriptor) {
        builder.append('{');
        appendFieldName(builder, "aclEntries");
        appendAclEntries(builder, descriptor.aclEntries());
        builder.append(',');
        appendStringField(builder, "existenceHidingMode", descriptor.existenceHidingMode().name());
        builder.append(',');
        appendFieldName(builder, "acceptedAuthenticationPolicy");
        appendAcceptedAuthenticationPolicy(builder, descriptor.acceptedAuthenticationPolicy());
        builder.append(',');
        appendFieldName(builder, "confidentialityLevelRegistry");
        appendAuthorizationLevelRegistry(builder, descriptor.confidentialityLevelRegistry());
        builder.append(',');
        appendFieldName(builder, "integrityLevelRegistry");
        appendAuthorizationLevelRegistry(builder, descriptor.integrityLevelRegistry());
        builder.append(',');
        appendFieldName(builder, "confidentialityPolicy");
        appendConfidentialityPolicy(builder, descriptor.confidentialityPolicy());
        builder.append(',');
        appendFieldName(builder, "integrityPolicy");
        appendIntegrityPolicy(builder, descriptor.integrityPolicy());
        builder.append(',');
        appendFieldName(builder, "conflictPolicy");
        appendConflictPolicy(builder, descriptor.conflictPolicy());
        builder.append('}');
    }

    private static void appendAuthorizationLevelRegistry(
            final StringBuilder builder,
            final AuthorizationLevelRegistry registry) {
        builder.append('{');
        appendFieldName(builder, "levels");
        builder.append('[');
        final List<AuthorizationLevelRecord> levels = registry.levels();
        for (int index = 0; index < levels.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final AuthorizationLevelRecord level = levels.get(index);
            builder.append('{');
            appendStringField(builder, "levelId", level.levelId());
            builder.append(',');
            appendNumberField(builder, "rank", level.rank());
            builder.append(',');
            appendBooleanField(builder, "enabled", level.enabled());
            builder.append('}');
        }
        builder.append("]}");
    }

    private static void appendAclEntries(final StringBuilder builder, final List<IndexAclEntry> entries) {
        builder.append('[');
        for (int index = 0; index < entries.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final IndexAclEntry entry = entries.get(index);
            builder.append('{');
            appendStringField(builder, "principalKind", entry.principalKind().name());
            builder.append(',');
            appendStringField(builder, "principalId", entry.principalId());
            builder.append(',');
            appendFieldName(builder, "permissions");
            appendEnumArray(builder, entry.permissions());
            builder.append(',');
            appendBooleanField(builder, "enabled", entry.enabled());
            builder.append('}');
        }
        builder.append(']');
    }

    private static void appendAcceptedAuthenticationPolicy(
            final StringBuilder builder,
            final AcceptedAuthenticationPolicy policy) {
        builder.append('{');
        appendFieldName(builder, "allowedProviderIds");
        appendStringArray(builder, policy.allowedProviderIds());
        builder.append(',');
        appendFieldName(builder, "allowedProviderKindIds");
        appendStringArray(builder, policy.allowedProviderKindIds());
        builder.append(',');
        appendFieldName(builder, "allowedAuthenticationMethods");
        appendEnumArray(builder, policy.allowedAuthenticationMethods());
        builder.append(',');
        appendFieldName(builder, "allowedEvidenceSchemaIds");
        appendStringArray(builder, policy.allowedEvidenceSchemaIds());
        builder.append(',');
        appendNumberField(builder, "minimumAssuranceRank", policy.minimumAssuranceRank());
        builder.append(',');
        appendBooleanField(builder, "requireMfa", policy.requireMfa());
        builder.append(',');
        appendBooleanField(builder, "allowDevelopmentProviders", policy.allowDevelopmentProviders());
        builder.append(',');
        appendBooleanField(builder, "requireProductionEligibleProvider", policy.requireProductionEligibleProvider());
        builder.append(',');
        appendBooleanField(builder, "rejectPublicProviders", policy.rejectPublicProviders());
        builder.append(',');
        appendBooleanField(builder, "serviceOnly", policy.serviceOnly());
        builder.append('}');
    }

    private static void appendConfidentialityPolicy(final StringBuilder builder, final ConfidentialityPolicy policy) {
        builder.append('{');
        appendBooleanField(builder, "enabled", policy.enabled());
        builder.append(',');
        appendStringField(builder, "readRule", policy.readRule().name());
        builder.append(',');
        appendStringField(builder, "writeRule", policy.writeRule().name());
        builder.append(',');
        appendStringField(builder, "compartmentRule", policy.compartmentRule().name());
        builder.append(',');
        appendStringField(builder, "classificationLabel", policy.classificationLabel());
        builder.append(',');
        appendNumberField(builder, "classificationRank", policy.classificationRank());
        builder.append(',');
        appendFieldName(builder, "compartments");
        appendStringArray(builder, policy.compartments());
        builder.append('}');
    }

    private static void appendIntegrityPolicy(final StringBuilder builder, final IntegrityPolicy policy) {
        builder.append('{');
        appendBooleanField(builder, "enabled", policy.enabled());
        builder.append(',');
        appendStringField(builder, "readRule", policy.readRule().name());
        builder.append(',');
        appendStringField(builder, "writeRule", policy.writeRule().name());
        builder.append(',');
        appendStringField(builder, "integrityLabel", policy.integrityLabel());
        builder.append(',');
        appendNumberField(builder, "integrityRank", policy.integrityRank());
        builder.append(',');
        appendBooleanField(builder, "trustedIngestRequired", policy.trustedIngestRequired());
        builder.append(',');
        appendFieldName(builder, "allowedIngestProfiles");
        appendStringArray(builder, policy.allowedIngestProfiles());
        builder.append('}');
    }

    private static void appendConflictPolicy(final StringBuilder builder, final ConflictPolicy policy) {
        builder.append('{');
        appendBooleanField(builder, "enabled", policy.enabled());
        builder.append(',');
        appendStringField(builder, "conflictClass", policy.conflictClass());
        builder.append(',');
        appendStringField(builder, "conflictGroup", policy.conflictGroup());
        builder.append('}');
    }

    private static void appendConfidentiality(
            final StringBuilder builder,
            final CatalogConfidentialityDescriptor descriptor) {
        builder.append('{');
        appendStringField(builder, "classificationLevel", descriptor.classificationLevel());
        builder.append(',');
        appendNumberField(builder, "classificationRank", descriptor.classificationRank());
        builder.append(',');
        appendFieldName(builder, "compartments");
        appendStringArray(builder, descriptor.compartments());
        builder.append('}');
    }

    private static void appendIntegrity(final StringBuilder builder, final CatalogIntegrityDescriptor descriptor) {
        builder.append('{');
        appendStringField(builder, "integrityLevel", descriptor.integrityLevel());
        builder.append(',');
        appendNumberField(builder, "integrityRank", descriptor.integrityRank());
        builder.append(',');
        appendBooleanField(builder, "trustedIngestRequired", descriptor.trustedIngestRequired());
        builder.append(',');
        appendFieldName(builder, "allowedIngestProfiles");
        appendStringArray(builder, descriptor.allowedIngestProfiles());
        builder.append('}');
    }

    private static void appendConflict(final StringBuilder builder, final CatalogConflictDescriptor descriptor) {
        builder.append('{');
        appendStringField(builder, "conflictClass", descriptor.conflictClass());
        builder.append(',');
        appendStringField(builder, "conflictGroup", descriptor.conflictGroup());
        builder.append('}');
    }

    private static void appendTermHashDerivation(
            final StringBuilder builder,
            final CatalogTermHashDerivationRef reference) {
        builder.append('{');
        appendStringField(builder, "derivationId", reference.derivationId());
        builder.append(',');
        appendStringField(builder, "derivationKind", reference.derivationKind());
        builder.append(',');
        appendNumberField(builder, "derivationVersion", reference.derivationVersion());
        builder.append(',');
        appendStringField(builder, "keyScope", reference.keyScope());
        if (reference.keyReferenceId() != null) {
            builder.append(',');
            appendStringField(builder, "keyReferenceId", reference.keyReferenceId());
        }
        builder.append(',');
        appendBooleanField(builder, "fieldSeparated", reference.fieldSeparated());
        builder.append('}');
    }

    private static void appendProfileRefs(final StringBuilder builder, final CatalogProfileRefs refs) {
        builder.append('{');
        appendStringField(builder, "auditProfileRef", refs.auditProfileRef());
        builder.append(',');
        appendStringField(builder, "redactionProfileRef", refs.redactionProfileRef());
        builder.append(',');
        appendStringField(builder, "leakageProfileRef", refs.leakageProfileRef());
        builder.append('}');
    }

    private static void appendPipelines(final StringBuilder builder, final List<CatalogPipelineRecord> pipelines) {
        builder.append('[');
        for (int index = 0; index < pipelines.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final CatalogPipelineRecord record = pipelines.get(index);
            builder.append('{');
            appendStringField(builder, "pipelineId", record.pipelineId());
            builder.append(',');
            appendNumberField(builder, "version", record.version());
            builder.append(',');
            appendStringField(builder, "descriptorFingerprint", record.descriptorFingerprint());
            builder.append('}');
        }
        builder.append(']');
    }

    private static void appendKeyReferences(
            final StringBuilder builder,
            final List<CatalogKeyReferenceRecord> keyReferences) {
        builder.append('[');
        for (int index = 0; index < keyReferences.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            final CatalogKeyReferenceRecord record = keyReferences.get(index);
            builder.append('{');
            appendStringField(builder, "keyReferenceId", record.keyReferenceId());
            builder.append(',');
            appendStringField(builder, "source", record.source());
            builder.append(',');
            appendStringField(builder, "providerKind", record.providerKind().name());
            builder.append(',');
            appendStringField(builder, "scope", record.scope().name());
            builder.append(',');
            appendStringField(builder, "verificationMethod", record.verificationMethod().name());
            if (record.verificationValue() != null) {
                builder.append(',');
                appendStringField(builder, "verificationValue", record.verificationValue());
            }
            builder.append(',');
            appendStringField(builder, "accessModel", record.accessModel().name());
            if (record.ownerSubjectId() != null) {
                builder.append(',');
                appendStringField(builder, "ownerSubjectId", record.ownerSubjectId());
            }
            builder.append(',');
            appendStringField(builder, "state", record.state().name());
            builder.append(',');
            appendStringField(builder, "algorithmId", record.algorithmId());
            if (record.createdBySubjectId() != null) {
                builder.append(',');
                appendStringField(builder, "createdBySubjectId", record.createdBySubjectId());
            }
            builder.append('}');
        }
        builder.append(']');
    }

    private static ServerCatalog decodePayload(
            final String serverId,
            final long sequence,
            final JsonObject payload) {
        rejectUnknownFields(payload, Set.of("indexes", "keyReferences", "pipelines", "metaIndexes"));
        final List<CatalogIndexRecord> indexes = decodeIndexes(requireArray(payload, "indexes"));
        final List<CatalogKeyReferenceRecord> keyReferences =
                decodeKeyReferences(requireArray(payload, "keyReferences"));
        final List<CatalogPipelineRecord> pipelines = decodePipelines(requireArray(payload, "pipelines"));
        final List<CatalogMetaIndexRecord> groups = decodeMetaIndexes(requireArray(payload, "metaIndexes"));
        return new ServerCatalog(serverId, sequence, indexes, keyReferences, pipelines, groups);
    }

    private static List<CatalogMetaIndexRecord> decodeMetaIndexes(final JsonArray array) {
        if (array.values().size() > 256) {
            throw new ServerCatalogFormatException("Catalog metaindex limit exceeded.");
        }
        final ArrayList<CatalogMetaIndexRecord> groups = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "metaIndexes");
            rejectUnknownFields(object, Set.of(
                    "metaIndexId", "incarnationId", "ownerSubjectId", "displayName",
                    "description", "revision", "prefetchPages", "members"));
            final List<CatalogMetaIndexMember> members = decodeMetaIndexMembers(requireArray(object, "members"));
            groups.add(new CatalogMetaIndexRecord(
                    requireString(object, "metaIndexId"),
                    requireString(object, "incarnationId"),
                    requireString(object, "ownerSubjectId"),
                    requireString(object, "displayName"),
                    requireString(object, "description"),
                    requireLong(object, "revision"),
                    requireInt(object, "prefetchPages"),
                    members));
        }
        return groups;
    }

    private static List<CatalogMetaIndexMember> decodeMetaIndexMembers(final JsonArray array) {
        if (array.values().size() > 64) {
            throw new ServerCatalogFormatException("Metaindex member limit exceeded.");
        }
        final ArrayList<CatalogMetaIndexMember> members = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            members.add(decodeMetaIndexMember(asObject(value, "members")));
        }
        return members;
    }

    private static CatalogMetaIndexMember decodeMetaIndexMember(final JsonObject object) {
        rejectUnknownFields(object, Set.of("indexId", "physicalIncarnationId", "weight"));
        final BigDecimal weight;
        try {
            weight = new BigDecimal(requireString(object, "weight"));
        } catch (final NumberFormatException exception) {
            throw new ServerCatalogFormatException("Metaindex member weight is invalid.", exception);
        }
        return new CatalogMetaIndexMember(
                requireString(object, "indexId"),
                requireString(object, "physicalIncarnationId"),
                weight);
    }

    private static List<CatalogIndexRecord> decodeIndexes(final JsonArray array) {
        final ArrayList<CatalogIndexRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            records.add(decodeIndex(asObject(value, "indexes")));
        }
        return records;
    }

    private static CatalogIndexRecord decodeIndex(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "indexId",
                "incarnationId",
                "displayName",
                "relativeStoragePath",
                "ownerSubjectId",
                "state",
                "offlineReason",
                "configFingerprint",
                "security",
                "termHashDerivation",
                "profileRefs",
                "pipelineRefs"));
        final CatalogIndexState state = enumValue(CatalogIndexState.class, requireString(object, "state"), "state");
        final CatalogOfflineReason offlineReason;
        if (object.values().containsKey("offlineReason")) {
            offlineReason = enumValue(
                    CatalogOfflineReason.class,
                    requireString(object, "offlineReason"),
                    "offlineReason");
        } else {
            offlineReason = null;
        }
        return new CatalogIndexRecord(
                requireString(object, "indexId"),
                requireString(object, "displayName"),
                requireString(object, "relativeStoragePath"),
                requireString(object, "ownerSubjectId"),
                state,
                offlineReason,
                requireString(object, "configFingerprint"),
                decodeSecurity(requireObject(object, "security")),
                decodeTermHashDerivation(requireObject(object, "termHashDerivation")),
                decodeProfileRefs(requireObject(object, "profileRefs")),
                decodeStringArray(requireArray(object, "pipelineRefs"), "pipelineRefs"),
                requireString(object, "incarnationId"));
    }

    private static CatalogSecurityDescriptor decodeSecurity(final JsonObject object) {
        rejectUnknownFields(object, Set.of("confidentiality", "integrity", "conflict", "authorization"));
        return new CatalogSecurityDescriptor(
                decodeConfidentiality(requireObject(object, "confidentiality")),
                decodeIntegrity(requireObject(object, "integrity")),
                decodeConflict(requireObject(object, "conflict")),
                decodeAuthorization(requireObject(object, "authorization")));
    }

    private static IndexAuthorizationDescriptor decodeAuthorization(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "aclEntries",
                "existenceHidingMode",
                "acceptedAuthenticationPolicy",
                "confidentialityLevelRegistry",
                "integrityLevelRegistry",
                "confidentialityPolicy",
                "integrityPolicy",
                "conflictPolicy"));
        return new IndexAuthorizationDescriptor(
                decodeAclEntries(requireArray(object, "aclEntries")),
                enumValue(
                        ExistenceHidingMode.class,
                        requireString(object, "existenceHidingMode"),
                        "existenceHidingMode"),
                decodeAcceptedAuthenticationPolicy(requireObject(object, "acceptedAuthenticationPolicy")),
                decodeAuthorizationLevelRegistry(requireObject(object, "confidentialityLevelRegistry")),
                decodeAuthorizationLevelRegistry(requireObject(object, "integrityLevelRegistry")),
                decodeConfidentialityPolicy(requireObject(object, "confidentialityPolicy")),
                decodeIntegrityPolicy(requireObject(object, "integrityPolicy")),
                decodeConflictPolicy(requireObject(object, "conflictPolicy")));
    }

    private static AuthorizationLevelRegistry decodeAuthorizationLevelRegistry(final JsonObject object) {
        rejectUnknownFields(object, Set.of("levels"));
        final JsonArray levels = requireArray(object, "levels");
        final ArrayList<AuthorizationLevelRecord> records = new ArrayList<>(levels.values().size());
        for (final JsonValue value : levels.values()) {
            final JsonObject level = asObject(value, "levels");
            rejectUnknownFields(level, Set.of("levelId", "rank", "enabled"));
            records.add(new AuthorizationLevelRecord(
                    requireString(level, "levelId"),
                    requireInt(level, "rank"),
                    requireBoolean(level, "enabled")));
        }
        return new AuthorizationLevelRegistry(records);
    }

    private static List<IndexAclEntry> decodeAclEntries(final JsonArray array) {
        final ArrayList<IndexAclEntry> entries = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "aclEntries");
            rejectUnknownFields(object, Set.of("principalKind", "principalId", "permissions", "enabled"));
            entries.add(new IndexAclEntry(
                    enumValue(AclPrincipalKind.class, requireString(object, "principalKind"), "principalKind"),
                    requireString(object, "principalId"),
                    decodeEnumArray(IndexAclPermission.class, requireArray(object, "permissions"), "permissions"),
                    requireBoolean(object, "enabled")));
        }
        return entries;
    }

    private static AcceptedAuthenticationPolicy decodeAcceptedAuthenticationPolicy(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "allowedProviderIds",
                "allowedProviderKindIds",
                "allowedAuthenticationMethods",
                "allowedEvidenceSchemaIds",
                "minimumAssuranceRank",
                "requireMfa",
                "allowDevelopmentProviders",
                "requireProductionEligibleProvider",
                "rejectPublicProviders",
                "serviceOnly"));
        return new AcceptedAuthenticationPolicy(
                decodeStringArray(requireArray(object, "allowedProviderIds"), "allowedProviderIds"),
                decodeStringArray(requireArray(object, "allowedProviderKindIds"), "allowedProviderKindIds"),
                decodeEnumArray(
                        AuthenticationMethod.class,
                        requireArray(object, "allowedAuthenticationMethods"),
                        "allowedAuthenticationMethods"),
                decodeStringArray(requireArray(object, "allowedEvidenceSchemaIds"), "allowedEvidenceSchemaIds"),
                requireInt(object, "minimumAssuranceRank"),
                requireBoolean(object, "requireMfa"),
                requireBoolean(object, "allowDevelopmentProviders"),
                requireBoolean(object, "requireProductionEligibleProvider"),
                requireBoolean(object, "rejectPublicProviders"),
                requireBoolean(object, "serviceOnly"));
    }

    private static ConfidentialityPolicy decodeConfidentialityPolicy(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "enabled",
                "readRule",
                "writeRule",
                "compartmentRule",
                "classificationLabel",
                "classificationRank",
                "compartments"));
        return new ConfidentialityPolicy(
                requireBoolean(object, "enabled"),
                enumValue(ConfidentialityReadRule.class, requireString(object, "readRule"), "readRule"),
                enumValue(ConfidentialityWriteRule.class, requireString(object, "writeRule"), "writeRule"),
                enumValue(CompartmentRule.class, requireString(object, "compartmentRule"), "compartmentRule"),
                requireString(object, "classificationLabel"),
                requireInt(object, "classificationRank"),
                decodeStringArray(requireArray(object, "compartments"), "compartments"));
    }

    private static IntegrityPolicy decodeIntegrityPolicy(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "enabled",
                "readRule",
                "writeRule",
                "integrityLabel",
                "integrityRank",
                "trustedIngestRequired",
                "allowedIngestProfiles"));
        return new IntegrityPolicy(
                requireBoolean(object, "enabled"),
                enumValue(IntegrityReadRule.class, requireString(object, "readRule"), "readRule"),
                enumValue(IntegrityWriteRule.class, requireString(object, "writeRule"), "writeRule"),
                requireString(object, "integrityLabel"),
                requireInt(object, "integrityRank"),
                requireBoolean(object, "trustedIngestRequired"),
                decodeStringArray(requireArray(object, "allowedIngestProfiles"), "allowedIngestProfiles"));
    }

    private static ConflictPolicy decodeConflictPolicy(final JsonObject object) {
        rejectUnknownFields(object, Set.of("enabled", "conflictClass", "conflictGroup"));
        return new ConflictPolicy(
                requireBoolean(object, "enabled"),
                requireString(object, "conflictClass"),
                requireString(object, "conflictGroup"));
    }

    private static CatalogConfidentialityDescriptor decodeConfidentiality(final JsonObject object) {
        rejectUnknownFields(object, Set.of("classificationLevel", "classificationRank", "compartments"));
        return new CatalogConfidentialityDescriptor(
                requireString(object, "classificationLevel"),
                requireInt(object, "classificationRank"),
                decodeStringArray(requireArray(object, "compartments"), "compartments"));
    }

    private static CatalogIntegrityDescriptor decodeIntegrity(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "integrityLevel",
                "integrityRank",
                "trustedIngestRequired",
                "allowedIngestProfiles"));
        return new CatalogIntegrityDescriptor(
                requireString(object, "integrityLevel"),
                requireInt(object, "integrityRank"),
                requireBoolean(object, "trustedIngestRequired"),
                decodeStringArray(requireArray(object, "allowedIngestProfiles"), "allowedIngestProfiles"));
    }

    private static CatalogConflictDescriptor decodeConflict(final JsonObject object) {
        rejectUnknownFields(object, Set.of("conflictClass", "conflictGroup"));
        return new CatalogConflictDescriptor(
                requireString(object, "conflictClass"),
                requireString(object, "conflictGroup"));
    }

    private static CatalogTermHashDerivationRef decodeTermHashDerivation(final JsonObject object) {
        rejectUnknownFields(object, Set.of(
                "derivationId",
                "derivationKind",
                "derivationVersion",
                "keyScope",
                "keyReferenceId",
                "fieldSeparated"));
        final String keyReferenceId = object.values().containsKey("keyReferenceId")
                ? requireString(object, "keyReferenceId")
                : null;
        return new CatalogTermHashDerivationRef(
                requireString(object, "derivationId"),
                requireString(object, "derivationKind"),
                requireInt(object, "derivationVersion"),
                requireString(object, "keyScope"),
                keyReferenceId,
                requireBoolean(object, "fieldSeparated"));
    }

    private static CatalogProfileRefs decodeProfileRefs(final JsonObject object) {
        rejectUnknownFields(object, Set.of("auditProfileRef", "redactionProfileRef", "leakageProfileRef"));
        return new CatalogProfileRefs(
                requireString(object, "auditProfileRef"),
                requireString(object, "redactionProfileRef"),
                requireString(object, "leakageProfileRef"));
    }

    private static List<CatalogPipelineRecord> decodePipelines(final JsonArray array) {
        final ArrayList<CatalogPipelineRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "pipelines");
            rejectUnknownFields(object, Set.of("pipelineId", "version", "descriptorFingerprint"));
            records.add(new CatalogPipelineRecord(
                    requireString(object, "pipelineId"),
                    requireInt(object, "version"),
                    requireString(object, "descriptorFingerprint")));
        }
        return records;
    }

    private static List<CatalogKeyReferenceRecord> decodeKeyReferences(final JsonArray array) {
        final ArrayList<CatalogKeyReferenceRecord> records = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            final JsonObject object = asObject(value, "keyReferences");
            rejectUnknownFields(object, Set.of(
                    "keyReferenceId",
                    "source",
                    "providerKind",
                    "scope",
                    "verificationMethod",
                    "verificationValue",
                    "accessModel",
                    "ownerSubjectId",
                    "state",
                    "algorithmId",
                    "createdBySubjectId"));
            final String verificationValue = object.values().containsKey("verificationValue")
                    ? requireString(object, "verificationValue")
                    : null;
            final String ownerSubjectId = object.values().containsKey("ownerSubjectId")
                    ? requireString(object, "ownerSubjectId")
                    : null;
            final CatalogKeyReferenceState state = object.values().containsKey("state")
                    ? enumValue(CatalogKeyReferenceState.class, requireString(object, "state"), "state")
                    : CatalogKeyReferenceState.UNASSIGNED;
            final String algorithmId = object.values().containsKey("algorithmId")
                    ? requireString(object, "algorithmId")
                    : "unspecified";
            final String createdBySubjectId = object.values().containsKey("createdBySubjectId")
                    ? requireString(object, "createdBySubjectId")
                    : null;
            records.add(new CatalogKeyReferenceRecord(
                    requireString(object, "keyReferenceId"),
                    requireString(object, "source"),
                    enumValue(KeyReferenceKind.class, requireString(object, "providerKind"), "providerKind"),
                    enumValue(KeyReferenceScope.class, requireString(object, "scope"), "scope"),
                    enumValue(
                            KeyVerificationMethod.class,
                            requireString(object, "verificationMethod"),
                            "verificationMethod"),
                    verificationValue,
                    enumValue(KeyAccessModel.class, requireString(object, "accessModel"), "accessModel"),
                    ownerSubjectId,
                    state,
                    algorithmId,
                    createdBySubjectId));
        }
        return records;
    }

    private static List<String> decodeStringArray(final JsonArray array, final String fieldName) {
        final ArrayList<String> values = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            if (value instanceof JsonString jsonString) {
                values.add(jsonString.value());
            } else {
                throw new ServerCatalogFormatException(fieldName + " must contain only strings.");
            }
        }
        return values;
    }

    private static <E extends Enum<E>> List<E> decodeEnumArray(
            final Class<E> type,
            final JsonArray array,
            final String fieldName) {
        final ArrayList<E> values = new ArrayList<>(array.values().size());
        for (final JsonValue value : array.values()) {
            if (value instanceof JsonString jsonString) {
                values.add(enumValue(type, jsonString.value(), fieldName));
            } else {
                throw new ServerCatalogFormatException(fieldName + " must contain only strings.");
            }
        }
        return values;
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

    private static <E extends Enum<E>> void appendEnumArray(final StringBuilder builder, final List<E> values) {
        builder.append('[');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            appendEscapedString(builder, values.get(index).name());
        }
        builder.append(']');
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

    private static void rejectUnknownFields(final JsonObject object, final Set<String> allowed) {
        for (final String fieldName : object.values().keySet()) {
            if (!allowed.contains(fieldName)) {
                throw new ServerCatalogFormatException("Catalog contains an unknown field.");
            }
        }
    }

    private static JsonValue required(final JsonObject object, final String fieldName) {
        final JsonValue value = object.values().get(fieldName);
        if (value == null) {
            throw new ServerCatalogFormatException("Catalog is missing a required field.");
        }
        return value;
    }

    private static String requireString(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonString jsonString) {
            return jsonString.value();
        }
        throw new ServerCatalogFormatException(fieldName + " must be a string.");
    }

    private static boolean requireBoolean(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonBoolean jsonBoolean) {
            return jsonBoolean.value();
        }
        throw new ServerCatalogFormatException(fieldName + " must be a boolean.");
    }

    private static int requireInt(final JsonObject object, final String fieldName) {
        final long value = requireLong(object, fieldName);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new ServerCatalogFormatException(fieldName + " is outside the integer range.");
        }
        return (int) value;
    }

    private static long requireLong(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonNumber jsonNumber) {
            return jsonNumber.value();
        }
        throw new ServerCatalogFormatException(fieldName + " must be an integer.");
    }

    private static JsonObject requireObject(final JsonObject object, final String fieldName) {
        return asObject(required(object, fieldName), fieldName);
    }

    private static JsonArray requireArray(final JsonObject object, final String fieldName) {
        final JsonValue value = required(object, fieldName);
        if (value instanceof JsonArray jsonArray) {
            return jsonArray;
        }
        throw new ServerCatalogFormatException(fieldName + " must be an array.");
    }

    private static JsonObject asObject(final JsonValue value, final String fieldName) {
        if (value instanceof JsonObject jsonObject) {
            return jsonObject;
        }
        throw new ServerCatalogFormatException(fieldName + " must be an object.");
    }

    private static <E extends Enum<E>> E enumValue(
            final Class<E> type,
            final String value,
            final String fieldName) {
        try {
            return Enum.valueOf(type, value);
        } catch (final IllegalArgumentException exception) {
            throw new ServerCatalogFormatException(fieldName + " contains an unsupported value.", exception);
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
            final JsonObject object = parseObject();
            skipWhitespace();
            if (index != text.length()) {
                throw new ServerCatalogFormatException("Catalog JSON has trailing content.");
            }
            return object;
        }

        private JsonValue parseValue() {
            skipWhitespace();
            if (index >= text.length()) {
                throw new ServerCatalogFormatException("Catalog JSON is truncated.");
            }
            final char character = text.charAt(index);
            return switch (character) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> new JsonString(parseString());
                case 't' -> parseLiteral("true", new JsonBoolean(true));
                case 'f' -> parseLiteral("false", new JsonBoolean(false));
                default -> {
                    if (character == '-' || (character >= '0' && character <= '9')) {
                        yield parseNumber();
                    }
                    throw new ServerCatalogFormatException("Catalog JSON contains an unsupported value.");
                }
            };
        }

        private JsonObject parseObject() {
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
                    throw new ServerCatalogFormatException("Catalog JSON contains a duplicate object field.");
                }
                skipWhitespace();
                expect(':');
                values.put(name, parseValue());
                skipWhitespace();
                if (peek('}')) {
                    index++;
                    return new JsonObject(Map.copyOf(values));
                }
                expect(',');
            }
        }

        private JsonArray parseArray() {
            expect('[');
            final ArrayList<JsonValue> values = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                index++;
                return new JsonArray(List.copyOf(values));
            }
            while (true) {
                values.add(parseValue());
                skipWhitespace();
                if (peek(']')) {
                    index++;
                    return new JsonArray(List.copyOf(values));
                }
                expect(',');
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
                    if (character < 0x20) {
                        throw new ServerCatalogFormatException("Catalog JSON string contains a control character.");
                    }
                    builder.append(character);
                }
            }
            throw new ServerCatalogFormatException("Catalog JSON string is truncated.");
        }

        private char parseEscape() {
            if (index >= text.length()) {
                throw new ServerCatalogFormatException("Catalog JSON escape is truncated.");
            }
            final char escaped = text.charAt(index);
            index++;
            return switch (escaped) {
                case '"' -> '"';
                case '\\' -> '\\';
                case '/' -> '/';
                case 'b' -> '\b';
                case 'f' -> '\f';
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                case 'u' -> parseUnicodeEscape();
                default -> throw new ServerCatalogFormatException("Catalog JSON escape is unsupported.");
            };
        }

        private char parseUnicodeEscape() {
            if (index + 4 > text.length()) {
                throw new ServerCatalogFormatException("Catalog JSON unicode escape is truncated.");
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
                throw new ServerCatalogFormatException("Catalog JSON number is truncated.");
            }
            if (peek('0')) {
                index++;
            } else {
                parseDigits();
            }
            if (index < text.length() && (text.charAt(index) == '.' || text.charAt(index) == 'e'
                    || text.charAt(index) == 'E')) {
                throw new ServerCatalogFormatException("Catalog JSON numbers must be integers.");
            }
            try {
                return new JsonNumber(Long.parseLong(text.substring(start, index)));
            } catch (final NumberFormatException exception) {
                throw new ServerCatalogFormatException("Catalog JSON integer is out of range.", exception);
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
                throw new ServerCatalogFormatException("Catalog JSON number is malformed.");
            }
        }

        private JsonBoolean parseLiteral(final String literal, final JsonBoolean value) {
            if (!text.startsWith(literal, index)) {
                throw new ServerCatalogFormatException("Catalog JSON literal is malformed.");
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
                throw new ServerCatalogFormatException("Catalog JSON is malformed.");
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
            throw new ServerCatalogFormatException("Catalog JSON unicode escape is malformed.");
        }
    }
}
