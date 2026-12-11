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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Package-internal K10c verification-material readiness substrate for a future independent
 * document-server runtime.
 *
 * <p>The component loads only public verification material, validates its shape before entering the
 * ready state, exposes bounded safe readiness diagnostics, and delegates token authorization to the
 * K10 JWT/JWS validator. It does not implement HTTP routes, raw document-store operations, online
 * server introspection, hot reload, or private signing-key custody.</p>
 */
final class KappaDocumentServerVerificationReadiness {

    static final int MAX_DESCRIPTOR_BYTES = 16_384;
    static final String EXPECTED_ALGORITHM = "EdDSA";
    static final String EXPECTED_STATUS = "ACTIVE";
    static final String EXPECTED_PURPOSE = KappaDocumentServerToken.SIGNING_KEY_PURPOSE;

    private final VerificationReadinessPolicy policy;
    private final VerificationMaterialSource source;
    private final Clock clock;
    private ReadinessState state;
    private ReadinessReason reason;
    private int attempts;
    private LoadedVerificationMaterial material;

    KappaDocumentServerVerificationReadiness(
            final VerificationReadinessPolicy policy,
            final VerificationMaterialSource source,
            final Clock clock) {
        this.policy = Objects.requireNonNull(policy, "policy");
        this.source = Objects.requireNonNull(source, "source");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.state = ReadinessState.UNCONFIGURED;
        this.reason = ReadinessReason.UNCONFIGURED;
        this.material = LoadedVerificationMaterial.absent();
    }

    ReadinessReport probe() {
        if (state == ReadinessState.STOPPED) {
            return report(Duration.ZERO);
        }
        if (state == ReadinessState.READY) {
            return report(Duration.ZERO);
        }
        attempts++;
        final MaterialRead read;
        try {
            read = source.read();
        } catch (final IllegalArgumentException exception) {
            ignoreFailure(exception);
            fail(ReadinessReason.MATERIAL_MALFORMED);
            return report(Duration.ZERO);
        }
        if (read.status() == MaterialReadStatus.UNCONFIGURED) {
            fail(ReadinessReason.UNCONFIGURED);
            return report(Duration.ZERO);
        }
        if (read.status() == MaterialReadStatus.MISSING) {
            return missingMaterialReport();
        }
        try {
            final VerificationMaterialDescriptor descriptor =
                    VerificationMaterialDescriptor.fromJson(read.descriptorJson());
            this.material = LoadedVerificationMaterial.from(descriptor, policy);
            this.state = ReadinessState.READY;
            this.reason = ReadinessReason.NONE;
            return report(Duration.ZERO);
        } catch (final IllegalArgumentException exception) {
            ignoreFailure(exception);
            fail(ReadinessReason.MATERIAL_MALFORMED);
            return report(Duration.ZERO);
        }
    }

    TokenVerificationReport verifyToken(
            final String tokenValue,
            final VerificationOperation operation,
            final DocumentStoreDomainId domainId,
            final int requiredClearanceRank,
            final List<String> requiredCompartments,
            final int requiredIntegrityRank) {
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(domainId, "domainId");
        if (state != ReadinessState.READY || !material.present()) {
            return TokenVerificationReport.notReady(state, reason);
        }
        final KappaDocumentServerToken.ValidationRequest request = new KappaDocumentServerToken.ValidationRequest(
                domainId,
                operation.requiredPermission(),
                requiredClearanceRank,
                requiredCompartments,
                requiredIntegrityRank);
        final KappaDocumentServerToken.ValidationResult result = KappaDocumentServerToken.validate(
                tokenValue,
                material.validationPolicy(),
                request,
                clock);
        if (!result.accepted()) {
            return TokenVerificationReport.rejected(result.rejectionReason());
        }
        return TokenVerificationReport.accepted(result.claims(), result.auditSummary());
    }

    ReadinessReport currentReport() {
        return report(Duration.ZERO);
    }

    void stop() {
        state = ReadinessState.STOPPED;
        reason = ReadinessReason.STOPPED;
        material = LoadedVerificationMaterial.absent();
    }

    private ReadinessReport missingMaterialReport() {
        if (!policy.waitPolicy().enabled() || attempts >= policy.waitPolicy().maximumAttempts()) {
            fail(ReadinessReason.WAIT_EXHAUSTED);
            return report(Duration.ZERO);
        }
        state = ReadinessState.WAITING_FOR_VERIFICATION_MATERIAL;
        reason = ReadinessReason.MATERIAL_MISSING;
        return report(nextRetryDelay());
    }

