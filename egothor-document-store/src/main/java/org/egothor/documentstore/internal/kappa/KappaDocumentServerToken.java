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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Package-internal K10 document-server authorization token issuer and validator.
 *
 * <p>The implementation uses standards-compatible JWT access tokens serialized as JWS Compact
 * Serialization. The only supported algorithm is {@code EdDSA} over Ed25519 keys supplied by the
 * caller. Key custody, key generation, key import, publication of public verification material, and
 * HTTP issuance routes remain outside this package-internal class and must be provided by the
 * backend authority and ZeroEcho/key-provider substrate before route-backed production issuance.</p>
 */
final class KappaDocumentServerToken {

    static final String DOCUMENT_SERVER_AUDIENCE = "egothor-document-server";
    static final String SIGNING_KEY_PURPOSE = "document-server-token-signing";

    private KappaDocumentServerToken() {
        throw new AssertionError("No instances of KappaDocumentServerToken are allowed.");
    }

    static Issued issue(
            final IssuePolicy policy,
            final AuthoritySnapshot authority,
            final DocumentServerTokenScope scope,
            final String tokenId,
            final Clock clock,
            final PrivateKey privateKey) {
        final IssuePolicy checkedPolicy = Objects.requireNonNull(policy, "policy");
        final AuthoritySnapshot checkedAuthority = Objects.requireNonNull(authority, "authority");
        if (!checkedAuthority.permissions().contains(KappaDocumentPermission.DOCUMENT_TOKEN_ISSUE)) {
            throw new IllegalArgumentException("Document-server token issuance permission is required.");
        }
        final DocumentServerTokenScope checkedScope = Objects.requireNonNull(scope, "scope");
        final Instant issuedAt = Objects.requireNonNull(clock, "clock").instant();
        final Instant notBefore = issuedAt;
        final Instant expiresAt = issuedAt.plus(checkedPolicy.tokenTtl());
        final Claims claims = new Claims(
                checkedPolicy.issuer(),
                checkedPolicy.audience(),
                checkedAuthority.subjectId(),
                issuedAt,
                notBefore,
                expiresAt,
                KappaDocumentServerSecurityContext.requireToken(tokenId, "tokenId", 128),
                checkedScope.domainIds(),
                checkedScope.permissions(),
                checkedAuthority.activeClearanceLabel(),
                checkedAuthority.activeClearanceRank(),
                checkedAuthority.activeCompartments(),
                checkedAuthority.integrityLabel(),
                checkedAuthority.integrityRank(),
                checkedAuthority.assuranceLevel(),
                checkedAuthority.authenticationMethod(),
                checkedAuthority.authorityProfileId(),
                checkedAuthority.policyVersion(),
                checkedAuthority.policyFingerprint(),
                checkedAuthority.authorityGeneration(),
                checkedAuthority.keyRealmFingerprint(),
                checkedAuthority.securityDomainId(),
                checkedAuthority.redactionProfileId(),
                checkedAuthority.sessionId(),
                checkedAuthority.authenticationContextId());
        final String headerJson = "{\"alg\":\"EdDSA\",\"kid\":\"" + Json.quoteValue(checkedPolicy.keyId())
                + "\",\"typ\":\"JWT\"}";
        final String payloadJson = Json.claimsToJson(claims);
        final String signingInput = encodeUtf8(headerJson) + '.' + encodeUtf8(payloadJson);
        final byte[] signature = sign(signingInput, privateKey);
        final String tokenValue = signingInput + '.' + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        return new Issued(tokenValue, claims, safeAudit(claims.tokenId(), tokenValue));
    }

