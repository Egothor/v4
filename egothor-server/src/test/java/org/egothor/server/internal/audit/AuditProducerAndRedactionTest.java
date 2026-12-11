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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.server.internal.authorization.AuthorizationDecision;
import org.egothor.server.internal.authorization.AuthorizationOutcome;
import org.egothor.server.internal.authorization.AuthorizationReasonCode;
import org.egothor.server.internal.authorization.IndexOperation;
import org.junit.jupiter.api.Test;

/**
 * Tests for audit producer coverage and redaction policy.
 */
final class AuditProducerAndRedactionTest {

    private static final Instant NOW = Instant.parse("2026-06-04T12:00:00Z");
    private static final AuditContext CONTEXT = AuditContext.fixed("req-test-0001", "corr-test-0001");

    /**
     * Verifies every active event type has a producer path and future descriptors are not active.
     */
    @Test
    void everyActiveEventTypeHasProducerFactory() {
        final AuditEventProducer producer = producer(AuditRedactionProfile.REGULATED);
        final EnumSet<AuditEventType> produced = EnumSet.noneOf(AuditEventType.class);
        produced.add(producer.serverLifecycle(CONTEXT, "START", AuditOutcome.SUCCESS, "OK").eventType());
        produced.add(producer.configurationValidation(CONTEXT, AuditOutcome.SUCCESS, "OK", "/etc/egothor/server.properties")
                .eventType());
        produced.add(producer.catalogChange(CONTEXT, "STORE", 1L, 2L, AuditOutcome.SUCCESS, "OK").eventType());
        produced.add(producer.catalogValidationFailure(CONTEXT, "LOAD", "INVALID").eventType());
        produced.add(producer.secretProviderCheck(CONTEXT, "ENVIRONMENT", AuditOutcome.SUCCESS, "AVAILABLE").eventType());
        produced.add(producer.keyAvailabilityCheck(CONTEXT, "term-key", AuditOutcome.SUCCESS, "AVAILABLE").eventType());
        produced.add(producer.identityRepositoryChange(
                CONTEXT,
                "STORE",
                "subject",
                "sub-11111111-1111-1111-1111-111111111111",
                AuditOutcome.SUCCESS,
                "OK").eventType());
        produced.add(producer.authenticationSuccess(
                CONTEXT,
                "sub-11111111-1111-1111-1111-111111111111",
                "API_KEY",
                "api-key-provider",
                "api-key",
                true).eventType());
        produced.add(producer.authenticationFailure(
                CONTEXT,
                "LOCAL_PASSWORD_MFA",
                "local",
                "local",
                "INVALID_CREDENTIAL").eventType());
        produced.add(producer.providerInventoryRecorded(
                CONTEXT,
                "local",
                "local-password",
                "sha256:abcdef",
                "ENABLED").eventType());
        produced.add(producer.apiKeyIssued(
                CONTEXT,
                "sub-admin",
                "sub-target",
                "cred-11111111-1111-1111-1111-111111111111").eventType());
        produced.add(producer.apiKeyDisabled(CONTEXT, "sub-admin", "cred-11111111-1111-1111-1111-111111111111")
                .eventType());
        produced.add(producer.externalBindingCreated(CONTEXT, "sub-admin", "map-11111111-1111-1111-1111-111111111111")
                .eventType());
        produced.add(producer.externalBindingUpdated(CONTEXT, "sub-admin", "map-11111111-1111-1111-1111-111111111111")
                .eventType());
        produced.add(producer.externalBindingDisabled(
                CONTEXT,
                "sub-admin",
                "map-11111111-1111-1111-1111-111111111111").eventType());
        produced.add(producer.authorizationDecision(
                CONTEXT,
                "sub-11111111-1111-1111-1111-111111111111",
                "ses-11111111-1111-1111-1111-111111111111",
                "idx-finance",
                IndexOperation.INDEX_SEARCH,
                decision()).eventType());
        produced.add(producer.indexLifecycle(
                CONTEXT,
                "sub-admin",
                "idx-finance",
                "CREATE",
                AuditOutcome.SUCCESS,
                "CREATED",
                "sha256:" + "b".repeat(64)).eventType());
        produced.add(producer.pipelineChange(
                CONTEXT,
                "sub-admin",
                "plain-text-default",
                1,
                "PIPELINE_CATALOG_ACTIVATE",
                AuditOutcome.SUCCESS,
                "ACTIVATED",
                "sha256:" + "a".repeat(64),
                Map.of()).eventType());
        produced.add(producer.documentMutation(
                CONTEXT,
                "sub-admin",
                "idx-finance",
                "PUT_DOCUMENTS_BULK",
                AuditOutcome.SUCCESS,
                "ADDED",
                Map.of("documentKey", "<redacted>")).eventType());
        produced.add(producer.searchRequest(
                CONTEXT,
                "sub-admin",
                "idx-finance",
                "SEARCH",
                AuditOutcome.SUCCESS,
                "SUCCESS",
                Map.of("query", "<redacted-query>")).eventType());
        produced.add(producer.deleteByQueryGovernance(
                CONTEXT,
                "sub-admin",
                "idx-finance",
                "DELETE_DOCUMENTS_BY_QUERY",
                AuditOutcome.SUCCESS,
                "DELETED",
                Map.of("query", "<redacted-query>", "deletedCount", "1")).eventType());
        produced.add(producer.securityAdministration(
                CONTEXT,
                "sub-admin",
                "key",
                "key-generated",
                "KEY_GENERATE",
                AuditOutcome.SUCCESS,
                "SUCCESS",
                Map.of("keyReferenceId", "key-generated")).eventType());
        produced.add(producer.operationalAction(
                CONTEXT,
                "sub-admin",
                "server",
                "server",
                "LIVENESS_READ",
                AuditOutcome.SUCCESS,
                "OK",
                Map.of("component", "PROCESS")).eventType());

        assertEquals(Set.copyOf(AuditEventType.activeTypes()), produced);
        assertTrue(producer.activeProducedTypes().contains(AuditEventType.SEARCH_REQUEST));
        assertEquals(AuditEventLifecycle.ACTIVE, AuditEventType.SEARCH_REQUEST.lifecycle());
        assertTrue(producer.activeProducedTypes().contains(AuditEventType.DELETE_BY_QUERY));
        assertEquals(AuditEventLifecycle.ACTIVE, AuditEventType.DELETE_BY_QUERY.lifecycle());
    }