    private void fail(final ReadinessReason failureReason) {
        state = ReadinessState.FAILED_CLOSED;
        reason = failureReason;
        material = LoadedVerificationMaterial.absent();
    }

    private ReadinessReport report(final Duration nextRetryDelay) {
        final LoadedVerificationMaterial current = material;
        if (!current.present()) {
            return new ReadinessReport(
                    state,
                    reason,
                    policy.sourceKind(),
                    attempts,
                    nextRetryDelay,
                    null,
                    null,
                    policy.issuer(),
                    policy.audience(),
                    null);
        }
        return new ReadinessReport(
                state,
                reason,
                policy.sourceKind(),
                attempts,
                nextRetryDelay,
                current.keyId(),
                current.algorithm(),
                current.issuer(),
                current.audience(),
                current.publicKeyFingerprint());
    }

    private Duration nextRetryDelay() {
        Duration delay = policy.waitPolicy().initialDelay();
        for (int index = 1; index < attempts; index++) {
            final Duration doubled = delay.plus(delay);
            if (doubled.compareTo(delay) < 0 || doubled.compareTo(policy.waitPolicy().maximumDelay()) > 0) {
                return policy.waitPolicy().maximumDelay();
            }
            delay = doubled;
        }
        if (delay.compareTo(policy.waitPolicy().maximumDelay()) > 0) {
            return policy.waitPolicy().maximumDelay();
        }
        return delay;
    }

    private static void ignoreFailure(final RuntimeException exception) {
        Objects.requireNonNull(exception, "exception");
    }

    enum VerificationMaterialSourceKind {
        EXTERNALLY_MOUNTED,
        SERVER_EXPORTED
    }

    enum ReadinessState {
        UNCONFIGURED,
        WAITING_FOR_VERIFICATION_MATERIAL,
        READY,
        FAILED_CLOSED,
        STOPPED
    }

    enum ReadinessReason {
        NONE,
        UNCONFIGURED,
        MATERIAL_MISSING,
        MATERIAL_MALFORMED,
        WAIT_EXHAUSTED,
        STOPPED
    }

    enum MaterialReadStatus {
        PRESENT,
        MISSING,
        UNCONFIGURED
    }

    enum TokenVerificationStatus {
        ACCEPTED,
        REJECTED,
        NOT_READY
    }

    enum VerificationOperation {
        STORE(KappaDocumentPermission.DOCUMENT_STORE),
        READ_CURRENT(KappaDocumentPermission.DOCUMENT_READ_CURRENT),
        READ_HISTORICAL(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL),
        LIST_VERSIONS(KappaDocumentPermission.DOCUMENT_LIST_VERSIONS),
        READ_METADATA(KappaDocumentPermission.DOCUMENT_READ_METADATA),
        READ_PROJECTION(KappaDocumentPermission.DOCUMENT_READ_PROJECTION),
        READ_SNIPPET(KappaDocumentPermission.DOCUMENT_READ_SNIPPET),
        INDEX_FROM_SOURCE(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE),
        MATERIALIZE_RESULT(KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT);

        private final KappaDocumentPermission requiredPermission;

        VerificationOperation(final KappaDocumentPermission requiredPermission) {
            this.requiredPermission = Objects.requireNonNull(requiredPermission, "requiredPermission");
        }

        KappaDocumentPermission requiredPermission() {
            return requiredPermission;
        }
    }

    interface VerificationMaterialSource {

        MaterialRead read();

        static VerificationMaterialSource unconfigured() {
            return () -> MaterialRead.unconfigured();
        }

        static VerificationMaterialSource fixed(final String descriptorJson) {
            final String checked = requireDescriptorJson(descriptorJson);
            return () -> MaterialRead.present(checked);
        }

        static VerificationMaterialSource missing() {
            return () -> MaterialRead.missing();
        }

