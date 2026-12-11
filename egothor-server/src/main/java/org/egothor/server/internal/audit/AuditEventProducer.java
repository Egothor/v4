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

package org.egothor.server.internal.audit;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.IndexOperation;
import org.egothor.server.internal.index.OperationalAction;
import org.egothor.server.internal.index.OperationalReason;
import org.egothor.server.internal.index.OperationalStatus;
import org.egothor.server.internal.secrets.MonitoredKeyImportDiagnostic;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;

/**
 * Central factory for redacted T8 audit events.
 */
final class AuditEventProducer {

    private final AuditRedactor redactor;
    private final Clock clock;

    AuditEventProducer(final AuditRedactionProfile profile, final Clock clock) {
        this.redactor = new AuditRedactor(profile);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    List<AuditEventType> activeProducedTypes() {
        return AuditEventType.activeTypes();
    }

    AuditEventData serverLifecycle(
            final AuditContext context,
            final String action,
            final AuditOutcome outcome,
            final String reasonCode) {
        return event(context, AuditEventType.SERVER_LIFECYCLE, "server", "server", action, outcome, reasonCode, Map.of());
    }

    AuditEventData configurationValidation(
            final AuditContext context,
            final AuditOutcome outcome,
            final String reasonCode,
            final String configurationSource) {
        return event(
                context,
                AuditEventType.CONFIGURATION_VALIDATION,
                "server",
                "configuration",
                "VALIDATE",
                outcome,
                reasonCode,
                Map.of("configurationSource", redactor.safe("path", configurationSource)));
    }

    AuditEventData catalogChange(
            final AuditContext context,
            final String operation,
            final long sequenceBefore,
            final long sequenceAfter,
            final AuditOutcome outcome,
            final String reasonCode) {
        return event(
                context,
                AuditEventType.CATALOG_CHANGE,
                "server",
                "catalog",
                operation,
                outcome,
                reasonCode,
                Map.of(
                        "sequenceBefore", Long.toString(sequenceBefore),
                        "sequenceAfter", Long.toString(sequenceAfter)));
    }

    AuditEventData catalogValidationFailure(
            final AuditContext context,
            final String operation,
            final String reasonCode) {
        return event(
                context,
                AuditEventType.CATALOG_VALIDATION_FAILURE,
                "server",
                "catalog",
                operation,
                AuditOutcome.FAILURE,
                reasonCode,
                Map.of());
    }

    AuditEventData secretProviderCheck(
            final AuditContext context,
            final String providerKind,
            final AuditOutcome outcome,
            final String diagnosticCode) {
        return event(
                context,
                AuditEventType.SECRET_PROVIDER_CHECK,
                "server",
                "secret-provider",
                "CHECK",
                outcome,
                diagnosticCode,
                Map.of("providerKind", redactor.safe("providerKind", providerKind)));
    }

    AuditEventData keyAvailabilityCheck(
            final AuditContext context,
            final String keyReferenceId,
            final AuditOutcome outcome,
            final String diagnosticCode) {
        return event(
                context,
                AuditEventType.KEY_AVAILABILITY_CHECK,
                "server",
                "key",
                "CHECK_AVAILABILITY",
                outcome,
                diagnosticCode,
                Map.of("keyReferenceId", redactor.safe("keyReferenceId", keyReferenceId)));
    }

    AuditEventData identityRepositoryChange(
            final AuditContext context,
            final String operation,
            final String targetRecordType,
            final String targetId,
            final AuditOutcome outcome,
            final String reasonCode) {
        return identityEvent(
                context,
                AuditEventType.IDENTITY_REPOSITORY_CHANGE,
                operation,
                targetRecordType,
                targetId,
                outcome,
                reasonCode);
    }

    AuditEventData authenticationSuccess(
            final AuditContext context,
            final String subjectId,
            final String method,
            final String providerId,
            final String providerKind,
            final boolean mfaSatisfied) {
        return event(
                context,
                AuditEventType.AUTHENTICATION_SUCCESS,
                redactor.safe("subjectId", subjectId),
                "authentication",
                "AUTHENTICATE",
                AuditOutcome.SUCCESS,
                "AUTHENTICATED",
                Map.of(
                        "method", redactor.safe("method", method),
                        "providerId", redactor.safe("providerId", providerId),
                        "providerKind", redactor.safe("providerKind", providerKind),
                        "mfaSatisfied", Boolean.toString(mfaSatisfied)));
    }

    AuditEventData authenticationFailure(
            final AuditContext context,
            final String method,
            final String providerId,
            final String providerKind,
            final String failureReason) {
        return event(
                context,
                AuditEventType.AUTHENTICATION_FAILURE,
                "unknown",
                "authentication",
                "AUTHENTICATE",
                AuditOutcome.FAILURE,
                failureReason,
                Map.of(
                        "method", redactor.safe("method", method),
                        "providerId", redactor.safe("providerId", providerId),
                        "providerKind", redactor.safe("providerKind", providerKind)));
    }

    AuditEventData providerInventoryRecorded(
            final AuditContext context,
            final String providerId,
            final String providerKind,
            final String implementationFingerprint,
            final String status) {
        return event(
                context,
                AuditEventType.PROVIDER_INVENTORY_RECORDED,
                "server",
                "provider-inventory",
                "RECORD",
                AuditOutcome.SUCCESS,
                "RECORDED",
                Map.of(
                        "providerId", redactor.safe("providerId", providerId),
                        "providerKind", redactor.safe("providerKind", providerKind),
                        "implementationFingerprint", redactor.safe("implementationFingerprint", implementationFingerprint),
                        "status", redactor.safe("status", status)));
    }

    AuditEventData apiKeyIssued(
            final AuditContext context,
            final String actorSubjectId,
            final String targetSubjectId,
            final String credentialId) {
        return identityEvent(
                context,
                AuditEventType.API_KEY_ISSUED,
                "ISSUE_API_KEY",
                "api-key",
                targetSubjectId + ':' + credentialId,
                AuditOutcome.SUCCESS,
                "ISSUED",
                actorSubjectId);
    }

    AuditEventData apiKeyDisabled(
            final AuditContext context,
            final String actorSubjectId,
            final String credentialId) {
        return identityEvent(
                context,
                AuditEventType.API_KEY_DISABLED,
                "DISABLE_API_KEY",
                "api-key",
                credentialId,
                AuditOutcome.SUCCESS,
                "DISABLED",
                actorSubjectId);
    }

    AuditEventData externalBindingCreated(
            final AuditContext context,
            final String actorSubjectId,
            final String mappingId) {
        return identityEvent(
                context,
                AuditEventType.EXTERNAL_BINDING_CREATED,
                "CREATE_EXTERNAL_BINDING",
                "external-binding",
                mappingId,
                AuditOutcome.SUCCESS,
                "CREATED",
                actorSubjectId);
    }

    AuditEventData externalBindingUpdated(
            final AuditContext context,
            final String actorSubjectId,
            final String mappingId) {
        return identityEvent(
                context,
                AuditEventType.EXTERNAL_BINDING_UPDATED,
                "UPDATE_EXTERNAL_BINDING",
                "external-binding",
                mappingId,
                AuditOutcome.SUCCESS,
                "UPDATED",
                actorSubjectId);
    }

    AuditEventData externalBindingDisabled(
            final AuditContext context,
            final String actorSubjectId,
            final String mappingId) {
        return identityEvent(
                context,
                AuditEventType.EXTERNAL_BINDING_DISABLED,
                "DISABLE_EXTERNAL_BINDING",
                "external-binding",
                mappingId,
                AuditOutcome.SUCCESS,
                "DISABLED",
                actorSubjectId);
    }

    AuditEventData authorizationDecision(
            final AuditContext context,
            final String subjectId,
            final String sessionId,
            final String indexId,
            final IndexOperation operation,
            final AuthorizationDecision decision) {
        final LinkedHashMap<String, String> payload = new LinkedHashMap<>();
        payload.put("subjectId", redactor.safe("subjectId", subjectId));
        payload.put("sessionId", redactor.safe("sessionId", sessionId));
        payload.put("indexId", redactor.safe("indexId", indexId));
        payload.put("operation", redactor.safe("operation", operation.name()));
        payload.put("decisionOutcome", redactor.safe("decisionOutcome", decision.outcome().name()));
        payload.put("decisionReason", redactor.safe("decisionReason", decision.reasonCode().name()));
        payload.put("policyEvaluators", redactor.safe("policyEvaluators", String.join(",", decision.appliedPolicyEvaluators())));
        payload.put("existenceHidden", Boolean.toString("HIDE".equals(decision.outcome().name())));
        payload.put("levelFallback", Boolean.toString(decision.redactedDecisionRecord().contains("-lf-yes")));
        payload.put("conflictUpdate", Boolean.toString(decision.conflictStateUpdate() != null));
        return event(
                context,
                AuditEventType.AUTHORIZATION_DECISION,
                redactor.safe("subjectId", subjectId),
                redactor.safe("indexId", indexId),
                "AUTHORIZE",
                auditOutcome(decision.outcome().name()),
                decision.reasonCode().name(),
                payload);
    }

    AuditEventData indexLifecycle(
            final AuditContext context,
            final String actorSubjectId,
            final String indexId,
            final String operation,
            final AuditOutcome outcome,
            final String reasonCode,
            final String configFingerprint) {
        final LinkedHashMap<String, String> payload = new LinkedHashMap<>();
        payload.put("indexId", redactor.safe("indexId", indexId));
        payload.put("configFingerprint", redactor.safe("configFingerprint", configFingerprint));
        return event(
                context,
                AuditEventType.INDEX_LIFECYCLE,
                redactor.safe("actorSubjectId", actorSubjectId),
                redactor.safe("indexId", indexId),
                operation,
                outcome,
                reasonCode,
                payload);
    }

    AuditEventData pipelineChange(
            final AuditContext context,
            final String actorSubjectId,
            final String pipelineId,
            final int version,
            final String operation,
            final AuditOutcome outcome,
            final String reasonCode,
            final String descriptorFingerprint,
            final Map<String, String> redactedPayload) {
        final LinkedHashMap<String, String> payload = new LinkedHashMap<>();
        payload.put("pipelineId", redactor.safe("pipelineId", pipelineId));
        payload.put("version", Integer.toString(version));
        payload.put("descriptorFingerprint", redactor.safe("descriptorFingerprint", descriptorFingerprint));
        for (final Map.Entry<String, String> entry : redactedPayload.entrySet()) {
            payload.put(entry.getKey(), redactor.safe(entry.getKey(), entry.getValue()));
        }
        return event(
                context,
                AuditEventType.PIPELINE_CHANGE,
                redactor.safe("actorSubjectId", actorSubjectId),
                redactor.safe("pipelineId", pipelineId),
                operation,
                outcome,
                reasonCode,
                payload);
    }

    AuditEventData documentMutation(
            final AuditContext context,
            final String actorSubjectId,
            final String indexId,
            final String operation,
            final AuditOutcome outcome,
            final String reasonCode,
            final Map<String, String> redactedPayload) {
        final LinkedHashMap<String, String> payload = new LinkedHashMap<>();
        payload.put("indexId", redactor.safe("indexId", indexId));
        payload.putAll(redactedPayload);
        return event(
                context,
                AuditEventType.DOCUMENT_MUTATION,
                redactor.safe("actorSubjectId", actorSubjectId),
                redactor.safe("indexId", indexId),
                operation,
                outcome,
                reasonCode,
                payload);
    }

    AuditEventData searchRequest(
            final AuditContext context,
            final String actorSubjectId,
            final String indexId,
            final String operation,
            final AuditOutcome outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        return event(
                context,
                AuditEventType.SEARCH_REQUEST,
                redactor.safe("subjectId", actorSubjectId),
                redactor.safe("indexId", indexId),
                operation,
                outcome,
                reasonCode,
                searchPayload(payload));
    }

    AuditEventData deleteByQueryGovernance(
            final AuditContext context,
            final String actorSubjectId,
            final String indexId,
            final String operation,
            final AuditOutcome outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        return event(
                context,
                AuditEventType.DELETE_BY_QUERY,
                redactor.safe("subjectId", actorSubjectId),
                redactor.safe("indexId", indexId),
                operation,
                outcome,
                reasonCode,
                deleteByQueryPayload(payload));
    }

    AuditEventData securityAdministration(
            final AuditContext context,
            final String actorSubjectId,
            final String targetKind,
            final String targetId,
            final String operation,
            final AuditOutcome outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        final LinkedHashMap<String, String> redactedPayload = new LinkedHashMap<>();
        redactedPayload.put("targetKind", safeIdentifierValue("targetKind", targetKind));
        redactedPayload.put("targetId", safeIdentifierValue("targetId", targetId));
        redactedPayload.put("operation", safeSecurityOperation(operation));
        redactedPayload.put("reasonCode", safeSecurityReason(reasonCode));
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            if (isSafeSecurityPayloadKey(entry.getKey())) {
                redactedPayload.put(entry.getKey(), safeSecurityPayloadValue(entry.getKey(), entry.getValue()));
            }
        }
        return event(
                context,
                AuditEventType.SECURITY_ADMIN_CHANGE,
                redactor.safe("actorSubjectId", actorSubjectId),
                redactor.safe("targetKind", targetKind),
                safeSecurityOperation(operation),
                outcome,
                safeSecurityReason(reasonCode),
                redactedPayload);
    }

