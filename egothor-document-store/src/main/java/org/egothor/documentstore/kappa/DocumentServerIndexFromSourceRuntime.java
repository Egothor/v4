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

package org.egothor.documentstore.kappa;

import java.io.IOException;
import java.util.Objects;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerIndexFromSourceRuntimeBridge;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHash;

/**
 * Supported K11k facade for indexing current document-server sources into a caller-owned target
 * index writer.
 *
 * <p>This facade is intentionally narrower than a route-backed target-index service. It validates
 * document-server bearer evidence through K10c readiness, delegates source disclosure to the
 * package-internal K11g/K11e path with K11d {@code INDEX_FROM_SOURCE} authorization and strict
 * audit, creates only trusted {@code ds:} document keys, and then passes the prepared
 * {@link DocumentInput} to the supplied target writer. The caller owns target-index authorization,
 * target mutation audit, writer lifecycle, and any target-index selection before invoking this
 * facade.</p>
 *
 * <p>The facade stores no target-index membership in Kappa and does not expose source keys,
 * storage paths, catalog paths, item identifiers, barrel identifiers, local document identifiers,
 * or kernel physical identifiers in its results. Its durable source mapping exists only to
 * materialize trusted {@code ds:} hits through the K11g/K11e/K11j safe result-card path.</p>
 *
 * <p>Instances are thread-safe when the supplied audit sink and target writers are thread-safe.
 * The facade owns bounded, versioned source-store mapping records from trusted {@code ds:}
 * materialization tokens to source-key evidence. Mapping records are forced and atomically
 * published before the target writer is invoked. A failed or indeterminate target write leaves
 * the mapping in place because a writer may have committed before reporting failure. Source and
 * target mutations are not atomic. The facade does not own or close target writers. A single
 * writer must own each source-store domain root. Directory forcing and atomic rename must be
 * supported by the deployment filesystem; otherwise indexing fails closed before target write.
 * A materialization token is derived from the domain, source key, and file-entry id. Its durable
 * binding is immutable. A different file entry receives a distinct token. Legacy source-only
 * tokens remain unmapped and cannot materialize through this runtime.</p>
 */
public final class DocumentServerIndexFromSourceRuntime {

    /**
     * Baseline document-store domain used by document-server-backed result materialization.
     *
     * <p>This value names the default virtual document-store partition. It is not a Bell-LaPadula
     * or Biba classification level. Non-default domains are intentionally unsupported by the L4c
     * baseline route/materialization slice.</p>
     */
    public static final String DEFAULT_DOCUMENT_STORE_DOMAIN =
            DocumentServerSourceKeyRuntime.DEFAULT_DOCUMENT_STORE_DOMAIN;

    private final DocumentServerSourceKeyRuntime.Configuration sourceConfiguration;
    private final DocumentServerVerificationReadiness readiness;
    private final DocumentServerSourceKeyRuntime.AuditSink auditSink;
    private final Object sourceRegistry;

    /**
     * Creates a supported index-from-source runtime facade.
     *
     * @param sourceConfiguration source storage, domain, policy, and source payload limits
     * @param readiness K10c verification-material readiness owner
     * @param auditSink strict source-disclosure audit sink
     * @param maximumSourceMappings maximum durable {@code ds:} source mappings retained for
     *        later result materialization, including mappings reopened after restart
     */
    public DocumentServerIndexFromSourceRuntime(
            final DocumentServerSourceKeyRuntime.Configuration sourceConfiguration,
            final DocumentServerVerificationReadiness readiness,
            final DocumentServerSourceKeyRuntime.AuditSink auditSink,
            final int maximumSourceMappings) {
        this.sourceConfiguration = Objects.requireNonNull(sourceConfiguration, "sourceConfiguration");
        this.readiness = Objects.requireNonNull(readiness, "readiness");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.sourceRegistry = KappaDocumentServerIndexFromSourceRuntimeBridge.createSourceRegistry(
                requirePositive(maximumSourceMappings, "maximumSourceMappings", 1_000_000),
                sourceConfiguration.storageRoot(), sourceConfiguration.domainId());
    }