    /**
     * Verifies redaction profiles never persist sensitive raw material.
     */
    @Test
    void redactionProfilesDoNotLeakSensitiveValues() {
        assertSensitiveValuesRedacted(new AuditRedactor(AuditRedactionProfile.STANDARD));
        assertSensitiveValuesRedacted(new AuditRedactor(AuditRedactionProfile.REGULATED));
        assertSensitiveValuesRedacted(new AuditRedactor(AuditRedactionProfile.DEVELOPMENT));
        assertEquals(
                "<redacted>",
                new AuditRedactor(AuditRedactionProfile.REGULATED).fingerprint("queryText", "alpha beta"));
    }

    /**
     * Verifies central field-name classification catches common Java and configuration variants.
     */
    @Test
    void redactorClassifiesSensitiveFieldNameVariants() {
        final AuditRedactor redactor = new AuditRedactor(AuditRedactionProfile.REGULATED);

        assertEquals("<redacted>", redactor.safe("queryText", "alpha beta"));
        assertEquals("<redacted>", redactor.safe("query_text", "alpha beta"));
        assertEquals("<redacted>", redactor.safe("query.text", "alpha beta"));
        assertEquals("<redacted>", redactor.safe("query-text", "alpha beta"));
        assertEquals("<redacted>", redactor.safe("documentText", "document body"));
        assertEquals("<redacted>", redactor.safe("document_text", "document body"));
        assertEquals("<redacted>", redactor.safe("document.text", "document body"));
        assertEquals("<redacted>", redactor.safe("rawQuery", "alpha beta"));
        assertEquals("<redacted>", redactor.safe("raw_query", "alpha beta"));
        assertEquals("<redacted>", redactor.safe("documentPayload", "document body"));
        assertEquals("<redacted>", redactor.safe("document_payload", "document body"));
        assertEquals("<redacted>", redactor.safe("apiKey", "key-material"));
        assertEquals("<redacted>", redactor.safe("api_key", "key-material"));
        assertEquals("<redacted>", redactor.safe("mfaCode", "123456"));
        assertEquals("<redacted>", redactor.safe("mfa_code", "123456"));
        assertEquals("<redacted>", redactor.safe("keyRef", "kms:/secret/path"));
        assertEquals("<redacted>", redactor.safe("key_ref", "kms:/secret/path"));
        assertEquals("<redacted>", redactor.safe("hmacTag", "abcdef"));
        assertEquals("<redacted>", redactor.safe("hmac_tag", "abcdef"));
        assertEquals("<redacted-path>", redactor.safe("filePath", "/var/lib/egothor/audit"));
        assertEquals("<redacted-path>", redactor.safe("file_path", "/var/lib/egothor/audit"));
        assertEquals("visible-value", redactor.safe("safeStatus", "visible-value"));
        assertThrows(AuditException.class, () -> redactor.fingerprint("safeStatus", "\uD800"));
    }

