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

package org.egothor.documentstore.internal.kappa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.AuthoritySnapshot;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.DocumentServerTokenScope;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.IssuePolicy;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.Issued;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.TokenRejectionReason;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadiness.ReadinessReason;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadiness.ReadinessState;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadiness.TokenVerificationStatus;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadiness.VerificationMaterialSource;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadiness.VerificationMaterialSourceKind;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadiness.VerificationOperation;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerVerificationReadiness.WaitPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the package-internal K10c verification-material readiness substrate.
 */
final class KappaDocumentServerVerificationReadinessTest {

    private static final Instant NOW = Instant.parse("2026-06-28T10:15:30Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String ISSUER = "egothor-server";
    private static final String AUDIENCE = KappaDocumentServerToken.DOCUMENT_SERVER_AUDIENCE;
    private static final String KEY_ID = "document-token-signing-primary";
    private static final String POLICY = KappaSha256Fingerprint.digestUtf8("policy").toString();
    private static final String OTHER_POLICY = KappaSha256Fingerprint.digestUtf8("other-policy").toString();
    private static final String KEY_REALM = KappaSha256Fingerprint.digestUtf8("key-realm").toString();
    private static final String OTHER_REALM = KappaSha256Fingerprint.digestUtf8("other-realm").toString();
    private static final long AUTHORITY_GENERATION = 7L;
    private static final DocumentStoreDomainId DOMAIN = new DocumentStoreDomainId("kds-legal");
    private static final DocumentStoreDomainId OTHER_DOMAIN = new DocumentStoreDomainId("kds-other");

    @TempDir
    private Path temporaryDirectory;

    @Test
    void externallyMountedVerificationMaterialLoadsReadyWithoutPathOrKeyDisclosure() throws Exception {
        final KeyPair keyPair = keyPair();
        final String descriptorJson = descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED);
        final Path descriptor = temporaryDirectory.resolve("verification-material.json");
        Files.writeString(descriptor, descriptorJson, StandardCharsets.UTF_8);
        final KappaDocumentServerVerificationReadiness readiness = readiness(
                policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitDisabled()),
                VerificationMaterialSource.mountedFile(descriptor));

        final KappaDocumentServerVerificationReadiness.ReadinessReport report = readiness.probe();