        static VerificationMaterialSource mountedFile(final Path path) {
            final Path checkedPath = Objects.requireNonNull(path, "path");
            return () -> {
                if (!Files.exists(checkedPath)) {
                    return MaterialRead.missing();
                }
                if (!Files.isRegularFile(checkedPath)) {
                    throw new IllegalArgumentException("Verification material source is not a regular file.");
                }
                try {
                    final long size = Files.size(checkedPath);
                    if (size <= 0L || size > MAX_DESCRIPTOR_BYTES) {
                        throw new IllegalArgumentException("Verification material descriptor size is invalid.");
                    }
                    return MaterialRead.present(strictUtf8(Files.readAllBytes(checkedPath)));
                } catch (final IOException exception) {
                    throw new IllegalArgumentException("Verification material source cannot be read.", exception);
                }
            };
        }
    }

    record MaterialRead(MaterialReadStatus status, String descriptorJson) {

        MaterialRead {
            status = Objects.requireNonNull(status, "status");
            if (status == MaterialReadStatus.PRESENT) {
                descriptorJson = requireDescriptorJson(descriptorJson);
            } else {
                descriptorJson = "";
            }
        }

        static MaterialRead present(final String descriptorJson) {
            return new MaterialRead(MaterialReadStatus.PRESENT, descriptorJson);
        }

        static MaterialRead missing() {
            return new MaterialRead(MaterialReadStatus.MISSING, "");
        }

        static MaterialRead unconfigured() {
            return new MaterialRead(MaterialReadStatus.UNCONFIGURED, "");
        }
    }

