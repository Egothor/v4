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

package org.egothor.document.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class EgothorDocumentServerApplicationTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-07T12:00:00Z"), ZoneOffset.UTC);
    private static final String ISSUER = "egothor-server";
    private static final String AUDIENCE = "egothor-document-server";
    private static final String DOMAIN_ID = DocumentServerSourceKeyRuntime.DEFAULT_DOCUMENT_STORE_DOMAIN;
    private static final String POLICY_FINGERPRINT =
            "sha256:0000000000000000000000000000000000000000000000000000000000000000";
    private static final String SOURCE_KEY = "https://example.invalid/source-route/a";
    private static final String FILE_ENTRY_ID = "fle-route-main";

    @TempDir
    private Path temporaryDirectory;

    @Test
    void livenessEndpointReturnsLiveWhenDaemonRuns() throws Exception {
        final Path materialPath = temporaryDirectory.resolve("missing-material.json");
        try (EgothorDocumentServerApplication application = application(materialPath)) {
            application.start();

            final HttpResponse<String> response = get(application.port(), "/v1/health/live");

            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("\"status\":\"LIVE\""));
        }
    }

    @Test
    void readinessIsNotReadyWhileVerificationMaterialIsMissing() throws Exception {
        final Path materialPath = temporaryDirectory.resolve("missing-material.json");
        try (EgothorDocumentServerApplication application = application(materialPath)) {
            application.start();

            final HttpResponse<String> response = get(application.port(), "/v1/health/ready");

            assertEquals(503, response.statusCode());
            assertTrue(response.body().contains("WAITING_FOR_VERIFICATION_MATERIAL"));
            assertFalse(response.body().contains(materialPath.toString()));
        }
    }

    @Test
    void readinessFailsClosedForMalformedDescriptor() throws Exception {
        final Path materialPath = temporaryDirectory.resolve("malformed-material.json");
        Files.writeString(materialPath, "{\"kid\":\"bad\"}", StandardCharsets.UTF_8);
        try (EgothorDocumentServerApplication application = application(materialPath)) {
            application.start();

            final HttpResponse<String> response = get(application.port(), "/v1/health/ready");

            assertEquals(503, response.statusCode());
            assertTrue(response.body().contains("FAILED_CLOSED"));
            assertTrue(response.body().contains("MATERIAL_MALFORMED"));
            assertFalse(response.body().contains(materialPath.toString()));
        }
    }

    @Test
    void readinessFailsClosedForForbiddenDescriptorFields() throws Exception {
        int index = 0;
        for (final String fieldName : List.of("privateKey", "seed", "secret", "token", "bearer", "cookie")) {
            final Path materialPath = temporaryDirectory.resolve("forbidden-field-" + index + ".json");
            final String fieldValue = "blocked-value-" + index;
            Files.writeString(
                    materialPath,
                    appendForbiddenField(validDescriptor(), fieldName, fieldValue),
                    StandardCharsets.UTF_8);
            try (EgothorDocumentServerApplication application = application(materialPath)) {
                application.start();

                final HttpResponse<String> response = get(application.port(), "/v1/health/ready");

                assertEquals(503, response.statusCode());
                assertTrue(response.body().contains("FAILED_CLOSED"));
                assertFalse(response.body().contains(fieldName));
                assertFalse(response.body().contains(fieldValue));
                assertFalse(response.body().contains(materialPath.toString()));
            }
            index++;
        }
    }

    @Test
    void readinessBecomesReadyForValidPublicDescriptor() throws Exception {
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, validDescriptor(), StandardCharsets.UTF_8);
        try (EgothorDocumentServerApplication application = application(materialPath)) {
            application.start();

            final HttpResponse<String> response = get(application.port(), "/v1/health/ready");

            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("\"status\":\"READY\""));
            assertTrue(response.body().contains("\"kid\":\"document-token-signing-primary\""));
            assertTrue(response.body().contains("\"algorithm\":\"EdDSA\""));
            assertTrue(response.body().contains("\"issuer\":\"egothor-server\""));
            assertTrue(response.body().contains("\"audience\":\"egothor-document-server\""));
            assertFalse(response.body().contains(materialPath.toString()));
        }
    }

    @Test
    void unsupportedMethodAndUnimplementedRoutesReturnBoundedSafeResponses() throws Exception {
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, validDescriptor(), StandardCharsets.UTF_8);
        try (EgothorDocumentServerApplication application = application(materialPath)) {
            application.start();

            final HttpResponse<String> method = post(application.port(), "/v1/health/ready");
            final HttpResponse<String> payload = get(application.port(), "/v1/documents/domain-a/item-a/payload");
            final HttpResponse<String> token = get(application.port(), "/v1/document-server/tokens");

            assertEquals(405, method.statusCode());
            assertTrue(method.body().contains("METHOD_NOT_ALLOWED"));
            assertEquals(404, payload.statusCode());
            assertEquals(404, token.statusCode());
            assertFalse(payload.body().contains("payload"));
            assertFalse(token.body().contains("token"));
        }
    }

    @Test
    void sourceKeyRouteConfigurationRejectsNonDefaultDomainInBaseline() {
        final Path storageRoot = temporaryDirectory.resolve("store").toAbsolutePath();
        final Path auditPath = temporaryDirectory.resolve("audit").resolve("document-server.jsonl");

        final IllegalArgumentException exception = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> EgothorDocumentServerSourceKeyRoutesConfiguration.enabled(
                        new DocumentServerSourceKeyRuntime.Configuration(
                                storageRoot,
                                "domain-a",
                                POLICY_FINGERPRINT,
                                64,
                                8,
                                4,
                                0,
                                List.of(),
                                0),
                        auditPath));

        assertTrue(exception.getMessage().contains("default domain"));
        assertFalse(exception.getMessage().contains("domain-a"));
    }

    @Test
    void sourceKeyRoutesCoverStoreReadVersionsHistoricalMetadataAndNoProjectionSnippet() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        final Path storageRoot = temporaryDirectory.resolve("store").toAbsolutePath();
        final Path auditPath = temporaryDirectory.resolve("audit").resolve("document-server.jsonl");
        try (EgothorDocumentServerApplication application = routeApplication(materialPath, storageRoot, auditPath)) {
            application.start();

            final String storeToken = token(material.privateKey(), Set.of("DOCUMENT_STORE"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String readToken = token(material.privateKey(), Set.of("DOCUMENT_READ_CURRENT"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String versionToken = token(material.privateKey(), Set.of("DOCUMENT_LIST_VERSIONS"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String historicalToken = token(material.privateKey(), Set.of("DOCUMENT_READ_HISTORICAL"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String metadataToken = token(material.privateKey(), Set.of("DOCUMENT_READ_METADATA"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String snippetToken = token(material.privateKey(), Set.of("DOCUMENT_READ_SNIPPET"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());

            final HttpResponse<String> firstStore = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v1", "fvn-route-v1", "alpha"),
                    storeToken);
            final HttpResponse<String> secondStore = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v2", "fvn-route-v2", "bravo"),
                    storeToken);
            final HttpResponse<String> current = post(
                    application.port(),
                    "/v1/documents/source-key/current",
                    readBody(SOURCE_KEY),
                    readToken);
            final HttpResponse<String> versions = post(
                    application.port(),
                    "/v1/documents/source-key/versions",
                    sourceBody(SOURCE_KEY),
                    versionToken);
            final HttpResponse<String> historical = post(
                    application.port(),
                    "/v1/documents/source-key/versions/read",
                    historicalBody(SOURCE_KEY, "ivn-route-v1"),
                    historicalToken);
            final HttpResponse<String> metadata = post(
                    application.port(),
                    "/v1/documents/source-key/metadata",
                    sourceBody(SOURCE_KEY),
                    metadataToken);
            final HttpResponse<String> snippet = post(
                    application.port(),
                    "/v1/documents/source-key/snippet",
                    snippetBody(SOURCE_KEY),
                    snippetToken);

            assertEquals(201, firstStore.statusCode());
            assertEquals(201, secondStore.statusCode());
            assertEquals(200, current.statusCode());
            assertTrue(current.body().contains(encoded("bravo")));
            assertEquals(200, versions.statusCode());
            assertTrue(versions.body().contains("ivn-route-v1"));
            assertTrue(versions.body().contains("ivn-route-v2"));
            assertEquals(200, historical.statusCode());
            assertTrue(historical.body().contains(encoded("alpha")));
            assertEquals(200, metadata.statusCode());
            assertTrue(metadata.body().contains("sourceKeyFingerprint"));
            assertTrue(metadata.body().contains("\"rawPayloadRead\":false"));
            assertTrue(metadata.body().contains("\"resultCard\""));
            assertTrue(metadata.body().contains("\"title\":{\"status\":\"UNAVAILABLE\"}"));
            assertTrue(metadata.body().contains("\"url\":{\"status\":\"UNAVAILABLE\"}"));
            assertTrue(metadata.body().contains("\"snippetStatus\":\"UNAVAILABLE\""));
            assertFalse(metadata.body().contains(SOURCE_KEY));
            assertFalse(metadata.body().contains("alpha"));
            assertFalse(metadata.body().contains("bravo"));
            assertEquals(200, snippet.statusCode());
            assertTrue(snippet.body().contains("\"status\":\"NO_PROJECTION\""));
            assertFalse(snippet.body().contains("alpha"));
            assertFalse(snippet.body().contains("bravo"));
            assertTrue(Files.readString(auditPath, StandardCharsets.UTF_8).contains("SOURCE_KEY_STORE"));
            assertFalse(Files.readString(auditPath, StandardCharsets.UTF_8).contains(SOURCE_KEY));
        }
    }

    @Test
    void sourceKeyRouteAcceptsDocsIndexRepoDocRequestShapeUnderDeploymentPayloadLimit() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        final Path storageRoot = temporaryDirectory.resolve("store").toAbsolutePath();
        final Path auditPath = temporaryDirectory.resolve("audit").resolve("document-server.jsonl");
        try (EgothorDocumentServerApplication application = routeApplication(
                materialPath,
                storageRoot,
                auditPath,
                1_048_576)) {
            application.start();

            final String storeToken = token(material.privateKey(), Set.of("DOCUMENT_STORE"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String sourceKey = "repo-doc:docs/kernel/index.md";
            final String payload = Files.readString(
                    Path.of("..", "docs", "kernel", "index.md"),
                    StandardCharsets.UTF_8);
            final HttpResponse<String> stored = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(
                            sourceKey,
                            "ivn-ad3d336a74656ec16eae5c462d69ef64",
                            "fle-main",
                            "fvn-fd46a98d81e0e8e6da24554b0741c60",
                            payload),
                    storeToken);

            assertEquals(201, stored.statusCode(), stored.body());
            assertTrue(stored.body().contains("\"status\":\"SUCCEEDED\""));
            assertFalse(stored.body().contains(sourceKey));
            assertFalse(stored.body().contains(payload));
            assertFalse(Files.readString(auditPath, StandardCharsets.UTF_8).contains(sourceKey));
        }
    }

    @Test
    void indexFromSourceAndMaterializationRoutesUseDocumentServerRuntimeBoundary() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        final Path storageRoot = temporaryDirectory.resolve("store").toAbsolutePath();
        final Path auditPath = temporaryDirectory.resolve("audit").resolve("document-server.jsonl");
        try (EgothorDocumentServerApplication application = routeApplication(materialPath, storageRoot, auditPath)) {
            application.start();

            final String storeToken = token(material.privateKey(), Set.of("DOCUMENT_STORE"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String indexToken = token(material.privateKey(), Set.of("DOCUMENT_INDEX_FROM_SOURCE"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String materializeToken = token(material.privateKey(), Set.of(
                    "DOCUMENT_MATERIALIZE_RESULT",
                    "DOCUMENT_READ_METADATA",
                    "DOCUMENT_READ_SNIPPET"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());

            final HttpResponse<String> stored = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v1", "fvn-route-v1", "indexable"),
                    storeToken);
            final HttpResponse<String> indexed = post(
                    application.port(),
                    "/v1/documents/source-key/index-current",
                    indexCurrentBody(SOURCE_KEY),
                    indexToken);
            final String token = extractJsonString(indexed.body(), "materializationToken");
            final HttpResponse<String> materialized = post(
                    application.port(),
                    "/v1/documents/source-key/materialize-result",
                    materializationBody(token),
                    materializeToken);
            final HttpResponse<String> explicitDefault = post(
                    application.port(),
                    "/v1/documents/source-key/materialize-result",
                    materializationBody(token, DocumentServerSourceKeyRuntime.DEFAULT_DOCUMENT_STORE_DOMAIN),
                    materializeToken);
            final HttpResponse<String> unsupportedDomain = post(
                    application.port(),
                    "/v1/documents/source-key/materialize-result",
                    materializationBody(token, "domain-a"),
                    materializeToken);

            assertEquals(201, stored.statusCode());
            assertEquals(200, indexed.statusCode());
            assertTrue(indexed.body().contains("\"status\":\"SUCCEEDED\""));
            assertTrue(indexed.body().contains("\"payloadBase64\":\"" + encoded("indexable") + "\""));
            assertFalse(indexed.body().contains(SOURCE_KEY));
            assertFalse(indexed.body().contains(indexToken));
            assertFalse(indexed.body().contains(storageRoot.toString()));
            assertEquals(200, materialized.statusCode(), materialized.body());
            assertTrue(materialized.body().contains("\"status\":\"MATERIALIZED\""));
            assertTrue(materialized.body().contains("\"resultCard\""));
            assertTrue(materialized.body().contains("\"snippetStatus\":\"NO_PROJECTION\""));
            assertEquals(200, explicitDefault.statusCode(), explicitDefault.body());
            assertTrue(explicitDefault.body().contains("\"status\":\"MATERIALIZED\""));
            assertEquals(400, unsupportedDomain.statusCode());
            assertTrue(unsupportedDomain.body().contains("UNSUPPORTED"));
            assertFalse(materialized.body().contains(SOURCE_KEY));
            assertFalse(materialized.body().contains("indexable"));
            assertFalse(materialized.body().contains(materializeToken));
            assertFalse(unsupportedDomain.body().contains("domain-a"));
            assertFalse(Files.readString(auditPath, StandardCharsets.UTF_8).contains(SOURCE_KEY));

            final Path mappingFile;
            try (Stream<Path> paths = Files.walk(storageRoot)) {
                mappingFile = paths.filter(path -> path.getFileName().toString().equals(token + ".dsm"))
                        .findFirst().orElseThrow();
            }
            final byte[] originalMapping = Files.readAllBytes(mappingFile);
            final byte[] corruptMapping = originalMapping.clone();
            corruptMapping[corruptMapping.length - 1] ^= 1;
            Files.write(mappingFile, corruptMapping);
            final HttpResponse<String> unavailableCard = post(
                    application.port(), "/v1/documents/source-key/materialize-result",
                    materializationBody(token), materializeToken);
            final HttpResponse<String> unavailableIndex = post(
                    application.port(), "/v1/documents/source-key/index-current",
                    indexCurrentBody(SOURCE_KEY), indexToken);
            assertEquals(503, unavailableCard.statusCode(), unavailableCard.body());
            assertTrue(unavailableCard.body().contains("MAPPING_UNAVAILABLE"));
            assertEquals(503, unavailableIndex.statusCode(), unavailableIndex.body());
            assertTrue(unavailableIndex.body().contains("MAPPING_UNAVAILABLE"));
            Files.write(mappingFile, originalMapping);

            final String secondFileEntryId = "fle-route-other";
            final HttpResponse<String> storedSecond = put(
                    application.port(), "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v2", secondFileEntryId, "fvn-route-v2", "different file"),
                    storeToken);
            final HttpResponse<String> secondIndex = post(
                    application.port(), "/v1/documents/source-key/index-current",
                    indexCurrentBody(SOURCE_KEY, secondFileEntryId), indexToken);
            assertEquals(201, storedSecond.statusCode(), storedSecond.body());
            assertEquals(200, secondIndex.statusCode(), secondIndex.body());
            final String secondToken = extractJsonString(secondIndex.body(), "materializationToken");
            assertNotEquals(token, secondToken);
            final HttpResponse<String> mismatchedFile = post(
                    application.port(), "/v1/documents/source-key/materialize-result",
                    materializationBodyWithFileEntry(token, secondFileEntryId), materializeToken);
            assertEquals(404, mismatchedFile.statusCode(), mismatchedFile.body());
            assertFalse(mismatchedFile.body().contains("resultCard"));
        }
    }

    @Test
    void sourceKeyRoutesRejectInvalidBoundsAndMissingAuthorityWithoutLeakingRequestDetails() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        try (EgothorDocumentServerApplication application = routeApplication(
                materialPath,
                temporaryDirectory.resolve("store").toAbsolutePath(),
                temporaryDirectory.resolve("audit").resolve("document-server.jsonl"))) {
            application.start();

            final String token = token(material.privateKey(), Set.of("DOCUMENT_STORE"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String oversizedSourceKey = "a".repeat(8_193);
            final HttpResponse<String> invalid = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody("", "ivn-route-v1", "fvn-route-v1", "payload"),
                    token);
            final HttpResponse<String> oversizedSource = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(oversizedSourceKey, "ivn-route-v2", "fvn-route-v2", "payload"),
                    token);
            final HttpResponse<String> oversizedPayload = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v3", "fvn-route-v3", "x".repeat(80)),
                    token);
            final HttpResponse<String> missingToken = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v4", "fvn-route-v4", "payload"));

            assertEquals(400, invalid.statusCode());
            assertEquals(422, oversizedSource.statusCode());
            assertEquals(413, oversizedPayload.statusCode());
            assertEquals(401, missingToken.statusCode());
            assertFalse(missingToken.body().contains("Bearer"));
            assertFalse(missingToken.body().contains(SOURCE_KEY));
            assertFalse(oversizedPayload.body().contains("xxxxxxxx"));
        }
    }

    @Test
    void sourceKeyRoutesRejectMalformedBearerTokenWithoutMutationOrDisclosure() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        final Path storageRoot = temporaryDirectory.resolve("store").toAbsolutePath();
        final Path auditPath = temporaryDirectory.resolve("audit").resolve("document-server.jsonl");
        try (EgothorDocumentServerApplication application = routeApplication(materialPath, storageRoot, auditPath)) {
            application.start();

            final String malformedToken = "malformed.token.value";
            final HttpResponse<String> response = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v1", "fvn-route-v1", "payload"),
                    malformedToken);

            assertEquals(401, response.statusCode());
            assertTrue(response.body().contains("\"status\":\"DENIED\""));
            assertTrue(response.body().contains("\"reason\":\"AUTHORITY_DENIED\""));
            assertTrue(response.body().contains("MALFORMED_AUTHORITY_EVIDENCE"));
            assertFalse(response.body().contains(malformedToken));
            assertFalse(response.body().contains("Authorization"));
            assertFalse(response.body().contains("Bearer"));
            assertFalse(response.body().contains("payload"));
            assertFalse(response.body().contains("Exception"));
            assertFalse(response.body().contains(materialPath.toString()));
            assertFalse(response.body().contains(material.publicKeyFingerprint()));
            assertFalse(Files.exists(storageRoot));
            assertFalse(Files.exists(auditPath));
        }
    }

    @Test
    void sourceKeyRoutesRejectWholeRequestBodyAboveRouteLimitBeforeDisclosure() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        final Path storageRoot = temporaryDirectory.resolve("store").toAbsolutePath();
        final Path auditPath = temporaryDirectory.resolve("audit").resolve("document-server.jsonl");
        try (EgothorDocumentServerApplication application = routeApplication(materialPath, storageRoot, auditPath)) {
            application.start();

            final String token = token(material.privateKey(), Set.of("DOCUMENT_READ_METADATA"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());
            final String paddingMarker = "route-body-padding-secret";
            final String body = "{\"sourceKey\":\"" + json(SOURCE_KEY)
                    + "\",\"padding\":\"" + paddingMarker.repeat(6_000) + "\"}";
            assertTrue(body.getBytes(StandardCharsets.UTF_8).length
                    > DocumentServerSourceKeyHttpRoutes.MAX_REQUEST_BODY_BYTES);

            final HttpResponse<String> response = post(
                    application.port(),
                    "/v1/documents/source-key/metadata",
                    body,
                    token);

            assertEquals(400, response.statusCode());
            assertTrue(response.body().contains("\"status\":\"BAD_REQUEST\""));
            assertTrue(response.body().contains("\"reason\":\"request\""));
            assertFalse(response.body().contains(paddingMarker));
            assertFalse(response.body().contains(SOURCE_KEY));
            assertFalse(response.body().contains(token));
            assertFalse(response.body().contains("Exception"));
            assertFalse(response.body().contains(storageRoot.toString()));
            assertFalse(response.body().contains("itm-"));
            assertFalse(response.body().contains("barrel"));
            assertFalse(response.body().contains("localDocId"));
            assertFalse(Files.exists(storageRoot));
            assertFalse(Files.exists(auditPath));
        }
    }

    @Test
    void sourceKeyRoutesDenyInsufficientPermissionAndHiddenSecurityTargets() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        try (EgothorDocumentServerApplication application = routeApplication(
                materialPath,
                temporaryDirectory.resolve("store").toAbsolutePath(),
                temporaryDirectory.resolve("audit").resolve("document-server.jsonl"))) {
            application.start();

            final String topSecretStore = token(material.privateKey(), Set.of("DOCUMENT_STORE"), "TOP_SECRET", 4,
                    List.of("finance", "legal"), "HIGH", 3, material.publicKeyFingerprint());
            final String secretRead = token(material.privateKey(), Set.of("DOCUMENT_READ_CURRENT"), "SECRET", 3,
                    List.of("finance", "legal"), "HIGH", 3, material.publicKeyFingerprint());
            final String missingCompartmentRead = token(material.privateKey(), Set.of("DOCUMENT_READ_CURRENT"),
                    "TOP_SECRET", 4, List.of("finance"), "HIGH", 3, material.publicKeyFingerprint());
            final String lowIntegrityRead = token(material.privateKey(), Set.of("DOCUMENT_READ_CURRENT"), "TOP_SECRET", 4,
                    List.of("finance", "legal"), "STANDARD", 2, material.publicKeyFingerprint());
            final String wrongPermission = token(material.privateKey(), Set.of("DOCUMENT_READ_METADATA"), "TOP_SECRET", 4,
                    List.of("finance", "legal"), "HIGH", 3, material.publicKeyFingerprint());

            final HttpResponse<String> stored = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v1", "fvn-route-v1", "classified"),
                    topSecretStore);
            final HttpResponse<String> noReadUp = post(
                    application.port(),
                    "/v1/documents/source-key/current",
                    readBody(SOURCE_KEY),
                    secretRead);
            final HttpResponse<String> compartment = post(
                    application.port(),
                    "/v1/documents/source-key/current",
                    readBody(SOURCE_KEY),
                    missingCompartmentRead);
            final HttpResponse<String> integrity = post(
                    application.port(),
                    "/v1/documents/source-key/current",
                    readBody(SOURCE_KEY),
                    lowIntegrityRead);
            final HttpResponse<String> insufficientPermission = post(
                    application.port(),
                    "/v1/documents/source-key/current",
                    readBody(SOURCE_KEY),
                    wrongPermission);

            assertEquals(201, stored.statusCode());
            assertEquals(404, noReadUp.statusCode());
            assertEquals(404, compartment.statusCode());
            assertEquals(404, integrity.statusCode());
            assertEquals(401, insufficientPermission.statusCode());
            assertFalse(noReadUp.body().contains("classified"));
            assertFalse(compartment.body().contains(SOURCE_KEY));
        }
    }

    @Test
    void sourceKeyRoutesFailClosedWhenStrictAuditCannotRecordBeforeMutation() throws Exception {
        final MaterialFixture material = materialFixture();
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, material.descriptor(), StandardCharsets.UTF_8);
        final Path auditParentFile = temporaryDirectory.resolve("audit-parent-file");
        Files.writeString(auditParentFile, "not-a-directory", StandardCharsets.UTF_8);
        try (EgothorDocumentServerApplication application = routeApplication(
                materialPath,
                temporaryDirectory.resolve("store").toAbsolutePath(),
                auditParentFile.resolve("document-server.jsonl"))) {
            application.start();
            final String storeToken = token(material.privateKey(), Set.of("DOCUMENT_STORE"), "SECRET", 3,
                    List.of("finance"), "STANDARD", 2, material.publicKeyFingerprint());

            final HttpResponse<String> failed = put(
                    application.port(),
                    "/v1/documents/source-key",
                    storeBody(SOURCE_KEY, "ivn-route-v1", "fvn-route-v1", "payload"),
                    storeToken);

            assertEquals(503, failed.statusCode());
            assertTrue(failed.body().contains("AUDIT_UNAVAILABLE"));
        }
    }

    @Test
    void sourceKeyRoutesDoNotExposeBroadDiscoveryRoute() throws Exception {
        final Path materialPath = temporaryDirectory.resolve("valid-material.json");
        Files.writeString(materialPath, validDescriptor(), StandardCharsets.UTF_8);
        try (EgothorDocumentServerApplication application = application(materialPath)) {
            application.start();

            final HttpResponse<String> response = get(application.port(), "/v1/documents");

            assertEquals(404, response.statusCode());
            assertFalse(response.body().contains("source"));
        }
    }

    private EgothorDocumentServerApplication application(final Path materialPath) {
        return new EgothorDocumentServerApplication(
                new EgothorDocumentServerConfiguration(
                        EgothorDocumentServerConfiguration.DEFAULT_BIND_HOST,
                        freePort(),
                        EgothorDocumentServerConfiguration.verificationPolicy(
                                materialPath,
                                DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED,
                                ISSUER,
                                AUDIENCE,
                                true,
                                3,
                                Duration.ofMillis(1L),
                                Duration.ofMillis(2L))),
                CLOCK,
                java.util.logging.Logger.getLogger(EgothorDocumentServerApplicationTest.class.getName()));
    }

    private EgothorDocumentServerApplication routeApplication(
            final Path materialPath,
            final Path storageRoot,
            final Path auditPath) {
        return routeApplication(materialPath, storageRoot, auditPath, 64);
    }

    private EgothorDocumentServerApplication routeApplication(
            final Path materialPath,
            final Path storageRoot,
            final Path auditPath,
            final int maxPayloadBytes) {
        return new EgothorDocumentServerApplication(
                new EgothorDocumentServerConfiguration(
                        EgothorDocumentServerConfiguration.DEFAULT_BIND_HOST,
                        freePort(),
                        EgothorDocumentServerConfiguration.verificationPolicy(
                                materialPath,
                                DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED,
                                ISSUER,
                                AUDIENCE,
                                true,
                                3,
                                Duration.ofMillis(1L),
                                Duration.ofMillis(2L)),
                        EgothorDocumentServerSourceKeyRoutesConfiguration.enabled(
                                new DocumentServerSourceKeyRuntime.Configuration(
                                        storageRoot,
                                        DOMAIN_ID,
                                        POLICY_FINGERPRINT,
                                        maxPayloadBytes,
                                        8,
                                        4,
                                        0,
                                        List.of(),
                                        0),
                                auditPath)),
                CLOCK,
                java.util.logging.Logger.getLogger(EgothorDocumentServerApplicationTest.class.getName()));
    }

    private static HttpResponse<String> get(final int port, final String path) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(uri(port, path)).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static HttpResponse<String> post(final int port, final String path) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(uri(port, path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static HttpResponse<String> post(
            final int port,
            final String path,
            final String body,
            final String token) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(uri(port, path))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("X-Request-Id", "request-route")
                .header("X-Correlation-Id", "correlation-route")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static HttpResponse<String> put(
            final int port,
            final String path,
            final String body,
            final String token) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(uri(port, path))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("X-Request-Id", "request-route")
                .header("X-Correlation-Id", "correlation-route")
                .PUT(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static HttpResponse<String> put(final int port, final String path, final String body) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(uri(port, path))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static URI uri(final int port, final String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (final IOException exception) {
            throw new IllegalStateException("Test HTTP port cannot be allocated.", exception);
        }
    }

    private static String validDescriptor() throws Exception {
        return materialFixture().descriptor();
    }

    private static MaterialFixture materialFixture() throws Exception {
        final KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
        final KeyPair keyPair = generator.generateKeyPair();
        final byte[] publicKey = keyPair.getPublic().getEncoded();
        final String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(publicKey);
        final String fingerprint = fingerprint(publicKey);
        final String descriptor = "{"
                + "\"kid\":\"document-token-signing-primary\","
                + "\"alg\":\"EdDSA\","
                + "\"purpose\":\"document-server-token-signing\","
                + "\"iss\":\"egothor-server\","
                + "\"aud\":\"egothor-document-server\","
                + "\"publicKeyX509\":\"" + encoded + "\","
                + "\"publicKeyFingerprint\":\"" + fingerprint + "\","
                + "\"providerId\":\"zeroecho\","
                + "\"providerFingerprint\":\"" + fingerprint + "\","
                + "\"source\":\"SERVER_EXPORTED\","
                + "\"status\":\"ACTIVE\","
                + "\"claimBoundary\":\"egothor-document-server authorization token signing\","
                + "\"policyFingerprint\":\"sha256:0000000000000000000000000000000000000000000000000000000000000000\","
                + "\"authorityGeneration\":0,"
                + "\"keyRealmFingerprint\":\"" + fingerprint + "\""
                + "}";
        return new MaterialFixture(descriptor, keyPair.getPrivate(), fingerprint);
    }

    private static String token(
            final PrivateKey privateKey,
            final Set<String> permissions,
            final String clearanceLabel,
            final int clearanceRank,
            final List<String> compartments,
            final String integrityLabel,
            final int integrityRank,
            final String keyRealmFingerprint) throws Exception {
        final long now = CLOCK.instant().getEpochSecond();
        final String header = "{\"alg\":\"EdDSA\",\"kid\":\"document-token-signing-primary\",\"typ\":\"JWT\"}";
        final String payload = "{\"iss\":\"" + ISSUER + "\","
                + "\"aud\":\"" + AUDIENCE + "\","
                + "\"sub\":\"subject-route\","
                + "\"iat\":" + now + ','
                + "\"nbf\":" + now + ','
                + "\"exp\":" + (now + 300L) + ','
                + "\"jti\":\"jti-route\","
                + "\"dsd\":[\"" + DOMAIN_ID + "\"],"
                + "\"dsp\":" + stringArray(permissions.stream().sorted().toList()) + ','
                + "\"clr\":\"" + clearanceLabel + "\","
                + "\"clrr\":" + clearanceRank + ','
                + "\"cmp\":" + stringArray(compartments) + ','
                + "\"itg\":\"" + integrityLabel + "\","
                + "\"itgr\":" + integrityRank + ','
                + "\"aal\":\"aal2\","
                + "\"amr\":\"mfa\","
                + "\"apid\":\"authority-route\","
                + "\"pver\":\"k10b-v1\","
                + "\"pfp\":\"" + POLICY_FINGERPRINT + "\","
                + "\"agen\":0,"
                + "\"krf\":\"" + keyRealmFingerprint + "\","
                + "\"sdom\":\"security-domain\","
                + "\"rdp\":\"standard\","
                + "\"sid\":\"session-route\","
                + "\"ctx\":\"context-route\"}";
        final String signingInput = base64Url(header.getBytes(StandardCharsets.UTF_8))
                + '.'
                + base64Url(payload.getBytes(StandardCharsets.UTF_8));
        final Signature signature = Signature.getInstance("Ed25519");
        signature.initSign(privateKey);
        signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
        return signingInput + '.' + base64Url(signature.sign());
    }

    private static String storeBody(
            final String sourceKey,
            final String itemVersionId,
            final String fileVersionId,
            final String payload) {
        return storeBody(sourceKey, itemVersionId, FILE_ENTRY_ID, fileVersionId, payload);
    }

    private static String storeBody(
            final String sourceKey,
            final String itemVersionId,
            final String fileEntryId,
            final String fileVersionId,
            final String payload) {
        return "{\"sourceKey\":\"" + json(sourceKey)
                + "\",\"itemVersionId\":\"" + itemVersionId
                + "\",\"fileEntryId\":\"" + fileEntryId
                + "\",\"fileVersionId\":\"" + fileVersionId
                + "\",\"payloadBase64\":\"" + encoded(payload) + "\"}";
    }

    private static String readBody(final String sourceKey) {
        return "{\"sourceKey\":\"" + json(sourceKey) + "\",\"fileEntryId\":\"" + FILE_ENTRY_ID + "\"}";
    }

    private static String sourceBody(final String sourceKey) {
        return "{\"sourceKey\":\"" + json(sourceKey) + "\"}";
    }

    private static String historicalBody(final String sourceKey, final String versionId) {
        return "{\"sourceKey\":\"" + json(sourceKey)
                + "\",\"versionId\":\"" + versionId
                + "\",\"fileEntryId\":\"" + FILE_ENTRY_ID + "\"}";
    }

    private static String snippetBody(final String sourceKey) {
        return "{\"sourceKey\":\"" + json(sourceKey)
                + "\",\"fileEntryId\":\"" + FILE_ENTRY_ID
                + "\",\"selectedTokens\":[\"alpha\"]}";
    }

    private static String indexCurrentBody(final String sourceKey) {
        return indexCurrentBody(sourceKey, FILE_ENTRY_ID);
    }

    private static String indexCurrentBody(final String sourceKey, final String fileEntryId) {
        return "{\"sourceKey\":\"" + json(sourceKey)
                + "\",\"fileEntryId\":\"" + fileEntryId
                + "\",\"documentKeyPolicyId\":\"default-document-key"
                + "\",\"indexFieldName\":\"body\"}";
    }

    private static String materializationBody(final String materializationToken) {
        return "{\"documentKeyPolicyId\":\"default-document-key"
                + "\",\"materializationToken\":\"" + json(materializationToken)
                + "\",\"documentKeyHashHigh\":0"
                + ",\"documentKeyHashLow\":0}";
    }

    private static String materializationBodyWithFileEntry(
            final String materializationToken, final String fileEntryId) {
        return "{\"documentKeyPolicyId\":\"default-document-key"
                + "\",\"materializationToken\":\"" + json(materializationToken)
                + "\",\"fileEntryId\":\"" + json(fileEntryId)
                + "\",\"documentKeyHashHigh\":0,\"documentKeyHashLow\":0}";
    }

    private static String materializationBody(final String materializationToken, final String domainId) {
        return "{\"documentKeyPolicyId\":\"default-document-key"
                + "\",\"materializationToken\":\"" + json(materializationToken)
                + "\",\"domainId\":\"" + json(domainId)
                + "\",\"documentKeyHashHigh\":0"
                + ",\"documentKeyHashLow\":0}";
    }

    private static String extractJsonString(final String body, final String fieldName) {
        final String marker = "\"" + fieldName + "\":\"";
        final int start = body.indexOf(marker);
        assertTrue(start >= 0, body);
        final int valueStart = start + marker.length();
        final int end = body.indexOf('"', valueStart);
        assertTrue(end > valueStart, body);
        return body.substring(valueStart, end);
    }

    private static String encoded(final String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String base64Url(final byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String stringArray(final List<String> values) {
        final StringBuilder builder = new StringBuilder();
        builder.append('[');
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                builder.append(',');
            }
            builder.append('"').append(json(values.get(index))).append('"');
        }
        builder.append(']');
        return builder.toString();
    }

    private static String json(final String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String appendForbiddenField(
            final String descriptor,
            final String fieldName,
            final String fieldValue) {
        return descriptor.substring(0, descriptor.length() - 1) + ",\"" + fieldName + "\":\"" + fieldValue + "\"}";
    }

    private static String fingerprint(final byte[] material) throws Exception {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        final byte[] hash = digest.digest(material);
        final char[] output = new char[hash.length * 2];
        final char[] hex = "0123456789abcdef".toCharArray();
        for (int index = 0; index < hash.length; index++) {
            final int value = hash[index] & 0xff;
            output[index * 2] = hex[value >>> 4];
            output[index * 2 + 1] = hex[value & 0x0f];
        }
        return "sha256:" + new String(output);
    }

    private record MaterialFixture(String descriptor, PrivateKey privateKey, String publicKeyFingerprint) {
    }
}
