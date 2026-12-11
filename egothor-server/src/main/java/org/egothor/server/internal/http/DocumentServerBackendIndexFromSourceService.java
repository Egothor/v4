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

package org.egothor.server.internal.http;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.server.configuration.EgothorDocumentServerIndexFromSourceConfiguration;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenIssuerService.DocumentServerTokenIssueStatus;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.DocumentMutationFailureReason;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.DocumentMutationStatus;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.identity.SubjectSession;

final class DocumentServerBackendIndexFromSourceService {

    private static final String DEFAULT_DOCUMENT_KEY_POLICY_ID = "default-document-key";
    private static final String DEFAULT_INDEX_FIELD_NAME = "body";
    private static final String NONE = "NONE";
    private static final String ALLOWED = "ALLOWED";
    private static final String NOT_ATTEMPTED = "NOT_ATTEMPTED";
    private static final int MAX_SOURCE_COUNT = 256;
    private static final int MAX_BEARER_TOKEN_LENGTH = 32_768;
    private static final int MAX_SOURCE_KEY_LENGTH = 8_192;
    private static final int MAX_FILE_ENTRY_ID_LENGTH = 96;
    private static final int MAX_FIELD_NAME_LENGTH = 128;
    private static final int MAX_KEY_POLICY_ID_LENGTH = 128;
    private static final org.egothor.kernel.api.analysis.AnalyzerId DOCUMENT_KEY_HASH_ANCHOR =
            new org.egothor.kernel.api.analysis.AnalyzerId(0L, 0L, 0L, 0L);

    private final boolean enabled;
    private final RemoteDocumentServerClient documentServerClient;
    private final TrustedTargetWriter targetWriter;
    private final Fnv1aTermHashFunction hashFunction;

    private DocumentServerBackendIndexFromSourceService(
            final boolean enabled,
            final RemoteDocumentServerClient documentServerClient,
            final TrustedTargetWriter targetWriter) {
        this.enabled = enabled;
        this.documentServerClient = documentServerClient;
        this.targetWriter = targetWriter;
        this.hashFunction = new Fnv1aTermHashFunction();
    }

    static DocumentServerBackendIndexFromSourceService disabledForSearchOnly() {
        return new DocumentServerBackendIndexFromSourceService(false, null, null);
    }

