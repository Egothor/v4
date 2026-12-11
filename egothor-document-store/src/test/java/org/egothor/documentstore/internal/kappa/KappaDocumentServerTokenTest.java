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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.AuthoritySnapshot;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.DocumentServerTokenKeySet;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.DocumentServerTokenScope;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.IssuePolicy;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.Issued;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.TokenRejectionReason;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.ValidationPolicy;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.ValidationRequest;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.ValidationResult;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the package-internal K10 document-server JWT/JWS token model.
 */
final class KappaDocumentServerTokenTest {

    private static final Instant NOW = Instant.parse("2026-06-28T10:15:30Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String ISSUER = "egothor-server";
    private static final String AUDIENCE = KappaDocumentServerToken.DOCUMENT_SERVER_AUDIENCE;
    private static final String KEY_ID = "dstk-2026-06";
    private static final String POLICY = KappaSha256Fingerprint.digestUtf8("policy").toString();
    private static final String OTHER_POLICY = KappaSha256Fingerprint.digestUtf8("other-policy").toString();
    private static final String KEY_REALM = KappaSha256Fingerprint.digestUtf8("key-realm").toString();
    private static final DocumentStoreDomainId DOMAIN = new DocumentStoreDomainId("kds-legal");
    private static final DocumentStoreDomainId OTHER_DOMAIN = new DocumentStoreDomainId("kds-other");

    @Test
    void validSingleDomainTokenIsAcceptedAndSafeToAudit() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));

        final ValidationResult result = validate(
                fixture,
                issued.tokenValue(),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT));

        assertTrue(result.accepted());
        assertEquals("jti-001", result.claims().tokenId());
        assertEquals(1, result.claims().domainIds().size());
        assertEquals("jti-001", result.auditSummary().tokenId());
        assertNotNull(result.auditSummary().tokenFingerprint());
        assertFalse(result.toString().contains(issued.tokenValue()));
        assertFalse(issued.toString().contains(issued.tokenValue()));
        assertFalse(result.toString().contains("private"));
    }

    @Test
    void validMultiDomainTokenIsAcceptedForIncludedDomain() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, new DocumentServerTokenScope(
                List.of(OTHER_DOMAIN.value(), DOMAIN.value()),
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));

        final ValidationResult result = validate(
                fixture,
                issued.tokenValue(),
                request(OTHER_DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT));

        assertTrue(result.accepted());
        assertEquals(List.of(DOMAIN.value(), OTHER_DOMAIN.value()), result.claims().domainIds());
    }

    @Test
    void expiredTokenIsRejectedByTimeWindowWithoutIntrospection() {
        final TokenFixture fixture = fixture(Duration.ofMinutes(10L), Duration.ofHours(1L));
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));
        final Clock afterExpiry = Clock.fixed(NOW.plus(Duration.ofMinutes(11L)), ZoneOffset.UTC);

        final ValidationResult result = KappaDocumentServerToken.validate(
                issued.tokenValue(),
                validationPolicy(fixture),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                afterExpiry);

        assertRejected(result, TokenRejectionReason.EXPIRED);
    }

    @Test
    void tokenThatIsNotYetValidIsRejected() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));
        final Clock beforeValidity = Clock.fixed(NOW.minus(Duration.ofMinutes(2L)), ZoneOffset.UTC);

        final ValidationResult result = KappaDocumentServerToken.validate(
                issued.tokenValue(),
                validationPolicy(fixture),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                beforeValidity);

        assertRejected(result, TokenRejectionReason.NOT_YET_VALID);
    }

    @Test
    void wrongAudienceAndIssuerFailClosed() {
        final TokenFixture fixture = fixture();
        final Issued wrongAudience = KappaDocumentServerToken.issue(
                new IssuePolicy(ISSUER, "other-audience", KEY_ID, Duration.ofMinutes(5L), Duration.ofMinutes(10L)),
                authority(),
                DocumentServerTokenScope.singleDomain(DOMAIN, Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)),
                "jti-001",
                CLOCK,
                fixture.keyPair().getPrivate());
        final Issued wrongIssuer = KappaDocumentServerToken.issue(
                new IssuePolicy("other-issuer", AUDIENCE, KEY_ID, Duration.ofMinutes(5L), Duration.ofMinutes(10L)),
                authority(),
                DocumentServerTokenScope.singleDomain(DOMAIN, Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)),
                "jti-001",
                CLOCK,
                fixture.keyPair().getPrivate());

        assertRejected(validate(fixture, wrongAudience.tokenValue(), request(
                DOMAIN,
                KappaDocumentPermission.DOCUMENT_READ_CURRENT)), TokenRejectionReason.WRONG_AUDIENCE);
        assertRejected(validate(fixture, wrongIssuer.tokenValue(), request(
                DOMAIN,
                KappaDocumentPermission.DOCUMENT_READ_CURRENT)), TokenRejectionReason.WRONG_ISSUER);
    }

    @Test
    void unknownKeyAndUnsupportedAlgorithmFailClosed() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));
        final ValidationPolicy unknownKeyPolicy = new ValidationPolicy(
                ISSUER,
                AUDIENCE,
                new DocumentServerTokenKeySet(Map.of("other-key", fixture.keyPair().getPublic())),
                Duration.ZERO,
                true,
                POLICY,
                true,
                7L,
                true,
                KEY_REALM);

        assertRejected(KappaDocumentServerToken.validate(
                issued.tokenValue(),
                unknownKeyPolicy,
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.UNKNOWN_KEY_ID);
        assertRejected(KappaDocumentServerToken.validate(
                replaceHeader(issued.tokenValue(), "{\"alg\":\"none\",\"kid\":\"" + KEY_ID + "\",\"typ\":\"JWT\"}"),
                validationPolicy(fixture),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.MALFORMED_TOKEN);
        assertRejected(KappaDocumentServerToken.validate(
                replaceHeader(issued.tokenValue(), "{\"alg\":\"RS256\",\"kid\":\"" + KEY_ID + "\",\"typ\":\"JWT\"}"),
                validationPolicy(fixture),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.UNSUPPORTED_ALGORITHM);
    }

    @Test
    void missingAndMalformedClaimsFailClosed() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));

        assertRejected(KappaDocumentServerToken.validate(
                replacePayload(issued.tokenValue(), "{\"iss\":\"" + ISSUER + "\"}"),
                validationPolicy(fixture),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.MALFORMED_TOKEN);
        assertRejected(KappaDocumentServerToken.validate(
                resignPayload(fixture, "{\"iss\":\"" + ISSUER + "\",\"aud\":7}"),
                validationPolicy(fixture),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.MALFORMED_TOKEN);
    }

    @Test
    void malformedNumericDatesFailClosedWithoutUncheckedExceptions() {
        final TokenFixture fixture = fixture();
        final String payload = payloadJson(issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT))).tokenValue());

        for (final String claim : List.of("iat", "nbf", "exp")) {
            assertMalformedToken(fixture, resignPayload(fixture, replaceJsonMember(
                    payload,
                    claim,
                    "31556889864403200")));
            assertMalformedToken(fixture, resignPayload(fixture, replaceJsonMember(payload, claim, "-1")));
        }
        assertMalformedToken(fixture, resignPayload(fixture, replaceJsonMember(
                payload,
                "iat",
                "999999999999999999999999999999")));
        assertMalformedToken(fixture, resignPayload(fixture, replaceJsonMember(payload, "iat", "123.5")));
    }

    @Test
    void duplicateProtectedHeaderMembersFailClosed() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));

        for (final String duplicateName : List.of("alg", "kid", "typ")) {
            assertMalformedToken(fixture, replaceHeader(
                    issued.tokenValue(),
                    duplicateHeaderJson(duplicateName)));
        }
    }

    @Test
    void duplicatePayloadClaimsFailClosed() {
        final TokenFixture fixture = fixture();
        final String payload = payloadJson(issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT))).tokenValue());

        for (final String duplicateName : List.of(
                "iss",
                "aud",
                "sub",
                "iat",
                "nbf",
                "exp",
                "jti",
                "dsd",
                "dsp",
                "clr",
                "clrr",
                "cmp",
                "itg",
                "itgr",
                "pfp",
                "agen")) {
            assertMalformedToken(fixture, resignPayload(fixture, appendDuplicateMember(
                    payload,
                    duplicateName,
                    duplicateJsonValue(duplicateName))));
        }
    }

    @Test
    void strictBase64UrlSegmentsFailClosed() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));
        final TokenParts parts = parts(issued.tokenValue());

        assertMalformedToken(fixture, parts.header() + '=' + '.' + parts.payload() + '.' + parts.signature());
        assertMalformedToken(fixture, replaceHeaderPart(issued.tokenValue(), "*" + parts.header().substring(1)));
        assertMalformedToken(fixture, "A." + parts.payload() + '.' + parts.signature());
    }

    @Test
    void malformedUtf8InHeaderAndPayloadFailClosed() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));
        final TokenParts parts = parts(issued.tokenValue());
        final String malformedUtf8 = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[] {
                (byte) 0xC3,
                (byte) 0x28
        });

        assertMalformedToken(fixture, malformedUtf8 + '.' + parts.payload() + '.' + parts.signature());
        assertMalformedToken(fixture, parts.header() + '.' + malformedUtf8 + '.' + parts.signature());
    }

    @Test
    void policyFingerprintAuthorityGenerationAndKeyRealmMismatchFailClosedWhenRequired() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));

        assertRejected(KappaDocumentServerToken.validate(
                issued.tokenValue(),
                new ValidationPolicy(ISSUER, AUDIENCE, keySet(fixture), Duration.ZERO, true, OTHER_POLICY,
                        true, 7L, true, KEY_REALM),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.POLICY_FINGERPRINT_MISMATCH);
        assertRejected(KappaDocumentServerToken.validate(
                issued.tokenValue(),
                new ValidationPolicy(ISSUER, AUDIENCE, keySet(fixture), Duration.ZERO, true, POLICY,
                        true, 8L, true, KEY_REALM),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.AUTHORITY_GENERATION_MISMATCH);
        assertRejected(KappaDocumentServerToken.validate(
                issued.tokenValue(),
                new ValidationPolicy(ISSUER, AUDIENCE, keySet(fixture), Duration.ZERO, true, POLICY,
                        true, 7L, true, OTHER_POLICY),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK), TokenRejectionReason.KEY_REALM_MISMATCH);
    }

    @Test
    void permissionClearanceCompartmentIntegrityAndDomainScopeAreEnforced() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));

        assertRejected(validate(fixture, issued.tokenValue(), request(
                DOMAIN,
                KappaDocumentPermission.DOCUMENT_PURGE)), TokenRejectionReason.INSUFFICIENT_PERMISSION);
        assertRejected(validate(fixture, issued.tokenValue(), new ValidationRequest(
                DOMAIN,
                KappaDocumentPermission.DOCUMENT_READ_CURRENT,
                6,
                List.of("legal"),
                2)), TokenRejectionReason.INSUFFICIENT_CLEARANCE);
        assertRejected(validate(fixture, issued.tokenValue(), new ValidationRequest(
                DOMAIN,
                KappaDocumentPermission.DOCUMENT_READ_CURRENT,
                5,
                List.of("missing"),
                2)), TokenRejectionReason.MISSING_COMPARTMENT);
        assertRejected(validate(fixture, issued.tokenValue(), new ValidationRequest(
                DOMAIN,
                KappaDocumentPermission.DOCUMENT_READ_CURRENT,
                5,
                List.of("legal"),
                3)), TokenRejectionReason.INSUFFICIENT_INTEGRITY);
        assertRejected(validate(fixture, issued.tokenValue(), request(
                OTHER_DOMAIN,
                KappaDocumentPermission.DOCUMENT_READ_CURRENT)), TokenRejectionReason.WRONG_DOMAIN_SCOPE);
    }

    @Test
    void signatureTamperingFailsClosedAndDiagnosticsDoNotContainRawToken() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));
        final TokenParts parts = parts(issued.tokenValue());
        final String signature = parts.signature();
        final char replacement = signature.charAt(0) == 'A' ? 'B' : 'A';
        final String tampered = parts.header() + '.' + parts.payload() + '.'
                + replacement + signature.substring(1);

        final ValidationResult result = validate(
                fixture,
                tampered,
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT));

        assertRejected(result, TokenRejectionReason.INVALID_SIGNATURE);
        assertFalse(result.toString().contains(tampered));
        assertFalse(result.toString().contains(issued.tokenValue()));
    }

    @Test
    void issuerBuildsRequiredClaimsAndBoundsTtl() {
        final TokenFixture fixture = fixture();
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));

        assertEquals(ISSUER, issued.claims().issuer());
        assertEquals(AUDIENCE, issued.claims().audience());
        assertEquals("sub-alice", issued.claims().subjectId());
        assertEquals(NOW, issued.claims().issuedAt());
        assertEquals(NOW, issued.claims().notBefore());
        assertEquals(NOW.plus(Duration.ofMinutes(5L)), issued.claims().expiresAt());
        assertEquals("HIGH_ASSURANCE_DOMAIN_STORE", issued.claims().authorityProfileId());
        assertEquals(POLICY, issued.claims().policyFingerprint());
        assertEquals(7L, issued.claims().authorityGeneration());
        assertEquals(KEY_REALM, issued.claims().keyRealmFingerprint());
        assertThrows(IllegalArgumentException.class, () -> fixture(Duration.ofMinutes(15L), Duration.ofMinutes(10L)));
    }

    @Test
    void issuerRequiresTokenIssuePermission() {
        final TokenFixture fixture = fixture();
        final AuthoritySnapshot deniedAuthority = new AuthoritySnapshot(
                "sub-alice",
                "sec-domain",
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                "SECRET",
                5,
                List.of("legal"),
                "TRUSTED",
                2,
                "API_KEY",
                "HIGH",
                "HIGH_ASSURANCE_DOMAIN_STORE",
                "v1",
                POLICY,
                7L,
                KEY_REALM,
                "redacted",
                "sid-001",
                "authctx-001");

        assertThrows(IllegalArgumentException.class, () -> KappaDocumentServerToken.issue(
                fixture.issuePolicy(),
                deniedAuthority,
                DocumentServerTokenScope.singleDomain(DOMAIN, Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)),
                "jti-001",
                CLOCK,
                fixture.keyPair().getPrivate()));
    }

    @Test
    void dedicatedSigningPurposeIsExplicitAndNoSharedSecretDefaultIsModeled() {
        assertEquals("document-server-token-signing", KappaDocumentServerToken.SIGNING_KEY_PURPOSE);
    }

    private static ValidationRequest request(
            final DocumentStoreDomainId domainId,
            final KappaDocumentPermission permission) {
        return new ValidationRequest(domainId, permission, 5, List.of("legal"), 2);
    }

    private static Issued issue(final TokenFixture fixture, final DocumentServerTokenScope scope) {
        return KappaDocumentServerToken.issue(
                fixture.issuePolicy(),
                authority(),
                scope,
                "jti-001",
                CLOCK,
                fixture.keyPair().getPrivate());
    }

    private static ValidationResult validate(
            final TokenFixture fixture,
            final String tokenValue,
            final ValidationRequest request) {
        return KappaDocumentServerToken.validate(tokenValue, validationPolicy(fixture), request, CLOCK);
    }

    private static ValidationPolicy validationPolicy(final TokenFixture fixture) {
        return new ValidationPolicy(
                ISSUER,
                AUDIENCE,
                keySet(fixture),
                Duration.ZERO,
                true,
                POLICY,
                true,
                7L,
                true,
                KEY_REALM);
    }

    private static DocumentServerTokenKeySet keySet(final TokenFixture fixture) {
        return new DocumentServerTokenKeySet(Map.of(KEY_ID, fixture.keyPair().getPublic()));
    }

    private static AuthoritySnapshot authority() {
        return new AuthoritySnapshot(
                "sub-alice",
                "sec-domain",
                Set.of(KappaDocumentPermission.DOCUMENT_TOKEN_ISSUE, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                "SECRET",
                5,
                List.of("legal"),
                "TRUSTED",
                2,
                "API_KEY",
                "HIGH",
                "HIGH_ASSURANCE_DOMAIN_STORE",
                "v1",
                POLICY,
                7L,
                KEY_REALM,
                "redacted",
                "sid-001",
                "authctx-001");
    }

    private static TokenFixture fixture() {
        return fixture(Duration.ofMinutes(5L), Duration.ofMinutes(10L));
    }

    private static TokenFixture fixture(final Duration ttl, final Duration maximumTtl) {
        return new TokenFixture(
                keyPair(),
                new IssuePolicy(ISSUER, AUDIENCE, KEY_ID, ttl, maximumTtl));
    }

    private static KeyPair keyPair() {
        try {
            final KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
            return generator.generateKeyPair();
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Ed25519 is required by the Java platform.", exception);
        }
    }

    private static void assertRejected(final ValidationResult result, final TokenRejectionReason reason) {
        assertFalse(result.accepted());
        assertEquals(reason, result.rejectionReason());
        assertFalse(result.toString().contains("ey"));
    }

    private static void assertMalformedToken(final TokenFixture fixture, final String tokenValue) {
        final ValidationResult result = KappaDocumentServerToken.validate(
                tokenValue,
                validationPolicy(fixture),
                request(DOMAIN, KappaDocumentPermission.DOCUMENT_READ_CURRENT),
                CLOCK);

        assertRejected(result, TokenRejectionReason.MALFORMED_TOKEN);
        assertFalse(result.toString().contains(tokenValue));
    }

    private static String replaceHeader(final String token, final String headerJson) {
        final TokenParts parts = parts(token);
        return base64Url(headerJson) + '.' + parts.payload() + '.' + parts.signature();
    }

    private static String replaceHeaderPart(final String token, final String headerPart) {
        final TokenParts parts = parts(token);
        return headerPart + '.' + parts.payload() + '.' + parts.signature();
    }

    private static String replacePayload(final String token, final String payloadJson) {
        final TokenParts parts = parts(token);
        return parts.header() + '.' + base64Url(payloadJson) + '.' + parts.signature();
    }

    private static String resignPayload(final TokenFixture fixture, final String payloadJson) {
        final Issued issued = issue(fixture, DocumentServerTokenScope.singleDomain(
                DOMAIN,
                Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)));
        final TokenParts parts = parts(issued.tokenValue());
        final String signingInput = parts.header() + '.' + base64Url(payloadJson);
        final byte[] signature = sign(signingInput, fixture.keyPair().getPrivate());
        return signingInput + '.' + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
    }

    private static String base64Url(final String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String payloadJson(final String token) {
        return new String(Base64.getUrlDecoder().decode(parts(token).payload()), StandardCharsets.UTF_8);
    }

    private static String replaceJsonMember(final String json, final String name, final String valueJson) {
        final String quotedName = "\"" + name + "\":";
        final int nameIndex = json.indexOf(quotedName);
        final int valueStart = nameIndex + quotedName.length();
        final int valueEnd = valueEnd(json, valueStart);
        return json.substring(0, valueStart) + valueJson + json.substring(valueEnd);
    }

    private static String appendDuplicateMember(final String json, final String name, final String valueJson) {
        return json.substring(0, json.length() - 1) + ",\"" + name + "\":" + valueJson + '}';
    }

    private static int valueEnd(final String json, final int valueStart) {
        int offset = valueStart;
        int arrayDepth = 0;
        boolean insideString = false;
        boolean escaped = false;
        while (offset < json.length()) {
            final char character = json.charAt(offset);
            if (insideString) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == '"') {
                    insideString = false;
                }
            } else if (character == '"') {
                insideString = true;
            } else if (character == '[') {
                arrayDepth++;
            } else if (character == ']') {
                arrayDepth--;
            } else if (arrayDepth == 0 && (character == ',' || character == '}')) {
                return offset;
            }
            offset++;
        }
        return offset;
    }

    private static String duplicateHeaderJson(final String duplicateName) {
        return switch (duplicateName) {
            case "alg" -> "{\"alg\":\"EdDSA\",\"alg\":\"none\",\"kid\":\"" + KEY_ID + "\",\"typ\":\"JWT\"}";
            case "kid" -> "{\"alg\":\"EdDSA\",\"kid\":\"" + KEY_ID + "\",\"kid\":\"other\",\"typ\":\"JWT\"}";
            case "typ" -> "{\"alg\":\"EdDSA\",\"kid\":\"" + KEY_ID + "\",\"typ\":\"JWT\",\"typ\":\"JWT\"}";
            default -> throw new IllegalArgumentException("Unsupported duplicate header test member.");
        };
    }

    private static String duplicateJsonValue(final String name) {
        return switch (name) {
            case "iat", "nbf", "exp", "clrr", "itgr", "agen" -> "0";
            case "dsd", "cmp" -> "[\"duplicate\"]";
            case "dsp" -> "[\"DOCUMENT_READ_CURRENT\"]";
            default -> "\"duplicate\"";
        };
    }

    private static byte[] sign(final String signingInput, final PrivateKey privateKey) {
        try {
            final Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signature.sign();
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException("Test signing failed.", exception);
        }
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

    private record TokenFixture(KeyPair keyPair, IssuePolicy issuePolicy) {
    }
}