    static ValidationResult validate(
            final String tokenValue,
            final ValidationPolicy policy,
            final ValidationRequest request,
            final Clock clock) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(clock, "clock");
        try {
            final ParsedToken parsed = parse(tokenValue);
            if (!"EdDSA".equals(parsed.algorithm())) {
                return ValidationResult.rejected(TokenRejectionReason.UNSUPPORTED_ALGORITHM);
            }
            final PublicKey publicKey = policy.keySet().publicKey(parsed.keyId());
            if (publicKey == null) {
                return ValidationResult.rejected(TokenRejectionReason.UNKNOWN_KEY_ID);
            }
            if (!verify(parsed.signingInput(), parsed.signature(), publicKey)) {
                return ValidationResult.rejected(TokenRejectionReason.INVALID_SIGNATURE);
            }
            final Claims claims = parsed.claims();
            final TokenRejectionReason claimFailure = validateClaims(claims, policy, request, clock.instant());
            if (claimFailure != null) {
                return ValidationResult.rejected(claimFailure);
            }
            return ValidationResult.accepted(claims, safeAudit(claims.tokenId(), tokenValue));
        } catch (final IllegalArgumentException exception) {
            return ValidationResult.rejected(TokenRejectionReason.MALFORMED_TOKEN);
        }
    }

    private static TokenRejectionReason validateClaims(
            final Claims claims,
            final ValidationPolicy policy,
            final ValidationRequest request,
            final Instant now) {
        if (!policy.issuer().equals(claims.issuer())) {
            return TokenRejectionReason.WRONG_ISSUER;
        }
        if (!policy.audience().equals(claims.audience())) {
            return TokenRejectionReason.WRONG_AUDIENCE;
        }
        if (now.plus(policy.clockSkew()).isBefore(claims.notBefore())) {
            return TokenRejectionReason.NOT_YET_VALID;
        }
        if (now.minus(policy.clockSkew()).isAfter(claims.expiresAt())) {
            return TokenRejectionReason.EXPIRED;
        }
        if (claims.issuedAt().isAfter(now.plus(policy.clockSkew()))) {
            return TokenRejectionReason.MALFORMED_CLAIM;
        }
        if (claims.expiresAt().isBefore(claims.notBefore()) || claims.expiresAt().equals(claims.notBefore())) {
            return TokenRejectionReason.MALFORMED_CLAIM;
        }
        if (policy.requirePolicyFingerprint() && !policy.policyFingerprint().equals(claims.policyFingerprint())) {
            return TokenRejectionReason.POLICY_FINGERPRINT_MISMATCH;
        }
        if (policy.requireAuthorityGeneration()
                && policy.authorityGeneration() != claims.authorityGeneration()) {
            return TokenRejectionReason.AUTHORITY_GENERATION_MISMATCH;
        }
        if (policy.requireKeyRealmFingerprint()
                && !policy.keyRealmFingerprint().equals(claims.keyRealmFingerprint())) {
            return TokenRejectionReason.KEY_REALM_MISMATCH;
        }
        if (!claims.domainIds().contains(request.domainId().value())) {
            return TokenRejectionReason.WRONG_DOMAIN_SCOPE;
        }
        if (!claims.permissions().contains(request.permission())) {
            return TokenRejectionReason.INSUFFICIENT_PERMISSION;
        }
        if (claims.activeClearanceRank() < request.requiredClearanceRank()) {
            return TokenRejectionReason.INSUFFICIENT_CLEARANCE;
        }
        if (claims.integrityRank() < request.requiredIntegrityRank()) {
            return TokenRejectionReason.INSUFFICIENT_INTEGRITY;
        }
        for (final String compartment : request.requiredCompartments()) {
            if (!claims.activeCompartments().contains(compartment)) {
                return TokenRejectionReason.MISSING_COMPARTMENT;
            }
        }
        return null;
    }

    private static ParsedToken parse(final String tokenValue) {
        final String checked = KappaDocumentServerSecurityContext.requireToken(tokenValue, "token", 16384);
        final int firstDot = checked.indexOf('.');
        final int secondDot = checked.indexOf('.', firstDot + 1);
        if (firstDot <= 0 || secondDot <= firstDot + 1 || checked.indexOf('.', secondDot + 1) >= 0) {
            throw new IllegalArgumentException("Document-server token is not JWS compact serialization.");
        }
        final String headerPart = checked.substring(0, firstDot);
        final String payloadPart = checked.substring(firstDot + 1, secondDot);
        final String signaturePart = checked.substring(secondDot + 1);
        final Map<String, Object> header = Json.parseObject(decodeUtf8Segment(headerPart, "header"));
        final String algorithm = Json.requireString(header, "alg");
        if ("none".equals(algorithm)) {
            throw new IllegalArgumentException("Unsigned document-server tokens are forbidden.");
        }
        final String keyId = Json.requireString(header, "kid");
        final Claims claims = Json.claimsFromJson(decodeUtf8Segment(payloadPart, "payload"));
        final byte[] signature = decodeBase64UrlSegment(signaturePart, "signature");
        if (signature.length == 0) {
            throw new IllegalArgumentException("Document-server token signature is empty.");
        }
        return new ParsedToken(algorithm, keyId, headerPart + '.' + payloadPart, signature, claims);
    }

    private static byte[] sign(final String signingInput, final PrivateKey privateKey) {
        Objects.requireNonNull(privateKey, "privateKey");
        try {
            final Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signature.sign();
        } catch (final GeneralSecurityException exception) {
            throw new IllegalArgumentException("Document-server token signing failed.", exception);
        }
    }

    private static boolean verify(final String signingInput, final byte[] signatureBytes, final PublicKey publicKey) {
        try {
            final Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(publicKey);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signature.verify(signatureBytes);
        } catch (final GeneralSecurityException exception) {
            return false;
        }
    }

    private static String encodeUtf8(final String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decodeUtf8Segment(final String value, final String name) {
        final byte[] decoded = decodeBase64UrlSegment(value, name);
        final CharsetDecoder decoder = StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(decoded)).toString();
        } catch (final CharacterCodingException exception) {
            throw new IllegalArgumentException("Document-server token JSON is not strict UTF-8.", exception);
        }
    }

    private static byte[] decodeBase64UrlSegment(final String value, final String name) {
        final String segment = Objects.requireNonNull(value, name);
        if (segment.isEmpty()) {
            throw new IllegalArgumentException("Document-server token segment must not be empty.");
        }
        if (segment.length() % 4 == 1) {
            throw new IllegalArgumentException("Document-server token segment has an invalid base64url length.");
        }
        for (int index = 0; index < segment.length(); index++) {
            final char character = segment.charAt(index);
            if (!isBase64UrlCharacter(character)) {
                throw new IllegalArgumentException("Document-server token segment contains invalid base64url data.");
            }
        }
        final byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(segment);
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException("Document-server token segment is malformed base64url data.", exception);
        }
        final String canonical = Base64.getUrlEncoder().withoutPadding().encodeToString(decoded);
        if (!canonical.equals(segment)) {
            throw new IllegalArgumentException("Document-server token segment is not canonical base64url data.");
        }
        return decoded;
    }

    private static boolean isBase64UrlCharacter(final char character) {
        return character >= 'A' && character <= 'Z'
                || character >= 'a' && character <= 'z'
                || character >= '0' && character <= '9'
                || character == '-'
                || character == '_';
    }

    private static TokenAuditSummary safeAudit(final String tokenId, final String tokenValue) {
        final KappaSha256Fingerprint fingerprint =
                KappaSha256Fingerprint.digest(tokenValue.getBytes(StandardCharsets.UTF_8));
        return new TokenAuditSummary(tokenId, fingerprint.toString());
    }

    private record ParsedToken(
            String algorithm,
            String keyId,
            String signingInput,
            byte[] signature,
            Claims claims) {
    }

    private static final class Json {

        private final String input;
        private int offset;

        private Json(final String input) {
            this.input = Objects.requireNonNull(input, "input");
        }

        static String claimsToJson(final Claims claims) {
            final StringBuilder builder = new StringBuilder(512);
            builder.append('{');
            appendString(builder, "iss", claims.issuer());
            appendString(builder, "aud", claims.audience());
            appendString(builder, "sub", claims.subjectId());
            appendNumber(builder, "iat", claims.issuedAt().getEpochSecond());
            appendNumber(builder, "nbf", claims.notBefore().getEpochSecond());
            appendNumber(builder, "exp", claims.expiresAt().getEpochSecond());
            appendString(builder, "jti", claims.tokenId());
            appendStringArray(builder, "dsd", claims.domainIds());
            appendPermissionArray(builder, "dsp", claims.permissions());
            appendString(builder, "clr", claims.activeClearanceLabel());
            appendNumber(builder, "clrr", claims.activeClearanceRank());
            appendStringArray(builder, "cmp", claims.activeCompartments());
            appendString(builder, "itg", claims.integrityLabel());
            appendNumber(builder, "itgr", claims.integrityRank());
            appendString(builder, "aal", claims.assuranceLevel());
            appendString(builder, "amr", claims.authenticationMethod());
            appendString(builder, "apid", claims.authorityProfileId());
            appendString(builder, "pver", claims.policyVersion());
            appendString(builder, "pfp", claims.policyFingerprint());
            appendNumber(builder, "agen", claims.authorityGeneration());
            appendString(builder, "krf", claims.keyRealmFingerprint());
            appendString(builder, "sdom", claims.securityDomainId());
            appendString(builder, "rdp", claims.redactionProfileId());
            appendString(builder, "sid", claims.sessionId());
            appendString(builder, "ctx", claims.authenticationContextId());
            builder.append('}');
            return builder.toString();
        }

        static Claims claimsFromJson(final String json) {
            final Map<String, Object> object = parseObject(json);
            return new Claims(
                    requireString(object, "iss"),
                    requireString(object, "aud"),
                    requireString(object, "sub"),
                    epochSecond(object, "iat"),
                    epochSecond(object, "nbf"),
                    epochSecond(object, "exp"),
                    requireString(object, "jti"),
                    requireStringList(object, "dsd", false),
                    requirePermissions(object, "dsp"),
                    requireString(object, "clr"),
                    requireInt(object, "clrr"),
                    requireStringList(object, "cmp", true),
                    requireString(object, "itg"),
                    requireInt(object, "itgr"),
                    requireString(object, "aal"),
                    requireString(object, "amr"),
                    requireString(object, "apid"),
                    requireString(object, "pver"),
                    requireString(object, "pfp"),
                    requireLong(object, "agen"),
                    requireString(object, "krf"),
                    requireString(object, "sdom"),
                    requireString(object, "rdp"),
                    requireString(object, "sid"),
                    requireString(object, "ctx"));
        }

        static Map<String, Object> parseObject(final String json) {
            final Json parser = new Json(json);
            final Map<String, Object> object = parser.readObject();
            parser.skipWhitespace();
            if (!parser.atEnd()) {
                throw new IllegalArgumentException("Unexpected token after JSON object.");
            }
            return object;
        }

        static String requireString(final Map<String, Object> object, final String name) {
            final Object value = object.get(name);
            if (!(value instanceof String text)) {
                throw new IllegalArgumentException("Missing or malformed document-server token claim.");
            }
            return KappaDocumentServerSecurityContext.requireToken(text, name, 256);
        }

        private static List<String> requireStringList(
                final Map<String, Object> object,
                final String name,
                final boolean allowEmpty) {
            final Object value = object.get(name);
            if (!(value instanceof List<?> values)) {
                throw new IllegalArgumentException("Missing or malformed document-server token claim.");
            }
            final ArrayList<String> copy = new ArrayList<>(values.size());
            for (final Object entry : values) {
                if (!(entry instanceof String text)) {
                    throw new IllegalArgumentException("Malformed document-server token list claim.");
                }
                copy.add(KappaDocumentServerSecurityContext.requireToken(text, name, 256));
            }
            if (!allowEmpty && copy.isEmpty()) {
                throw new IllegalArgumentException("Document-server token list claim must not be empty.");
            }
            copy.sort(String::compareTo);
            return List.copyOf(copy);
        }

        private static Set<KappaDocumentPermission> requirePermissions(
                final Map<String, Object> object,
                final String name) {
            final List<String> names = requireStringList(object, name, false);
            final EnumSet<KappaDocumentPermission> permissions = EnumSet.noneOf(KappaDocumentPermission.class);
            for (final String permission : names) {
                permissions.add(KappaDocumentPermission.valueOf(permission));
            }
            return Set.copyOf(permissions);
        }

        private static Instant epochSecond(final Map<String, Object> object, final String name) {
            final long epochSecond = requireLong(object, name);
            if (epochSecond > Instant.MAX.getEpochSecond()) {
                throw new IllegalArgumentException("Numeric document-server token date is outside the supported range.");
            }
            try {
                return Instant.ofEpochSecond(epochSecond);
            } catch (final DateTimeException exception) {
                throw new IllegalArgumentException(
                        "Numeric document-server token date is outside the supported range.",
                        exception);
            }
        }

        private static int requireInt(final Map<String, Object> object, final String name) {
            final long value = requireLong(object, name);
            if (value < 0L || value > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Malformed numeric document-server token claim.");
            }
            return (int) value;
        }

        private static long requireLong(final Map<String, Object> object, final String name) {
            final Object value = object.get(name);
            if (!(value instanceof Long number) || number < 0L) {
                throw new IllegalArgumentException("Missing or malformed numeric document-server token claim.");
            }
            return number;
        }

        private static void appendString(final StringBuilder builder, final String name, final String value) {
            appendCommaIfNeeded(builder);
            builder.append('"').append(name).append("\":\"").append(quoteValue(value)).append('"');
        }

        private static void appendNumber(final StringBuilder builder, final String name, final long value) {
            appendCommaIfNeeded(builder);
            builder.append('"').append(name).append("\":").append(value);
        }

        private static void appendStringArray(
                final StringBuilder builder,
                final String name,
                final List<String> values) {
            appendCommaIfNeeded(builder);
            builder.append('"').append(name).append("\":[");
            for (int index = 0; index < values.size(); index++) {
                if (index > 0) {
                    builder.append(',');
                }
                builder.append('"').append(quoteValue(values.get(index))).append('"');
            }
            builder.append(']');
        }

        private static void appendPermissionArray(
                final StringBuilder builder,
                final String name,
                final Set<KappaDocumentPermission> values) {
            final ArrayList<String> names = new ArrayList<>(values.size());
            for (final KappaDocumentPermission value : values) {
                names.add(value.name());
            }
            names.sort(String::compareTo);
            appendStringArray(builder, name, names);
        }

        private static void appendCommaIfNeeded(final StringBuilder builder) {
            if (builder.length() > 1 && builder.charAt(builder.length() - 1) != '{') {
                builder.append(',');
            }
        }

        static String quoteValue(final String value) {
            final String text = Objects.requireNonNull(value, "value");
            final StringBuilder builder = new StringBuilder(text.length() + 8);
            for (int index = 0; index < text.length(); index++) {
                final char character = text.charAt(index);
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
                            builder.append("\\u00");
                            final String hex = Integer.toHexString(character);
                            if (hex.length() == 1) {
                                builder.append('0');
                            }
                            builder.append(hex);
                        } else {
                            builder.append(character);
                        }
                    }
                }
            }
            return builder.toString();
        }

        private Map<String, Object> readObject() {
            expect('{');
            final LinkedHashMap<String, Object> object = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                offset++;
                return object;
            }
            while (true) {
                final String name = readString();
                skipWhitespace();
                expect(':');
                final Object value = readValue();
                if (object.containsKey(name)) {
                    throw new IllegalArgumentException("Duplicate document-server token JSON member.");
                }
                object.put(name, value);
                skipWhitespace();
                if (peek('}')) {
                    offset++;
                    return object;
                }
                expect(',');
            }
        }

        private Object readValue() {
            skipWhitespace();
            if (peek('"')) {
                return readString();
            }
            if (peek('[')) {
                return readArray();
            }
            return readNumber();
        }

        private List<Object> readArray() {
            expect('[');
            final ArrayList<Object> values = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                offset++;
                return List.of();
            }
            while (true) {
                values.add(readValue());
                skipWhitespace();
                if (peek(']')) {
                    offset++;
                    return List.copyOf(values);
                }
                expect(',');
            }
        }

        private Long readNumber() {
            skipWhitespace();
            final int start = offset;
            if (!atEnd() && input.charAt(offset) == '-') {
                offset++;
            }
            while (!atEnd()) {
                final char character = input.charAt(offset);
                if (character < '0' || character > '9') {
                    break;
                }
                offset++;
            }
            if (start == offset || input.charAt(offset - 1) == '-') {
                throw new IllegalArgumentException("Expected JSON number.");
            }
            return Long.valueOf(input.substring(start, offset));
        }

        private String readString() {
            expect('"');
            final StringBuilder builder = new StringBuilder();
            while (!atEnd()) {
                final char character = input.charAt(offset);
                offset++;
                if (character == '"') {
                    return builder.toString();
                }
                if (character == '\\') {
                    builder.append(readEscape());
                } else {
                    if (Character.isISOControl(character)) {
                        throw new IllegalArgumentException("JSON string contains a control character.");
                    }
                    builder.append(character);
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string.");
        }

        private char readEscape() {
            if (atEnd()) {
                throw new IllegalArgumentException("Unterminated JSON escape.");
            }
            final char escaped = input.charAt(offset);
            offset++;
            return switch (escaped) {
                case '"' -> '"';
                case '\\' -> '\\';
                case '/' -> '/';
                case 'b' -> '\b';
                case 'f' -> '\f';
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                case 'u' -> readUnicodeEscape();
                default -> throw new IllegalArgumentException("Unsupported JSON escape.");
            };
        }

        private char readUnicodeEscape() {
            if (offset + 4 > input.length()) {
                throw new IllegalArgumentException("Incomplete JSON unicode escape.");
            }
            final int value = Integer.parseInt(input.substring(offset, offset + 4), 16);
            offset += 4;
            return (char) value;
        }

        private void expect(final char expected) {
            skipWhitespace();
            if (atEnd() || input.charAt(offset) != expected) {
                throw new IllegalArgumentException("Unexpected JSON token.");
            }
            offset++;
        }

        private boolean peek(final char expected) {
            skipWhitespace();
            return !atEnd() && input.charAt(offset) == expected;
        }

        private void skipWhitespace() {
            while (!atEnd()) {
                final char character = input.charAt(offset);
                if (character != ' ' && character != '\n' && character != '\r' && character != '\t') {
                    return;
                }
                offset++;
            }
        }

        private boolean atEnd() {
            return offset >= input.length();
        }
    }
    record DocumentServerTokenScope(
        List<String> domainIds,
        Set<KappaDocumentPermission> permissions) {

    DocumentServerTokenScope {
        domainIds = sortedTokens(domainIds, "domainIds", false);
        permissions = Set.copyOf(Objects.requireNonNull(permissions, "permissions"));
        if (permissions.isEmpty()) {
            throw new IllegalArgumentException("Document-server token permissions must not be empty.");
        }
    }

    static DocumentServerTokenScope singleDomain(
            final DocumentStoreDomainId domainId,
            final Set<KappaDocumentPermission> permissions) {
        return new DocumentServerTokenScope(List.of(domainId.value()), permissions);
    }

    static List<String> sortedTokens(final List<String> values, final String name) {
        return sortedTokens(values, name, false);
    }

    static List<String> sortedTokens(
            final List<String> values,
            final String name,
            final boolean allowEmpty) {
        final ArrayList<String> copy = new ArrayList<>(Objects.requireNonNull(values, name));
        if (!allowEmpty && copy.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be empty.");
        }
        for (int index = 0; index < copy.size(); index++) {
            copy.set(index, KappaDocumentServerSecurityContext.requireToken(copy.get(index), name, 128));
        }
        copy.sort(String::compareTo);
        return List.copyOf(copy);
    }
}

record AuthoritySnapshot(
        String subjectId,
        String securityDomainId,
        Set<KappaDocumentPermission> permissions,
        String activeClearanceLabel,
        int activeClearanceRank,
        List<String> activeCompartments,
        String integrityLabel,
        int integrityRank,
        String authenticationMethod,
        String assuranceLevel,
        String authorityProfileId,
        String policyVersion,
        String policyFingerprint,
        long authorityGeneration,
        String keyRealmFingerprint,
        String redactionProfileId,
        String sessionId,
        String authenticationContextId) {

    AuthoritySnapshot {
        subjectId = KappaDocumentServerSecurityContext.requireToken(subjectId, "subjectId", 128);
        securityDomainId = KappaDocumentServerSecurityContext.requireToken(securityDomainId, "securityDomainId", 128);
        permissions = Set.copyOf(Objects.requireNonNull(permissions, "permissions"));
        if (permissions.isEmpty()) {
            throw new IllegalArgumentException("Authority permissions must not be empty.");
        }
        activeClearanceLabel = KappaDocumentServerSecurityContext.requireToken(
                activeClearanceLabel,
                "activeClearanceLabel",
                128);
        if (activeClearanceRank < 0) {
            throw new IllegalArgumentException("activeClearanceRank must be non-negative.");
        }
        activeCompartments = AuthoritySnapshot.sortedTokens(activeCompartments, "activeCompartments");
        integrityLabel = KappaDocumentServerSecurityContext.requireToken(integrityLabel, "integrityLabel", 128);
        if (integrityRank < 0) {
            throw new IllegalArgumentException("integrityRank must be non-negative.");
        }
        authenticationMethod = KappaDocumentServerSecurityContext.requireToken(
                authenticationMethod,
                "authenticationMethod",
                128);
        assuranceLevel = KappaDocumentServerSecurityContext.requireToken(assuranceLevel, "assuranceLevel", 128);
        authorityProfileId = KappaDocumentServerSecurityContext.requireToken(
                authorityProfileId,
                "authorityProfileId",
                128);
        policyVersion = KappaDocumentServerSecurityContext.requireToken(policyVersion, "policyVersion", 128);
        policyFingerprint = KappaDocumentServerSecurityContext.requireToken(
                policyFingerprint,
                "policyFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
        if (authorityGeneration < 0L) {
            throw new IllegalArgumentException("authorityGeneration must be non-negative.");
        }
        keyRealmFingerprint = KappaDocumentServerSecurityContext.requireToken(
                keyRealmFingerprint,
                "keyRealmFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
        redactionProfileId = KappaDocumentServerSecurityContext.requireToken(
                redactionProfileId,
                "redactionProfileId",
                128);
        sessionId = KappaDocumentServerSecurityContext.requireToken(sessionId, "sessionId", 128);
        authenticationContextId = KappaDocumentServerSecurityContext.requireToken(
                authenticationContextId,
                "authenticationContextId",
                128);
    }

    static List<String> sortedTokens(final List<String> values, final String name) {
        final ArrayList<String> copy = new ArrayList<>(Objects.requireNonNull(values, name));
        for (int index = 0; index < copy.size(); index++) {
            copy.set(index, KappaDocumentServerSecurityContext.requireToken(copy.get(index), name, 128));
        }
        copy.sort(String::compareTo);
        return List.copyOf(copy);
    }
}

record IssuePolicy(
        String issuer,
        String audience,
        String keyId,
        Duration tokenTtl,
        Duration maximumTokenTtl) {

    IssuePolicy {
        issuer = KappaDocumentServerSecurityContext.requireToken(issuer, "issuer", 256);
        audience = KappaDocumentServerSecurityContext.requireToken(audience, "audience", 256);
        keyId = KappaDocumentServerSecurityContext.requireToken(keyId, "keyId", 128);
        tokenTtl = Objects.requireNonNull(tokenTtl, "tokenTtl");
        maximumTokenTtl = Objects.requireNonNull(maximumTokenTtl, "maximumTokenTtl");
        if (tokenTtl.isZero() || tokenTtl.isNegative()) {
            throw new IllegalArgumentException("Document-server token TTL must be positive.");
        }
        if (maximumTokenTtl.isZero() || maximumTokenTtl.isNegative() || tokenTtl.compareTo(maximumTokenTtl) > 0) {
            throw new IllegalArgumentException("Document-server token TTL exceeds the configured bound.");
        }
    }
}

record ValidationPolicy(
        String issuer,
        String audience,
        DocumentServerTokenKeySet keySet,
        Duration clockSkew,
        boolean requirePolicyFingerprint,
        String policyFingerprint,
        boolean requireAuthorityGeneration,
        long authorityGeneration,
        boolean requireKeyRealmFingerprint,
        String keyRealmFingerprint) {

    ValidationPolicy {
        issuer = KappaDocumentServerSecurityContext.requireToken(issuer, "issuer", 256);
        audience = KappaDocumentServerSecurityContext.requireToken(audience, "audience", 256);
        keySet = Objects.requireNonNull(keySet, "keySet");
        clockSkew = Objects.requireNonNull(clockSkew, "clockSkew");
        if (clockSkew.isNegative() || clockSkew.compareTo(Duration.ofMinutes(5L)) > 0) {
            throw new IllegalArgumentException("Document-server token clock skew is outside the supported bound.");
        }
        policyFingerprint = KappaDocumentServerSecurityContext.requireToken(
                policyFingerprint,
                "policyFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
        if (authorityGeneration < 0L) {
            throw new IllegalArgumentException("authorityGeneration must be non-negative.");
        }
        keyRealmFingerprint = KappaDocumentServerSecurityContext.requireToken(
                keyRealmFingerprint,
                "keyRealmFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
    }
}

record ValidationRequest(
        DocumentStoreDomainId domainId,
        KappaDocumentPermission permission,
        int requiredClearanceRank,
        List<String> requiredCompartments,
        int requiredIntegrityRank) {

    ValidationRequest {
        domainId = Objects.requireNonNull(domainId, "domainId");
        permission = Objects.requireNonNull(permission, "permission");
        if (requiredClearanceRank < 0) {
            throw new IllegalArgumentException("requiredClearanceRank must be non-negative.");
        }
        requiredCompartments = AuthoritySnapshot.sortedTokens(requiredCompartments, "requiredCompartments");
        if (requiredIntegrityRank < 0) {
            throw new IllegalArgumentException("requiredIntegrityRank must be non-negative.");
        }
    }
}

record Claims(
        String issuer,
        String audience,
        String subjectId,
        Instant issuedAt,
        Instant notBefore,
        Instant expiresAt,
        String tokenId,
        List<String> domainIds,
        Set<KappaDocumentPermission> permissions,
        String activeClearanceLabel,
        int activeClearanceRank,
        List<String> activeCompartments,
        String integrityLabel,
        int integrityRank,
        String assuranceLevel,
        String authenticationMethod,
        String authorityProfileId,
        String policyVersion,
        String policyFingerprint,
        long authorityGeneration,
        String keyRealmFingerprint,
        String securityDomainId,
        String redactionProfileId,
        String sessionId,
        String authenticationContextId) {

    Claims {
        issuer = KappaDocumentServerSecurityContext.requireToken(issuer, "issuer", 256);
        audience = KappaDocumentServerSecurityContext.requireToken(audience, "audience", 256);
        subjectId = KappaDocumentServerSecurityContext.requireToken(subjectId, "subjectId", 128);
        issuedAt = Objects.requireNonNull(issuedAt, "issuedAt");
        notBefore = Objects.requireNonNull(notBefore, "notBefore");
        expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        tokenId = KappaDocumentServerSecurityContext.requireToken(tokenId, "tokenId", 128);
        domainIds = DocumentServerTokenScope.sortedTokens(domainIds, "domainIds");
        permissions = Set.copyOf(Objects.requireNonNull(permissions, "permissions"));
        if (permissions.isEmpty()) {
            throw new IllegalArgumentException("Document-server token permissions must not be empty.");
        }
        activeClearanceLabel = KappaDocumentServerSecurityContext.requireToken(
                activeClearanceLabel,
                "activeClearanceLabel",
                128);
        if (activeClearanceRank < 0) {
            throw new IllegalArgumentException("activeClearanceRank must be non-negative.");
        }
        activeCompartments = AuthoritySnapshot.sortedTokens(activeCompartments, "activeCompartments");
        integrityLabel = KappaDocumentServerSecurityContext.requireToken(integrityLabel, "integrityLabel", 128);
        if (integrityRank < 0) {
            throw new IllegalArgumentException("integrityRank must be non-negative.");
        }
        assuranceLevel = KappaDocumentServerSecurityContext.requireToken(assuranceLevel, "assuranceLevel", 128);
        authenticationMethod = KappaDocumentServerSecurityContext.requireToken(
                authenticationMethod,
                "authenticationMethod",
                128);
        authorityProfileId = KappaDocumentServerSecurityContext.requireToken(
                authorityProfileId,
                "authorityProfileId",
                128);
        policyVersion = KappaDocumentServerSecurityContext.requireToken(policyVersion, "policyVersion", 128);
        policyFingerprint = KappaDocumentServerSecurityContext.requireToken(
                policyFingerprint,
                "policyFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
        if (authorityGeneration < 0L) {
            throw new IllegalArgumentException("authorityGeneration must be non-negative.");
        }
        keyRealmFingerprint = KappaDocumentServerSecurityContext.requireToken(
                keyRealmFingerprint,
                "keyRealmFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
        securityDomainId = KappaDocumentServerSecurityContext.requireToken(securityDomainId, "securityDomainId", 128);
        redactionProfileId = KappaDocumentServerSecurityContext.requireToken(
                redactionProfileId,
                "redactionProfileId",
                128);
        sessionId = KappaDocumentServerSecurityContext.requireToken(sessionId, "sessionId", 128);
        authenticationContextId = KappaDocumentServerSecurityContext.requireToken(
                authenticationContextId,
                "authenticationContextId",
                128);
    }

    @Override
    public String toString() {
        return "Claims[issuer=" + issuer
                + ",audience=" + audience
                + ",subjectId=" + subjectId
                + ",tokenId=" + tokenId
                + ",domainCount=" + domainIds.size()
                + ",permissionCount=" + permissions.size()
                + ",activeClearanceLabel=" + activeClearanceLabel
                + ",activeCompartmentCount=" + activeCompartments.size()
                + ",integrityLabel=" + integrityLabel
                + ",assuranceLevel=" + assuranceLevel
                + ",authorityProfileId=" + authorityProfileId
                + ",policyVersion=" + policyVersion
                + ",authorityGeneration=" + authorityGeneration + "]";
    }
}

record DocumentServerTokenKeySet(Map<String, PublicKey> publicKeysById) {

    DocumentServerTokenKeySet {
        publicKeysById = Map.copyOf(Objects.requireNonNull(publicKeysById, "publicKeysById"));
        if (publicKeysById.isEmpty()) {
            throw new IllegalArgumentException("Document-server token key set must not be empty.");
        }
        for (final Map.Entry<String, PublicKey> entry : publicKeysById.entrySet()) {
            KappaDocumentServerSecurityContext.requireToken(entry.getKey(), "keyId", 128);
            Objects.requireNonNull(entry.getValue(), "publicKey");
        }
    }

    PublicKey publicKey(final String keyId) {
        return publicKeysById.get(keyId);
    }
}

record Issued(
        String tokenValue,
        Claims claims,
        TokenAuditSummary auditSummary) {

    Issued {
        tokenValue = Objects.requireNonNull(tokenValue, "tokenValue");
        claims = Objects.requireNonNull(claims, "claims");
        auditSummary = Objects.requireNonNull(auditSummary, "auditSummary");
    }

    @Override
    public String toString() {
        return "Issued[token=<redacted>,tokenId=" + auditSummary.tokenId()
                + ",tokenFingerprint=" + auditSummary.tokenFingerprint() + "]";
    }
}

record TokenAuditSummary(String tokenId, String tokenFingerprint) {

    TokenAuditSummary {
        tokenId = KappaDocumentServerSecurityContext.requireToken(tokenId, "tokenId", 128);
        tokenFingerprint = KappaDocumentServerSecurityContext.requireToken(
                tokenFingerprint,
                "tokenFingerprint",
                KappaSha256Fingerprint.HEX_LENGTH + 16);
    }
}

record ValidationResult(
        boolean accepted,
        TokenRejectionReason rejectionReason,
        Claims claims,
        TokenAuditSummary auditSummary) {

    static ValidationResult accepted(final Claims claims, final TokenAuditSummary auditSummary) {
        return new ValidationResult(true, TokenRejectionReason.NONE, claims, auditSummary);
    }

    static ValidationResult rejected(final TokenRejectionReason reason) {
        return new ValidationResult(false, Objects.requireNonNull(reason, "reason"), null, null);
    }

    ValidationResult {
        if (accepted) {
            Objects.requireNonNull(claims, "claims");
            Objects.requireNonNull(auditSummary, "auditSummary");
            if (rejectionReason != TokenRejectionReason.NONE) {
                throw new IllegalArgumentException("Accepted document-server token result must not carry rejection.");
            }
        } else {
            Objects.requireNonNull(rejectionReason, "rejectionReason");
            if (claims != null || auditSummary != null) {
                throw new IllegalArgumentException("Rejected document-server token result must not carry claims.");
            }
        }
    }

    @Override
    public String toString() {
        if (accepted) {
            return "ValidationResult[accepted=true,tokenId=" + auditSummary.tokenId()
                    + ",tokenFingerprint=" + auditSummary.tokenFingerprint() + "]";
        }
        return "ValidationResult[accepted=false,rejectionReason=" + rejectionReason + "]";
    }
}

    enum TokenRejectionReason {
    NONE,
    MALFORMED_TOKEN,
    MALFORMED_CLAIM,
    UNSUPPORTED_ALGORITHM,
    UNKNOWN_KEY_ID,
    INVALID_SIGNATURE,
    WRONG_ISSUER,
    WRONG_AUDIENCE,
    EXPIRED,
    NOT_YET_VALID,
    POLICY_FINGERPRINT_MISMATCH,
    AUTHORITY_GENERATION_MISMATCH,
    KEY_REALM_MISMATCH,
    WRONG_DOMAIN_SCOPE,
    INSUFFICIENT_PERMISSION,
    INSUFFICIENT_CLEARANCE,
    MISSING_COMPARTMENT,
        INSUFFICIENT_INTEGRITY
    }
}