    static DocumentServerBackendIndexFromSourceService configured(
            final EgothorDocumentServerIndexFromSourceConfiguration configuration,
            final DocumentMutationService documentMutationService,
            final Clock clock) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(clock, "clock");
        if (!configuration.enabled()) {
            return new DocumentServerBackendIndexFromSourceService(false, null, null);
        }
        return new DocumentServerBackendIndexFromSourceService(
                true,
                new JdkRemoteDocumentServerClient(configuration),
                mutationServiceTargetWriter(Objects.requireNonNull(documentMutationService, "documentMutationService")));
    }

    static DocumentServerBackendIndexFromSourceService forClient(
            final RemoteDocumentServerClient client,
            final TrustedTargetWriter targetWriter) {
        return new DocumentServerBackendIndexFromSourceService(
                true,
                Objects.requireNonNull(client, "client"),
                Objects.requireNonNull(targetWriter, "targetWriter"));
    }

    IndexFromSourceResponse index(
            final String indexId,
            final IndexFromSourceRequest request,
            final DocumentMutationContext context) {
        if (!enabled) {
            return IndexFromSourceResponse.disabled();
        }
        final ArrayList<IndexFromSourceItemResult> results = new ArrayList<>(request.sources().size());
        int indexedCount = 0;
        int failedCount = 0;
        for (int index = 0; index < request.sources().size(); index++) {
            final SourceEntry source = request.sources().get(index);
            final IndexFromSourceItemResult item = indexSource(indexId, request, context, index, source);
            if (item.indexed()) {
                indexedCount++;
            } else {
                failedCount++;
            }
            results.add(item);
        }
        return new IndexFromSourceResponse("COMPLETED", request.sources().size(), indexedCount, failedCount, results);
    }

    private IndexFromSourceItemResult indexSource(
            final String indexId,
            final IndexFromSourceRequest request,
            final DocumentMutationContext context,
            final int sourceIndex,
            final SourceEntry source) {
        final RemoteIndexCurrentResult remote = documentServerClient.indexCurrent(
                new RemoteIndexCurrentRequest(
                        source.sourceKey(),
                        source.fileEntryId(),
                        request.indexFieldName(),
                        request.documentKeyPolicyId()),
                request.documentServerToken(),
                context.requestId(),
                context.correlationId());
        if (!remote.sourceDisclosed()) {
            return item(sourceIndex, source.sourceKey(), remote, NOT_ATTEMPTED, false);
        }
        final TermHash documentKeyHash = documentKeyHash(request.documentKeyPolicyId(), remote.materializationToken());
        final DocumentInput documentInput = DocumentServerBackedIndexingAccess.documentInput(
                remote.externalId(),
                List.of(new DocumentField(remote.indexFieldName(), remote.payloadCopy())),
                DocumentServerBackedIndexingAccess.documentKey(
                        request.documentKeyPolicyId(),
                        remote.materializationToken(),
                        documentKeyHash),
                remote.materializationToken());
        final DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult targetResult =
                writeTrusted(indexId, documentInput, context);
        if (!"SUCCEEDED".equals(targetResult.status())) {
            return item(sourceIndex, source.sourceKey(), remote.withTargetFailure(targetResult.reason()), targetResult.reason(), false);
        }
        return item(sourceIndex, source.sourceKey(), remote.withIndexed(), targetResult.reason(), true);
    }

    DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
            final DocumentKey documentKey,
            final String fileEntryId,
            final String bearerToken,
            final String domainSelector,
            final String requestId,
            final String correlationId) {
        return materialize(
                documentKey,
                fileEntryId,
                bearerToken,
                domainSelector,
                null,
                null,
                null,
                requestId,
                correlationId);
    }

    DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
            final DocumentKey documentKey,
            final String fileEntryId,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return materialize(
                documentKey,
                fileEntryId,
                bearerToken,
                DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN,
                requestId,
                correlationId);
    }

    DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
            final DocumentKey documentKey,
            final String fileEntryId,
            final String bearerToken,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final BackendMaterializationTokenIssuer tokenIssuer,
            final String requestId,
            final String correlationId) {
        return materialize(
                documentKey,
                fileEntryId,
                bearerToken,
                DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN,
                session,
                snapshot,
                tokenIssuer,
                requestId,
                correlationId);
    }

    DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
            final DocumentKey documentKey,
            final String fileEntryId,
            final String bearerToken,
            final String domainSelector,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final BackendMaterializationTokenIssuer tokenIssuer,
            final String requestId,
            final String correlationId) {
        if (!enabled || documentKey == null) {
            return null;
        }
        if (!defaultDomainSelected(domainSelector)) {
            return materializationFailure(
                    "UNSUPPORTED",
                    "UNSUPPORTED_DOMAIN",
                    "UNSUPPORTED_DOMAIN",
                    "INCOMPATIBLE_AUTHORITY_EVIDENCE",
                    requestId,
                    correlationId);
        }
        final String token = materializationToken(documentKey);
        if (token == null) {
            return null;
        }
        final MaterializationAuthority authority = materializationAuthority(
                bearerToken,
                session,
                snapshot,
                tokenIssuer,
                requestId,
                correlationId);
        if (authority.result() != null) {
            return authority.result();
        }
        return documentServerClient.materialize(
                new RemoteMaterializationRequest(
                        documentKey.keyPolicyId(),
                        token,
                        documentKey.keyHash(),
                        optionalToken(fileEntryId, "fileEntryId", MAX_FILE_ENTRY_ID_LENGTH)),
                authority.bearerToken(),
                requestId,
                correlationId);
    }

    private static MaterializationAuthority materializationAuthority(
            final String bearerToken,
            final SubjectSession session,
            final IdentityRepositorySnapshot snapshot,
            final BackendMaterializationTokenIssuer tokenIssuer,
            final String requestId,
            final String correlationId) {
        if (bearerToken != null && !bearerToken.isBlank()) {
            return MaterializationAuthority.token(bearerToken.trim(), MaterializationTokenCustody.CALLER_SUPPLIED);
        }
        if (session == null || snapshot == null || tokenIssuer == null) {
            return MaterializationAuthority.failure(materializationFailure(
                    "AUTHORITY_DENIED",
                    "BACKEND_SUBSTITUTE_UNAVAILABLE",
                    "INCOMPATIBLE_AUTHORITY_EVIDENCE",
                    requestId,
                    correlationId));
        }
        final DocumentServerTokenIssueResult result = tokenIssuer.issueBackendSearchResultMaterializationToken(
                session,
                snapshot,
                requestId,
                correlationId);
        if (result.status() == DocumentServerTokenIssueStatus.SUCCESS) {
            return MaterializationAuthority.token(
                    result.tokenValue(),
                    MaterializationTokenCustody.BACKEND_SUBSTITUTE_NOT_EXPOSED);
        }
        return MaterializationAuthority.failure(materializationFailure(
                tokenIssueMaterializationReason(result.status()),
                result.reason().name(),
                tokenIssueAuthorizationReason(result.status()),
                requestId,
                correlationId));
    }

    private static String tokenIssueMaterializationReason(final DocumentServerTokenIssueStatus status) {
        return switch (status) {
            case DENIED, REJECTED -> "AUTHORITY_DENIED";
            case UNAVAILABLE, FAILED -> "DOCUMENT_SERVER_TOKEN_UNAVAILABLE";
            case SUCCESS -> NONE;
        };
    }

    private static String tokenIssueAuthorizationReason(final DocumentServerTokenIssueStatus status) {
        return switch (status) {
            case DENIED -> "INSUFFICIENT_OPERATION_PERMISSION";
            case REJECTED, UNAVAILABLE, FAILED -> "INCOMPATIBLE_AUTHORITY_EVIDENCE";
            case SUCCESS -> ALLOWED;
        };
    }

    private static boolean defaultDomainSelected(final String domainSelector) {
        return domainSelector == null
                || DocumentServerTokenIssuerService.DEFAULT_DOCUMENT_STORE_DOMAIN.equals(domainSelector);
    }

    private DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult writeTrusted(
            final String indexId,
            final DocumentInput documentInput,
            final DocumentMutationContext context) {
        try {
            return targetWriter.write(indexId, documentInput, context);
        } catch (final IllegalArgumentException | IllegalStateException | SecurityException exception) {
            return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.failed("TARGET_MUTATION_FAILED");
        }
    }

    private static TrustedTargetWriter mutationServiceTargetWriter(final DocumentMutationService documentMutationService) {
        return (indexId, documentInput, context) -> {
            final DocumentMutationResult result = documentMutationService.putTrustedDocumentServerDocument(
                    indexId,
                    documentInput,
                    context);
            if (result.failureReason() == null
                    && (result.status() == DocumentMutationStatus.ADDED
                    || result.status() == DocumentMutationStatus.UPDATED)) {
                return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.succeeded();
            }
            final DocumentMutationFailureReason reason = result.failureReason();
            return DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult.failed(
                    reason == null ? "TARGET_MUTATION_FAILED" : reason.name());
        };
    }

    private IndexFromSourceItemResult item(
            final int sourceIndex,
            final String sourceKey,
            final RemoteIndexCurrentResult result,
            final String targetIndexReason,
            final boolean indexed) {
        return new IndexFromSourceItemResult(
                sourceIndex,
                sourceKeyFingerprint(sourceKey),
                indexed ? "INDEXED" : "FAILED",
                indexed ? NONE : result.reason(),
                result.authorityReason(),
                result.authorizationReason(),
                targetIndexReason,
                indexed);
    }

    private TermHash documentKeyHash(final String keyPolicyId, final String materializationToken) {
        final byte[] preimage = DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(
                keyPolicyId,
                materializationToken);
        return hashFunction.hash(DOCUMENT_KEY_HASH_ANCHOR, preimage, 0, preimage.length);
    }

    private static String materializationToken(final DocumentKey documentKey) {
        final byte[] keyBytes = documentKey.copyNormalizedKeyBytes();
        final byte[] prefix = DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_PREFIX.getBytes(StandardCharsets.US_ASCII);
        if (!DocumentKey.hasDocumentServerBackedIndexingPrefix(keyBytes)
                || keyBytes.length != prefix.length + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH) {
            return null;
        }
        final String token = new String(
                keyBytes,
                prefix.length,
                DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH,
                StandardCharsets.US_ASCII);
        for (int index = 0; index < token.length(); index++) {
            final char character = token.charAt(index);
            if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f'))) {
                return null;
            }
        }
        return token;
    }

    private static String sourceKeyFingerprint(final String sourceKey) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + HexFormat.of().formatHex(digest.digest(sourceKey.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    static IndexFromSourceRequest parseRequest(final String body) {
        final Map<String, Object> object = HttpTransportJson.parseObject(body);
        final String token = HttpTransportJson.requireString(object, "documentServerToken", MAX_BEARER_TOKEN_LENGTH);
        final String indexFieldName = HttpTransportJson.optionalString(object, "indexFieldName", MAX_FIELD_NAME_LENGTH);
        final String keyPolicyId = HttpTransportJson.optionalString(
                object,
                "documentKeyPolicyId",
                MAX_KEY_POLICY_ID_LENGTH);
        final List<Object> sourceObjects = HttpTransportJson.requireArray(object, "sources");
        if (sourceObjects.isEmpty() || sourceObjects.size() > MAX_SOURCE_COUNT) {
            throw new IllegalArgumentException("Source count is outside the supported bound.");
        }
        final ArrayList<SourceEntry> sources = new ArrayList<>(sourceObjects.size());
        for (final Object sourceObject : sourceObjects) {
            final Map<String, Object> source = HttpTransportJson.requireObject(sourceObject);
            sources.add(new SourceEntry(
                    HttpTransportJson.requireString(source, "sourceKey", MAX_SOURCE_KEY_LENGTH),
                    HttpTransportJson.requireString(source, "fileEntryId", MAX_FILE_ENTRY_ID_LENGTH)));
        }
        return new IndexFromSourceRequest(
                token,
                indexFieldName == null ? DEFAULT_INDEX_FIELD_NAME : indexFieldName,
                keyPolicyId == null ? DEFAULT_DOCUMENT_KEY_POLICY_ID : keyPolicyId,
                sources);
    }

    record IndexFromSourceRequest(
            String documentServerToken,
            String indexFieldName,
            String documentKeyPolicyId,
            List<SourceEntry> sources) {

        IndexFromSourceRequest {
            documentServerToken = requireToken(documentServerToken, "documentServerToken", MAX_BEARER_TOKEN_LENGTH);
            indexFieldName = requireToken(indexFieldName, "indexFieldName", MAX_FIELD_NAME_LENGTH);
            documentKeyPolicyId = requireToken(documentKeyPolicyId, "documentKeyPolicyId", MAX_KEY_POLICY_ID_LENGTH);
            sources = List.copyOf(Objects.requireNonNull(sources, "sources"));
        }
    }

    record SourceEntry(String sourceKey, String fileEntryId) {

        SourceEntry {
            sourceKey = requireText(sourceKey, "sourceKey", MAX_SOURCE_KEY_LENGTH);
            fileEntryId = requireToken(fileEntryId, "fileEntryId", MAX_FILE_ENTRY_ID_LENGTH);
        }
    }

    record IndexFromSourceResponse(
            String status,
            int acceptedSourceCount,
            int indexedSourceCount,
            int failedSourceCount,
            List<IndexFromSourceItemResult> results) {

        static IndexFromSourceResponse disabled() {
            return new IndexFromSourceResponse("DISABLED", 0, 0, 0, List.of());
        }

        IndexFromSourceResponse {
            status = requireToken(status, "status", 64);
            results = List.copyOf(Objects.requireNonNull(results, "results"));
        }
    }

    record IndexFromSourceItemResult(
            int sourceIndex,
            String sourceKeyFingerprint,
            String status,
            String reason,
            String authorityReason,
            String authorizationReason,
            String targetIndexReason,
            boolean indexed) {

        IndexFromSourceItemResult {
            sourceKeyFingerprint = requireToken(sourceKeyFingerprint, "sourceKeyFingerprint", 80);
            status = requireToken(status, "status", 64);
            reason = requireToken(reason, "reason", 96);
            authorityReason = requireToken(authorityReason, "authorityReason", 96);
            authorizationReason = requireToken(authorizationReason, "authorizationReason", 96);
            targetIndexReason = requireToken(targetIndexReason, "targetIndexReason", 96);
        }
    }

    record RemoteIndexCurrentRequest(
            String sourceKey,
            String fileEntryId,
            String indexFieldName,
            String documentKeyPolicyId) {
    }

    record RemoteMaterializationRequest(
            String documentKeyPolicyId,
            String materializationToken,
            TermHash documentKeyHash,
            String fileEntryId) {
    }

    record RemoteIndexCurrentResult(
            String status,
            String reason,
            String authorityReason,
            String authorizationReason,
            String requestId,
            String correlationId,
            String materializationToken,
            String externalId,
            String indexFieldName,
            byte[] payload,
            boolean indexed) {

        static RemoteIndexCurrentResult failed(
                final String reason,
                final String authorityReason,
                final String authorizationReason,
                final String requestId,
                final String correlationId) {
            return new RemoteIndexCurrentResult(
                    "FAILED",
                    reason,
                    authorityReason,
                    authorizationReason,
                    safeToken(requestId, "request-remote"),
                    safeToken(correlationId, "correlation-remote"),
                    null,
                    null,
                    null,
                    new byte[0],
                    false);
        }

        RemoteIndexCurrentResult {
            status = requireToken(status, "status", 64);
            reason = requireToken(reason, "reason", 96);
            authorityReason = requireToken(authorityReason, "authorityReason", 96);
            authorizationReason = requireToken(authorizationReason, "authorizationReason", 96);
            requestId = requireToken(requestId, "requestId", 128);
            correlationId = requireToken(correlationId, "correlationId", 128);
            if (indexed) {
                materializationToken = requireToken(materializationToken, "materializationToken", 64);
                externalId = requireToken(externalId, "externalId", 128);
                indexFieldName = requireToken(indexFieldName, "indexFieldName", 128);
                payload = Objects.requireNonNull(payload, "payload").clone();
            } else {
                materializationToken = "";
                externalId = "";
                indexFieldName = "";
                payload = new byte[0];
            }
        }

        boolean sourceDisclosed() {
            return indexed && "SUCCEEDED".equals(status);
        }

        byte[] payloadCopy() {
            return payload.clone();
        }

        RemoteIndexCurrentResult withTargetFailure(final String targetReason) {
            return failed(
                    targetReason == null ? "TARGET_INDEX_FAILED" : targetReason,
                    authorityReason,
                    authorizationReason,
                    requestId,
                    correlationId);
        }

        RemoteIndexCurrentResult withIndexed() {
            return new RemoteIndexCurrentResult(
                    "SUCCEEDED",
                    NONE,
                    authorityReason,
                    authorizationReason,
                    requestId,
                    correlationId,
                    materializationToken,
                    externalId,
                    indexFieldName,
                    payload,
                    true);
        }
    }

    interface RemoteDocumentServerClient {

        RemoteIndexCurrentResult indexCurrent(
                RemoteIndexCurrentRequest request,
                String bearerToken,
                String requestId,
                String correlationId);

        DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                RemoteMaterializationRequest request,
                String bearerToken,
                String requestId,
                String correlationId);
    }

    interface TrustedTargetWriter {

        DocumentServerIndexFromSourceRuntime.TargetIndexWriteResult write(
                String indexId,
                DocumentInput documentInput,
                DocumentMutationContext context);
    }

    interface BackendMaterializationTokenIssuer {

        DocumentServerTokenIssueResult issueBackendSearchResultMaterializationToken(
                SubjectSession session,
                IdentityRepositorySnapshot snapshot,
                String requestId,
                String correlationId);
    }

    private enum MaterializationTokenCustody {
        CALLER_SUPPLIED,
        BACKEND_SUBSTITUTE_NOT_EXPOSED
    }

    private record MaterializationAuthority(
            String bearerToken,
            MaterializationTokenCustody custody,
            DocumentServerIndexFromSourceRuntime.MaterializationResult result) {

        static MaterializationAuthority token(
                final String bearerToken,
                final MaterializationTokenCustody custody) {
            return new MaterializationAuthority(
                    requireToken(bearerToken, "bearerToken", MAX_BEARER_TOKEN_LENGTH),
                    Objects.requireNonNull(custody, "custody"),
                    null);
        }

        static MaterializationAuthority failure(
                final DocumentServerIndexFromSourceRuntime.MaterializationResult result) {
            return new MaterializationAuthority("", null, Objects.requireNonNull(result, "result"));
        }
    }

    static final class JdkRemoteDocumentServerClient implements RemoteDocumentServerClient {

        private static final String INDEX_CURRENT_PATH = "/v1/documents/source-key/index-current";
        private static final String MATERIALIZE_PATH = "/v1/documents/source-key/materialize-result";

        private final EgothorDocumentServerIndexFromSourceConfiguration configuration;
        private final HttpClient httpClient;

        JdkRemoteDocumentServerClient(final EgothorDocumentServerIndexFromSourceConfiguration configuration) {
            this.configuration = Objects.requireNonNull(configuration, "configuration");
            this.httpClient = HttpClient.newBuilder()
                    .connectTimeout(configuration.connectTimeout())
                    .build();
        }

        @Override
        public RemoteIndexCurrentResult indexCurrent(
                final RemoteIndexCurrentRequest request,
                final String bearerToken,
                final String requestId,
                final String correlationId) {
            final String body = "{\"sourceKey\":" + HttpTransportJson.quote(request.sourceKey())
                    + ",\"fileEntryId\":" + HttpTransportJson.quote(request.fileEntryId())
                    + ",\"indexFieldName\":" + HttpTransportJson.quote(request.indexFieldName())
                    + ",\"documentKeyPolicyId\":" + HttpTransportJson.quote(request.documentKeyPolicyId()) + '}';
            final RemoteResponse response = post(INDEX_CURRENT_PATH, body, bearerToken, requestId, correlationId);
            if (!response.ok()) {
                return RemoteIndexCurrentResult.failed(
                        response.reason(),
                        response.authorityReason(),
                        response.authorizationReason(),
                        requestId,
                        correlationId);
            }
            try {
                final Map<String, Object> object = HttpTransportJson.parseObject(response.body());
                final Object documentValue = object.get("document");
                final Map<String, Object> document = HttpTransportJson.requireObject(documentValue);
                final byte[] payload = decodePayload(HttpTransportJson.requireString(
                        document,
                        "payloadBase64",
                        configuration.maxResponseBytes()));
                return new RemoteIndexCurrentResult(
                        HttpTransportJson.requireString(object, "status", 64),
                        HttpTransportJson.requireString(object, "reason", 96),
                        HttpTransportJson.requireString(object, "authorityReason", 96),
                        HttpTransportJson.requireString(object, "authorizationReason", 96),
                        HttpTransportJson.requireString(object, "requestId", 128),
                        HttpTransportJson.requireString(object, "correlationId", 128),
                        HttpTransportJson.requireString(object, "materializationToken", 64),
                        HttpTransportJson.requireString(document, "externalId", 128),
                        HttpTransportJson.requireString(document, "indexFieldName", 128),
                        payload,
                        true);
            } catch (final IllegalArgumentException | IllegalStateException exception) {
                return RemoteIndexCurrentResult.failed(
                        "MALFORMED_DOCUMENT_SERVER_RESPONSE",
                        NONE,
                        ALLOWED,
                        requestId,
                        correlationId);
            }
        }

        @Override
        public DocumentServerIndexFromSourceRuntime.MaterializationResult materialize(
                final RemoteMaterializationRequest request,
                final String bearerToken,
                final String requestId,
                final String correlationId) {
            final StringBuilder body = new StringBuilder(256);
            body.append("{\"documentKeyPolicyId\":").append(HttpTransportJson.quote(request.documentKeyPolicyId()))
                    .append(",\"materializationToken\":").append(HttpTransportJson.quote(request.materializationToken()))
                    .append(",\"documentKeyHashHigh\":").append(request.documentKeyHash().high())
                    .append(",\"documentKeyHashLow\":").append(request.documentKeyHash().low());
            if (request.fileEntryId() != null) {
                body.append(",\"fileEntryId\":").append(HttpTransportJson.quote(request.fileEntryId()));
            }
            body.append('}');
            final RemoteResponse response = post(
                    MATERIALIZE_PATH, body.toString(), bearerToken, requestId, correlationId, true);
            if (!response.ok()) {
                if (response.httpStatus() >= 500 && response.httpStatus() <= 599
                        || "DOCUMENT_SERVER_UNAVAILABLE".equals(response.reason())) {
                    return materializationFailure(
                            "UNAVAILABLE", response.reason(), response.authorityReason(),
                            response.authorizationReason(), requestId, correlationId);
                }
                return materializationFailure(
                        response.reason(),
                        response.authorityReason(),
                        response.authorizationReason(),
                        requestId,
                        correlationId);
            }
            try {
                final Map<String, Object> object = HttpTransportJson.parseObject(response.body());
                return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                        HttpTransportJson.requireString(object, "status", 64),
                        HttpTransportJson.requireString(object, "reason", 96),
                        HttpTransportJson.requireString(object, "authorityReason", 96),
                        HttpTransportJson.requireString(object, "authorizationReason", 96),
                        HttpTransportJson.requireString(object, "requestId", 128),
                        HttpTransportJson.requireString(object, "correlationId", 128),
                        metadata(object));
            } catch (final IllegalArgumentException | IllegalStateException exception) {
                return materializationFailure(
                        "MALFORMED_DOCUMENT_SERVER_RESPONSE",
                        NONE,
                        ALLOWED,
                        requestId,
                        correlationId);
            }
        }

        private RemoteResponse post(
                final String path,
                final String body,
                final String bearerToken,
                final String requestId,
                final String correlationId) {
            return post(path, body, bearerToken, requestId, correlationId, false);
        }

        /**
         * Retries only a read-only materialization request whose transport fails before response
         * headers arrive. The retry uses a fresh client so it cannot reuse another stale pooled
         * connection after a document-server restart. Both attempts share one deadline and use
         * the same request identity. The first read attempt is capped at the configured connect
         * timeout so a silent stale connection cannot consume the entire request budget.
         * If the first response was lost after the server audited a read, the retry may produce a
         * second audit record; it cannot repeat a target-index mutation.
         */
        @SuppressWarnings("PMD.DoNotUseThreads")
        private RemoteResponse post(
                final String path,
                final String body,
                final String bearerToken,
                final String requestId,
                final String correlationId,
                final boolean retryTransportFailure) {
            final byte[] requestBytes = body.getBytes(StandardCharsets.UTF_8);
            if (requestBytes.length > configuration.maxRequestBytes()) {
                return RemoteResponse.failure("REQUEST_TOO_LARGE", NONE, ALLOWED);
            }
            final long deadlineNanos = System.nanoTime() + configuration.requestTimeout().toNanos();
            final int maximumAttempts = retryTransportFailure ? 2 : 1;
            for (int attempt = 0; attempt < maximumAttempts; attempt++) {
                final long remainingNanos = deadlineNanos - System.nanoTime();
                if (remainingNanos <= 0L) {
                    return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
                }
                final long attemptBudgetNanos = retryTransportFailure && attempt == 0
                        ? Math.min(remainingNanos, configuration.connectTimeout().toNanos())
                        : remainingNanos;
                final long attemptDeadlineNanos = System.nanoTime() + attemptBudgetNanos;
                final AttemptState state = newAttemptState();
                HttpClient attemptClient = null;
                try {
                    attemptClient = attempt == 0 ? httpClient : freshRetryClient();
                    final HttpRequest request = HttpRequest.newBuilder(configuration.baseUri().resolve(path))
                            .timeout(Duration.ofNanos(attemptBudgetNanos))
                            .header("Authorization", "Bearer " + requireToken(
                                    bearerToken, "bearerToken", MAX_BEARER_TOKEN_LENGTH))
                            .header("Content-Type", "application/json; charset=utf-8")
                            .header("Accept", "application/json")
                            .header("X-Request-Id", safeToken(requestId, "request-remote"))
                            .header("X-Correlation-Id", safeToken(correlationId, "correlation-remote"))
                            .POST(HttpRequest.BodyPublishers.ofByteArray(requestBytes))
                            .build();
                    final CompletableFuture<HttpResponse<byte[]>> pending = attemptClient.sendAsync(
                            request, state.bodyHandler());
                    final HttpResponse<byte[]> response;
                    try {
                        final long waitNanos = Math.min(attemptDeadlineNanos, deadlineNanos) - System.nanoTime();
                        if (waitNanos <= 0L) {
                            pending.cancel(true);
                            if (!state.responseStarted() && attempt + 1 < maximumAttempts
                                    && deadlineNanos - System.nanoTime() > 0L) {
                                continue;
                            }
                            return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
                        }
                        response = pending.get(waitNanos, TimeUnit.NANOSECONDS);
                    } catch (final InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        pending.cancel(true);
                        return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
                    } catch (final TimeoutException exception) {
                        pending.cancel(true);
                        if (!state.responseStarted() && attempt + 1 < maximumAttempts
                                && deadlineNanos - System.nanoTime() > 0L) {
                            continue;
                        }
                        return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
                    } catch (final ExecutionException exception) {
                        if (state.oversizedResponse()) {
                            return RemoteResponse.httpFailure(
                                    state.responseStatus(), "RESPONSE_TOO_LARGE", NONE, ALLOWED);
                        }
                        if (exception.getCause() instanceof IOException
                                && !state.responseStarted()
                                && attempt + 1 < maximumAttempts) {
                            continue;
                        }
                        return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
                    } catch (final CancellationException exception) {
                        return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
                    }
                    return readResponse(response);
                } catch (final IllegalArgumentException | IllegalStateException | SecurityException exception) {
                    return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
                } finally {
                    if (attempt > 0 && attemptClient != null) {
                        attemptClient.shutdownNow();
                    }
                }
            }
            return RemoteResponse.failure("DOCUMENT_SERVER_UNAVAILABLE", NONE, ALLOWED);
        }

        private HttpClient freshRetryClient() {
            return HttpClient.newBuilder().connectTimeout(configuration.connectTimeout()).build();
        }

        private AttemptState newAttemptState() {
            return new AttemptState(configuration.maxResponseBytes());
        }

        private static final class AttemptState {

            private final AtomicBoolean headersReceived = new AtomicBoolean();
            private final AtomicBoolean oversized = new AtomicBoolean();
            private final AtomicInteger status = new AtomicInteger();
            private final HttpResponse.BodyHandler<byte[]> bodyHandler;

            private AttemptState(final int maximumBytes) {
                this.bodyHandler = responseInfo -> {
                    headersReceived.set(true);
                    status.set(responseInfo.statusCode());
                    oversized.set(responseInfo.headers().firstValueAsLong("Content-Length")
                            .orElse(-1L) > maximumBytes);
                    return new BoundedBodySubscriber(maximumBytes, oversized);
                };
            }

            private HttpResponse.BodyHandler<byte[]> bodyHandler() {
                return bodyHandler;
            }

            private boolean responseStarted() {
                return headersReceived.get();
            }

            private boolean oversizedResponse() {
                return oversized.get();
            }

            private int responseStatus() {
                return status.get();
            }
        }

        private static final class BoundedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {

            private final HttpResponse.BodySubscriber<byte[]> delegate;
            private final AtomicBoolean oversizedResponse;
            private final long maximumBytes;
            private long receivedBytes;

            private BoundedBodySubscriber(final int maximumBytes, final AtomicBoolean oversizedResponse) {
                this.maximumBytes = maximumBytes;
                this.oversizedResponse = oversizedResponse;
                this.delegate = HttpResponse.BodySubscribers.limiting(
                        HttpResponse.BodySubscribers.ofByteArray(), maximumBytes + 1L);
            }

            @Override
            public CompletionStage<byte[]> getBody() {
                return delegate.getBody();
            }

            @Override
            public void onSubscribe(final Flow.Subscription subscription) {
                delegate.onSubscribe(subscription);
            }

            @Override
            public void onNext(final List<ByteBuffer> buffers) {
                if (!oversizedResponse.get()) {
                    for (final ByteBuffer buffer : buffers) {
                        final int bytes = buffer.remaining();
                        if (bytes > maximumBytes - receivedBytes) {
                            oversizedResponse.set(true);
                            break;
                        }
                        receivedBytes += bytes;
                    }
                }
                delegate.onNext(buffers);
            }

            @Override
            public void onError(final Throwable exception) {
                delegate.onError(exception);
            }

            @Override
            public void onComplete() {
                delegate.onComplete();
            }
        }

        private RemoteResponse readResponse(final HttpResponse<byte[]> response) {
            final byte[] bytes = response.body();
            if (bytes.length > configuration.maxResponseBytes()) {
                return RemoteResponse.httpFailure(response.statusCode(), "RESPONSE_TOO_LARGE", NONE, ALLOWED);
            }
            final String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (!contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
                return RemoteResponse.httpFailure(response.statusCode(), "UNSUPPORTED_CONTENT_TYPE", NONE, ALLOWED);
            }
            final String responseBody = new String(bytes, StandardCharsets.UTF_8);
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return RemoteResponse.success(responseBody);
            }
            return remoteFailure(response.statusCode(), responseBody);
        }

        private static RemoteResponse remoteFailure(final int statusCode, final String responseBody) {
            try {
                final Map<String, Object> object = HttpTransportJson.parseObject(responseBody);
                final String status = HttpTransportJson.optionalString(object, "status", 64);
                final String reason = HttpTransportJson.optionalString(object, "reason", 96);
                final String authorityReason = HttpTransportJson.optionalString(object, "authorityReason", 96);
                final String authorizationReason = HttpTransportJson.optionalString(object, "authorizationReason", 96);
                return RemoteResponse.httpFailure(
                        statusCode,
                        reason == null ? status == null ? "DOCUMENT_SERVER_DENIED" : status : reason,
                        authorityReason == null ? NONE : authorityReason,
                        authorizationReason == null ? ALLOWED : authorizationReason);
            } catch (final IllegalArgumentException | IllegalStateException exception) {
                return RemoteResponse.httpFailure(statusCode, "DOCUMENT_SERVER_DENIED", NONE, ALLOWED);
            }
        }

        private static byte[] decodePayload(final String encoded) {
            final byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(encoded);
            } catch (final IllegalArgumentException exception) {
                throw new IllegalArgumentException("Payload is not base64.", exception);
            }
            final String canonical = Base64.getEncoder().encodeToString(decoded);
            if (!canonical.equals(encoded)) {
                throw new IllegalArgumentException("Payload base64 is not canonical.");
            }
            return decoded;
        }

        private static DocumentServerSourceKeyRuntime.Metadata metadata(final Map<String, Object> object) {
            final Object metadataValue = object.get("metadata");
            if (metadataValue == null) {
                return null;
            }
            final Map<String, Object> metadata = HttpTransportJson.requireObject(metadataValue);
            return new DocumentServerSourceKeyRuntime.Metadata(
                    HttpTransportJson.requireString(metadata, "sourceKeyFingerprint", 80),
                    Boolean.TRUE.equals(metadata.get("rawPayloadRead")),
                    resultCard(HttpTransportJson.requireObject(metadata.get("resultCard"))));
        }

        private static DocumentServerSourceKeyRuntime.ResultCardMetadata resultCard(
                final Map<String, Object> object) {
            return new DocumentServerSourceKeyRuntime.ResultCardMetadata(
                    field(HttpTransportJson.requireObject(object.get("title"))),
                    field(HttpTransportJson.requireObject(object.get("url"))),
                    field(HttpTransportJson.requireObject(object.get("displayUrl"))),
                    field(HttpTransportJson.requireObject(object.get("storedAt"))),
                    field(HttpTransportJson.requireObject(object.get("contentType"))),
                    field(HttpTransportJson.requireObject(object.get("sourceType"))),
                    field(HttpTransportJson.requireObject(object.get("description"))),
                    HttpTransportJson.requireString(object, "snippetStatus", 96),
                    HttpTransportJson.requireString(object, "snippetReason", 96),
                    field(HttpTransportJson.requireObject(object.get("snippetText"))));
        }

        private static DocumentServerSourceKeyRuntime.ResultCardField field(final Map<String, Object> object) {
            return new DocumentServerSourceKeyRuntime.ResultCardField(
                    HttpTransportJson.requireString(object, "status", 96),
                    HttpTransportJson.optionalString(object, "value", 1_024));
        }
    }

    record RemoteResponse(
            String body, String reason, String authorityReason, String authorizationReason, boolean ok,
            int httpStatus) {

        static RemoteResponse success(final String body) {
            return new RemoteResponse(body, NONE, NONE, ALLOWED, true, 200);
        }

        static RemoteResponse failure(
                final String reason,
                final String authorityReason,
                final String authorizationReason) {
            return new RemoteResponse("", reason, authorityReason, authorizationReason, false, 0);
        }

        static RemoteResponse httpFailure(
                final int statusCode,
                final String reason,
                final String authorityReason,
                final String authorizationReason) {
            return new RemoteResponse("", reason, authorityReason, authorizationReason, false, statusCode);
        }
    }

    private static DocumentServerIndexFromSourceRuntime.MaterializationResult materializationFailure(
            final String reason,
            final String authorityReason,
            final String authorizationReason,
            final String requestId,
            final String correlationId) {
        return materializationFailure(
                "DENIED",
                reason,
                authorityReason,
                authorizationReason,
                requestId,
                correlationId);
    }

    private static DocumentServerIndexFromSourceRuntime.MaterializationResult materializationFailure(
            final String status,
            final String reason,
            final String authorityReason,
            final String authorizationReason,
            final String requestId,
            final String correlationId) {
        return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                status,
                reason,
                authorityReason,
                authorizationReason,
                safeToken(requestId, "request-remote"),
                safeToken(correlationId, "correlation-remote"),
                null);
    }

    private static String safeToken(final String value, final String fallback) {
        if (value == null || value.isBlank() || value.length() > 128) {
            return fallback;
        }
        for (int index = 0; index < value.length(); index++) {
            if (Character.isISOControl(value.charAt(index))) {
                return fallback;
            }
        }
        return value;
    }

    private static String requireText(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        if (value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException(name + " is outside the supported bound.");
        }
        return value;
    }

    private static String requireToken(final String value, final String name, final int maxLength) {
        final String text = requireText(value, name, maxLength).trim();
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new IllegalArgumentException(name + " contains a control character.");
            }
        }
        return text;
    }

    private static String optionalToken(final String value, final String name, final int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return requireToken(value, name, maxLength);
    }
}