    /**
     * Verifies authorization decision events preserve safe ordered evaluator diagnostics.
     */
    @Test
    void authorizationDecisionEventIsRedacted() {
        final AuditEventData event = producer(AuditRedactionProfile.REGULATED).authorizationDecision(
                CONTEXT,
                "sub-11111111-1111-1111-1111-111111111111",
                "ses-11111111-1111-1111-1111-111111111111",
                "idx-finance",
                IndexOperation.INDEX_SEARCH,
                decision());

        assertEquals(AuditEventType.AUTHORIZATION_DECISION, event.eventType());
        assertEquals("session,state,bell-lapadula,decision-record", event.payload().get("policyEvaluators"));
        assertEquals("true", event.payload().get("levelFallback"));
        assertFalse(event.toString().contains("password"));
    }

    /**
     * Verifies authentication, identity, provider inventory, and key events contain only safe fields.
     */
    @Test
    void producerPayloadsAreRedacted() {
        final AuditEventProducer producer = producer(AuditRedactionProfile.REGULATED);

        assertFalse(producer.authenticationFailure(
                CONTEXT,
                "LOCAL_PASSWORD_MFA",
                "local",
                "local",
                "INVALID_CREDENTIAL").toString().contains("password-value"));
        assertEquals("<redacted>", producer.keyAvailabilityCheck(
                CONTEXT,
                "file:<redacted>",
                AuditOutcome.FAILURE,
                "SECRET_UNAVAILABLE").payload().get("keyReferenceId"));
        assertEquals("sha256:abcdef", producer.providerInventoryRecorded(
                CONTEXT,
                "oidc",
                "external",
                "sha256:abcdef",
                "ENABLED").payload().get("implementationFingerprint"));
        assertTrue(producer.externalBindingUpdated(
                CONTEXT,
                "sub-admin",
                "map-11111111-1111-1111-1111-111111111111").payload().containsKey("targetId"));
        assertEquals("sha256:" + "b".repeat(64), producer.indexLifecycle(
                CONTEXT,
                "sub-admin",
                "idx-finance",
                "CREATE",
                AuditOutcome.SUCCESS,
                "CREATED",
                "sha256:" + "b".repeat(64)).payload().get("configFingerprint"));
        assertEquals("sha256:" + "a".repeat(64), producer.pipelineChange(
                CONTEXT,
                "sub-admin",
                "plain-text-default",
                1,
                "PIPELINE_CATALOG_VALIDATE",
                AuditOutcome.SUCCESS,
                "VALIDATED",
                "sha256:" + "a".repeat(64),
                Map.of()).payload().get("descriptorFingerprint"));
    }

    /**
     * Verifies delete-by-query governance audit payloads are redacted at the producer boundary.
     */
    @Test
    void deleteByQueryGovernancePayloadIsSanitized() {
        final AuditEventData event = producer(AuditRedactionProfile.REGULATED).deleteByQueryGovernance(
                CONTEXT,
                "sub-admin",
                "idx-finance",
                "DELETE_DOCUMENTS_BY_QUERY",
                AuditOutcome.FAILURE,
                "QUERY_INVALID",
                Map.of(
                        "query", "alpha beta",
                        "rawQuery", "secret raw query",
                        "documentKey", "secret-document-key",
                        "filePath", "/var/lib/egothor/private.txt",
                        "metadataValue", "raw metadata",
                        "status", "CUSTOMER-123",
                        "reason", "PRIVATE.PATH",
                        "authorization", "DOC-KEY-123",
                        "auditWarnings", "SECRET.VALUE"));

        assertEquals(AuditEventType.DELETE_BY_QUERY, event.eventType());
        assertEquals("<redacted-query>", event.payload().get("query"));
        assertEquals("<redacted>", event.payload().get("status"));
        assertEquals("<redacted>", event.payload().get("reason"));
        assertEquals("<redacted>", event.payload().get("authorization"));
        assertEquals("<redacted>", event.payload().get("auditWarnings"));
        assertFalse(event.toString().contains("secret raw query"));
        assertFalse(event.toString().contains("secret-document-key"));
        assertFalse(event.toString().contains("/var/lib/egothor/private.txt"));
        assertFalse(event.toString().contains("raw metadata"));
        assertFalse(event.toString().contains("CUSTOMER-123"));
        assertFalse(event.toString().contains("PRIVATE.PATH"));
        assertFalse(event.toString().contains("DOC-KEY-123"));
        assertFalse(event.toString().contains("SECRET.VALUE"));
    }