    /**
     * Indexes the current/latest payload for one source key into the supplied target writer.
     *
     * <p>The source payload is released to {@code targetWriter} only after bearer validation,
     * K11d source authorization, and strict pre-disclosure audit succeed. The supplied writer is an
     * already-authorized target-index boundary owned by the caller; this facade does not validate
     * target-index policy and does not persist target-index membership in Kappa.</p>
     *
     * @param request source-key indexing request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param targetWriter already-authorized caller-owned target writer
     * @return bounded operation result
     */
    public IndexFromSourceResult indexCurrent(
            final IndexCurrentRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId,
            final TargetIndexWriter targetWriter) {
        return KappaDocumentServerIndexFromSourceRuntimeBridge.indexCurrent(
                readiness.delegate(),
                sourceConfiguration,
                sourceRegistry,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink,
                targetWriter);
    }

    /**
     * Materializes one trusted {@code ds:} document key through the safe document-server-backed
     * result-card path.
     *
     * <p>Ordinary non-{@code ds:} keys, stale or unknown {@code ds:} mappings, unauthorized
     * callers, and audit failures return closed non-disclosing statuses. The request and result do
     * not carry barrel ids, local document ids, source keys, payloads, target-index identities, or
     * storage locators.</p>
     *
     * @param request materialization request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded safe materialization result
     */
    public MaterializationResult materialize(
            final MaterializationRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaDocumentServerIndexFromSourceRuntimeBridge.materialize(
                readiness.delegate(),
                sourceConfiguration,
                sourceRegistry,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Materializes one trusted {@code ds:} materialization token through the safe
     * document-server-backed result-card path.
     *
     * <p>This overload is intended for document-server transport routes that receive an opaque
     * {@code ds:} materialization token from a backend search hit. It constructs the trusted
     * document key inside the document-store module and then delegates to the same K11g/K11e/K11j
     * materialization path as {@link #materialize(MaterializationRequest, String, String, String)}.
     * The token is not authorization evidence, source-key proof, target-index membership, or a
     * physical locator.</p>
     *
     * @param request materialization-token request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded safe materialization result
     */
    public MaterializationResult materializeToken(
            final MaterializationTokenRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaDocumentServerIndexFromSourceRuntimeBridge.materializeToken(
                readiness.delegate(),
                sourceConfiguration,
                sourceRegistry,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Computes the trusted materialization token for a caller source and file entry in one
     * document-store domain.
     *
     * <p>The returned token is the bounded opaque value embedded after the reserved {@code ds:}
     * document-key prefix by K11g trusted indexing. It is not a source key, authorization evidence,
     * a storage identifier, target-index membership, or a physical locator. Deployable route
     * owners use this helper only to compute the matching target {@link DocumentKey} hash required
     * by {@link IndexCurrentRequest}; ordinary callers still cannot construct public {@code ds:}
     * keys through kernel APIs.</p>
     *
     * @param domainId document-store domain id
     * @param sourceKey caller source key
     * @param fileEntryId opaque file-entry id bound to the indexed payload
     * @return bounded trusted materialization token
     * @throws NullPointerException if any argument is {@code null}
     * @throws IllegalArgumentException if any identifier violates its bound or canonical form
     * @implNote The token is SHA-256 over a versioned domain separator and length-prefixed,
     *         big-endian domain/source/file-entry evidence. The 64-character hexadecimal result
     *         contains no raw source key or file-entry text.
     */
    public static String materializationToken(
            final String domainId,
            final String sourceKey,
            final String fileEntryId) {
        return KappaDocumentServerIndexFromSourceRuntimeBridge.materializationToken(
                domainId, sourceKey, fileEntryId);
    }

    /**
     * Current/latest index-from-source request.
     *
     * @param sourceKey public source key used to resolve the document-server source
     * @param fileEntryId opaque file-entry token for the current payload member, up to 96 UTF-16 code units
     * @param keyPolicyId document-key policy id used by the target profile, up to 128 UTF-16 code units
     * @param documentKeyHash trusted hash for the generated {@code ds:} document key
     * @param indexFieldName target index field that receives the source payload, up to 128 UTF-16 code units
     */
    public record IndexCurrentRequest(
            String sourceKey,
            String fileEntryId,
            String keyPolicyId,
            TermHash documentKeyHash,
            String indexFieldName) {

        /**
         * Creates a validated current/latest source indexing request.
         *
         * <p>The file-entry token, key policy identifier, and field name are trimmed as
         * specified by {@link String#trim()} before validation and storage. The source key
         * is stored as supplied.</p>
         *
         * @throws NullPointerException if any argument is {@code null}
         * @throws IllegalArgumentException if any of the trimmed values is empty, exceeds
         *         its documented limit, or contains an ISO control character
         */
        public IndexCurrentRequest {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
            fileEntryId = requireToken(fileEntryId, "fileEntryId", 96);
            keyPolicyId = requireToken(keyPolicyId, "keyPolicyId", 128);
            documentKeyHash = Objects.requireNonNull(documentKeyHash, "documentKeyHash");
            indexFieldName = requireToken(indexFieldName, "indexFieldName", 128);
        }
    }

    /**
     * Trusted document-key materialization request.
     *
     * @param documentKey public document key returned by the target kernel search path
     * @param fileEntryId optional opaque document-server file-entry token used for snippet
     *        disclosure; when absent, materialization may use trusted registry evidence captured
     *        during authorized indexing
     */
    public record MaterializationRequest(DocumentKey documentKey, String fileEntryId) {

        /**
         * Creates a validated materialization request.
         */
        public MaterializationRequest {
            documentKey = Objects.requireNonNull(documentKey, "documentKey");
            fileEntryId = optionalToken(fileEntryId, "fileEntryId", 96);
        }
    }

    /**
     * Trusted document-key materialization-token request.
     *
     * @param keyPolicyId document-key policy id used by the target kernel profile
     * @param materializationToken opaque {@code ds:} materialization token from a search hit
     * @param documentKeyHash deterministic key hash associated with the trusted {@code ds:} key
     * @param fileEntryId optional opaque document-server file-entry token used for snippet
     *        disclosure; ordinary search materialization omits this field and uses trusted
     *        registry evidence captured during authorized indexing
     */
    public record MaterializationTokenRequest(
            String keyPolicyId,
            String materializationToken,
            TermHash documentKeyHash,
            String fileEntryId) {

        /**
         * Creates a validated materialization-token request.
         */
        public MaterializationTokenRequest {
            keyPolicyId = requireToken(keyPolicyId, "keyPolicyId", 128);
            materializationToken = requireToken(materializationToken, "materializationToken", 64);
            documentKeyHash = Objects.requireNonNull(documentKeyHash, "documentKeyHash");
            fileEntryId = optionalToken(fileEntryId, "fileEntryId", 96);
        }
    }

    /**
     * Caller-owned target index writer.
     *
     * <p>Implementations must be an already-authorized target-index mutation boundary. They own
     * target-index permission checks, target mutation audit, lifecycle, closing, target selection,
     * and any publication semantics. Returning a failed result or throwing {@link IOException}
     * causes the K11k facade to fail closed while retaining its prepublished mapping, since the
     * target writer's commit outcome may be unknown. Success acknowledges this callback's result;
     * a caller that only captures or forwards the input remains responsible for target-index
     * publication and its outcome.</p>
     */
    @FunctionalInterface
    public interface TargetIndexWriter {

        /**
         * Writes one trusted document-server-backed document input into the target index.
         *
         * @param documentInput trusted document input carrying a generated {@code ds:} key
         * @return bounded target write result
         * @throws IOException if the target writer cannot durably apply the mutation
         */
        TargetIndexWriteResult index(DocumentInput documentInput) throws IOException;
    }

    /**
     * Bounded target-index write result returned by a caller-owned writer.
     *
     * @param status closed write status
     * @param reason closed safe reason code
     */
    public record TargetIndexWriteResult(String status, String reason) {

        /**
         * Creates a validated target-index write result.
         */
        public TargetIndexWriteResult {
            status = requireToken(status, "status", 64);
            reason = requireToken(reason, "reason", 96);
            if (!"SUCCEEDED".equals(status) && !"FAILED".equals(status)) {
                throw new IllegalArgumentException("Target write status is unsupported.");
            }
            if ("SUCCEEDED".equals(status) && !"NONE".equals(reason)) {
                throw new IllegalArgumentException("Successful target writes require NONE reason.");
            }
        }

        /**
         * Returns a successful target write result.
         *
         * @return successful target write result
         */
        public static TargetIndexWriteResult succeeded() {
            return new TargetIndexWriteResult("SUCCEEDED", "NONE");
        }

        /**
         * Returns a failed target write result with a safe bounded reason code.
         *
         * @param reason safe reason code
         * @return failed target write result
         */
        public static TargetIndexWriteResult failed(final String reason) {
            return new TargetIndexWriteResult("FAILED", reason);
        }
    }

    /**
     * Bounded K11k index-from-source result.
     *
     * @param status closed operation status
     * @param reason closed operation reason
     * @param authorityReason K10c token/readiness reason, or {@code NONE}
     * @param authorizationReason K11d source authorization reason, or {@code ALLOWED}
     * @param targetIndexReason target writer result reason, or {@code NOT_ATTEMPTED}
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param materializationToken opaque {@code ds:} materialization token when indexing succeeds
     * @param indexed whether the target writer accepted the document
     */
    public record IndexFromSourceResult(
            String status,
            String reason,
            String authorityReason,
            String authorizationReason,
            String targetIndexReason,
            String requestId,
            String correlationId,
            String materializationToken,
            boolean indexed) {

        /**
         * Creates a validated index-from-source result.
         */
        public IndexFromSourceResult {
            status = requireToken(status, "status", 64);
            reason = requireToken(reason, "reason", 96);
            authorityReason = requireToken(authorityReason, "authorityReason", 96);
            authorizationReason = requireToken(authorizationReason, "authorizationReason", 96);
            targetIndexReason = requireToken(targetIndexReason, "targetIndexReason", 96);
            requestId = requireToken(requestId, "requestId", 128);
            correlationId = requireToken(correlationId, "correlationId", 128);
            materializationToken = optionalToken(materializationToken, "materializationToken", 64);
        }
    }

    /**
     * Bounded K11k materialization result.
     *
     * @param status closed materialization status
     * @param reason closed materialization reason
     * @param authorityReason K10c token/readiness reason, or {@code NONE}
     * @param authorizationReason authorization reason, or {@code ALLOWED}
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param metadata safe result-card metadata when materialized
     */
    public record MaterializationResult(
            String status,
            String reason,
            String authorityReason,
            String authorizationReason,
            String requestId,
            String correlationId,
            DocumentServerSourceKeyRuntime.Metadata metadata) {

        /**
         * Creates a validated materialization result.
         */
        public MaterializationResult {
            status = requireToken(status, "status", 64);
            reason = requireToken(reason, "reason", 96);
            authorityReason = requireToken(authorityReason, "authorityReason", 96);
            authorizationReason = requireToken(authorizationReason, "authorizationReason", 96);
            requestId = requireToken(requestId, "requestId", 128);
            correlationId = requireToken(correlationId, "correlationId", 128);
        }
    }

    private static int requirePositive(final int value, final String name, final int maximum) {
        if (value < 1 || value > maximum) {
            throw new IllegalArgumentException(name + " is outside the supported bound.");
        }
        return value;
    }

    private static String optionalToken(final String value, final String name, final int maxLength) {
        if (value == null) {
            return null;
        }
        return requireToken(value, name, maxLength);
    }

    private static String requireToken(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        final String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > maxLength) {
            throw new IllegalArgumentException(name + " is outside the supported bound.");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            if (Character.isISOControl(trimmed.charAt(index))) {
                throw new IllegalArgumentException(name + " contains a control character.");
            }
        }
        return trimmed;
    }
}