        assertEquals(ReadinessState.READY, report.state());
        assertEquals(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, report.sourceKind());
        assertEquals(KEY_ID, report.keyId());
        assertEquals("EdDSA", report.algorithm());
        assertEquals(AUDIENCE, report.audience());
        assertFalse(report.toString().contains(descriptor.toString()));
        assertFalse(report.toString().contains(publicKeyMaterial(keyPair)));
        assertFalse(report.toString().contains("private"));
    }

    @Test
    void serverExportedVerificationMaterialLoadsReady() {
        final KeyPair keyPair = keyPair();
        final KappaDocumentServerVerificationReadiness readiness = readiness(
                policy(VerificationMaterialSourceKind.SERVER_EXPORTED, waitDisabled()),
                VerificationMaterialSource.fixed(descriptorJson(
                        keyPair,
                        VerificationMaterialSourceKind.SERVER_EXPORTED)));

        final KappaDocumentServerVerificationReadiness.ReadinessReport report = readiness.probe();

        assertEquals(ReadinessState.READY, report.state());
        assertEquals(VerificationMaterialSourceKind.SERVER_EXPORTED, report.sourceKind());
    }

    @Test
    void descriptorSourceClassificationMustMatchConfiguredSourceKind() {
        final KeyPair keyPair = keyPair();
        final String serverExportedDescriptor = descriptorJson(keyPair, VerificationMaterialSourceKind.SERVER_EXPORTED);
        final String externallyMountedDescriptor = descriptorJson(
                keyPair,
                VerificationMaterialSourceKind.EXTERNALLY_MOUNTED);
        final KappaDocumentServerVerificationReadiness externalConfigured = readiness(
                policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitDisabled()),
                VerificationMaterialSource.fixed(serverExportedDescriptor));
        final KappaDocumentServerVerificationReadiness serverConfigured = readiness(
                policy(VerificationMaterialSourceKind.SERVER_EXPORTED, waitDisabled()),
                VerificationMaterialSource.fixed(externallyMountedDescriptor));

        final KappaDocumentServerVerificationReadiness.ReadinessReport externalReport =
                externalConfigured.probe();
        final KappaDocumentServerVerificationReadiness.ReadinessReport serverReport = serverConfigured.probe();

        assertSourceMismatchFailedClosed(
                externalReport,
                VerificationMaterialSourceKind.EXTERNALLY_MOUNTED,
                serverExportedDescriptor,
                keyPair);
        assertSourceMismatchFailedClosed(
                serverReport,
                VerificationMaterialSourceKind.SERVER_EXPORTED,
                externallyMountedDescriptor,
                keyPair);
    }

    @Test
    void unsupportedEmptyOrMissingDescriptorSourceFailsClosed() {
        final KeyPair keyPair = keyPair();
        final List<String> descriptors = List.of(
                descriptorWithSource(keyPair, "UNKNOWN_SOURCE"),
                descriptorWithSource(keyPair, ""),
                descriptorWithoutSource(keyPair));
        for (final String descriptorJson : descriptors) {
            final KappaDocumentServerVerificationReadiness readiness = readiness(
                    policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitDisabled()),
                    VerificationMaterialSource.fixed(descriptorJson));

            final KappaDocumentServerVerificationReadiness.ReadinessReport report = readiness.probe();

            assertEquals(ReadinessState.FAILED_CLOSED, report.state());
            assertEquals(ReadinessReason.MATERIAL_MALFORMED, report.reason());
            assertEquals(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, report.sourceKind());
            assertNonDisclosingMaterialFailure(report, descriptorJson, keyPair);
        }
    }

    @Test
    void missingMaterialWaitsWithBoundedBackoffThenFailsClosed() {
        final KappaDocumentServerVerificationReadiness readiness = readiness(
                policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitPolicy(2)),
                VerificationMaterialSource.missing());

        final KappaDocumentServerVerificationReadiness.ReadinessReport waiting = readiness.probe();
        final KappaDocumentServerVerificationReadiness.ReadinessReport failed = readiness.probe();
        final KappaDocumentServerVerificationReadiness.TokenVerificationReport denied = readiness.verifyToken(
                "not-a-token",
                VerificationOperation.READ_CURRENT,
                DOMAIN,
                5,
                List.of("legal"),
                2);

        assertEquals(ReadinessState.WAITING_FOR_VERIFICATION_MATERIAL, waiting.state());
        assertEquals(ReadinessReason.MATERIAL_MISSING, waiting.reason());
        assertEquals(Duration.ofMillis(10L), waiting.nextRetryDelay());
        assertEquals(ReadinessState.FAILED_CLOSED, failed.state());
        assertEquals(ReadinessReason.WAIT_EXHAUSTED, failed.reason());
        assertEquals(TokenVerificationStatus.NOT_READY, denied.status());
        assertFalse(denied.accepted());
    }

    @Test
    void malformedUnsafeOrIncompatibleMaterialFailsClosed() {
        final KeyPair keyPair = keyPair();
        for (final String descriptorJson : List.of(
                descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED).replace(
                        "\"alg\":\"EdDSA\"",
                        "\"alg\":\"RS256\""),
                descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED).replace(
                        "\"purpose\":\"document-server-token-signing\"",
                        "\"purpose\":\"audit-chain\""),
                descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED).replace(
                        publicFingerprint(keyPair),
                        KappaSha256Fingerprint.digestUtf8("wrong").toString()),
                descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED).replace(
                        "\"status\":\"ACTIVE\"",
                        "\"status\":\"DISABLED\""),
                descriptorWithPrivateField(keyPair),
                descriptorWithDuplicateKid(keyPair),
                descriptorWithPublicMaterial(keyPair, base64Url(keyPair.getPrivate().getEncoded())),
                descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED).replace(
                        "\"policyFingerprint\":\"" + POLICY + "\"",
                        "\"policyFingerprint\":\"" + OTHER_POLICY + "\""))) {
            final KappaDocumentServerVerificationReadiness readiness = readiness(
                    policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitDisabled()),
                    VerificationMaterialSource.fixed(descriptorJson));

            final KappaDocumentServerVerificationReadiness.ReadinessReport report = readiness.probe();

            assertEquals(ReadinessState.FAILED_CLOSED, report.state());
            assertEquals(ReadinessReason.MATERIAL_MALFORMED, report.reason());
            assertFalse(report.toString().contains("privateKey"));
            assertFalse(report.toString().contains(base64Url(keyPair.getPrivate().getEncoded())));
        }
    }

    @Test
    void forbiddenDescriptorFieldsFailClosedWithoutDisclosure() {
        final KeyPair keyPair = keyPair();
        int index = 0;
        for (final String fieldName : List.of(
                "privateKey",
                "privateKeyPkcs8",
                "privateKeyMaterial",
                "seed",
                "secret",
                "token",
                "bearer",
                "cookie")) {
            final String fieldValue = "blocked-value-" + index;
            final String descriptorJson = descriptorWithForbiddenField(keyPair, fieldName, fieldValue);
            final KappaDocumentServerVerificationReadiness readiness = readiness(
                    policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitDisabled()),
                    VerificationMaterialSource.fixed(descriptorJson));

            final KappaDocumentServerVerificationReadiness.ReadinessReport report = readiness.probe();

            assertEquals(ReadinessState.FAILED_CLOSED, report.state());
            assertEquals(ReadinessReason.MATERIAL_MALFORMED, report.reason());
            assertFalse(report.toString().contains(fieldName));
            assertFalse(report.toString().contains(fieldValue));
            assertNonDisclosingMaterialFailure(report, descriptorJson, keyPair);
            index++;
        }
    }

    @Test
    void tokenVerificationAcceptsMatchingTokenAndEnforcesOperationPermission() {
        final KeyPair keyPair = keyPair();
        final KappaDocumentServerVerificationReadiness readiness = ready(keyPair);
        final Issued issued = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                ISSUER,
                AUDIENCE);

        final KappaDocumentServerVerificationReadiness.TokenVerificationReport accepted = verify(
                readiness,
                issued.tokenValue(),
                VerificationOperation.READ_CURRENT,
                DOMAIN);
        final KappaDocumentServerVerificationReadiness.TokenVerificationReport denied = verify(
                readiness,
                issued.tokenValue(),
                VerificationOperation.STORE,
                DOMAIN);

        assertTrue(accepted.accepted());
        assertEquals(TokenVerificationStatus.ACCEPTED, accepted.status());
        assertEquals("jti-001", accepted.auditSummary().tokenId());
        assertEquals(TokenVerificationStatus.REJECTED, denied.status());
        assertEquals(TokenRejectionReason.INSUFFICIENT_PERMISSION, denied.tokenRejectionReason());
        assertFalse(accepted.toString().contains(issued.tokenValue()));
        assertFalse(denied.toString().contains(issued.tokenValue()));
    }

    @Test
    void tokenVerificationRejectsWrongKeySignatureIssuerAudienceAndTimeWindow() {
        final KeyPair keyPair = keyPair();
        final KappaDocumentServerVerificationReadiness readiness = ready(keyPair);
        final Issued issued = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                ISSUER,
                AUDIENCE);
        final KappaDocumentServerVerificationReadiness wrongKeyReadiness = ready(keyPair());
        final Issued wrongIssuer = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                "other-issuer",
                AUDIENCE);
        final Issued wrongAudience = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                ISSUER,
                "other-audience");
        final Issued expired = issue(
                keyPair,
                Clock.fixed(NOW.minus(Duration.ofMinutes(10L)), ZoneOffset.UTC),
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                ISSUER,
                AUDIENCE);
        final Issued future = issue(
                keyPair,
                Clock.fixed(NOW.plus(Duration.ofMinutes(2L)), ZoneOffset.UTC),
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                ISSUER,
                AUDIENCE);

        assertRejected(wrongKeyReadiness, issued.tokenValue(), TokenRejectionReason.INVALID_SIGNATURE);
        assertRejected(readiness, wrongIssuer.tokenValue(), TokenRejectionReason.WRONG_ISSUER);
        assertRejected(readiness, wrongAudience.tokenValue(), TokenRejectionReason.WRONG_AUDIENCE);
        assertRejected(readiness, expired.tokenValue(), TokenRejectionReason.EXPIRED);
        assertRejected(readiness, future.tokenValue(), TokenRejectionReason.NOT_YET_VALID);
        assertRejected(readiness, replaceHeader(
                issued.tokenValue(),
                "{\"alg\":\"none\",\"kid\":\"" + KEY_ID + "\",\"typ\":\"JWT\"}"),
                TokenRejectionReason.MALFORMED_TOKEN);
    }

    @Test
    void tokenVerificationRejectsWrongDomainPolicyGenerationAndKeyRealm() {
        final KeyPair keyPair = keyPair();
        final KappaDocumentServerVerificationReadiness readiness = ready(keyPair);
        final Issued wrongPolicy = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                OTHER_POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                ISSUER,
                AUDIENCE);
        final Issued wrongGeneration = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION + 1L,
                KEY_REALM,
                ISSUER,
                AUDIENCE);
        final Issued wrongKeyRealm = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                OTHER_REALM,
                ISSUER,
                AUDIENCE);
        final Issued valid = issue(
                keyPair,
                CLOCK,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                ISSUER,
                AUDIENCE);

        assertRejected(readiness, valid.tokenValue(), OTHER_DOMAIN, TokenRejectionReason.WRONG_DOMAIN_SCOPE);
        assertRejected(readiness, wrongPolicy.tokenValue(), TokenRejectionReason.POLICY_FINGERPRINT_MISMATCH);
        assertRejected(readiness, wrongGeneration.tokenValue(), TokenRejectionReason.AUTHORITY_GENERATION_MISMATCH);
        assertRejected(readiness, wrongKeyRealm.tokenValue(), TokenRejectionReason.KEY_REALM_MISMATCH);
    }

    @Test
    void stoppedOrUnconfiguredReadinessRejectsVerificationWithoutRawTokenDisclosure() {
        final String tokenValue = "raw-token-value";
        final KappaDocumentServerVerificationReadiness unconfigured = readiness(
                policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitDisabled()),
                VerificationMaterialSource.unconfigured());
        final KappaDocumentServerVerificationReadiness ready = ready(keyPair());

        final KappaDocumentServerVerificationReadiness.ReadinessReport failed = unconfigured.probe();
        ready.stop();
        final KappaDocumentServerVerificationReadiness.TokenVerificationReport stopped = verify(
                ready,
                tokenValue,
                VerificationOperation.READ_CURRENT,
                DOMAIN);

        assertEquals(ReadinessState.FAILED_CLOSED, failed.state());
        assertEquals(ReadinessReason.UNCONFIGURED, failed.reason());
        assertEquals(TokenVerificationStatus.NOT_READY, stopped.status());
        assertFalse(stopped.toString().contains(tokenValue));
    }

    private static KappaDocumentServerVerificationReadiness ready(final KeyPair keyPair) {
        final KappaDocumentServerVerificationReadiness readiness = readiness(
                policy(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED, waitDisabled()),
                VerificationMaterialSource.fixed(descriptorJson(
                        keyPair,
                        VerificationMaterialSourceKind.EXTERNALLY_MOUNTED)));
        assertEquals(ReadinessState.READY, readiness.probe().state());
        return readiness;
    }

    private static KappaDocumentServerVerificationReadiness readiness(
            final KappaDocumentServerVerificationReadiness.VerificationReadinessPolicy policy,
            final VerificationMaterialSource source) {
        return new KappaDocumentServerVerificationReadiness(policy, source, CLOCK);
    }

    private static KappaDocumentServerVerificationReadiness.VerificationReadinessPolicy policy(
            final VerificationMaterialSourceKind sourceKind,
            final WaitPolicy waitPolicy) {
        return new KappaDocumentServerVerificationReadiness.VerificationReadinessPolicy(
                sourceKind,
                ISSUER,
                AUDIENCE,
                Duration.ZERO,
                waitPolicy,
                true,
                POLICY,
                true,
                AUTHORITY_GENERATION,
                true,
                KEY_REALM);
    }

    private static WaitPolicy waitPolicy(final int attempts) {
        return new WaitPolicy(true, attempts, Duration.ofMillis(10L), Duration.ofMillis(40L));
    }

    private static WaitPolicy waitDisabled() {
        return WaitPolicy.disabled();
    }

    private static KappaDocumentServerVerificationReadiness.TokenVerificationReport verify(
            final KappaDocumentServerVerificationReadiness readiness,
            final String tokenValue,
            final VerificationOperation operation,
            final DocumentStoreDomainId domainId) {
        return readiness.verifyToken(tokenValue, operation, domainId, 5, List.of("legal"), 2);
    }

    private static void assertRejected(
            final KappaDocumentServerVerificationReadiness readiness,
            final String tokenValue,
            final TokenRejectionReason reason) {
        assertRejected(readiness, tokenValue, DOMAIN, reason);
    }

    private static void assertRejected(
            final KappaDocumentServerVerificationReadiness readiness,
            final String tokenValue,
            final DocumentStoreDomainId domain,
            final TokenRejectionReason reason) {
        final KappaDocumentServerVerificationReadiness.TokenVerificationReport report = verify(
                readiness,
                tokenValue,
                VerificationOperation.READ_CURRENT,
                domain);
        assertEquals(TokenVerificationStatus.REJECTED, report.status());
        assertEquals(reason, report.tokenRejectionReason());
        assertFalse(report.toString().contains(tokenValue));
    }

    private static void assertSourceMismatchFailedClosed(
            final KappaDocumentServerVerificationReadiness.ReadinessReport report,
            final VerificationMaterialSourceKind configuredSourceKind,
            final String descriptorJson,
            final KeyPair keyPair) {
        assertEquals(ReadinessState.FAILED_CLOSED, report.state());
        assertEquals(ReadinessReason.MATERIAL_MALFORMED, report.reason());
        assertEquals(configuredSourceKind, report.sourceKind());
        assertNonDisclosingMaterialFailure(report, descriptorJson, keyPair);
    }

    private static void assertNonDisclosingMaterialFailure(
            final KappaDocumentServerVerificationReadiness.ReadinessReport report,
            final String descriptorJson,
            final KeyPair keyPair) {
        final String text = report.toString();
        assertFalse(text.contains(descriptorJson));
        assertFalse(text.contains(publicKeyMaterial(keyPair)));
        assertFalse(text.contains(base64Url(keyPair.getPrivate().getEncoded())));
        assertFalse(text.contains("private"));
        assertFalse(text.contains("secret"));
        assertFalse(text.contains("Bearer"));
        assertFalse(text.contains("Cookie"));
        assertFalse(text.contains("verification-material.json"));
    }

    private static Issued issue(
            final KeyPair keyPair,
            final Clock clock,
            final Set<KappaDocumentPermission> permissions,
            final String policyFingerprint,
            final long authorityGeneration,
            final String keyRealm,
            final String issuer,
            final String audience) {
        return KappaDocumentServerToken.issue(
                new IssuePolicy(issuer, audience, KEY_ID, Duration.ofMinutes(5L), Duration.ofMinutes(15L)),
                authority(permissions, policyFingerprint, authorityGeneration, keyRealm),
                DocumentServerTokenScope.singleDomain(DOMAIN, permissions),
                "jti-001",
                clock,
                keyPair.getPrivate());
    }

    private static AuthoritySnapshot authority(
            final Set<KappaDocumentPermission> permissions,
            final String policyFingerprint,
            final long authorityGeneration,
            final String keyRealm) {
        final EnumSet<KappaDocumentPermission> authorityPermissions = EnumSet.copyOf(permissions);
        authorityPermissions.add(KappaDocumentPermission.DOCUMENT_TOKEN_ISSUE);
        return new AuthoritySnapshot(
                "sub-alice",
                "sec-domain",
                Set.copyOf(authorityPermissions),
                "SECRET",
                5,
                List.of("legal"),
                "TRUSTED",
                2,
                "API_KEY",
                "HIGH",
                "STANDARD_DOCUMENT_STORE",
                "v1",
                policyFingerprint,
                authorityGeneration,
                keyRealm,
                "redacted",
                "sid-001",
                "authctx-001");
    }

    private static String descriptorJson(
            final KeyPair keyPair,
            final VerificationMaterialSourceKind sourceKind) {
        return descriptorWithPublicMaterial(keyPair, publicKeyMaterial(keyPair))
                .replace("\"source\":\"EXTERNALLY_MOUNTED\"", "\"source\":\"" + sourceKind.name() + "\"");
    }

    private static String descriptorWithPrivateField(final KeyPair keyPair) {
        final String json = descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED);
        return json.substring(0, json.length() - 1) + ",\"privateKey\":\"forbidden\"}";
    }

    private static String descriptorWithForbiddenField(
            final KeyPair keyPair,
            final String fieldName,
            final String fieldValue) {
        final String json = descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED);
        return json.substring(0, json.length() - 1) + ",\"" + fieldName + "\":\"" + fieldValue + "\"}";
    }

    private static String descriptorWithDuplicateKid(final KeyPair keyPair) {
        return descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED)
                .replace("\"kid\":\"" + KEY_ID + "\"", "\"kid\":\"" + KEY_ID + "\",\"kid\":\"other\"");
    }

    private static String descriptorWithSource(final KeyPair keyPair, final String source) {
        return descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED)
                .replace("\"source\":\"EXTERNALLY_MOUNTED\"", "\"source\":\"" + source + "\"");
    }

    private static String descriptorWithoutSource(final KeyPair keyPair) {
        return descriptorJson(keyPair, VerificationMaterialSourceKind.EXTERNALLY_MOUNTED)
                .replace("\"source\":\"EXTERNALLY_MOUNTED\",", "");
    }

    private static String descriptorWithPublicMaterial(final KeyPair keyPair, final String publicMaterial) {
        return "{"
                + "\"kid\":\"" + KEY_ID + "\","
                + "\"alg\":\"EdDSA\","
                + "\"purpose\":\"document-server-token-signing\","
                + "\"iss\":\"" + ISSUER + "\","
                + "\"aud\":\"" + AUDIENCE + "\","
                + "\"publicKeyX509\":\"" + publicMaterial + "\","
                + "\"publicKeyFingerprint\":\"" + publicFingerprint(keyPair) + "\","
                + "\"providerId\":\"zeroecho\","
                + "\"providerFingerprint\":\"" + publicFingerprint(keyPair) + "\","
                + "\"source\":\"EXTERNALLY_MOUNTED\","
                + "\"status\":\"ACTIVE\","
                + "\"claimBoundary\":\"egothor-document-server authorization token signing\","
                + "\"policyFingerprint\":\"" + POLICY + "\","
                + "\"authorityGeneration\":" + AUTHORITY_GENERATION + ','
                + "\"keyRealmFingerprint\":\"" + KEY_REALM + "\""
                + '}';
    }

    private static String publicKeyMaterial(final KeyPair keyPair) {
        return base64Url(keyPair.getPublic().getEncoded());
    }

    private static String publicFingerprint(final KeyPair keyPair) {
        return KappaSha256Fingerprint.digest(keyPair.getPublic().getEncoded()).toString();
    }

    private static KeyPair keyPair() {
        try {
            final KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
            return generator.generateKeyPair();
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Ed25519 is required by the Java platform.", exception);
        }
    }

    private static String replaceHeader(final String token, final String headerJson) {
        final TokenParts parts = parts(token);
        return base64Url(headerJson.getBytes(StandardCharsets.UTF_8)) + '.' + parts.payload() + '.' + parts.signature();
    }

    private static String base64Url(final byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static TokenParts parts(final String token) {
        final int firstDot = token.indexOf('.');
        final int secondDot = token.indexOf('.', firstDot + 1);
        return new TokenParts(
                token.substring(0, firstDot),
                token.substring(firstDot + 1, secondDot),
                token.substring(secondDot + 1));
    }

    private record TokenParts(String header, String payload, String signature) {

    }
}