    /**
     * Verifies delete-by-query governance audit payloads preserve explicit safe values.
     */
    @Test
    void deleteByQueryGovernancePayloadAllowsOnlyDocumentedSafeValues() {
        final AuditEventData event = producer(AuditRedactionProfile.REGULATED).deleteByQueryGovernance(
                CONTEXT,
                "sub-admin",
                "idx-finance",
                "DELETE_DOCUMENTS_BY_QUERY",
                AuditOutcome.SUCCESS,
                "DELETED",
                Map.of(
                        "operation", "DELETE_DOCUMENTS_BY_QUERY",
                        "query", "<redacted-query>",
                        "deletedCount", "12",
                        "status", "DELETED",
                        "reason", "UNAUTHORIZED",
                        "authorization", "DENY",
                        "auditWarnings", "POSTCOMMIT_AUDIT_FAILED"));

        assertEquals("DELETE_DOCUMENTS_BY_QUERY", event.payload().get("operation"));
        assertEquals("<redacted-query>", event.payload().get("query"));
        assertEquals("12", event.payload().get("deletedCount"));
        assertEquals("DELETED", event.payload().get("status"));
        assertEquals("UNAUTHORIZED", event.payload().get("reason"));
        assertEquals("DENY", event.payload().get("authorization"));
        assertEquals("POSTCOMMIT_AUDIT_FAILED", event.payload().get("auditWarnings"));
    }

    /**
     * Verifies security-administration audit payloads reject safe-token-shaped smuggling values.
     */
    @Test
    void securityAdministrationPayloadRejectsSafeTokenSmuggling() {
        final AuditEventData event = producer(AuditRedactionProfile.REGULATED).securityAdministration(
                CONTEXT,
                "sub-admin",
                "key",
                "key-imported",
                "CUSTOMER-123",
                AuditOutcome.FAILURE,
                "PRIVATE.PATH",
                Map.of(
                        "operation", "DOC-KEY-123",
                        "status", "CUSTOMER-123",
                        "reason", "PRIVATE.PATH",
                        "reasonCode", "DOC-KEY-123",
                        "diagnostic", "SECRET.VALUE",
                        "warning", "CUSTOMER-123",
                        "auditWarnings", "SECRET.VALUE",
                        "postcommitAudit", "PRIVATE.PATH",
                        "tokenCustody", "CALLER-SUPPLIED-BUT-RAW",
                        "tokenPurpose", "SEARCH.RESULT.RAW"));

        assertEquals("<redacted>", event.action());
        assertEquals("<redacted>", event.reasonCode());
        assertEquals("<redacted>", event.payload().get("operation"));
        assertEquals("<redacted>", event.payload().get("status"));
        assertEquals("<redacted>", event.payload().get("reason"));
        assertEquals("<redacted>", event.payload().get("reasonCode"));
        assertEquals("<redacted>", event.payload().get("diagnostic"));
        assertEquals("<redacted>", event.payload().get("warning"));
        assertEquals("<redacted>", event.payload().get("auditWarnings"));
        assertEquals("<redacted>", event.payload().get("postcommitAudit"));
        assertEquals("<redacted>", event.payload().get("tokenCustody"));
        assertEquals("<redacted>", event.payload().get("tokenPurpose"));
        assertFalse(event.toString().contains("CUSTOMER-123"));
        assertFalse(event.toString().contains("PRIVATE.PATH"));
        assertFalse(event.toString().contains("DOC-KEY-123"));
        assertFalse(event.toString().contains("SECRET.VALUE"));
    }