    AuditEventData operationalAction(
            final AuditContext context,
            final String actorSubjectId,
            final String targetKind,
            final String targetId,
            final String action,
            final AuditOutcome outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        final LinkedHashMap<String, String> redactedPayload = new LinkedHashMap<>();
        redactedPayload.put("targetKind", safeIdentifierValue("targetKind", targetKind));
        redactedPayload.put("targetId", safeIdentifierValue("targetId", targetId));
        redactedPayload.put("action", safeOperationalAction(action));
        redactedPayload.put("reasonCode", safeOperationalReason(reasonCode));
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            if (isSafeOperationalPayloadKey(entry.getKey())) {
                redactedPayload.put(entry.getKey(), safeOperationalPayloadValue(entry.getKey(), entry.getValue()));
            }
        }
        return event(
                context,
                AuditEventType.OPERATIONAL_ACTION,
                redactor.safe("actorSubjectId", actorSubjectId),
                safeIdentifierValue("targetKind", targetKind),
                safeOperationalAction(action),
                outcome,
                safeOperationalReason(reasonCode),
                redactedPayload);
    }

    private Map<String, String> searchPayload(final Map<String, String> payload) {
        final LinkedHashMap<String, String> redactedPayload = new LinkedHashMap<>();
        boolean redactedSensitiveField = false;
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            final String key = entry.getKey();
            final String value = entry.getValue();
            if (isSafeSearchPayloadKey(key)) {
                redactedPayload.put(key, safeSearchPayloadValue(key, value));
            } else if (isSensitiveSearchPayloadKey(key)) {
                redactedSensitiveField = true;
                redactedPayload.put(key, sensitiveSearchPayloadMarker(key));
            }
        }
        if (redactedSensitiveField && !redactedPayload.containsKey("query")) {
            redactedPayload.put("query", "<redacted-query>");
        }
        return Map.copyOf(redactedPayload);
    }

    private Map<String, String> deleteByQueryPayload(final Map<String, String> payload) {
        final LinkedHashMap<String, String> redactedPayload = new LinkedHashMap<>();
        boolean redactedSensitiveField = false;
        redactedPayload.put("query", "<redacted-query>");
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            final String key = entry.getKey();
            final String value = entry.getValue();
            if (isSafeDeleteByQueryPayloadKey(key)) {
                redactedPayload.put(key, safeDeleteByQueryPayloadValue(key, value));
            } else if (isSensitiveSearchPayloadKey(key)) {
                redactedSensitiveField = true;
                redactedPayload.put(key, sensitiveSearchPayloadMarker(key));
            }
        }
        if (redactedSensitiveField) {
            redactedPayload.put("query", "<redacted-query>");
        }
        return Map.copyOf(redactedPayload);
    }

    private String safeSecurityPayloadValue(final String key, final String value) {
        return switch (key) {
            case "precommit", "override" -> safeBoolean(value);
            case "affectedCount", "limit" -> safeUnsignedDecimal(value);
            case "status" -> safeSecurityStatus(value);
            case "diagnostic" -> safeSecurityDiagnostic(value);
            case "reason", "reasonCode" -> safeSecurityReason(value);
            case "warning", "warnings", "auditWarnings", "postcommitAudit" -> safeSecurityWarning(value);
            case "tokenCustody" -> safeDocumentServerTokenCustody(value);
            case "tokenPurpose" -> safeDocumentServerTokenPurpose(value);
            case "filename", "keyReferenceId", "ownerSubjectId", "subjectId", "providerKind", "algorithmId" ->
                    safeIdentifierValue(key, value);
            default -> "<redacted>";
        };
    }

    private String safeOperationalPayloadValue(final String key, final String value) {
        return switch (key) {
            case "status" -> safeOperationalStatus(value);
            case "reason", "reasonCode" -> safeOperationalReason(value);
            case "action" -> safeOperationalAction(value);
            case "component" -> safeOperationalComponent(value);
            case "readiness" -> safeOperationalReadiness(value);
            case "warning", "warnings", "auditWarnings" -> safeOperationalWarning(value);
            case "targetKind", "targetId" -> safeIdentifierValue(key, value);
            case "indexCount", "openHandleCount", "componentCount" -> safeUnsignedDecimal(value);
            default -> "<redacted>";
        };
    }

    private String safeSecurityOperation(final String value) {
        if (isSecurityOperation(value)) {
            return redactor.safe("operation", value);
        }
        return "<redacted>";
    }

    private String safeSecurityReason(final String value) {
        if (isSecurityReason(value)) {
            return redactor.safe("reasonCode", value);
        }
        return "<redacted>";
    }

    private String safeSecurityStatus(final String value) {
        if (isSecurityStatus(value)) {
            return redactor.safe("status", value);
        }
        return "<redacted>";
    }

    private String safeSecurityDiagnostic(final String value) {
        if (isSecurityReason(value) || isMonitoredImportDiagnostic(value)) {
            return redactor.safe("diagnostic", value);
        }
        return "<redacted>";
    }

    private String safeSecurityWarning(final String value) {
        if ("POSTCOMMIT_AUDIT_FAILED".equals(value)) {
            return redactor.safe("warning", value);
        }
        return "<redacted>";
    }

    private String safeDocumentServerTokenCustody(final String value) {
        return switch (value) {
            case "CALLER_SUPPLIED", "BACKEND_SUBSTITUTE_NOT_EXPOSED" -> redactor.safe("custody", value);
            default -> "<redacted>";
        };
    }

    private String safeDocumentServerTokenPurpose(final String value) {
        return switch (value) {
            case "DOCUMENT_SERVER_TOKEN_ISSUE", "SEARCH_RESULT_MATERIALIZATION" -> redactor.safe("purpose", value);
            default -> "<redacted>";
        };
    }

    private String safeOperationalAction(final String value) {
        for (final OperationalAction action : OperationalAction.values()) {
            if (action.name().equals(value)) {
                return redactor.safe("action", value);
            }
        }
        return "<redacted>";
    }

    private String safeOperationalReason(final String value) {
        for (final OperationalReason reason : OperationalReason.values()) {
            if (reason.name().equals(value)) {
                return redactor.safe("reason", value);
            }
        }
        return "<redacted>";
    }

    private String safeOperationalStatus(final String value) {
        for (final OperationalStatus status : OperationalStatus.values()) {
            if (status.name().equals(value)) {
                return redactor.safe("status", value);
            }
        }
        return "<redacted>";
    }

    private String safeOperationalComponent(final String value) {
        return switch (value) {
            case "PROCESS", "SERVER_LIFECYCLE", "CATALOG", "IDENTITY", "AUDIT", "SECRET_PROVIDERS",
                    "INDEX_RUNTIME", "FSCK" -> redactor.safe("component", value);
            default -> "<redacted>";
        };
    }

    private String safeOperationalReadiness(final String value) {
        return switch (value) {
            case "READY", "DEGRADED", "NOT_READY" -> redactor.safe("readiness", value);
            default -> "<redacted>";
        };
    }

    private String safeOperationalWarning(final String value) {
        if ("POSTCOMMIT_AUDIT_FAILED".equals(value) || "INDEX_LOCAL_STATE_RETAINED".equals(value)) {
            return redactor.safe("warning", value);
        }
        return "<redacted>";
    }

    private static String safeBoolean(final String value) {
        return switch (value) {
            case "true", "false" -> value;
            default -> "<redacted>";
        };
    }

    private String safeSearchPayloadValue(final String key, final String value) {
        if ("query".equals(key)) {
            return "<redacted-query>";
        }
        if ("firstRankInclusive".equals(key)
                || "maxHits".equals(key)
                || "returnedHitCount".equals(key)) {
            return safeUnsignedDecimal(value);
        }
        if ("requestId".equals(key) || "correlationId".equals(key) || "indexId".equals(key)) {
            return safeIdentifierValue(key, value);
        }
        if (safeTokenValue(value)) {
            return redactor.safe(key, value);
        }
        return "<redacted>";
    }

    private String safeDeleteByQueryPayloadValue(final String key, final String value) {
        return switch (key) {
            case "query" -> "<redacted-query>";
            case "deletedCount", "itemCount" -> safeUnsignedDecimal(value);
            case "requestId", "correlationId", "indexId" -> safeIdentifierValue(key, value);
            case "operation" -> safeDeleteByQueryOperation(value);
            case "status" -> safeDeleteByQueryStatus(value);
            case "reason", "reasonCode" -> safeDeleteByQueryReason(value);
            case "authorization", "authorizationOutcome" -> safeDeleteByQueryAuthorization(value);
            case "auditWarnings" -> safeDeleteByQueryWarnings(value);
            default -> "<redacted>";
        };
    }

    private String safeDeleteByQueryOperation(final String value) {
        if ("DELETE_DOCUMENTS_BY_QUERY".equals(value)) {
            return redactor.safe("operation", value);
        }
        return "<redacted>";
    }

    private String safeDeleteByQueryStatus(final String value) {
        return switch (value) {
            case "ACCEPTED", "DELETED", "NOT_FOUND", "MUTATED", "REJECTED", "FAILED" ->
                    redactor.safe("status", value);
            default -> "<redacted>";
        };
    }

    private String safeDeleteByQueryReason(final String value) {
        return switch (value) {
            case "PRECOMMIT",
                    "SUCCESS",
                    "DENY",
                    "FAILURE",
                    "DELETED",
                    "NOT_FOUND",
                    "UNAUTHORIZED",
                    "INDEX_NOT_OPEN",
                    "INDEX_OFFLINE",
                    "INDEX_ARCHIVED",
                    "OWNER_UNASSIGNED",
                    "VALIDATION_FAILED",
                    "PAYLOAD_TOO_LARGE",
                    "CAPABILITY_DISABLED",
                    "KERNEL_API_GAP",
                    "KERNEL_MUTATION_FAILED",
                    "AUDIT_PRECOMMIT_FAILED",
                    "QUERY_INVALID" -> redactor.safe("reason", value);
            default -> "<redacted>";
        };
    }

    private String safeDeleteByQueryAuthorization(final String value) {
        return switch (value) {
            case "ALLOW", "DENY", "HIDE", "UNAUTHORIZED" -> redactor.safe("authorization", value);
            default -> "<redacted>";
        };
    }

    private String safeDeleteByQueryWarnings(final String value) {
        if (value.isEmpty() || value.length() > 128) {
            return "<redacted>";
        }
        int start = 0;
        while (start < value.length()) {
            final int end = value.indexOf(',', start);
            final String token = end < 0 ? value.substring(start) : value.substring(start, end);
            if (!"POSTCOMMIT_AUDIT_FAILED".equals(token)) {
                return "<redacted>";
            }
            if (end < 0) {
                return redactor.safe("auditWarnings", value);
            }
            start = end + 1;
            if (start == value.length()) {
                return "<redacted>";
            }
        }
        return "<redacted>";
    }

    private static String safeUnsignedDecimal(final String value) {
        Objects.requireNonNull(value, "value");
        if (value.isEmpty() || value.length() > 20) {
            return "<redacted>";
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < '0' || character > '9') {
                return "<redacted>";
            }
        }
        return value;
    }

    private String safeIdentifierValue(final String key, final String value) {
        Objects.requireNonNull(value, "value");
        if (value.isEmpty() || value.length() > 128) {
            return "<redacted>";
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean upper = character >= 'A' && character <= 'Z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !upper && !digit && character != '-' && character != '_' && character != '.') {
                return "<redacted>";
            }
        }
        return redactor.safe(key, value);
    }

    private static boolean safeTokenValue(final String value) {
        Objects.requireNonNull(value, "value");
        if (value.isEmpty() || value.length() > 128) {
            return false;
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            final boolean upper = character >= 'A' && character <= 'Z';
            final boolean digit = character >= '0' && character <= '9';
            if (!upper && !digit && character != '_' && character != '-' && character != ',' && character != '.') {
                return false;
            }
        }
        return true;
    }

    private static boolean isSafeSearchPayloadKey(final String key) {
        return "indexId".equals(key)
                || "operation".equals(key)
                || "query".equals(key)
                || "queryMode".equals(key)
                || "queryShape".equals(key)
                || "firstRankInclusive".equals(key)
                || "maxHits".equals(key)
                || "returnedHitCount".equals(key)
                || "hitCountKind".equals(key)
                || "status".equals(key)
                || "reason".equals(key)
                || "reasonCode".equals(key)
                || "authorization".equals(key)
                || "authorizationOutcome".equals(key)
                || "auditWarnings".equals(key)
                || "requestId".equals(key)
                || "correlationId".equals(key);
    }

    private static boolean isSafeDeleteByQueryPayloadKey(final String key) {
        return "indexId".equals(key)
                || "operation".equals(key)
                || "query".equals(key)
                || "deletedCount".equals(key)
                || "itemCount".equals(key)
                || "status".equals(key)
                || "reason".equals(key)
                || "reasonCode".equals(key)
                || "authorization".equals(key)
                || "authorizationOutcome".equals(key)
                || "auditWarnings".equals(key)
                || "requestId".equals(key)
                || "correlationId".equals(key);
    }

    private static boolean isSafeSecurityPayloadKey(final String key) {
        return "precommit".equals(key)
                || "override".equals(key)
                || "affectedCount".equals(key)
                || "limit".equals(key)
                || "status".equals(key)
                || "diagnostic".equals(key)
                || "reason".equals(key)
                || "reasonCode".equals(key)
                || "warning".equals(key)
                || "warnings".equals(key)
                || "auditWarnings".equals(key)
                || "postcommitAudit".equals(key)
                || "tokenCustody".equals(key)
                || "tokenPurpose".equals(key)
                || "filename".equals(key)
                || "keyReferenceId".equals(key)
                || "ownerSubjectId".equals(key)
                || "subjectId".equals(key)
                || "providerKind".equals(key)
                || "algorithmId".equals(key);
    }

    private static boolean isSafeOperationalPayloadKey(final String key) {
        return "status".equals(key)
                || "reason".equals(key)
                || "reasonCode".equals(key)
                || "action".equals(key)
                || "component".equals(key)
                || "readiness".equals(key)
                || "warning".equals(key)
                || "warnings".equals(key)
                || "auditWarnings".equals(key)
                || "targetKind".equals(key)
                || "targetId".equals(key)
                || "indexCount".equals(key)
                || "openHandleCount".equals(key)
                || "componentCount".equals(key);
    }

    private static boolean isSensitiveSearchPayloadKey(final String key) {
        final String normalized = normalizePayloadKey(key);
        return normalized.contains("query")
                || normalized.contains("term")
                || normalized.contains("token")
                || normalized.contains("documentkey")
                || "key".equals(normalized)
                || normalized.contains("path")
                || normalized.contains("metadatavalue")
                || normalized.contains("fieldvalue");
    }

    private static boolean isSecurityOperation(final String value) {
        for (final SecurityAdministrationOperation operation : SecurityAdministrationOperation.values()) {
            if (operation.name().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSecurityReason(final String value) {
        for (final SecurityAdministrationReason reason : SecurityAdministrationReason.values()) {
            if (reason.name().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSecurityStatus(final String value) {
        for (final SecurityAdministrationStatus status : SecurityAdministrationStatus.values()) {
            if (status.name().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMonitoredImportDiagnostic(final String value) {
        for (final MonitoredKeyImportDiagnostic diagnostic : MonitoredKeyImportDiagnostic.values()) {
            if (diagnostic.name().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static String sensitiveSearchPayloadMarker(final String key) {
        final String normalized = normalizePayloadKey(key);
        if (normalized.contains("query")) {
            return "<redacted-query>";
        }
        if (normalized.contains("path")) {
            return "<redacted-path>";
        }
        return "<redacted>";
    }

    private static String normalizePayloadKey(final String key) {
        final String lower = Objects.requireNonNull(key, "key").toLowerCase(Locale.ROOT);
        final StringBuilder builder = new StringBuilder(lower.length());
        for (int index = 0; index < lower.length(); index++) {
            final char character = lower.charAt(index);
            if ((character >= 'a' && character <= 'z') || (character >= '0' && character <= '9')) {
                builder.append(character);
            }
        }
        return builder.toString();
    }

    private AuditEventData identityEvent(
            final AuditContext context,
            final AuditEventType eventType,
            final String operation,
            final String targetRecordType,
            final String targetId,
            final AuditOutcome outcome,
            final String reasonCode) {
        return identityEvent(context, eventType, operation, targetRecordType, targetId, outcome, reasonCode, "server");
    }

    private AuditEventData identityEvent(
            final AuditContext context,
            final AuditEventType eventType,
            final String operation,
            final String targetRecordType,
            final String targetId,
            final AuditOutcome outcome,
            final String reasonCode,
            final String actorSubjectId) {
        return event(
                context,
                eventType,
                redactor.safe("actorSubjectId", actorSubjectId),
                redactor.safe("targetRecordType", targetRecordType),
                operation,
                outcome,
                reasonCode,
                Map.of(
                        "targetRecordType", redactor.safe("targetRecordType", targetRecordType),
                        "targetId", redactor.safe("targetId", targetId)));
    }

    private AuditEventData event(
            final AuditContext context,
            final AuditEventType eventType,
            final String actor,
            final String resource,
            final String action,
            final AuditOutcome outcome,
            final String reasonCode,
            final Map<String, String> payload) {
        return new AuditEventData(
                Instant.now(clock),
                eventType,
                context.requestId(),
                context.correlationId(),
                redactor.safe("actor", actor),
                redactor.safe("resource", resource),
                action,
                outcome,
                reasonCode,
                redactor.profile(),
                payload);
    }

    private static AuditOutcome auditOutcome(final String authorizationOutcome) {
        return switch (authorizationOutcome) {
            case "ALLOW" -> AuditOutcome.SUCCESS;
            case "HIDE" -> AuditOutcome.HIDE;
            default -> AuditOutcome.DENY;
        };
    }
}
