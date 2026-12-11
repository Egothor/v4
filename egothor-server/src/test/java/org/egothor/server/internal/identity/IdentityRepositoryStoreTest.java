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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the T6a local identity repository store, codec, and validation model.
 */
final class IdentityRepositoryStoreTest {

    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String SECOND_SUBJECT_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final String SHA_A = "sha256:" + "a".repeat(64);
    private static final String SHA_B = "sha256:" + "b".repeat(64);
    private static final String SHA_C = "sha256:" + "c".repeat(64);
    private static final String SHA_D = "sha256:" + "d".repeat(64);
    private static final String SHA_E = "sha256:" + "e".repeat(64);
    private static final String SHA_F = "sha256:" + "f".repeat(64);
    private static final String SALT = "0123456789abcdef0123456789abcdef";
    private static final String NOW = "2026-06-04T00:00:00Z";

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies repository initialization creates the expected local security file.
     */
    @Test
    void emptyRepositoryInitializationCreatesValidRepository() {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory);

        final IdentityRepositorySnapshot snapshot = repository.initializeIfAbsent();
        final IdentityRepositorySnapshot loaded = repository.load();

        assertTrue(Files.isRegularFile(repository.identityFile()));
        assertTrue(repository.identityFile().endsWith(Path.of("security", "identity.json")));
        assertTrue(snapshot.repositoryId().startsWith("idr-"));
        assertEquals(0L, snapshot.sequence());
        assertEquals(snapshot, loaded);
    }

    /**
     * Verifies save/load round-trip and stale sequence rejection.
     */
    @Test
    void loadSaveRoundTripAndStaleWriteRejectionWork() {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory);
        final IdentityRepositorySnapshot initial = repository.initializeIfAbsent();

        final IdentityRepositorySnapshot stored = repository.store(initial.withRole(role("admin-role", true)));
        final IdentityRepositorySnapshot stale = initial.withGroup(group("ops-group", true));

        assertEquals(1L, stored.sequence());
        assertEquals(stored, repository.load());
        assertThrows(IdentityRepositoryFormatException.class, () -> repository.store(stale));
    }

    /**
     * Verifies stale writes are rejected across distinct repository objects in the same JVM.
     */
    @Test
    void sharedInProcessLockRejectsStaleSnapshotsAcrossRepositoryInstances() {
        final FileIdentityRepository firstRepository = new FileIdentityRepository(temporaryDirectory);
        final FileIdentityRepository secondRepository = new FileIdentityRepository(temporaryDirectory);
        final IdentityRepositorySnapshot initial = firstRepository.initializeIfAbsent();
        final IdentityRepositorySnapshot staleFromSecondRepository = secondRepository.load();

        final IdentityRepositorySnapshot firstCommit =
                firstRepository.store(initial.withGroup(group("ops-group", false)));
        final IdentityRepositorySnapshot staleUpdate = staleFromSecondRepository.withRole(role("reader-role", false));

        assertThrows(IdentityRepositoryFormatException.class, () -> secondRepository.store(staleUpdate));
        assertEquals(firstCommit, firstRepository.load());
        assertEquals(List.of(group("ops-group", false)), firstRepository.load().groups());
        assertTrue(firstRepository.load().roles().isEmpty());
    }

    /**
     * Verifies equivalent snapshots serialize deterministically independent of input order.
     */
    @Test
    void deterministicSerializationSortsRecordsAndSets() {
        final IdentityRepositoryCodec codec = new IdentityRepositoryCodec();
        final String repositoryId = "idr-33333333-3333-3333-3333-333333333333";
        final IdentityRepositorySnapshot first = new IdentityRepositorySnapshot(
                repositoryId,
                7L,
                List.of(subject(false), subject(SECOND_SUBJECT_ID, false)),
                List.of(group("zeta-group", true), group("alpha-group", true)),
                List.of(role("zeta-role", true), role("alpha-role", true)),
                List.of(credential("zeta-credential", SUBJECT_ID, false),
                        credential("alpha-credential", SUBJECT_ID, false)),
                List.of(),
                List.of(provider("zeta-provider", true), provider("alpha-provider", true)),
                List.of(mapping("zeta-mapping", "zeta-provider", SUBJECT_ID, false),
                        mapping("alpha-mapping", "alpha-provider", SUBJECT_ID, false)));
        final IdentityRepositorySnapshot second = new IdentityRepositorySnapshot(
                repositoryId,
                7L,
                List.of(subject(SECOND_SUBJECT_ID, false), subject(false)),
                List.of(group("alpha-group", true), group("zeta-group", true)),
                List.of(role("alpha-role", true), role("zeta-role", true)),
                List.of(credential("alpha-credential", SUBJECT_ID, false),
                        credential("zeta-credential", SUBJECT_ID, false)),
                List.of(),
                List.of(provider("alpha-provider", true), provider("zeta-provider", true)),
                List.of(mapping("alpha-mapping", "alpha-provider", SUBJECT_ID, false),
                        mapping("zeta-mapping", "zeta-provider", SUBJECT_ID, false)));

        assertEquals(codec.encode(first), codec.encode(second));
    }

    /**
     * Verifies checksum, malformed JSON, unsupported version, and unknown-field failures.
     */
    @Test
    void malformedRepositoryFilesFailClosed() throws IOException {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory);
        final IdentityRepositorySnapshot initialized = repository.initializeIfAbsent();
        final String content = Files.readString(repository.identityFile(), StandardCharsets.UTF_8);

        Files.writeString(
                repository.identityFile(),
                content.replace("\"checksum\":\"sha256:", "\"checksum\":\"sha256:0"),
                StandardCharsets.UTF_8);
        assertThrows(IdentityRepositoryFormatException.class, repository::load);

        Files.writeString(repository.identityFile(), "{\"format\":\"egothor", StandardCharsets.UTF_8);
        assertThrows(IdentityRepositoryFormatException.class, repository::load);

        Files.writeString(repository.identityFile(), "{not-json}", StandardCharsets.UTF_8);
        assertThrows(IdentityRepositoryFormatException.class, repository::load);

        final String valid = new IdentityRepositoryCodec().encode(IdentityRepositorySnapshot.createEmpty());
        Files.writeString(repository.identityFile(), valid, StandardCharsets.UTF_8);
        Files.writeString(
                repository.identityFile(),
                valid.replace(
                        "\"version\":" + IdentityRepositorySnapshot.VERSION,
                        "\"version\":9"),
                StandardCharsets.UTF_8);
        assertThrows(IdentityRepositoryFormatException.class, repository::load);

        Files.writeString(repository.identityFile(), valid.replace("{", "{\"unexpected\":true,"),
                StandardCharsets.UTF_8);
        assertThrows(IdentityRepositoryFormatException.class, repository::load);

        final String active = new IdentityRepositoryCodec().encode(initialized);
        Files.writeString(
                repository.identityFile(),
                active.replace(initialized.repositoryId(), "idr-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),
                StandardCharsets.UTF_8);
        assertThrows(IdentityRepositoryFormatException.class, repository::load);

        Files.writeString(
                repository.identityFile(),
                active.replace("\"sequence\":0", "\"sequence\":1"),
                StandardCharsets.UTF_8);
        assertThrows(IdentityRepositoryFormatException.class, repository::load);
    }

    /**
     * Verifies the T6b identity repository schema is versioned instead of silently changing v1.
     */
    @Test
    void t6bSchemaVersionRejectsOldV1AndRequiresLocalPasswordSection() {
        final IdentityRepositoryCodec codec = new IdentityRepositoryCodec();
        final IdentityRepositorySnapshot empty = IdentityRepositorySnapshot.createEmpty();
        final String current = codec.encode(empty);
        final String oldV1WithoutLocalPasswords = current
                .replace(
                        "\"version\":" + IdentityRepositorySnapshot.VERSION,
                        "\"version\":1")
                .replace("\"localPasswordCredentials\":[],", "");
        final String currentWithoutLocalPasswords = current.replace("\"localPasswordCredentials\":[],", "");

        assertEquals(empty, codec.decode(current));
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> codec.decode(oldV1WithoutLocalPasswords));
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> codec.decode(currentWithoutLocalPasswords));
    }

    /**
     * Verifies deeply nested JSON fails closed without relying on JVM stack overflow behavior.
     */
    @Test
    void tooDeepJsonFailsClosedWithControlledException() {
        final int nestingDepth = IdentityValidation.MAX_JSON_NESTING_DEPTH + 4;
        final String nestedValue = "[".repeat(nestingDepth) + "0" + "]".repeat(nestingDepth);
        final String content = "{\"format\":" + nestedValue + "}";

        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositoryCodec().decode(content));
    }

    /**
     * Verifies escaped JSON strings reject invalid Unicode scalar values.
     */
    @Test
    void escapedLoneSurrogatesFailClosed() {
        final IdentityRepositoryCodec codec = new IdentityRepositoryCodec();

        assertThrows(IdentityRepositoryFormatException.class, () -> codec.decode("{\"format\":\"\\uD800\"}"));
        assertThrows(IdentityRepositoryFormatException.class, () -> codec.decode("{\"format\":\"\\uDE00\"}"));
    }

    /**
     * Verifies valid non-BMP Unicode scalar values are accepted and canonicalized.
     */
    @Test
    void validSurrogatePairRoundTripsFromEscapedJson() {
        final IdentityRepositoryCodec codec = new IdentityRepositoryCodec();
        final String emoji = new String(Character.toChars(0x1F600));
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                "idr-92929292-9292-9292-9292-929292929292",
                0L,
                List.of(subjectWithDisplayName("Unicode " + emoji + " Subject")),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
        final String escapedContent = codec.encode(snapshot).replace(emoji, "\\uD83D\\uDE00");

        assertEquals(snapshot, codec.decode(escapedContent));
        assertEquals(snapshot, codec.decode(codec.encode(snapshot)));
    }

    /**
     * Verifies direct Java model strings reject invalid Unicode scalar values before publication.
     */
    @Test
    void directModelLoneSurrogatesFailValidation() {
        final String loneHighSurrogate = String.valueOf(Character.highSurrogate(0x1F600));
        final String loneLowSurrogate = String.valueOf(Character.lowSurrogate(0x1F600));

        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> subjectWithDisplayName("Invalid " + loneHighSurrogate + " Subject"));
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> subjectWithDisplayName("Invalid " + loneLowSurrogate + " Subject"));
    }

    /**
     * Verifies existing control-character rejection remains active.
     */
    @Test
    void controlCharactersRemainRejected() {
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> subjectWithDisplayName("Invalid\nSubject"));
    }

    /**
     * Verifies abandoned temporary files are ignored and never treated as active state.
     */
    @Test
    void temporaryIdentityFileIsIgnoredAsActive() throws IOException {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory);
        Files.createDirectories(repository.identityFile().getParent());
        Files.writeString(
                repository.identityFile().getParent().resolve("identity-abandoned.tmp"),
                "{malformed}",
                StandardCharsets.UTF_8);

        final IdentityRepositorySnapshot snapshot = repository.initializeIfAbsent();

        assertTrue(Files.isRegularFile(repository.identityFile()));
        assertEquals(snapshot, repository.load());
    }

    /**
     * Verifies explicit snapshot stores reject incompatible repository ids.
     */
    @Test
    void repositoryIdMismatchIsRejectedBySerializedStorePath() {
        final FileIdentityRepository repository = initializedRepository();
        final IdentityRepositorySnapshot active = repository.load();
        final IdentityRepositorySnapshot incompatible = new IdentityRepositorySnapshot(
                "idr-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                active.sequence(),
                active.subjects(),
                active.groups(),
                active.roles(),
                active.apiKeyCredentials(),
                active.localPasswordCredentials(),
                active.externalProviders(),
                active.externalMappings());

        assertThrows(IdentityRepositoryFormatException.class, () -> repository.store(incompatible));
    }

    /**
     * Verifies subject, group, role, assignment, update, and disable operations.
     */
    @Test
    void subjectGroupRoleOperationsWorkAndValidateReferences() {
        final FileIdentityRepository repository = initializedRepository();

        repository.createGroup(group("ops-group", true));
        repository.createRole(role("reader-role", true));
        repository.createSubject(subject(false));
        repository.assignRoleToSubject(SUBJECT_ID, "reader-role");
        final IdentityRepositorySnapshot assigned = repository.assignSubjectToGroup(SUBJECT_ID, "ops-group");
        final IdentitySubjectRecord enabled = assigned.subject(SUBJECT_ID).withEnabled(true);
        repository.updateSubject(enabled);

        assertTrue(repository.findSubject(SUBJECT_ID).orElseThrow().enabled());
        assertEquals(List.of("reader-role"), repository.findSubject(SUBJECT_ID).orElseThrow().roleIds());
        assertEquals(List.of("ops-group"), repository.findSubject(SUBJECT_ID).orElseThrow().groupIds());
        assertEquals(7L, repository.disableSubject(SUBJECT_ID).sequence());
        assertFalse(repository.findSubject(SUBJECT_ID).orElseThrow().enabled());

        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-44444444-4444-4444-4444-444444444444",
                0L,
                List.of(subjectWithRoles(true, List.of("missing-role"))),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of()));
        assertThrows(IdentityRepositoryFormatException.class, () -> subjectWithId("not-a-subject"));
        assertThrows(IdentityRepositoryFormatException.class, () -> group("Ops Group", true));
    }

    /**
     * Verifies configurable role permissions are fixed enum values and duplicate ids fail.
     */
    @Test
    void rolesUseFixedPermissionsAndRejectDuplicates() {
        final IdentityRoleRecord role = role("security-admin", true);
        final List<IdentityRoleRecord> tooManyRoles = new java.util.ArrayList<>(
                IdentityValidation.MAX_RECORDS_PER_SECTION + 1);
        for (int index = 0; index <= IdentityValidation.MAX_RECORDS_PER_SECTION; index++) {
            tooManyRoles.add(role("role-" + index, false));
        }

        assertEquals(List.of(IdentityPermission.IDENTITY_MANAGE, IdentityPermission.SECURITY_ADMIN),
                role.permissions());
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRoleRecord(
                "security-admin",
                true,
                "Security Admin",
                null,
                List.of(IdentityPermission.SECURITY_ADMIN, IdentityPermission.SECURITY_ADMIN)));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-55555555-5555-5555-5555-555555555555",
                0L,
                List.of(),
                List.of(),
                List.of(role("admin-role", true), role("admin-role", true)),
                List.of(),
                List.of(),
                List.of(),
                List.of()));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-56565656-5656-5656-5656-565656565656",
                0L,
                List.of(),
                List.of(),
                tooManyRoles,
                List.of(),
                List.of(),
                List.of(),
                List.of()));
    }

    /**
     * Verifies extension attributes are bounded, safe, and cannot override critical fields.
     */
    @Test
    void extensionAttributesAreValidated() {
        final java.util.HashMap<String, String> oversizedAttributes = new java.util.HashMap<>();
        for (int index = 0; index <= IdentityValidation.MAX_EXTENSION_ATTRIBUTES; index++) {
            oversizedAttributes.put("attr." + index, "value");
        }
        final java.util.ArrayList<String> oversizedAliases = new java.util.ArrayList<>(
                IdentityValidation.MAX_LIST_VALUES + 1);
        for (int index = 0; index <= IdentityValidation.MAX_LIST_VALUES; index++) {
            oversizedAliases.add("local:alias-" + index);
        }

        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentitySubjectRecord(
                SUBJECT_ID,
                false,
                "Subject",
                null,
                "domain-alpha",
                "PUBLIC",
                0,
                List.of(),
                "LOW",
                0,
                List.of(),
                List.of(),
                List.of(),
                Map.of("subjectid", "override")));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityGroupRecord(
                "ops-group",
                true,
                "Ops",
                null,
                Map.of("note", "raw:secret")));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityGroupRecord(
                "ops-group",
                true,
                "Ops",
                null,
                oversizedAttributes));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentitySubjectRecord(
                SUBJECT_ID,
                false,
                "Subject",
                null,
                "domain-alpha",
                "PUBLIC",
                0,
                List.of(),
                "LOW",
                0,
                List.of(),
                List.of(),
                oversizedAliases,
                Map.of()));
    }

    /**
     * Verifies API-key credential records persist verifier metadata only and redact diagnostics.
     */
    @Test
    void apiKeyCredentialRecordsValidateAndRedact() {
        final FileIdentityRepository repository = initializedRepository();
        repository.createSubject(subject(false));
        final IdentityRepositorySnapshot withCredential =
                repository.createApiKeyCredential(credential("api-cred", SUBJECT_ID, false));
        final String encoded = new IdentityRepositoryCodec().encode(withCredential);

        assertTrue(encoded.contains("\"verifierValue\":\"" + SHA_A + "\""));
        assertFalse(encoded.contains("plaintext-api-key"));
        assertThrows(IdentityRepositoryFormatException.class,
                () -> credentialWithSecretRef("api-cred", "term-hash-key"));
        assertThrows(IdentityRepositoryFormatException.class,
                () -> credentialWithSalt("api-cred", ""));
        assertThrows(IdentityRepositoryFormatException.class,
                () -> credentialWithVerifier("api-cred", "sha256:not-a-tag"));
        assertThrows(IdentityRepositoryFormatException.class, () -> new ApiKeyCredentialRecord(
                "api-cred",
                SUBJECT_ID,
                false,
                "2027-06-04T00:00:00Z",
                "2026-06-04T00:00:00Z",
                "HMAC_SHA256_FULL",
                1,
                "api-key-primary",
                SALT,
                SHA_A));
        assertThrows(IdentityRepositoryFormatException.class, () -> new ApiKeyCredentialRecord(
                "api-cred",
                SUBJECT_ID,
                false,
                null,
                null,
                "HMAC_SHA256_FULL",
                2,
                "api-key-primary",
                SALT,
                SHA_A));
        assertFalse(credential("api-cred", SUBJECT_ID, false).toString().contains(SHA_A));

        repository.updateApiKeyCredential(credential("api-cred", SUBJECT_ID, false).withEnabled(false));
        repository.disableApiKeyCredential("api-cred");

        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-66666666-6666-6666-6666-666666666666",
                0L,
                List.of(),
                List.of(),
                List.of(),
                List.of(credential("enabled-cred", SUBJECT_ID, true)),
                List.of(),
                List.of(),
                List.of()));
    }

    /**
     * Verifies local-account recovery records persist verifier-only state and fail closed.
     */
    @Test
    void localAccountRecoveryRecordsSerializeVerifierOnlyAndFailClosed() {
        final IdentityRepositoryCodec codec = new IdentityRepositoryCodec();
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                "idr-62626262-6262-6262-6262-626262626262",
                0L,
                List.of(subjectWithContact(true, "alice@example.test")),
                List.of(),
                List.of(),
                List.of(),
                List.of(localPasswordCredential("local-credential-primary", SUBJECT_ID, true)),
                List.of(provider("local-provider", true)),
                List.of(),
                List.of(),
                List.of(recoveryRecord(true, null)));

        final String encoded = codec.encode(snapshot);
        final IdentityRepositorySnapshot decoded = codec.decode(encoded);

        assertEquals(snapshot, decoded);
        assertTrue(encoded.contains("\"contactValue\":\"alice@example.test\""));
        assertTrue(encoded.contains("\"localAccountRecoveries\""));
        assertTrue(encoded.contains("\"recoveryVerifier\":\"" + SHA_B + "\""));
        assertFalse(encoded.contains("plaintext-recovery-secret"));
        assertFalse(decoded.toString().contains("plaintext-recovery-secret"));
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> codec.decode(encoded.replace(SHA_B, "sha256:not-a-verifier")));
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> codec.decode(encoded.replace("alice@example.test", "not-a-contact")));
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> new IdentityRepositorySnapshot(
                        "idr-63636363-6363-6363-6363-636363636363",
                        0L,
                        List.of(subjectWithContact(true, "alice@example.test")),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(localPasswordCredential("local-credential-primary", SUBJECT_ID, true)),
                        List.of(provider("local-provider", true)),
                        List.of(),
                        List.of(),
                        List.of(recoveryRecord(true, "2026-06-04T00:00:00Z"))));
        assertThrows(
                IdentityRepositoryFormatException.class,
                () -> recoveryRecordWithWindow("2027-06-04T00:00:00Z", "2026-06-04T00:00:00Z"));
    }

    /**
     * Verifies disabling a subject invalidates active recovery and keeps service accounts valid.
     */
    @Test
    void disablingSubjectInvalidatesRecoveryAndNoContactAccountsRemainValid() {
        final FileIdentityRepository repository = initializedRepository();
        repository.createExternalProvider(provider("local-provider", true));
        repository.createSubject(subjectWithContact(true, "alice@example.test"));
        repository.createLocalPasswordCredential(localPasswordCredential("local-credential-primary", SUBJECT_ID, true));
        repository.store(repository.load().withLocalAccountRecovery(recoveryRecord(true, null)));

        final IdentityRepositorySnapshot disabled = repository.disableSubject(SUBJECT_ID);
        final LocalAccountRecoveryRecord recovery = disabled.localAccountRecoveries().getFirst();

        assertFalse(disabled.subject(SUBJECT_ID).enabled());
        assertFalse(recovery.enabled());
        assertEquals("1970-01-01T00:00:00Z", recovery.invalidatedAt());
        assertEquals(disabled, repository.load());
        assertNotNull(new IdentityRepositorySnapshot(
                "idr-64646464-6464-6464-6464-646464646464",
                0L,
                List.of(subject(false)),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of()));
    }

    /**
     * Verifies local password credential verifier versions fail closed.
     */
    @Test
    void localPasswordCredentialRecordRejectsUnsupportedVerifierVersion() {
        assertThrows(IdentityRepositoryFormatException.class, () -> new LocalPasswordCredentialRecord(
                "local-credential-primary",
                "local-provider",
                "alice",
                SUBJECT_ID,
                true,
                null,
                null,
                "PBKDF2WithHmacSHA256",
                2,
                LocalPasswordCredentialRecord.minimumPbkdf2Iterations(),
                SALT,
                SHA_A,
                "TOTP",
                "mfa-totp-primary",
                "HmacSHA1",
                6,
                30,
                1));
    }

    /**
     * Verifies external provider descriptors and inventory entries are extensible and redacted.
     */
    @Test
    void externalProviderDescriptorsAndInventoryValidateAndRedact() {
        final ExternalProviderDescriptorRecord oidc = provider("oidc-main", true);
        final ExternalProviderDescriptorRecord custom = new ExternalProviderDescriptorRecord(
                "custom-provider",
                true,
                "custom-implementation",
                "1.0.0",
                "enterprise-custom-sso",
                "custom-evidence-v1",
                true,
                false,
                Map.of("policy.mode", "strict"),
                SHA_B,
                SHA_C,
                List.of("CUSTOM_ASSERTION"));
        final ExternalProviderDescriptorRecord development = new ExternalProviderDescriptorRecord(
                "dev-trusted",
                true,
                "development-trusted-name",
                "1.0.0",
                "development-trusted-name",
                "trusted-name-v1",
                false,
                true,
                Map.of("policy.mode", "development"),
                SHA_D,
                SHA_E,
                List.of("TRUSTED_NAME"));

        assertEquals("enterprise-custom-sso", custom.providerKindId());
        assertTrue(development.developmentOnly());
        assertFalse(oidc.toString().contains(SHA_B));
        assertFalse(oidc.inventoryEntry(ProviderInventoryStatus.ENABLED).toString().contains(SHA_B));
        assertThrows(IdentityRepositoryFormatException.class, () -> new ExternalProviderDescriptorRecord(
                "bad-provider",
                true,
                "impl",
                null,
                "kind",
                "schema",
                true,
                true,
                Map.of(),
                SHA_B,
                SHA_C,
                List.of("OIDC")));
        assertThrows(IdentityRepositoryFormatException.class, () -> new ExternalProviderDescriptorRecord(
                "bad-provider",
                true,
                "impl",
                null,
                "kind",
                "schema",
                true,
                false,
                Map.of(),
                "",
                SHA_C,
                List.of("OIDC")));
    }

    /**
     * Verifies external mappings resolve only existing records and fail closed on ambiguity.
     */
    @Test
    void externalMappingsResolveAndRejectMissingOrAmbiguousReferences() {
        final FileIdentityRepository repository = initializedRepository();
        repository.createRole(role("reader-role", true));
        repository.createSubject(subjectWithRoles(true, List.of("reader-role")));
        repository.createExternalProvider(provider("oidc-main", true));
        repository.createExternalMapping(mapping("oidc-map", "oidc-main", SUBJECT_ID, true));

        assertTrue(repository.resolveExternalMapping("oidc-main", "alice@example.com").isPresent());
        assertTrue(repository.resolveExternalMapping("oidc-main", "missing@example.com").isEmpty());

        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-77777777-7777-7777-7777-777777777777",
                0L,
                List.of(subjectWithRoles(true, List.of("reader-role"))),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(provider("oidc-main", true)),
                List.of(
                        mapping("first-map", "oidc-main", SUBJECT_ID, true),
                        mapping("second-map", "oidc-main", SUBJECT_ID, true))));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-88888888-8888-8888-8888-888888888888",
                0L,
                List.of(subjectWithRoles(true, List.of("reader-role"))),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(),
                List.of(mapping("missing-provider-map", "oidc-main", SUBJECT_ID, true))));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-89898989-8989-8989-8989-898989898989",
                0L,
                List.of(subjectWithRoles(true, List.of("reader-role"))),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(provider("oidc-main", true)),
                List.of(mappingWithEvidence(
                        "wrong-schema-map",
                        "oidc-main",
                        SUBJECT_ID,
                        true,
                        evidenceWithSchemaAndKind("saml-normalized-v1", "OIDC_SUBJECT")))));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-90909090-9090-9090-9090-909090909090",
                0L,
                List.of(subjectWithRoles(true, List.of("reader-role"))),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(provider("oidc-main", true)),
                List.of(mappingWithEvidence(
                        "wrong-kind-map",
                        "oidc-main",
                        SUBJECT_ID,
                        true,
                        evidenceWithSchemaAndKind("oidc-normalized-v1", "SAML2_SUBJECT")))));
        assertNotNull(new IdentityRepositorySnapshot(
                "idr-95959595-9595-9595-9595-959595959595",
                0L,
                List.of(subjectWithRoles(true, List.of("reader-role"))),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(providerWithRequiredEvidencePolicy("fingerprint-main", true)),
                List.of(mappingWithEvidence(
                        "matching-fingerprint-map",
                        "fingerprint-main",
                        SUBJECT_ID,
                        true,
                        evidenceWithPolicySummaries("fingerprint-main", SHA_D, SHA_E)))));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-96969696-9696-9696-9696-969696969696",
                0L,
                List.of(subjectWithRoles(true, List.of("reader-role"))),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(providerWithRequiredEvidencePolicy("fingerprint-main", true)),
                List.of(mappingWithEvidence(
                        "wrong-trust-anchor-map",
                        "fingerprint-main",
                        SUBJECT_ID,
                        true,
                        evidenceWithPolicySummaries("fingerprint-main", SHA_A, SHA_E)))));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-97979797-9797-9797-9797-979797979797",
                0L,
                List.of(subjectWithRoles(true, List.of("reader-role"))),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(providerWithRequiredEvidencePolicy("fingerprint-main", true)),
                List.of(mappingWithEvidence(
                        "wrong-certificate-map",
                        "fingerprint-main",
                        SUBJECT_ID,
                        true,
                        evidenceWithPolicySummaries("fingerprint-main", SHA_D, SHA_A)))));
    }

    /**
     * Verifies external enrollment policies and pending records persist as bounded safe metadata.
     */
    @Test
    void externalEnrollmentPoliciesAndPendingRecordsRoundTripSafely() throws IOException {
        final FileIdentityRepository repository = initializedRepository();
        repository.createExternalProvider(provider("oidc-main", true));

        final ExternalEnrollmentPolicyRecord policy = enrollmentPolicy("policy-primary");
        final ExternalEnrollmentPolicyRecord disabledPolicy = enrollmentPolicy("policy-disabled")
                .withEnabled(false, SUBJECT_ID, NOW, SHA_B);
        final PendingExternalEnrollmentRecord pending = pendingEnrollment("enr-primary");
        final PendingExternalEnrollmentRecord expired = pendingEnrollment("enr-expired")
                .withDecision(PendingExternalEnrollmentState.EXPIRED, SUBJECT_ID, NOW, "EXPIRED");
        repository.updateExternalEnrollmentPolicy(policy);
        repository.updateExternalEnrollmentPolicy(disabledPolicy);
        repository.updatePendingExternalEnrollment(pending);
        repository.updatePendingExternalEnrollment(expired);

        final IdentityRepositorySnapshot loaded = repository.load();
        assertEquals(List.of(disabledPolicy, policy), loaded.externalEnrollmentPolicies());
        assertEquals(List.of(expired, pending), loaded.pendingExternalEnrollments());
        final String content = Files.readString(repository.identityFile(), StandardCharsets.UTF_8);
        assertTrue(content.contains("\"externalEnrollmentPolicies\""));
        assertTrue(content.contains("\"pendingExternalEnrollments\""));
        assertTrue(content.contains(SHA_A));
        assertFalse(content.contains("alice@example.com"));

        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-98989898-9898-9898-9898-989898989898",
                0L,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(provider("oidc-main", true)),
                List.of(),
                List.of(),
                List.of(),
                List.of(policy),
                List.of(pending, pendingEnrollment("enr-secondary"))));
        assertThrows(IdentityRepositoryFormatException.class, () -> externalEnrollmentPolicy(
                ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                ExternalEnrollmentMatchMode.ANY,
                null,
                "PUBLIC",
                1,
                "LOW",
                0,
                List.of(),
                List.of(),
                List.of()));
        assertThrows(IdentityRepositoryFormatException.class, () -> externalEnrollmentPolicy(
                ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                ExternalEnrollmentMatchMode.ANY,
                null,
                "PUBLIC",
                0,
                "LOW",
                1,
                List.of(),
                List.of(),
                List.of()));
        assertThrows(IdentityRepositoryFormatException.class, () -> externalEnrollmentPolicy(
                ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                ExternalEnrollmentMatchMode.ANY,
                null,
                "PUBLIC",
                0,
                "LOW",
                0,
                List.of("ALPHA"),
                List.of(),
                List.of()));
        assertThrows(IdentityRepositoryFormatException.class, () -> externalEnrollmentPolicy(
                ExternalEnrollmentPolicyMode.AUTO_CREATE_LOW,
                ExternalEnrollmentMatchMode.ANY,
                null,
                "PUBLIC",
                0,
                "LOW",
                0,
                List.of(),
                List.of("group-operators"),
                List.of("security-admin")));
        assertThrows(IdentityRepositoryFormatException.class, () -> externalEnrollmentPolicy(
                ExternalEnrollmentPolicyMode.AUTO_BIND_EXISTING_LOW,
                ExternalEnrollmentMatchMode.ANY,
                null,
                "PUBLIC",
                0,
                "LOW",
                0,
                List.of(),
                List.of(),
                List.of()));
        assertThrows(IdentityRepositoryFormatException.class, () -> pendingEnrollment(
                "enr-invalid",
                "2026-06-05T00:00:00Z",
                NOW,
                PendingExternalEnrollmentState.PENDING,
                null,
                null));
    }

    /**
     * Verifies document-server domain permission policies persist in the existing identity
     * authority repository.
     */
    @Test
    void documentServerDomainPermissionPoliciesRoundTripThroughIdentityRepository() throws IOException {
        final FileIdentityRepository repository = initializedRepository();
        repository.createSubject(subject(true));
        final DocumentServerDomainPermissionPolicyRecord policy =
                new DocumentServerDomainPermissionPolicyRecord(
                        "domain-a",
                        true,
                        1L,
                        SHA_A,
                        List.of(new DocumentServerPermissionGrantRecord(
                                DocumentServerPermissionPrincipalKind.SUBJECT,
                                SUBJECT_ID,
                                List.of(IdentityPermission.DOCUMENT_READ_CURRENT),
                                true)));

        repository.updateDocumentServerDomainPermissionPolicy(policy);

        final IdentityRepositorySnapshot loaded = repository.load();
        final String content = Files.readString(repository.identityFile(), StandardCharsets.UTF_8);

        assertEquals(policy, loaded.documentServerDomainPermissionPolicy("domain-a"));
        assertTrue(content.contains("\"documentServerDomainPermissionPolicies\""));
        assertTrue(content.contains("\"DOCUMENT_READ_CURRENT\""));
        assertFalse(content.contains("raw token"));
        assertEquals(loaded, new IdentityRepositoryCodec().decode(content));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentityRepositorySnapshot(
                "idr-98989898-9898-9898-9898-989898989898",
                0L,
                List.of(),
                List.of(),
                List.of(role("reader-role", true)),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(policy)));
    }

    /**
     * Verifies malformed persisted external enrollment records fail closed after checksum
     * validation succeeds.
     */
    @Test
    void malformedPersistedExternalEnrollmentRecordsFailClosedAfterChecksumValidation() {
        final FileIdentityRepository repository = initializedRepository();
        repository.createExternalProvider(provider("oidc-main", true));
        repository.updateExternalEnrollmentPolicy(enrollmentPolicy("policy-primary"));
        repository.updatePendingExternalEnrollment(pendingEnrollment("enr-primary"));
        final String encoded = new IdentityRepositoryCodec().encode(repository.load());

        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"mode\":\"PENDING_APPROVAL\"",
                "\"mode\":\"NOT_A_MODE\""));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"pendingTtlMinutes\":1440",
                "\"pendingTtlMinutes\":0"));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"pendingTtlMinutes\":1440",
                "\"pendingTtlMinutes\":10081"));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"claimNames\":[\"sub\"]",
                "\"claimNames\":[7]"));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"defaultClearanceRank\":0",
                "\"defaultClearanceRank\":1"));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"defaultCompartments\":[]",
                "\"defaultCompartments\":" + jsonStringArray("C", 257)));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"defaultGroupIds\":[]",
                "\"defaultGroupIds\":" + jsonStringArray("group", 257)));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"defaultRoleIds\":[]",
                "\"defaultRoleIds\":" + jsonStringArray("role", 257)));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"state\":\"PENDING\"",
                "\"state\":\"UNKNOWN\""));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"externalSubjectHash\":\"" + SHA_A + "\"",
                "\"externalSubjectHash\":\"sha256:not-a-hash\""));
        assertMalformedEnrollmentRepositoryContentRejected(encoded.replace(
                "\"expiresAt\":\"2026-06-05T00:00:00Z\"",
                "\"expiresAt\":\"2026-06-03T00:00:00Z\""));
    }

    /**
     * Verifies oversized repository files are rejected before full decoding.
     */
    @Test
    void oversizedRepositoryFileFailsClosed() throws IOException {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory);
        Files.createDirectories(repository.identityFile().getParent());
        Files.writeString(
                repository.identityFile(),
                " ".repeat((int) IdentityValidation.MAX_REPOSITORY_FILE_BYTES + 1),
                StandardCharsets.UTF_8);

        assertThrows(IdentityRepositoryFormatException.class, repository::load);
    }

    /**
     * Verifies encoded repository snapshots cannot be published when they exceed the configured size.
     */
    @Test
    void oversizedEncodedSnapshotIsRejectedBeforePublication() throws IOException {
        final IdentityRepositoryStore defaultStore = new IdentityRepositoryStore(temporaryDirectory);
        final IdentityRepositorySnapshot initial = defaultStore.initializeIfAbsent();
        final long activeSize = Files.size(defaultStore.identityFile());
        final IdentityRepositoryStore constrainedStore =
                new IdentityRepositoryStore(temporaryDirectory, activeSize + 32L);
        final IdentityRepositorySnapshot oversized = initial.withSubject(subject(false));

        assertThrows(IdentityRepositoryFormatException.class, () -> constrainedStore.store(oversized));
        assertEquals(initial, defaultStore.load());
        assertEquals(activeSize, Files.size(defaultStore.identityFile()));
    }

    /**
     * Verifies binding evidence summaries cover expected normalized evidence kinds and reject raw artifacts.
     */
    @Test
    void bindingEvidenceSummariesAreTypedAndRejectRawArtifacts() {
        assertNotNull(evidence("OIDC_SUBJECT"));
        assertNotNull(evidence("SAML2_SUBJECT"));
        assertNotNull(evidence("MTLS_SUBJECT"));
        assertNotNull(evidence("TRUSTED_PRINCIPAL"));
        assertNotNull(evidence("DEVELOPMENT_TRUSTED_NAME"));
        assertFalse(evidence("OIDC_SUBJECT").toString().contains(SHA_C));

        assertThrows(IdentityRepositoryFormatException.class, () -> new BindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-main",
                "https://issuer.example",
                "raw:token",
                "alice@example.com",
                SHA_C,
                "oidc-verifier",
                NOW,
                null,
                "OK",
                null,
                null,
                SHA_D));
        assertThrows(IdentityRepositoryFormatException.class, () -> new BindingEvidenceSummary(
                "SAML2_SUBJECT",
                "saml-normalized-v1",
                "saml-main",
                "<saml assertion>",
                null,
                "alice",
                SHA_C,
                "saml-verifier",
                NOW,
                null,
                null,
                null,
                null,
                SHA_D));
        assertThrows(IdentityRepositoryFormatException.class, () -> new BindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "oidc-main",
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_C,
                "oidc-verifier",
                "2027-06-04T00:00:00Z",
                NOW,
                "SATISFIED",
                SHA_D,
                null,
                SHA_E));
        assertThrows(IdentityRepositoryFormatException.class, () -> new ExternalIdentityMappingRecord(
                "oidc-map",
                "oidc-main",
                "alice@example.com",
                SUBJECT_ID,
                false,
                "PRECONFIGURED",
                evidence("OIDC_SUBJECT"),
                SHA_F,
                "2027-06-04T00:00:00Z",
                "admin-approved",
                NOW,
                new BindingAuthorizationSummary(BindingAuthorizationKind.ADMIN_APPROVED, "admin-approved", SHA_E)));
    }

    /**
     * Verifies repository snapshot diagnostics redact secret-adjacent values.
     */
    @Test
    void snapshotAndRecordDiagnosticsAreRedacted() {
        final IdentityRepositorySnapshot snapshot = new IdentityRepositorySnapshot(
                "idr-99999999-9999-9999-9999-999999999999",
                0L,
                List.of(subject(false)),
                List.of(),
                List.of(),
                List.of(credential("api-cred", SUBJECT_ID, false)),
                List.of(),
                List.of(provider("oidc-main", true)),
                List.of(mapping("oidc-map", "oidc-main", SUBJECT_ID, false)));
        final String snapshotText = snapshot.toString();
        final String credentialText = credential("api-cred", SUBJECT_ID, false).toString();
        final String providerText = provider("oidc-main", true).toString();
        final String mappingText = mapping("oidc-map", "oidc-main", SUBJECT_ID, false).toString();
        final String subjectText = subject(false).toString();
        final String groupText = group("ops-group", true).toString();
        final String roleText = role("reader-role", true).toString();

        assertFalse(snapshotText.contains(SHA_A));
        assertFalse(credentialText.contains(SHA_A));
        assertFalse(providerText.contains(SHA_B));
        assertFalse(mappingText.contains(SHA_F));
        assertFalse(subjectText.contains("Alice"));
        assertFalse(subjectText.contains("local:alice"));
        assertFalse(groupText.contains("Group ops-group"));
        assertFalse(roleText.contains("Role reader-role"));
        assertTrue(snapshotText.contains("apiKeyCredentialCount=1"));
    }

    /**
     * Verifies disabled subjects may stage missing role/group references only when ids are safe.
     */
    @Test
    void disabledSubjectRoleAndGroupIdsMustUseSafeSyntax() {
        assertNotNull(new IdentityRepositorySnapshot(
                "idr-91919191-9191-9191-9191-919191919191",
                0L,
                List.of(new IdentitySubjectRecord(
                        SUBJECT_ID,
                        false,
                        "Disabled",
                        null,
                        "domain-alpha",
                        "PUBLIC",
                        0,
                        List.of(),
                        "LOW",
                        0,
                        List.of("staged-role"),
                        List.of("staged-group"),
                        List.of(),
                        Map.of())),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of()));
        assertThrows(IdentityRepositoryFormatException.class, () -> new IdentitySubjectRecord(
                SUBJECT_ID,
                false,
                "Disabled",
                null,
                "domain-alpha",
                "PUBLIC",
                0,
                List.of(),
                "LOW",
                0,
                List.of("Bad Role"),
                List.of(),
                List.of(),
                Map.of()));
    }

    private FileIdentityRepository initializedRepository() {
        final FileIdentityRepository repository = new FileIdentityRepository(temporaryDirectory);
        repository.initializeIfAbsent();
        return repository;
    }

    private static IdentitySubjectRecord subject(final boolean enabled) {
        return subjectWithRoles(enabled, List.of());
    }

    private static IdentitySubjectRecord subject(final String subjectId, final boolean enabled) {
        return new IdentitySubjectRecord(
                subjectId,
                enabled,
                "Subject " + subjectId.substring(4, 8),
                "Local subject",
                "domain-alpha",
                "PUBLIC",
                0,
                List.of("ALPHA"),
                "LOW",
                0,
                List.of(),
                List.of(),
                List.of("local:alice"),
                Map.of("department", "engineering"));
    }

    private static IdentitySubjectRecord subjectWithId(final String subjectId) {
        return subject(subjectId, false);
    }

    private static IdentitySubjectRecord subjectWithRoles(final boolean enabled, final List<String> roleIds) {
        return subjectWithDisplayName(enabled, "Alice", roleIds);
    }

    private static IdentitySubjectRecord subjectWithDisplayName(final String displayName) {
        return subjectWithDisplayName(false, displayName, List.of());
    }

    private static IdentitySubjectRecord subjectWithDisplayName(
            final boolean enabled,
            final String displayName,
            final List<String> roleIds) {
        return new IdentitySubjectRecord(
                SUBJECT_ID,
                enabled,
                displayName,
                "Local subject",
                "domain-alpha",
                "PUBLIC",
                0,
                List.of("ALPHA"),
                "LOW",
                0,
                roleIds,
                List.of(),
                List.of("local:alice"),
                Map.of("department", "engineering"));
    }

    private static IdentitySubjectRecord subjectWithContact(final boolean enabled, final String contactValue) {
        return new IdentitySubjectRecord(
                SUBJECT_ID,
                enabled,
                "Alice",
                "Local subject",
                "domain-alpha",
                "PUBLIC",
                0,
                List.of("ALPHA"),
                "LOW",
                0,
                List.of(),
                List.of(),
                List.of("local:alice"),
                contactValue,
                Map.of("department", "engineering"));
    }

    private static LocalPasswordCredentialRecord localPasswordCredential(
            final String credentialId,
            final String subjectId,
            final boolean enabled) {
        return new LocalPasswordCredentialRecord(
                credentialId,
                "local-provider",
                "alice",
                subjectId,
                enabled,
                null,
                null,
                "PBKDF2WithHmacSHA256",
                1,
                LocalPasswordCredentialRecord.minimumPbkdf2Iterations(),
                SALT,
                SHA_A,
                "TOTP",
                "mfa-totp-primary",
                "HmacSHA1",
                6,
                30,
                1);
    }

    private static LocalAccountRecoveryRecord recoveryRecord(
            final boolean enabled,
            final String invalidatedAt) {
        return new LocalAccountRecoveryRecord(
                "recovery-11111111-1111-1111-1111-111111111111",
                SUBJECT_ID,
                "local-credential-primary",
                enabled,
                NOW,
                "2026-06-04T00:15:00Z",
                SALT,
                SHA_B,
                false,
                null,
                null,
                false,
                null,
                null,
                false,
                false,
                invalidatedAt,
                null);
    }

    private static LocalAccountRecoveryRecord recoveryRecordWithWindow(
            final String issuedAt,
            final String expiresAt) {
        return new LocalAccountRecoveryRecord(
                "recovery-22222222-2222-2222-2222-222222222222",
                SUBJECT_ID,
                "local-credential-primary",
                true,
                issuedAt,
                expiresAt,
                SALT,
                SHA_B,
                false,
                null,
                null,
                false,
                null,
                null,
                false,
                false,
                null,
                null);
    }

    private static IdentityGroupRecord group(final String groupId, final boolean enabled) {
        return new IdentityGroupRecord(groupId, enabled, "Group " + groupId, "Local group", Map.of());
    }

    private static IdentityRoleRecord role(final String roleId, final boolean enabled) {
        return new IdentityRoleRecord(
                roleId,
                enabled,
                "Role " + roleId,
                "Local role",
                List.of(IdentityPermission.SECURITY_ADMIN, IdentityPermission.IDENTITY_MANAGE));
    }

    private static ApiKeyCredentialRecord credential(
            final String credentialId,
            final String subjectId,
            final boolean enabled) {
        return credentialWithSecretRef(credentialId, subjectId, "api-key-primary").withEnabled(enabled);
    }

    private static ApiKeyCredentialRecord credentialWithSecretRef(
            final String credentialId,
            final String secretRef) {
        return credentialWithSecretRef(credentialId, SUBJECT_ID, secretRef);
    }

    private static ApiKeyCredentialRecord credentialWithSecretRef(
            final String credentialId,
            final String subjectId,
            final String secretRef) {
        return new ApiKeyCredentialRecord(
                credentialId,
                subjectId,
                false,
                null,
                "2027-06-04T00:00:00Z",
                "HMAC_SHA256_FULL",
                1,
                secretRef,
                SALT,
                SHA_A);
    }

    private static ApiKeyCredentialRecord credentialWithSalt(final String credentialId, final String salt) {
        return new ApiKeyCredentialRecord(
                credentialId,
                SUBJECT_ID,
                false,
                null,
                null,
                "HMAC_SHA256_FULL",
                1,
                "api-key-primary",
                salt,
                SHA_A);
    }

    private static ApiKeyCredentialRecord credentialWithVerifier(
            final String credentialId,
            final String verifierValue) {
        return new ApiKeyCredentialRecord(
                credentialId,
                SUBJECT_ID,
                false,
                null,
                null,
                "HMAC_SHA256_FULL",
                1,
                "api-key-primary",
                SALT,
                verifierValue);
    }

    private static ExternalProviderDescriptorRecord provider(final String providerId, final boolean enabled) {
        return new ExternalProviderDescriptorRecord(
                providerId,
                enabled,
                "oidc-normalized-provider",
                "1.0.0",
                "oidc-generic",
                "oidc-normalized-v1",
                true,
                false,
                Map.of("issuer", "https://issuer.example"),
                SHA_B,
                SHA_C,
                List.of("OIDC_SUBJECT"));
    }

    private static ExternalProviderDescriptorRecord providerWithRequiredEvidencePolicy(
            final String providerId,
            final boolean enabled) {
        return new ExternalProviderDescriptorRecord(
                providerId,
                enabled,
                "oidc-normalized-provider",
                "1.0.0",
                "oidc-generic",
                "oidc-normalized-v1",
                true,
                false,
                Map.of(
                        "required-issuer", "https://issuer.example",
                        "required-audience", "egothor-server",
                        "required-verification-component-id", "oidc-verifier",
                        "required-trust-anchor-fingerprint-summary", SHA_D,
                        "required-certificate-fingerprint-summary", SHA_E),
                SHA_B,
                SHA_C,
                List.of("OIDC_SUBJECT"));
    }

    private static ExternalEnrollmentPolicyRecord enrollmentPolicy(final String policyId) {
        return externalEnrollmentPolicy(
                policyId,
                ExternalEnrollmentPolicyMode.PENDING_APPROVAL,
                ExternalEnrollmentMatchMode.ANY,
                null,
                "PUBLIC",
                0,
                "LOW",
                0,
                List.of(),
                List.of(),
                List.of());
    }

    private static void assertMalformedEnrollmentRepositoryContentRejected(final String text) {
        final IdentityRepositoryCodec codec = new IdentityRepositoryCodec();
        final String content = withRecomputedChecksum(text);
        assertThrows(IdentityRepositoryFormatException.class, () -> codec.decode(content));
        assertFalse(content.contains("alice@example.com"));
    }

    private static String withRecomputedChecksum(final String text) {
        final String marker = ",\"checksum\":\"";
        final int checksumFieldIndex = text.lastIndexOf(marker);
        if (checksumFieldIndex < 0) {
            throw new IllegalArgumentException("Checksum field is missing.");
        }
        final int checksumValueStart = checksumFieldIndex + marker.length();
        final int checksumValueEnd = text.indexOf('"', checksumValueStart);
        if (checksumValueEnd < 0) {
            throw new IllegalArgumentException("Checksum field is malformed.");
        }
        final String checksumMaterial = text.substring(0, checksumFieldIndex) + '}';
        final String checksum = sha256(checksumMaterial);
        return text.substring(0, checksumValueStart) + checksum + text.substring(checksumValueEnd);
    }

    private static String sha256(final String text) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            return "sha256:" + HexFormat.of().formatHex(hash);
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 message digest is unavailable.", exception);
        }
    }

    private static String jsonStringArray(final String prefix, final int count) {
        final StringBuilder builder = new StringBuilder(count * 16 + 2);
        builder.append('[');
        for (int index = 0; index < count; index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append('"').append(prefix).append('-').append(index).append('"');
        }
        builder.append(']');
        return builder.toString();
    }

    private static ExternalEnrollmentPolicyRecord externalEnrollmentPolicy(
            final ExternalEnrollmentPolicyMode mode,
            final ExternalEnrollmentMatchMode matchMode,
            final String externalSubjectHash,
            final String clearanceLabel,
            final int clearanceRank,
            final String integrityLabel,
            final int integrityRank,
            final List<String> compartments,
            final List<String> groups,
            final List<String> roles) {
        return externalEnrollmentPolicy(
                "policy-malformed",
                mode,
                matchMode,
                externalSubjectHash,
                clearanceLabel,
                clearanceRank,
                integrityLabel,
                integrityRank,
                compartments,
                groups,
                roles);
    }

    private static ExternalEnrollmentPolicyRecord externalEnrollmentPolicy(
            final String policyId,
            final ExternalEnrollmentPolicyMode mode,
            final ExternalEnrollmentMatchMode matchMode,
            final String externalSubjectHash,
            final String clearanceLabel,
            final int clearanceRank,
            final String integrityLabel,
            final int integrityRank,
            final List<String> compartments,
            final List<String> groups,
            final List<String> roles) {
        return new ExternalEnrollmentPolicyRecord(
                policyId,
                true,
                mode,
                "oidc-main",
                "oidc-generic",
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                "https://issuer.example",
                "egothor-server",
                "oidc-verifier",
                null,
                null,
                matchMode,
                externalSubjectHash,
                List.of("sub"),
                "default",
                clearanceLabel,
                clearanceRank,
                integrityLabel,
                integrityRank,
                compartments,
                groups,
                roles,
                mode == ExternalEnrollmentPolicyMode.AUTO_BIND_EXISTING_LOW ? SUBJECT_ID : null,
                false,
                ExternalEnrollmentPolicyRecord.DEFAULT_PENDING_TTL_MINUTES,
                NOW,
                NOW,
                SUBJECT_ID,
                SUBJECT_ID,
                SHA_A);
    }

    private static PendingExternalEnrollmentRecord pendingEnrollment(final String enrollmentId) {
        return pendingEnrollment(
                enrollmentId,
                NOW,
                "2026-06-05T00:00:00Z",
                PendingExternalEnrollmentState.PENDING,
                null,
                null);
    }

    private static PendingExternalEnrollmentRecord pendingEnrollment(
            final String enrollmentId,
            final String createdAt,
            final String expiresAt,
            final PendingExternalEnrollmentState state,
            final String decidedAt,
            final String decidedBy) {
        return new PendingExternalEnrollmentRecord(
                enrollmentId,
                "policy-primary",
                state,
                "oidc-main",
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                SHA_A,
                SHA_B,
                SHA_C,
                List.of("sub"),
                createdAt,
                createdAt,
                expiresAt,
                1,
                decidedAt,
                decidedBy,
                null);
    }

    private static ExternalIdentityMappingRecord mapping(
            final String mappingId,
            final String providerId,
            final String subjectId,
            final boolean enabled) {
        return mappingWithEvidence(
                mappingId,
                providerId,
                subjectId,
                enabled,
                evidence("OIDC_SUBJECT", providerId, "alice@example.com"));
    }

    private static ExternalIdentityMappingRecord mappingWithEvidence(
            final String mappingId,
            final String providerId,
            final String subjectId,
            final boolean enabled,
            final BindingEvidenceSummary evidence) {
        return new ExternalIdentityMappingRecord(
                mappingId,
                providerId,
                "alice@example.com",
                subjectId,
                enabled,
                "PRECONFIGURED",
                evidence,
                SHA_F,
                NOW,
                "admin-approved",
                null,
                new BindingAuthorizationSummary(BindingAuthorizationKind.ADMIN_APPROVED, "admin-approved", SHA_E));
    }

    private static BindingEvidenceSummary evidence(final String evidenceKindId) {
        return evidence(evidenceKindId, "oidc-main", "alice@example.com");
    }

    private static BindingEvidenceSummary evidence(
            final String evidenceKindId,
            final String providerId,
            final String stableExternalSubjectId) {
        return evidenceWithSchemaAndKind("oidc-normalized-v1", evidenceKindId, providerId, stableExternalSubjectId);
    }

    private static BindingEvidenceSummary evidenceWithSchemaAndKind(
            final String evidenceSchemaId,
            final String evidenceKindId) {
        return evidenceWithSchemaAndKind(evidenceSchemaId, evidenceKindId, "oidc-main", "alice@example.com");
    }

    private static BindingEvidenceSummary evidenceWithSchemaAndKind(
            final String evidenceSchemaId,
            final String evidenceKindId,
            final String providerId,
            final String stableExternalSubjectId) {
        return new BindingEvidenceSummary(
                evidenceKindId,
                evidenceSchemaId,
                providerId,
                "https://issuer.example",
                "egothor-server",
                stableExternalSubjectId,
                SHA_C,
                "oidc-verifier",
                NOW,
                "2027-06-04T00:00:00Z",
                "SATISFIED",
                SHA_D,
                null,
                SHA_E);
    }

    private static BindingEvidenceSummary evidenceWithPolicySummaries(
            final String providerId,
            final String trustAnchorFingerprintSummary,
            final String certificateFingerprintSummary) {
        return new BindingEvidenceSummary(
                "OIDC_SUBJECT",
                "oidc-normalized-v1",
                providerId,
                "https://issuer.example",
                "egothor-server",
                "alice@example.com",
                SHA_C,
                "oidc-verifier",
                NOW,
                "2027-06-04T00:00:00Z",
                "SATISFIED",
                trustAnchorFingerprintSummary,
                certificateFingerprintSummary,
                SHA_F);
    }
}