    record VerificationReadinessPolicy(
            VerificationMaterialSourceKind sourceKind,
            String issuer,
            String audience,
            Duration clockSkew,
            WaitPolicy waitPolicy,
            boolean requirePolicyFingerprint,
            String policyFingerprint,
            boolean requireAuthorityGeneration,
            long authorityGeneration,
            boolean requireKeyRealmFingerprint,
            String keyRealmFingerprint) {

        VerificationReadinessPolicy {
            sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
            issuer = KappaDocumentServerSecurityContext.requireToken(issuer, "issuer", 256);
            audience = KappaDocumentServerSecurityContext.requireToken(audience, "audience", 256);
            clockSkew = Objects.requireNonNull(clockSkew, "clockSkew");
            if (clockSkew.isNegative() || clockSkew.compareTo(Duration.ofMinutes(5L)) > 0) {
                throw new IllegalArgumentException("Document-server verification clock skew is invalid.");
            }
            waitPolicy = Objects.requireNonNull(waitPolicy, "waitPolicy");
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

    record WaitPolicy(
            boolean enabled,
            int maximumAttempts,
            Duration initialDelay,
            Duration maximumDelay) {

        WaitPolicy {
            if (maximumAttempts < 1 || maximumAttempts > 128) {
                throw new IllegalArgumentException("Verification material wait attempts are outside the bound.");
            }
            initialDelay = Objects.requireNonNull(initialDelay, "initialDelay");
            maximumDelay = Objects.requireNonNull(maximumDelay, "maximumDelay");
            if (initialDelay.isNegative() || initialDelay.isZero()
                    || maximumDelay.isNegative()
                    || maximumDelay.isZero()
                    || initialDelay.compareTo(maximumDelay) > 0
                    || maximumDelay.compareTo(Duration.ofMinutes(5L)) > 0) {
                throw new IllegalArgumentException("Verification material wait delay is outside the bound.");
            }
        }

        static WaitPolicy disabled() {
            return new WaitPolicy(false, 1, Duration.ofMillis(1L), Duration.ofMillis(1L));
        }
    }

    record VerificationMaterialDescriptor(
            String keyId,
            String algorithm,
            String keyPurpose,
            String issuer,
            String audience,
            byte[] publicKeyX509,
            String publicKeyFingerprint,
            String providerId,
            String providerFingerprint,
            String source,
            String status,
            String claimBoundary,
            String policyFingerprint,
            long authorityGeneration,
            String keyRealmFingerprint) {

        VerificationMaterialDescriptor {
            keyId = requireKeyId(keyId);
            algorithm = KappaDocumentServerSecurityContext.requireToken(algorithm, "algorithm", 32);
            keyPurpose = KappaDocumentServerSecurityContext.requireToken(keyPurpose, "keyPurpose", 64);
            issuer = KappaDocumentServerSecurityContext.requireToken(issuer, "issuer", 256);
            audience = KappaDocumentServerSecurityContext.requireToken(audience, "audience", 256);
            publicKeyX509 = Objects.requireNonNull(publicKeyX509, "publicKeyX509").clone();
            if (publicKeyX509.length == 0 || publicKeyX509.length > 1024) {
                throw new IllegalArgumentException("Public verification material has an invalid size.");
            }
            KappaDocumentServerVerificationReadiness.publicKey(publicKeyX509);
            publicKeyFingerprint = KappaDocumentServerSecurityContext.requireToken(
                    publicKeyFingerprint,
                    "publicKeyFingerprint",
                    KappaSha256Fingerprint.HEX_LENGTH + 16);
            final String computedFingerprint = KappaSha256Fingerprint.digest(publicKeyX509).toString();
            if (!computedFingerprint.equals(publicKeyFingerprint)) {
                throw new IllegalArgumentException("Public verification material fingerprint mismatch.");
            }
            providerId = KappaDocumentServerSecurityContext.requireToken(providerId, "providerId", 64);
            providerFingerprint = KappaDocumentServerSecurityContext.requireToken(
                    providerFingerprint,
                    "providerFingerprint",
                    KappaSha256Fingerprint.HEX_LENGTH + 32);
            source = requireDescriptorSource(source);
            status = KappaDocumentServerSecurityContext.requireToken(status, "status", 32);
            claimBoundary = KappaDocumentServerSecurityContext.requireToken(claimBoundary, "claimBoundary", 128);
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
            if (!EXPECTED_ALGORITHM.equals(algorithm)
                    || !EXPECTED_PURPOSE.equals(keyPurpose)
                    || !EXPECTED_STATUS.equals(status)) {
                throw new IllegalArgumentException("Public verification material is not usable.");
            }
        }

        public byte[] publicKeyX509() {
            return publicKeyX509.clone();
        }

        PublicKey publicKey() {
            return KappaDocumentServerVerificationReadiness.publicKey(publicKeyX509);
        }

        static VerificationMaterialDescriptor fromJson(final String json) {
            final Map<String, Object> fields = DescriptorJson.parse(requireDescriptorJson(json));
            rejectForbiddenFields(fields);
            rejectUnknownFields(fields);
            return new VerificationMaterialDescriptor(
                    requireString(fields, "kid"),
                    requireString(fields, "alg"),
                    requireString(fields, "purpose"),
                    requireString(fields, "iss"),
                    requireString(fields, "aud"),
                    decodeBase64Url(requireString(fields, "publicKeyX509"), "publicKeyX509"),
                    requireString(fields, "publicKeyFingerprint"),
                    requireString(fields, "providerId"),
                    requireString(fields, "providerFingerprint"),
                    requireString(fields, "source"),
                    requireString(fields, "status"),
                    requireString(fields, "claimBoundary"),
                    requireString(fields, "policyFingerprint"),
                    requireLong(fields, "authorityGeneration"),
                    requireString(fields, "keyRealmFingerprint"));
        }
    }

    record ReadinessReport(
            ReadinessState state,
            ReadinessReason reason,
            VerificationMaterialSourceKind sourceKind,
            int attemptCount,
            Duration nextRetryDelay,
            String keyId,
            String algorithm,
            String issuer,
            String audience,
            String publicKeyFingerprint) {

        ReadinessReport {
            state = Objects.requireNonNull(state, "state");
            reason = Objects.requireNonNull(reason, "reason");
            sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
            if (attemptCount < 0) {
                throw new IllegalArgumentException("attemptCount must be non-negative.");
            }
            nextRetryDelay = Objects.requireNonNull(nextRetryDelay, "nextRetryDelay");
            if (nextRetryDelay.isNegative()) {
                throw new IllegalArgumentException("nextRetryDelay must not be negative.");
            }
        }

        @Override
        public String toString() {
            return "ReadinessReport[state=" + state
                    + ",reason=" + reason
                    + ",sourceKind=" + sourceKind
                    + ",attemptCount=" + attemptCount
                    + ",keyId=" + safeText(keyId)
                    + ",algorithm=" + safeText(algorithm)
                    + ",issuer=" + safeText(issuer)
                    + ",audience=" + safeText(audience)
                    + ",publicKeyFingerprint=" + safeText(publicKeyFingerprint) + ']';
        }
    }

    record TokenVerificationReport(
            TokenVerificationStatus status,
            ReadinessState readinessState,
            ReadinessReason readinessReason,
            KappaDocumentServerToken.TokenRejectionReason tokenRejectionReason,
            KappaDocumentServerToken.Claims claims,
            KappaDocumentServerToken.TokenAuditSummary auditSummary) {

        TokenVerificationReport {
            status = Objects.requireNonNull(status, "status");
            readinessState = Objects.requireNonNull(readinessState, "readinessState");
            readinessReason = Objects.requireNonNull(readinessReason, "readinessReason");
            tokenRejectionReason = Objects.requireNonNull(tokenRejectionReason, "tokenRejectionReason");
        }

        static TokenVerificationReport accepted(
                final KappaDocumentServerToken.Claims claims,
                final KappaDocumentServerToken.TokenAuditSummary auditSummary) {
            return new TokenVerificationReport(
                    TokenVerificationStatus.ACCEPTED,
                    ReadinessState.READY,
                    ReadinessReason.NONE,
                    KappaDocumentServerToken.TokenRejectionReason.NONE,
                    Objects.requireNonNull(claims, "claims"),
                    Objects.requireNonNull(auditSummary, "auditSummary"));
        }

        static TokenVerificationReport rejected(
                final KappaDocumentServerToken.TokenRejectionReason tokenRejectionReason) {
            return new TokenVerificationReport(
                    TokenVerificationStatus.REJECTED,
                    ReadinessState.READY,
                    ReadinessReason.NONE,
                    tokenRejectionReason,
                    null,
                    null);
        }

        static TokenVerificationReport notReady(
                final ReadinessState readinessState,
                final ReadinessReason readinessReason) {
            return new TokenVerificationReport(
                    TokenVerificationStatus.NOT_READY,
                    readinessState,
                    readinessReason,
                    KappaDocumentServerToken.TokenRejectionReason.NONE,
                    null,
                    null);
        }

        boolean accepted() {
            return status == TokenVerificationStatus.ACCEPTED;
        }

        @Override
        public String toString() {
            if (accepted()) {
                return "TokenVerificationReport[status=ACCEPTED,tokenId=" + auditSummary.tokenId()
                        + ",tokenFingerprint=" + auditSummary.tokenFingerprint() + ']';
            }
            return "TokenVerificationReport[status=" + status
                    + ",readinessState=" + readinessState
                    + ",readinessReason=" + readinessReason
                    + ",tokenRejectionReason=" + tokenRejectionReason + ']';
        }
    }

    private record LoadedVerificationMaterial(
            boolean present,
            String keyId,
            String algorithm,
            String issuer,
            String audience,
            String publicKeyFingerprint,
            KappaDocumentServerToken.ValidationPolicy validationPolicy) {

        static LoadedVerificationMaterial absent() {
            return new LoadedVerificationMaterial(false, "", "", "", "", "", null);
        }

        static LoadedVerificationMaterial from(
                final VerificationMaterialDescriptor descriptor,
                final VerificationReadinessPolicy policy) {
            if (!policy.issuer().equals(descriptor.issuer())) {
                throw new IllegalArgumentException("Verification material issuer is incompatible.");
            }
            if (!policy.audience().equals(descriptor.audience())) {
                throw new IllegalArgumentException("Verification material audience is incompatible.");
            }
            if (!descriptorSourceFor(policy.sourceKind()).equals(descriptor.source())) {
                throw new IllegalArgumentException("Verification material source classification is incompatible.");
            }
            if (policy.requirePolicyFingerprint()
                    && !policy.policyFingerprint().equals(descriptor.policyFingerprint())) {
                throw new IllegalArgumentException("Verification material policy fingerprint is incompatible.");
            }
            if (policy.requireAuthorityGeneration()
                    && policy.authorityGeneration() != descriptor.authorityGeneration()) {
                throw new IllegalArgumentException("Verification material authority generation is incompatible.");
            }
            if (policy.requireKeyRealmFingerprint()
                    && !policy.keyRealmFingerprint().equals(descriptor.keyRealmFingerprint())) {
                throw new IllegalArgumentException("Verification material key realm is incompatible.");
            }
            final KappaDocumentServerToken.DocumentServerTokenKeySet keySet =
                    new KappaDocumentServerToken.DocumentServerTokenKeySet(Map.of(
                            descriptor.keyId(),
                            descriptor.publicKey()));
            final KappaDocumentServerToken.ValidationPolicy validationPolicy =
                    new KappaDocumentServerToken.ValidationPolicy(
                            policy.issuer(),
                            policy.audience(),
                            keySet,
                            policy.clockSkew(),
                            policy.requirePolicyFingerprint(),
                            policy.policyFingerprint(),
                            policy.requireAuthorityGeneration(),
                            policy.authorityGeneration(),
                            policy.requireKeyRealmFingerprint(),
                            policy.keyRealmFingerprint());
            return new LoadedVerificationMaterial(
                    true,
                    descriptor.keyId(),
                    descriptor.algorithm(),
                    descriptor.issuer(),
                    descriptor.audience(),
                    descriptor.publicKeyFingerprint(),
                    validationPolicy);
        }
    }

    private static void rejectForbiddenFields(final Map<String, Object> fields) {
        for (final String name : Set.of(
                "privateKey",
                "privateKeyPkcs8",
                "privateKeyMaterial",
                "seed",
                "secret",
                "token",
                "bearer",
                "cookie")) {
            if (fields.containsKey(name)) {
                throw new IllegalArgumentException("Verification material contains forbidden private data.");
            }
        }
    }

    private static void rejectUnknownFields(final Map<String, Object> fields) {
        final Set<String> allowed = Set.of(
                "kid",
                "alg",
                "purpose",
                "iss",
                "aud",
                "publicKeyX509",
                "publicKeyFingerprint",
                "providerId",
                "providerFingerprint",
                "source",
                "status",
                "claimBoundary",
                "policyFingerprint",
                "authorityGeneration",
                "keyRealmFingerprint");
        for (final String name : fields.keySet()) {
            if (!allowed.contains(name)) {
                throw new IllegalArgumentException("Verification material contains an unsupported field.");
            }
        }
    }

    private static String requireString(final Map<String, Object> fields, final String name) {
        final Object value = fields.get(name);
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("Verification material field is missing or malformed.");
        }
        return KappaDocumentServerSecurityContext.requireToken(text, name, 512);
    }

    private static long requireLong(final Map<String, Object> fields, final String name) {
        final Object value = fields.get(name);
        if (!(value instanceof Long number) || number < 0L) {
            throw new IllegalArgumentException("Verification material numeric field is missing or malformed.");
        }
        return number;
    }

    private static PublicKey publicKey(final byte[] publicKeyX509) {
        try {
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(publicKeyX509));
        } catch (final GeneralSecurityException exception) {
            throw new IllegalArgumentException("Public verification material is not an Ed25519 public key.", exception);
        }
    }