    /**
     * Verifies operational audit payloads reject safe-token-shaped smuggling values.
     */
    @Test
    void operationalPayloadRejectsSafeTokenSmuggling() {
        final AuditEventData event = producer(AuditRedactionProfile.REGULATED).operationalAction(
                CONTEXT,
                "sub-admin",
                "server",
                "server",
                "CUSTOMER-123",
                AuditOutcome.FAILURE,
                "PRIVATE.PATH",
                Map.of(
                        "action", "DOC-KEY-123",
                        "status", "CUSTOMER-123",
                        "reason", "PRIVATE.PATH",
                        "reasonCode", "DOC-KEY-123",
                        "component", "SECRET.VALUE",
                        "readiness", "CUSTOMER-123",
                        "warning", "CUSTOMER-123",
                        "auditWarnings", "SECRET.VALUE"));

        assertEquals("<redacted>", event.action());
        assertEquals("<redacted>", event.reasonCode());
        assertEquals("<redacted>", event.payload().get("action"));
        assertEquals("<redacted>", event.payload().get("status"));
        assertEquals("<redacted>", event.payload().get("reason"));
        assertEquals("<redacted>", event.payload().get("reasonCode"));
        assertEquals("<redacted>", event.payload().get("component"));
        assertEquals("<redacted>", event.payload().get("readiness"));
        assertEquals("<redacted>", event.payload().get("warning"));
        assertEquals("<redacted>", event.payload().get("auditWarnings"));
        assertFalse(event.toString().contains("CUSTOMER-123"));
        assertFalse(event.toString().contains("PRIVATE.PATH"));
        assertFalse(event.toString().contains("DOC-KEY-123"));
        assertFalse(event.toString().contains("SECRET.VALUE"));
    }

    /**
     * Verifies security-administration audit payloads preserve typed closed-set values.
     */
    @Test
    void securityAdministrationPayloadAllowsTypedClosedSetValues() {
        final AuditEventData event = producer(AuditRedactionProfile.REGULATED).securityAdministration(
                CONTEXT,
                "sub-admin",
                "key",
                "key-imported",
                "KEY_IMPORT",
                AuditOutcome.SUCCESS,
                "SUCCESS",
                Map.of(
                        "status", "SUCCESS",
                        "reason", "IMPORT_FILE_CONTROL_REJECTED",
                        "reasonCode", "PROVIDER_LIFECYCLE_REJECTED",
                        "diagnostic", "IMPORT_FILE_DELETE_FAILED",
                        "postcommitAudit", "POSTCOMMIT_AUDIT_FAILED",
                        "tokenCustody", "BACKEND_SUBSTITUTE_NOT_EXPOSED",
                        "tokenPurpose", "SEARCH_RESULT_MATERIALIZATION"));

        assertEquals("KEY_IMPORT", event.action());
        assertEquals("SUCCESS", event.reasonCode());
        assertEquals("SUCCESS", event.payload().get("status"));
        assertEquals("IMPORT_FILE_CONTROL_REJECTED", event.payload().get("reason"));
        assertEquals("PROVIDER_LIFECYCLE_REJECTED", event.payload().get("reasonCode"));
        assertEquals("IMPORT_FILE_DELETE_FAILED", event.payload().get("diagnostic"));
        assertEquals("POSTCOMMIT_AUDIT_FAILED", event.payload().get("postcommitAudit"));
        assertEquals("BACKEND_SUBSTITUTE_NOT_EXPOSED", event.payload().get("tokenCustody"));
        assertEquals("SEARCH_RESULT_MATERIALIZATION", event.payload().get("tokenPurpose"));
    }

    private static AuditEventProducer producer(final AuditRedactionProfile profile) {
        return new AuditEventProducer(profile, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static AuthorizationDecision decision() {
        return new AuthorizationDecision(
                AuthorizationOutcome.HIDE,
                AuthorizationReasonCode.EXISTENCE_HIDDEN,
                List.of("session", "state", "bell-lapadula", "decision-record"),
                null,
                "az-v1-o-hide-r-existence_hidden-op-index_search-lf-yes-req-req-test-0001");
    }

    private static void assertSensitiveValuesRedacted(final AuditRedactor redactor) {
        assertEquals("<redacted>", redactor.safe("apiToken", "secret-token-value"));
        assertEquals("<redacted>", redactor.safe("password", "correct horse battery staple"));
        assertEquals("<redacted>", redactor.safe("mfaCode", "123456"));
        assertEquals("<redacted>", redactor.safe("rawExternalEvidence", "raw-claims"));
        assertEquals("<redacted>", redactor.safe("hmacTag", "abcdef"));
        assertEquals("<redacted-path>", redactor.safe("filesystemPath", "/var/lib/egothor/audit"));
    }
}
