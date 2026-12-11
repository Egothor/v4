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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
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
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.AuthoritySnapshot;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.DocumentServerTokenScope;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.IssuePolicy;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerToken.Issued;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadiness;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentTankerKernel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Supported-boundary tests for the K11k index-from-source runtime facade.
 */
final class DocumentServerIndexFromSourceRuntimeTest {

    private static final Instant NOW = Instant.parse("2026-06-30T08:15:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String ISSUER = "egothor-server";
    private static final String AUDIENCE = KappaDocumentServerToken.DOCUMENT_SERVER_AUDIENCE;
    private static final String KEY_ID = "document-token-signing-primary";
    private static final String DOMAIN = "kds-k11k";
    private static final String POLICY = KappaSha256Fingerprint.digestUtf8("k11k-policy").toString();
    private static final String KEY_REALM = KappaSha256Fingerprint.digestUtf8("k11k-key-realm").toString();
    private static final long AUTHORITY_GENERATION = 11L;
    private static final String SOURCE_KEY = "https://example.invalid/k11k/source";
    private static final String FILE_ENTRY_ID = "fle-k11k-main";
    private static final String OTHER_FILE_ENTRY_ID = "fle-k11k-other";
    private static final String LEGACY_SOURCE_ONLY_TOKEN =
            "904d3ed96f69801fab8bf1541705417d66f1c55b270c09c70f51e1ef6c35329e";
    private static final String FILE_VERSION_ID = "fvn-k11k-v1";
    private static final String ITEM_VERSION_ID = "ivn-k11k-v1";
    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 3;
    private static final String KEY_POLICY_ID = "resident-document-key-disabled-v1";
    private static final Fnv1aTermHashFunction HASH_FUNCTION = new Fnv1aTermHashFunction();
    private static final org.egothor.kernel.api.analysis.AnalyzerId ANALYZER_ID =
            new org.egothor.kernel.api.analysis.AnalyzerId(0L, 0L, 0L, 11L);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void supportedBoundaryIndexesSearchesAndMaterializesDocumentServerSource() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        assertEquals("171a20466eb7f4860a0061415069507347a148a2a1cd283ef61049bdbf1f3540",
                DocumentServerIndexFromSourceRuntime.materializationToken(DOMAIN, SOURCE_KEY, FILE_ENTRY_ID));
        store(fixture, SOURCE_KEY, "alpha searchable k11k source text");
        final ResidentTankerKernel kernel = kernel();
        final CapturingWriter writer = new CapturingWriter(kernel);

        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexed =
                fixture.indexRuntime().indexCurrent(
                        indexRequest(SOURCE_KEY),
                        token(
                                fixture,
                                Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                        "request-index",
                        "correlation-index",
                        writer);

        assertEquals("SUCCEEDED", indexed.status());
        assertTrue(indexed.indexed());
        assertEquals(1, writer.inputs().size());
        assertTrue(DocumentKey.hasDocumentServerBackedIndexingPrefix(
                writer.inputs().get(0).documentKey().copyNormalizedKeyBytes()));
        assertFalse(new String(
                writer.inputs().get(0).documentKey().copyNormalizedKeyBytes(),
                StandardCharsets.US_ASCII).contains("example.invalid"));

        final SearchResult search = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm("searchable")), 1));
        final SearchHit hit = search.hits().get(0);
        final DocumentServerIndexFromSourceRuntime.MaterializationResult materialized =
                fixture.indexRuntime().materialize(
                        new DocumentServerIndexFromSourceRuntime.MaterializationRequest(hit.documentKey(), null),
                        token(
                                fixture,
                                Set.of(
                                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET)),
                        "request-materialize",
                        "correlation-materialize");

        assertEquals("MATERIALIZED", materialized.status());
        assertTrue(materialized.metadata().sourceKeyFingerprint().startsWith("sha256:"));
        assertEquals("UNAVAILABLE", materialized.metadata().resultCard().title().status());
        assertEquals("UNAVAILABLE", materialized.metadata().resultCard().displayUrl().status());
        assertEquals("NO_PROJECTION", materialized.metadata().resultCard().snippetStatus());
        assertFalse(indexed.toString().contains(SOURCE_KEY));
        assertFalse(materialized.toString().contains(SOURCE_KEY));
        assertFalse(fixture.audit().toString().contains("alpha searchable"));
        assertFalse(fixture.audit().toString().contains(SOURCE_KEY));
        assertFalse(fixture.audit().toString().contains("target-index"));
    }

    @Test
    void sourceKeyStoreMapsHigherBackendRanksToStrongestKappaLabel() throws Exception {
        final Fixture fixture = fixture(64 * 1024);

        final DocumentServerSourceKeyRuntime.OperationResult result = fixture.sourceRuntime().store(
                new DocumentServerSourceKeyRuntime.StoreRequest(
                        "https://example.invalid/k11k/high-rank-source",
                        "ivn-k11k-high-rank",
                        FILE_ENTRY_ID,
                        "fvn-k11k-high-rank",
                        "high rank source".getBytes(StandardCharsets.UTF_8)),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_STORE), 100, 100),
                "request-high-rank-store",
                "correlation-high-rank-store");

        assertEquals("SUCCEEDED", result.status(), result.toString());
    }

    @Test
    void sourceKeyStoreAcceptsBackendTokenWithNoActiveCompartments() throws Exception {
        final Fixture fixture = fixture(64 * 1024, List.of());
        final String backendToken = token(
                fixture,
                Set.of(
                        KappaDocumentPermission.DOCUMENT_STORE,
                        KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE),
                100,
                100,
                List.of(),
                "STANDARD_DOCUMENT_STORE");

        final DocumentServerSourceKeyRuntime.OperationResult result = fixture.sourceRuntime().store(
                new DocumentServerSourceKeyRuntime.StoreRequest(
                        "repo-doc:README.md",
                        "ivn-k11k-no-compartment",
                        FILE_ENTRY_ID,
                        "fvn-k11k-no-compartment",
                        "no compartment source".getBytes(StandardCharsets.UTF_8)),
                backendToken,
                "request-no-compartment-store",
                "correlation-no-compartment-store");
        final CapturingWriter writer = new CapturingWriter(kernel());
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexed =
                fixture.indexRuntime().indexCurrent(
                        indexRequest("repo-doc:README.md"),
                        backendToken,
                        "request-no-compartment-index",
                        "correlation-no-compartment-index",
                        writer);

        assertEquals("SUCCEEDED", result.status(), result.toString());
        assertEquals("SUCCEEDED", indexed.status(), indexed.toString());
        assertTrue(indexed.indexed());
        assertEquals(1, writer.inputs().size());
    }

    @Test
    void insufficientSourcePermissionFailsBeforeTargetWriterReceivesPayload() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "bravo permission source text");
        final CapturingWriter writer = new CapturingWriter(kernel());

        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult denied =
                fixture.indexRuntime().indexCurrent(
                        indexRequest(SOURCE_KEY),
                        token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_READ_CURRENT)),
                        "request-denied",
                        "correlation-denied",
                        writer);

        assertEquals("DENIED", denied.status());
        assertEquals("AUTHORITY_DENIED", denied.reason());
        assertEquals("INSUFFICIENT_OPERATION_PERMISSION", denied.authorizationReason());
        assertEquals("NOT_ATTEMPTED", denied.targetIndexReason());
        assertEquals(0, writer.inputs().size());
        assertFalse(denied.toString().contains("bravo permission"));
    }

    @Test
    void strictAuditFailureBlocksSourceDisclosureAndTargetIndexing() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "charlie audited source text");
        final DocumentServerIndexFromSourceRuntime failingAuditRuntime = new DocumentServerIndexFromSourceRuntime(
                fixture.configuration(),
                fixture.readiness(),
                event -> {
                    throw new IOException("audit unavailable");
                },
                16);
        final CapturingWriter writer = new CapturingWriter(kernel());

        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult result =
                failingAuditRuntime.indexCurrent(
                        indexRequest(SOURCE_KEY),
                        token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                        "request-audit",
                        "correlation-audit",
                        writer);

        assertEquals("AUDIT_UNAVAILABLE", result.status());
        assertEquals("AUDIT_UNAVAILABLE", result.reason());
        assertEquals(0, writer.inputs().size());
        assertFalse(result.toString().contains("charlie audited"));
    }

    @Test
    void targetWriterFailureDoesNotReportSuccessfulIndexingOrLeakPayload() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "delta target rejected text");
        final String mappingToken = DocumentServerIndexFromSourceRuntime.materializationToken(
                DOMAIN, SOURCE_KEY, FILE_ENTRY_ID);
        final Path mappingFile = new KappaDocumentServerBackedSourceRegistry(
                16, new KappaStorageRoot(fixture.configuration().storageRoot()), new DocumentStoreDomainId(DOMAIN))
                .mappingFile(mappingToken);

        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult result =
                fixture.indexRuntime().indexCurrent(
                        indexRequest(SOURCE_KEY),
                        token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                        "request-target",
                        "correlation-target",
                        documentInput -> {
                            assertTrue(Files.isRegularFile(mappingFile));
                            return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.failed(
                                    "TARGET_AUTHORIZATION_DENIED");
                        });

        assertEquals("FAILED", result.status());
        assertEquals("TARGET_INDEX_FAILED", result.reason());
        assertEquals("TARGET_AUTHORIZATION_DENIED", result.targetIndexReason());
        assertFalse(result.indexed());
        assertTrue(Files.isRegularFile(mappingFile));
        assertFalse(result.toString().contains("delta target"));
        assertFalse(result.toString().contains(SOURCE_KEY));
    }

    @Test
    void differentFileEntriesHaveDistinctTokensAndIndependentBindings() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "original indexed file entry");
        final ResidentTankerKernel kernel = kernel();
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult first = fixture.indexRuntime().indexCurrent(
                indexRequest(SOURCE_KEY),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-first-file", "correlation-first-file", new CapturingWriter(kernel));
        assertEquals("SUCCEEDED", first.status());
        final SearchHit oldHit = kernel.search(new SearchRequest(
                new ExactTermQuery(fieldTerm("original")), 1)).hits().get(0);

        final String otherFileEntryId = OTHER_FILE_ENTRY_ID;
        final DocumentServerSourceKeyRuntime.OperationResult storedOther = fixture.sourceRuntime().store(
                new DocumentServerSourceKeyRuntime.StoreRequest(
                        SOURCE_KEY, "ivn-k11k-v2", otherFileEntryId, "fvn-k11k-v2",
                        "different file entry content".getBytes(StandardCharsets.UTF_8)),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_STORE)),
                "request-second-store", "correlation-second-store");
        assertEquals("SUCCEEDED", storedOther.status());
        final CapturingWriter secondWriter = new CapturingWriter(kernel);
        final String secondToken = DocumentServerIndexFromSourceRuntime.materializationToken(
                DOMAIN, SOURCE_KEY, otherFileEntryId);
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult second = fixture.indexRuntime().indexCurrent(
                new DocumentServerIndexFromSourceRuntime.IndexCurrentRequest(
                        SOURCE_KEY, otherFileEntryId, KEY_POLICY_ID,
                        documentKeyHash(secondToken), FIELD_NAME),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-second-file", "correlation-second-file", secondWriter);

        assertEquals("SUCCEEDED", second.status());
        assertEquals(1, secondWriter.inputs().size());
        assertNotEquals(first.materializationToken(), second.materializationToken());
        final KappaDocumentServerBackedSourceRegistry reopened = new KappaDocumentServerBackedSourceRegistry(
                16, new KappaStorageRoot(fixture.configuration().storageRoot()), new DocumentStoreDomainId(DOMAIN));
        assertEquals(FILE_ENTRY_ID, reopened.resolveMaterialization(oldHit.documentKey()).fileEntryId().value());
        assertEquals(otherFileEntryId, reopened.resolveMaterialization(
                secondWriter.inputs().get(0).documentKey()).fileEntryId().value());
    }

    @Test
    void legacySourceOnlyHitCannotResolveNewFileAfterUpgrade() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "legacy file entry content");
        final Path legacyRecord = new KappaStorageRoot(fixture.configuration().storageRoot())
                .defaultDomainRoot(new DocumentStoreDomainId(DOMAIN))
                .resolve("materialization-mappings")
                .resolve(LEGACY_SOURCE_ONLY_TOKEN.substring(0, 2))
                .resolve(LEGACY_SOURCE_ONLY_TOKEN + ".dsm");
        Files.createDirectories(legacyRecord.getParent());
        Files.write(legacyRecord, new byte[] {1, 2, 3});
        storeOtherFile(fixture);
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult newFile = fixture.indexRuntime().indexCurrent(
                new DocumentServerIndexFromSourceRuntime.IndexCurrentRequest(
                        SOURCE_KEY, OTHER_FILE_ENTRY_ID, KEY_POLICY_ID, new TermHash(0L, 0L), FIELD_NAME),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-new-file", "correlation-new-file", new CapturingWriter(kernel()));
        assertEquals("SUCCEEDED", newFile.status());

        final DocumentServerIndexFromSourceRuntime.MaterializationResult legacyHit = fixture.indexRuntime().materializeToken(
                new DocumentServerIndexFromSourceRuntime.MaterializationTokenRequest(
                        KEY_POLICY_ID, LEGACY_SOURCE_ONLY_TOKEN, documentKeyHash(LEGACY_SOURCE_ONLY_TOKEN), null),
                token(fixture, Set.of(
                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET)),
                "request-legacy-hit", "correlation-legacy-hit");
        assertEquals("DENIED", legacyHit.status());
        assertNull(legacyHit.metadata());
    }

    @Test
    void explicitMaterializationFileEntryMustMatchIndexedBinding() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "original file entry content");
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexed = fixture.indexRuntime().indexCurrent(
                indexRequest(SOURCE_KEY),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-original-file", "correlation-original-file", new CapturingWriter(kernel()));
        assertEquals("SUCCEEDED", indexed.status());
        storeOtherFile(fixture);

        final DocumentServerIndexFromSourceRuntime.MaterializationResult mismatched = fixture.indexRuntime().materializeToken(
                new DocumentServerIndexFromSourceRuntime.MaterializationTokenRequest(
                        KEY_POLICY_ID, indexed.materializationToken(),
                        documentKeyHash(indexed.materializationToken()), OTHER_FILE_ENTRY_ID),
                token(fixture, Set.of(
                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET)),
                "request-mismatched-file", "correlation-mismatched-file");
        assertEquals("DENIED", mismatched.status());
        assertNull(mismatched.metadata());
    }

    private static void storeOtherFile(final Fixture fixture) {
        final DocumentServerSourceKeyRuntime.OperationResult stored = fixture.sourceRuntime().store(
                new DocumentServerSourceKeyRuntime.StoreRequest(
                        SOURCE_KEY, "ivn-k11k-v2", OTHER_FILE_ENTRY_ID, "fvn-k11k-v2",
                        "new file entry content".getBytes(StandardCharsets.UTF_8)),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_STORE)),
                "request-other-store", "correlation-other-store");
        assertEquals("SUCCEEDED", stored.status());
    }

    @Test
    void explicitTargetFailureForSameIdentityPreservesPriorCard() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "original accepted card content");
        final ResidentTankerKernel kernel = kernel();
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult first = fixture.indexRuntime().indexCurrent(
                indexRequest(SOURCE_KEY),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-accepted", "correlation-accepted", new CapturingWriter(kernel));
        assertEquals("SUCCEEDED", first.status());
        final SearchHit oldHit = kernel.search(new SearchRequest(
                new ExactTermQuery(fieldTerm("original")), 1)).hits().get(0);

        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult denied = fixture.indexRuntime().indexCurrent(
                indexRequest(SOURCE_KEY),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-explicit-denial", "correlation-explicit-denial",
                documentInput -> DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.failed(
                        "TARGET_AUTHORIZATION_DENIED"));
        final DocumentServerIndexFromSourceRuntime.MaterializationResult priorCard = fixture.indexRuntime().materialize(
                new DocumentServerIndexFromSourceRuntime.MaterializationRequest(oldHit.documentKey(), FILE_ENTRY_ID),
                token(fixture, Set.of(
                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET)),
                "request-old-card", "correlation-old-card");

        assertEquals("FAILED", denied.status());
        assertEquals("TARGET_INDEX_FAILED", denied.reason());
        assertEquals("MATERIALIZED", priorCard.status());
        assertNotNull(priorCard.metadata());
    }

    @Test
    void sameFileEntryUpdateKeepsTokenAndMaterializesAfterRestart() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "first same-file version");
        final CapturingWriter writer = new CapturingWriter(kernel());
        final String indexAuthority = token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE));
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult first = fixture.indexRuntime().indexCurrent(
                indexRequest(SOURCE_KEY), indexAuthority,
                "request-same-file-first", "correlation-same-file-first", writer);
        assertEquals("SUCCEEDED", first.status());

        final DocumentServerSourceKeyRuntime.OperationResult updated = fixture.sourceRuntime().store(
                new DocumentServerSourceKeyRuntime.StoreRequest(
                        SOURCE_KEY, "ivn-k11k-v2", FILE_ENTRY_ID, "fvn-k11k-v2",
                        "second same-file version".getBytes(StandardCharsets.UTF_8)),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_STORE)),
                "request-same-file-store", "correlation-same-file-store");
        assertEquals("SUCCEEDED", updated.status());
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult second = fixture.indexRuntime().indexCurrent(
                indexRequest(SOURCE_KEY), indexAuthority,
                "request-same-file-second", "correlation-same-file-second", writer);
        assertEquals("SUCCEEDED", second.status());
        assertEquals(first.materializationToken(), second.materializationToken());

        final Fixture restarted = fixture(fixture.readiness(), fixture.audit(), 64 * 1024);
        assertEquals("MATERIALIZED", materializeMapping(
                restarted.indexRuntime(), fixture, first.materializationToken()).status());
    }

    @Test
    void sourcePayloadLimitFailsBeforeTargetWriterReceivesPayload() throws Exception {
        final Fixture storeFixture = fixture(64 * 1024);
        store(storeFixture, SOURCE_KEY, "echo payload exceeds small k11k limit");
        final Fixture smallLimitFixture = fixture(storeFixture.readiness(), storeFixture.audit(), 8);
        final CapturingWriter writer = new CapturingWriter(kernel());

        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult result =
                smallLimitFixture.indexRuntime().indexCurrent(
                        indexRequest(SOURCE_KEY),
                        token(storeFixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                        "request-limit",
                        "correlation-limit",
                        writer);

        assertEquals("FAILED", result.status());
        assertEquals("PAYLOAD_TOO_LARGE", result.reason());
        assertEquals(0, writer.inputs().size());
        assertFalse(result.toString().contains("echo payload"));
    }

    @Test
    void oversizedSourceKeyAndForgedPublicDsKeyFailClosed() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        final String oversizedSourceKey = "a".repeat(8_193);
        final CapturingWriter writer = new CapturingWriter(kernel());

        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult result =
                fixture.indexRuntime().indexCurrent(
                        indexRequest(oversizedSourceKey),
                        token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                        "request-source-key",
                        "correlation-source-key",
                        writer);

        final String token = KappaDocumentServerBackedIndexingAdapter.materializationToken(
                new DocumentStoreDomainId(DOMAIN),
                DocumentSourceKey.callerKey(SOURCE_KEY),
                new StoredFileEntryId(FILE_ENTRY_ID));
        assertEquals("FAILED", result.status());
        assertEquals("VALIDATION_FAILED", result.reason());
        assertEquals(0, writer.inputs().size());
        assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.fromUtf8(KEY_POLICY_ID, "ds:" + token, documentKeyHash(token)));
        assertFalse(result.toString().contains(oversizedSourceKey));
    }

    @Test
    void authorizedMaterializationSurvivesRuntimeRestartWhileUnknownAndUnauthorizedRemainHidden() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "foxtrot materialization hidden text");
        final ResidentTankerKernel kernel = kernel();
        final CapturingWriter writer = new CapturingWriter(kernel);
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexed =
                fixture.indexRuntime().indexCurrent(
                        indexRequest(SOURCE_KEY),
                        token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                        "request-hidden-index",
                        "correlation-hidden-index",
                        writer);
        final SearchHit hit = kernel.search(new SearchRequest(new ExactTermQuery(fieldTerm("foxtrot")), 1))
                .hits()
                .get(0);
        final Fixture restartedFixture = fixture(fixture.readiness(), fixture.audit(), 64 * 1024);

        final DocumentServerIndexFromSourceRuntime.MaterializationResult unauthorized =
                fixture.indexRuntime().materialize(
                        new DocumentServerIndexFromSourceRuntime.MaterializationRequest(hit.documentKey(), FILE_ENTRY_ID),
                        token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT)),
                        "request-hidden-auth",
                        "correlation-hidden-auth");
        final DocumentServerIndexFromSourceRuntime.MaterializationResult restored =
                restartedFixture.indexRuntime().materialize(
                        new DocumentServerIndexFromSourceRuntime.MaterializationRequest(hit.documentKey(), null),
                        token(
                                fixture,
                                Set.of(
                                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET)),
                        "request-hidden-restored",
                        "correlation-hidden-restored");
        final String unknownToken = "0".repeat(64);
        final DocumentServerIndexFromSourceRuntime.MaterializationResult unknown =
                restartedFixture.indexRuntime().materializeToken(
                        new DocumentServerIndexFromSourceRuntime.MaterializationTokenRequest(
                                KEY_POLICY_ID,
                                unknownToken,
                                documentKeyHash(unknownToken),
                                null),
                        token(
                                fixture,
                                Set.of(
                                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET)),
                        "request-hidden-unknown",
                        "correlation-hidden-unknown");

        assertEquals("SUCCEEDED", indexed.status());
        assertEquals("DENIED", unauthorized.status());
        assertEquals("MATERIALIZED", restored.status());
        assertEquals("DENIED", unknown.status());
        assertNull(unauthorized.metadata());
        assertNotNull(restored.metadata());
        assertNull(unknown.metadata());
        assertFalse(unauthorized.toString().contains("foxtrot"));
        assertFalse(restored.toString().contains(SOURCE_KEY));
        assertFalse(unknown.toString().contains(SOURCE_KEY));
    }

    @Test
    void malformedDurableMappingsFailClosedAsUnavailable() throws Exception {
        final Fixture fixture = fixture(64 * 1024);
        store(fixture, SOURCE_KEY, "durable mapping validation text");
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult indexed = fixture.indexRuntime().indexCurrent(
                indexRequest(SOURCE_KEY),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-mapping-index", "correlation-mapping-index", new CapturingWriter(kernel()));
        assertEquals("SUCCEEDED", indexed.status());
        final String mappingToken = indexed.materializationToken();
        final KappaDocumentServerBackedSourceRegistry registry = new KappaDocumentServerBackedSourceRegistry(
                16, new KappaStorageRoot(fixture.configuration().storageRoot()), new DocumentStoreDomainId(DOMAIN));
        final Path mappingFile = registry.mappingFile(mappingToken);
        final byte[] original = Files.readAllBytes(mappingFile);

        Files.write(mappingFile, java.util.Arrays.copyOf(original, original.length - 1));
        assertUnavailableMapping(fixture, mappingToken);
        Files.write(mappingFile, original);

        final byte[] badVersion = original.clone();
        badVersion[11] = (byte) 3;
        Files.write(mappingFile, badVersion);
        assertUnavailableMapping(fixture, mappingToken);
        Files.write(mappingFile, original);

        final byte[] badChecksum = original.clone();
        badChecksum[badChecksum.length - 1] ^= 1;
        Files.write(mappingFile, badChecksum);
        assertUnavailableMapping(fixture, mappingToken);
        Files.write(mappingFile, original);

        final byte[] wrongToken = original.clone();
        wrongToken[12] ^= 1;
        Files.write(mappingFile, wrongToken);
        assertUnavailableMapping(fixture, mappingToken);
        Files.write(mappingFile, original);

        final Path externalRecord = temporaryDirectory.resolve("external-mapping-record");
        Files.write(externalRecord, original);
        Files.delete(mappingFile);
        Files.createSymbolicLink(mappingFile, externalRecord);
        assertThrows(KappaMaterializationMappingUnavailableException.class,
                () -> fixture(fixture.readiness(), fixture.audit(), 64 * 1024));
        Files.delete(mappingFile);
        Files.write(mappingFile, original);

        final DocumentServerIndexFromSourceRuntime restarted = fixture(fixture.readiness(), fixture.audit(), 64 * 1024)
                .indexRuntime();
        assertEquals("MATERIALIZED", materializeMapping(restarted, fixture, mappingToken).status());

        final Path abandonedStaging = mappingFile.resolveSibling(mappingToken + ".staging");
        Files.write(abandonedStaging, new byte[] {1, 2, 3});
        final DocumentServerIndexFromSourceRuntime.IndexFromSourceResult recovered = restarted.indexCurrent(
                indexRequest(SOURCE_KEY),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE)),
                "request-staging-recovery", "correlation-staging-recovery", new CapturingWriter(kernel()));
        assertEquals("SUCCEEDED", recovered.status());
        assertFalse(Files.exists(abandonedStaging));
    }

    private void assertUnavailableMapping(final Fixture fixture, final String mappingToken) {
        final DocumentServerIndexFromSourceRuntime restarted = fixture(fixture.readiness(), fixture.audit(), 64 * 1024)
                .indexRuntime();
        final DocumentServerIndexFromSourceRuntime.MaterializationResult result = materializeMapping(
                restarted, fixture, mappingToken);
        assertEquals("UNAVAILABLE", result.status());
        assertEquals("MAPPING_UNAVAILABLE", result.reason());
        assertNull(result.metadata());
    }

    private static DocumentServerIndexFromSourceRuntime.MaterializationResult materializeMapping(
            final DocumentServerIndexFromSourceRuntime runtime,
            final Fixture fixture,
            final String mappingToken) {
        return runtime.materializeToken(
                new DocumentServerIndexFromSourceRuntime.MaterializationTokenRequest(
                        KEY_POLICY_ID, mappingToken, documentKeyHash(mappingToken), null),
                token(fixture, Set.of(
                        KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT,
                        KappaDocumentPermission.DOCUMENT_READ_METADATA,
                        KappaDocumentPermission.DOCUMENT_READ_SNIPPET)),
                "request-mapping-read", "correlation-mapping-read");
    }

    private Fixture fixture(final int maxPayloadBytes) throws Exception {
        return fixture(maxPayloadBytes, List.of("finance"));
    }

    private Fixture fixture(final int maxPayloadBytes, final List<String> requiredCompartments) throws Exception {
        final KeyPair keyPair = keyPair();
        final CapturingAudit audit = new CapturingAudit();
        final DocumentServerVerificationReadiness readiness = DocumentServerVerificationReadiness.fixedDescriptor(
                descriptorJson(keyPair),
                DocumentServerVerificationMaterialSourceKind.EXTERNALLY_MOUNTED,
                ISSUER,
                AUDIENCE,
                CLOCK);
        readiness.probe();
        return fixture(keyPair, readiness, audit, maxPayloadBytes, requiredCompartments);
    }

    private Fixture fixture(
            final DocumentServerVerificationReadiness readiness,
            final CapturingAudit audit,
            final int maxPayloadBytes) {
        return fixture(null, readiness, audit, maxPayloadBytes, List.of("finance"));
    }

    private Fixture fixture(
            final KeyPair keyPair,
            final DocumentServerVerificationReadiness readiness,
            final CapturingAudit audit,
            final int maxPayloadBytes,
            final List<String> requiredCompartments) {
        final DocumentServerSourceKeyRuntime.Configuration configuration = new DocumentServerSourceKeyRuntime
                .Configuration(
                        temporaryDirectory.resolve("kappa-root").toAbsolutePath(),
                        DOMAIN,
                        POLICY,
                        maxPayloadBytes,
                        32,
                        16,
                        ClassificationLevel.SECRET.code(),
                        requiredCompartments,
                        IntegrityLevel.STANDARD.code());
        final DocumentServerSourceKeyRuntime sourceRuntime = new DocumentServerSourceKeyRuntime(
                configuration,
                readiness,
                audit);
        final DocumentServerIndexFromSourceRuntime indexRuntime = new DocumentServerIndexFromSourceRuntime(
                configuration,
                readiness,
                audit,
                16);
        return new Fixture(keyPair, readiness, audit, configuration, sourceRuntime, indexRuntime);
    }

    private static void store(
            final Fixture fixture,
            final String sourceKey,
            final String payload) {
        final DocumentServerSourceKeyRuntime.OperationResult result = fixture.sourceRuntime().store(
                new DocumentServerSourceKeyRuntime.StoreRequest(
                        sourceKey,
                        ITEM_VERSION_ID,
                        FILE_ENTRY_ID,
                        FILE_VERSION_ID,
                        payload.getBytes(StandardCharsets.UTF_8)),
                token(fixture, Set.of(KappaDocumentPermission.DOCUMENT_STORE)),
                "request-store",
                "correlation-store");
        assertEquals("SUCCEEDED", result.status(), result.toString());
    }

    private static DocumentServerIndexFromSourceRuntime.IndexCurrentRequest indexRequest(final String sourceKey) {
        final String token = KappaDocumentServerBackedIndexingAdapter.materializationToken(
                new DocumentStoreDomainId(DOMAIN),
                DocumentSourceKey.callerKey(SOURCE_KEY),
                new StoredFileEntryId(FILE_ENTRY_ID));
        return new DocumentServerIndexFromSourceRuntime.IndexCurrentRequest(
                sourceKey,
                FILE_ENTRY_ID,
                KEY_POLICY_ID,
                documentKeyHash(token),
                FIELD_NAME);
    }

    private static String token(final Fixture fixture, final Set<KappaDocumentPermission> permissions) {
        return token(
                fixture,
                permissions,
                ClassificationLevel.SECRET.code(),
                IntegrityLevel.STANDARD.code());
    }

    private static String token(
            final Fixture fixture,
            final Set<KappaDocumentPermission> permissions,
            final int clearanceRank,
            final int integrityRank) {
        return token(fixture, permissions, clearanceRank, integrityRank, List.of("finance"));
    }

    private static String token(
            final Fixture fixture,
            final Set<KappaDocumentPermission> permissions,
            final int clearanceRank,
            final int integrityRank,
            final List<String> compartments) {
        return token(fixture, permissions, clearanceRank, integrityRank, compartments, "authority-k11k");
    }

    private static String token(
            final Fixture fixture,
            final Set<KappaDocumentPermission> permissions,
            final int clearanceRank,
            final int integrityRank,
            final List<String> compartments,
            final String authorityProfileId) {
        final Issued issued = KappaDocumentServerToken.issue(
                new IssuePolicy(ISSUER, AUDIENCE, KEY_ID, Duration.ofMinutes(5L), Duration.ofMinutes(15L)),
                authority(permissions, clearanceRank, integrityRank, compartments, authorityProfileId),
                DocumentServerTokenScope.singleDomain(new DocumentStoreDomainId(DOMAIN), permissions),
                "jti-k11k",
                CLOCK,
                fixture.keyPair().getPrivate());
        return issued.tokenValue();
    }

    private static AuthoritySnapshot authority(
            final Set<KappaDocumentPermission> permissions,
            final int clearanceRank,
            final int integrityRank,
            final List<String> compartments,
            final String authorityProfileId) {
        final EnumSet<KappaDocumentPermission> authorityPermissions = EnumSet.copyOf(permissions);
        authorityPermissions.add(KappaDocumentPermission.DOCUMENT_TOKEN_ISSUE);
        return new AuthoritySnapshot(
                "sub-k11k",
                "sec-domain",
                authorityPermissions,
                ClassificationLevel.SECRET.name(),
                clearanceRank,
                compartments,
                IntegrityLevel.STANDARD.name(),
                integrityRank,
                "API_KEY",
                "HIGH",
                authorityProfileId,
                "v1",
                POLICY,
                AUTHORITY_GENERATION,
                KEY_REALM,
                "redacted",
                "sid-k11k",
                "authctx-k11k");
    }

    private static ResidentTankerKernel kernel() {
        return ResidentTankerKernel.create(
                new StaticFieldProjectionPlan(List.of(new FieldProjection(
                        FIELD_NAME,
                        FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE))),
                HASH_FUNCTION,
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(16, 128, 64));
    }

    private static FieldTermKey fieldTerm(final String term) {
        final byte[] termBytes = term.getBytes(StandardCharsets.UTF_8);
        return FieldTermKey.of(FIELD_ID, HASH_FUNCTION.hash(ANALYZER_ID, termBytes, 0, termBytes.length));
    }

    private static TermHash documentKeyHash(final String token) {
        final byte[] preimage = DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(KEY_POLICY_ID, token);
        return HASH_FUNCTION.hash(ANALYZER_ID, preimage, 0, preimage.length);
    }

    private static String descriptorJson(final KeyPair keyPair) {
        return "{"
                + "\"kid\":\"" + KEY_ID + "\","
                + "\"alg\":\"EdDSA\","
                + "\"purpose\":\"document-server-token-signing\","
                + "\"iss\":\"" + ISSUER + "\","
                + "\"aud\":\"" + AUDIENCE + "\","
                + "\"publicKeyX509\":\"" + publicKeyMaterial(keyPair) + "\","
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

    private static String base64Url(final byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private record Fixture(
            KeyPair keyPair,
            DocumentServerVerificationReadiness readiness,
            CapturingAudit audit,
            DocumentServerSourceKeyRuntime.Configuration configuration,
            DocumentServerSourceKeyRuntime sourceRuntime,
            DocumentServerIndexFromSourceRuntime indexRuntime) {
    }

    private static final class CapturingWriter implements DocumentServerIndexFromSourceRuntime.TargetIndexWriter {

        private final ResidentTankerKernel kernel;
        private final List<DocumentInput> inputs;

        CapturingWriter(final ResidentTankerKernel kernel) {
            this.kernel = kernel;
            this.inputs = new ArrayList<>();
        }

        @Override
        public DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult index(
                final DocumentInput documentInput) {
            inputs.add(documentInput);
            kernel.applyMutations(List.of(new AddDocument(documentInput)));
            return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.succeeded();
        }

        List<DocumentInput> inputs() {
            return inputs;
        }
    }

    private static final class CapturingAudit implements DocumentServerSourceKeyRuntime.AuditSink {

        private final List<DocumentServerSourceKeyRuntime.AuditEvent> events = new ArrayList<>();

        @Override
        public void record(final DocumentServerSourceKeyRuntime.AuditEvent event) {
            events.add(event);
        }

        @Override
        public String toString() {
            return events.toString();
        }
    }
}