    private static String requireDescriptorJson(final String value) {
        final String text = KappaDocumentServerSecurityContext.requireToken(
                value,
                "verificationMaterial",
                MAX_DESCRIPTOR_BYTES);
        if (!text.startsWith("{") || !text.endsWith("}")) {
            throw new IllegalArgumentException("Verification material descriptor must be a JSON object.");
        }
        return text;
    }

    private static String requireKeyId(final String value) {
        final String keyId = KappaDocumentServerSecurityContext.requireToken(value, "kid", 128);
        if (keyId.startsWith(".")
                || keyId.endsWith(".")
                || keyId.contains("..")
                || keyId.contains("/")
                || keyId.contains("\\")) {
            throw new IllegalArgumentException("Verification material key id is unsafe.");
        }
        for (int index = 0; index < keyId.length(); index++) {
            final char character = keyId.charAt(index);
            final boolean safe = character >= 'A' && character <= 'Z'
                    || character >= 'a' && character <= 'z'
                    || character >= '0' && character <= '9'
                    || character == '-'
                    || character == '_'
                    || character == '.';
            if (!safe || Character.isWhitespace(character) || Character.isISOControl(character)) {
                throw new IllegalArgumentException("Verification material key id is unsafe.");
            }
        }
        return keyId;
    }

    private static String requireDescriptorSource(final String value) {
        final String descriptorSource = KappaDocumentServerSecurityContext.requireToken(value, "source", 64);
        if (!descriptorSourceFor(VerificationMaterialSourceKind.EXTERNALLY_MOUNTED).equals(descriptorSource)
                && !descriptorSourceFor(VerificationMaterialSourceKind.SERVER_EXPORTED).equals(descriptorSource)) {
            throw new IllegalArgumentException("Verification material source classification is unsupported.");
        }
        return descriptorSource;
    }

    private static String descriptorSourceFor(final VerificationMaterialSourceKind sourceKind) {
        return switch (Objects.requireNonNull(sourceKind, "sourceKind")) {
            case EXTERNALLY_MOUNTED -> "EXTERNALLY_MOUNTED";
            case SERVER_EXPORTED -> "SERVER_EXPORTED";
        };
    }

    private static String strictUtf8(final byte[] bytes) {
        final byte[] copy = Objects.requireNonNull(bytes, "bytes").clone();
        if (copy.length == 0 || copy.length > MAX_DESCRIPTOR_BYTES) {
            throw new IllegalArgumentException("Verification material descriptor size is invalid.");
        }
        final CharsetDecoder decoder = StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(copy)).toString();
        } catch (final CharacterCodingException exception) {
            throw new IllegalArgumentException("Verification material descriptor is not strict UTF-8.", exception);
        }
    }

    private static byte[] decodeBase64Url(final String value, final String name) {
        final String segment = KappaDocumentServerSecurityContext.requireToken(value, name, 8192);
        if (segment.length() % 4 == 1) {
            throw new IllegalArgumentException("Verification material base64url length is invalid.");
        }
        for (int index = 0; index < segment.length(); index++) {
            final char character = segment.charAt(index);
            if (!isBase64UrlCharacter(character)) {
                throw new IllegalArgumentException("Verification material base64url data is invalid.");
            }
        }
        final byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(segment);
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException("Verification material base64url data is malformed.", exception);
        }
        final String canonical = Base64.getUrlEncoder().withoutPadding().encodeToString(decoded);
        if (!canonical.equals(segment)) {
            throw new IllegalArgumentException("Verification material base64url data is not canonical.");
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

    private static String safeText(final String value) {
        if (value == null) {
            return "absent";
        }
        return value;
    }

    private static final class DescriptorJson {

        private final String input;
        private int offset;

        private DescriptorJson(final String input) {
            this.input = Objects.requireNonNull(input, "input");
        }

        static Map<String, Object> parse(final String json) {
            final DescriptorJson parser = new DescriptorJson(json);
            final Map<String, Object> fields = parser.readObject();
            parser.skipWhitespace();
            if (!parser.atEnd()) {
                throw new IllegalArgumentException("Unexpected token after verification material JSON.");
            }
            return fields;
        }

        private Map<String, Object> readObject() {
            expect('{');
            final LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                offset++;
                return fields;
            }
            while (true) {
                final String name = readString();
                skipWhitespace();
                expect(':');
                final Object value = readValue();
                if (fields.containsKey(name)) {
                    throw new IllegalArgumentException("Duplicate verification material JSON member.");
                }
                fields.put(name, value);
                skipWhitespace();
                if (peek('}')) {
                    offset++;
                    return fields;
                }
                expect(',');
            }
        }

        private Object readValue() {
            skipWhitespace();
            if (peek('"')) {
                return readString();
            }
            return readNumber();
        }

        private Long readNumber() {
            skipWhitespace();
            final int start = offset;
            while (!atEnd()) {
                final char character = input.charAt(offset);
                if (character < '0' || character > '9') {
                    break;
                }
                offset++;
            }
            if (start == offset) {
                throw new IllegalArgumentException("Expected verification material JSON number.");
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
                        throw new IllegalArgumentException("Verification material JSON string is invalid.");
                    }
                    builder.append(character);
                }
            }
            throw new IllegalArgumentException("Unterminated verification material JSON string.");
        }

        private char readEscape() {
            if (atEnd()) {
                throw new IllegalArgumentException("Unterminated verification material JSON escape.");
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
                default -> throw new IllegalArgumentException("Unsupported verification material JSON escape.");
            };
        }

        private char readUnicodeEscape() {
            if (offset + 4 > input.length()) {
                throw new IllegalArgumentException("Incomplete verification material JSON unicode escape.");
            }
            final int value = Integer.parseInt(input.substring(offset, offset + 4), 16);
            offset += 4;
            return (char) value;
        }

        private void expect(final char expected) {
            skipWhitespace();
            if (atEnd() || input.charAt(offset) != expected) {
                throw new IllegalArgumentException("Unexpected verification material JSON token.");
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
}
