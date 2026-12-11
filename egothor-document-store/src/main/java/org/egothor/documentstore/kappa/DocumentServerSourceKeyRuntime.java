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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.documentstore.internal.kappa.KappaSourceKeyDocumentServerRuntimeBridge;

/**
 * Supported runtime facade for source-key document-server operations.
 *
 * <p>This class is the narrow exported bridge used by the independent document-server daemon. It
 * accepts transport-owned request data, validates document-server authorization tokens through the
 * configured K10c readiness owner, and delegates all storage mutation, lookup, K11d authorization,
 * strict audit, hidden-denial handling, and source-key collision safety to the package-internal
 * K11e adapter. It does not expose Kappa item identifiers, catalog paths, payload segment paths,
 * kernel physical identifiers, or mutable internal storage objects.</p>
 *
 * <p>Instances are immutable and thread-safe when the supplied {@link AuditSink} is thread-safe.
 * The file-backed sink returned by {@link #appendOnlyAuditFile(Path)} synchronizes each append and
 * writes only bounded safe event fields.</p>
 */
public final class DocumentServerSourceKeyRuntime {

    /**
     * Baseline document-store domain used by document-server source-key and result-card routes.
     *
     * <p>The value names the default virtual document-store partition. It is not a Bell-LaPadula
     * or Biba classification level. Non-default route-level domain selection remains future work
     * in the L4c baseline.</p>
     */
    public static final String DEFAULT_DOCUMENT_STORE_DOMAIN = "default";

    private final Configuration configuration;
    private final DocumentServerVerificationReadiness readiness;
    private final AuditSink auditSink;

    /**
     * Creates a source-key runtime facade.
     *
     * @param configuration route operation limits and storage partition settings
     * @param readiness K10c verification-material readiness owner
     * @param auditSink strict audit sink; operations fail closed when it throws
     */
    public DocumentServerSourceKeyRuntime(
            final Configuration configuration,
            final DocumentServerVerificationReadiness readiness,
            final AuditSink auditSink) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.readiness = Objects.requireNonNull(readiness, "readiness");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
    }

    /**
     * Creates a synchronized append-only JSON-lines audit sink.
     *
     * <p>The sink records only safe operation names, outcomes, reason codes, bounded identifiers,
     * counts, and request correlation fields. It never records raw source keys, payload bytes,
     * metadata values, snippets, tokens, authorization headers, cookies, descriptor paths, catalog
     * paths, stack traces, or private key material.</p>
     *
     * @param auditPath target JSON-lines audit file
     * @return append-only audit sink
     */
    public static AuditSink appendOnlyAuditFile(final Path auditPath) {
        return new AppendOnlyAuditSink(auditPath);
    }

    /**
     * Stores one bounded payload under a source key.
     *
     * @param request store request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded operation result
     */
    public OperationResult store(
            final StoreRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaSourceKeyDocumentServerRuntimeBridge.store(
                readiness.delegate(),
                configuration,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Reads the current payload for a source key and file entry.
     *
     * @param request current read request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded operation result
     */
    public OperationResult readCurrent(
            final CurrentReadRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaSourceKeyDocumentServerRuntimeBridge.readCurrent(
                readiness.delegate(),
                configuration,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Lists authorized version tokens for a source key.
     *
     * @param request version-list request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded operation result
     */
    public OperationResult listVersions(
            final VersionListRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaSourceKeyDocumentServerRuntimeBridge.listVersions(
                readiness.delegate(),
                configuration,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Reads a selected historical payload for a source key, item-version token, and file entry.
     *
     * @param request historical read request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded operation result
     */
    public OperationResult readHistorical(
            final HistoricalReadRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaSourceKeyDocumentServerRuntimeBridge.readHistorical(
                readiness.delegate(),
                configuration,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Reads safe metadata for a source key.
     *
     * @param request safe metadata request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded operation result
     */
    public OperationResult readMetadata(
            final MetadataRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaSourceKeyDocumentServerRuntimeBridge.readMetadata(
                readiness.delegate(),
                configuration,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Selects a bounded snippet or projection result for a source key.
     *
     * <p>The first K11i route binding preserves K11e behavior: when no safe projection material is
     * available, the result status remains {@code NO_PROJECTION}. The route does not read raw
     * payload bytes, execute parsers, execute search, or rank results.</p>
     *
     * @param request snippet request
     * @param bearerToken compact bearer token without the {@code Bearer } prefix
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @return bounded operation result
     */
    public OperationResult snippet(
            final SnippetRouteRequest request,
            final String bearerToken,
            final String requestId,
            final String correlationId) {
        return KappaSourceKeyDocumentServerRuntimeBridge.snippet(
                readiness.delegate(),
                configuration,
                request,
                bearerToken,
                requestId,
                correlationId,
                auditSink);
    }

    /**
     * Immutable source-key route configuration.
     *
     * @param storageRoot absolute document-store root path
     * @param domainId Kappa document-store domain id
     * @param policyFingerprint safe effective route policy fingerprint
     * @param maxPayloadBytes maximum payload bytes accepted or returned by this route slice
     * @param maxVersionCount maximum version tokens returned by version-list routes
     * @param maxSnippetTokenCount maximum selected tokens accepted by snippet routes
     * @param requiredClearanceRank minimum token clearance rank checked before K11e invocation
     * @param requiredCompartments required token compartments checked before K11e invocation
     * @param requiredIntegrityRank minimum token integrity rank checked before K11e invocation
     */
    public record Configuration(
            Path storageRoot,
            String domainId,
            String policyFingerprint,
            int maxPayloadBytes,
            int maxVersionCount,
            int maxSnippetTokenCount,
            int requiredClearanceRank,
            List<String> requiredCompartments,
            int requiredIntegrityRank) {

        /**
         * Creates a validated source-key route configuration.
         */
        public Configuration {
            storageRoot = Objects.requireNonNull(storageRoot, "storageRoot");
            domainId = requireToken(domainId, "domainId", 96);
            policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", 80);
            maxPayloadBytes = requirePositive(maxPayloadBytes, "maxPayloadBytes", 16 * 1024 * 1024);
            maxVersionCount = requirePositive(maxVersionCount, "maxVersionCount", 1_024);
            maxSnippetTokenCount = requirePositive(maxSnippetTokenCount, "maxSnippetTokenCount", 128);
            if (requiredClearanceRank < 0) {
                throw new IllegalArgumentException("requiredClearanceRank must be non-negative.");
            }
            requiredCompartments = List.copyOf(Objects.requireNonNull(requiredCompartments, "requiredCompartments"));
            for (final String compartment : requiredCompartments) {
                requireToken(compartment, "requiredCompartments entry", 128);
            }
            if (requiredIntegrityRank < 0) {
                throw new IllegalArgumentException("requiredIntegrityRank must be non-negative.");
            }
        }
    }

    /**
     * Store-by-source-key request.
     *
     * @param sourceKey caller source key; the K11a model validates canonical UTF-8 limits
     * @param itemVersionId caller-selected opaque version token
     * @param fileEntryId caller-selected opaque file-entry token
     * @param fileVersionId caller-selected opaque file-version token
     * @param payload bounded payload bytes
     */
    public record StoreRequest(
            String sourceKey,
            String itemVersionId,
            String fileEntryId,
            String fileVersionId,
            byte[] payload) {

        /**
         * Creates a validated immutable store request.
         */
        public StoreRequest {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
            itemVersionId = requireToken(itemVersionId, "itemVersionId", 96);
            fileEntryId = requireToken(fileEntryId, "fileEntryId", 96);
            fileVersionId = requireToken(fileVersionId, "fileVersionId", 96);
            payload = Objects.requireNonNull(payload, "payload").clone();
            if (payload.length == 0) {
                throw new IllegalArgumentException("payload must not be empty.");
            }
        }

        /**
         * Returns a defensive copy of the payload bytes.
         *
         * @return payload bytes
         */
        @Override
        public byte[] payload() {
            return payload.clone();
        }
    }

    /**
     * Current-read-by-source-key request.
     *
     * @param sourceKey caller source key
     * @param fileEntryId opaque file-entry token
     */
    public record CurrentReadRequest(String sourceKey, String fileEntryId) {

        /**
         * Creates a validated current-read request.
         */
        public CurrentReadRequest {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
            fileEntryId = requireToken(fileEntryId, "fileEntryId", 96);
        }
    }

    /**
     * Version-list-by-source-key request.
     *
     * @param sourceKey caller source key
     */
    public record VersionListRequest(String sourceKey) {

        /**
         * Creates a validated version-list request.
         */
        public VersionListRequest {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
        }
    }

    /**
     * Historical-read-by-source-key request.
     *
     * @param sourceKey caller source key
     * @param versionId opaque item-version token selected from the version-list route
     * @param fileEntryId opaque file-entry token
     */
    public record HistoricalReadRequest(String sourceKey, String versionId, String fileEntryId) {

        /**
         * Creates a validated historical-read request.
         */
        public HistoricalReadRequest {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
            versionId = requireToken(versionId, "versionId", 96);
            fileEntryId = requireToken(fileEntryId, "fileEntryId", 96);
        }
    }

    /**
     * Safe-metadata-by-source-key request.
     *
     * @param sourceKey caller source key
     */
    public record MetadataRequest(String sourceKey) {

        /**
         * Creates a validated metadata request.
         */
        public MetadataRequest {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
        }
    }

    /**
     * Snippet-by-source-key request.
     *
     * @param sourceKey caller source key
     * @param fileEntryId opaque file-entry token
     * @param selectedTokens caller-selected terms or tokens; raw payload scanning is not performed
     */
    public record SnippetRouteRequest(String sourceKey, String fileEntryId, List<String> selectedTokens) {

        /**
         * Creates a validated snippet request.
         */
        public SnippetRouteRequest {
            sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
            fileEntryId = requireToken(fileEntryId, "fileEntryId", 96);
            selectedTokens = List.copyOf(Objects.requireNonNull(selectedTokens, "selectedTokens"));
            for (final String token : selectedTokens) {
                requireToken(token, "selectedTokens entry", 128);
            }
        }
    }

    /**
     * Bounded operation result for the source-key runtime facade.
     *
     * @param status closed operation status
     * @param reason closed operation reason
     * @param authorityReason K10c token/readiness reason, or {@code NONE}
     * @param authorizationReason K11d authorization reason, or {@code ALLOWED}
     * @param requestId safe request id
     * @param correlationId safe correlation id
     * @param payload payload bytes, or an empty array when no payload is present
     * @param versionIds bounded opaque version tokens
     * @param metadata optional safe metadata
     * @param snippet optional snippet/projection result summary
     * @param truncated whether a response collection was truncated by route limits
     */
    public record OperationResult(
            String status,
            String reason,
            String authorityReason,
            String authorizationReason,
            String requestId,
            String correlationId,
            byte[] payload,
            List<String> versionIds,
            Metadata metadata,
            SnippetSummary snippet,
            boolean truncated) {

        /**
         * Creates a validated immutable operation result.
         */
        public OperationResult {
            status = requireToken(status, "status", 64);
            reason = requireToken(reason, "reason", 96);
            authorityReason = requireToken(authorityReason, "authorityReason", 96);
            authorizationReason = requireToken(authorizationReason, "authorizationReason", 96);
            requestId = requireToken(requestId, "requestId", 128);
            correlationId = requireToken(correlationId, "correlationId", 128);
            payload = copyPayload(payload);
            versionIds = List.copyOf(Objects.requireNonNull(versionIds, "versionIds"));
            for (final String versionId : versionIds) {
                requireToken(versionId, "versionIds entry", 96);
            }
        }

        /**
         * Returns a defensive copy of the payload bytes, or an empty array when no payload is
         * present.
         *
         * @return payload bytes or an empty array
         */
        @Override
        public byte[] payload() {
            return payload.clone();
        }
    }

    /**
     * Safe source-key metadata returned by the runtime facade.
     *
     * @param sourceKeyFingerprint source-key lookup fingerprint, not raw source-key text
     * @param rawPayloadRead whether raw payload bytes were read to produce metadata
     * @param resultCard safe result-card display/provenance field statuses
     */
    public record Metadata(String sourceKeyFingerprint, boolean rawPayloadRead, ResultCardMetadata resultCard) {

        /**
         * Creates a safe metadata response.
         */
        public Metadata {
            sourceKeyFingerprint = requireToken(sourceKeyFingerprint, "sourceKeyFingerprint", 80);
            resultCard = Objects.requireNonNull(resultCard, "resultCard");
        }

        /**
         * Creates a safe metadata response without rich result-card evidence.
         *
         * @param sourceKeyFingerprint source-key lookup fingerprint, not raw source-key text
         * @param rawPayloadRead whether raw payload bytes were read to produce metadata
         */
        public Metadata(final String sourceKeyFingerprint, final boolean rawPayloadRead) {
            this(
                    sourceKeyFingerprint,
                    rawPayloadRead,
                    new ResultCardMetadata(
                            new ResultCardField("UNAVAILABLE", null),
                            new ResultCardField("UNAVAILABLE", null),
                            new ResultCardField("UNAVAILABLE", null),
                            new ResultCardField("UNAVAILABLE", null),
                            new ResultCardField("UNAVAILABLE", null),
                            new ResultCardField("UNAVAILABLE", null),
                            new ResultCardField("UNAVAILABLE", null),
                            "UNAVAILABLE",
                            "UNAVAILABLE",
                            new ResultCardField("UNAVAILABLE", null)));
        }
    }

    /**
     * Safe result-card display/provenance metadata summary.
     *
     * <p>All fields are display material only. They are not authorization, lookup, routing,
     * scoring, security-label, source-key identity, or storage-location evidence.</p>
     *
     * @param title safe title status and value
     * @param url safe clickable URL status and value
     * @param displayUrl safe display URL status and value
     * @param storedAt server-observed storage timestamp status and value
     * @param contentType safe content-type status and value
     * @param sourceType safe source-type status and value
     * @param description safe description status and value
     * @param snippetStatus closed snippet status, or {@code UNAVAILABLE} when not selected
     * @param snippetReason closed snippet reason, or {@code UNAVAILABLE} when not selected
     * @param snippetText safe snippet text status and value
     */
    public record ResultCardMetadata(
            ResultCardField title,
            ResultCardField url,
            ResultCardField displayUrl,
            ResultCardField storedAt,
            ResultCardField contentType,
            ResultCardField sourceType,
            ResultCardField description,
            String snippetStatus,
            String snippetReason,
            ResultCardField snippetText) {

        /**
         * Creates a validated safe result-card metadata summary.
         */
        public ResultCardMetadata {
            title = Objects.requireNonNull(title, "title");
            url = Objects.requireNonNull(url, "url");
            displayUrl = Objects.requireNonNull(displayUrl, "displayUrl");
            storedAt = Objects.requireNonNull(storedAt, "storedAt");
            contentType = Objects.requireNonNull(contentType, "contentType");
            sourceType = Objects.requireNonNull(sourceType, "sourceType");
            description = Objects.requireNonNull(description, "description");
            snippetStatus = requireToken(snippetStatus, "snippetStatus", 96);
            snippetReason = requireToken(snippetReason, "snippetReason", 96);
            snippetText = Objects.requireNonNull(snippetText, "snippetText");
        }
    }

    /**
     * One safe result-card display field.
     *
     * @param status closed field status such as {@code AVAILABLE}, {@code UNAVAILABLE},
     *         {@code REDACTED}, or {@code MALFORMED_UNSAFE}
     * @param value bounded display value, present only when {@code status} is {@code AVAILABLE}
     */
    public record ResultCardField(String status, String value) {

        /**
         * Creates a validated safe result-card display field.
         */
        public ResultCardField {
            status = requireToken(status, "status", 96);
            value = optionalDisplayValue(value, "value", 2_048);
            if ("AVAILABLE".equals(status) && value == null) {
                throw new IllegalArgumentException("Available result-card fields require a value.");
            }
            if (!"AVAILABLE".equals(status) && value != null) {
                throw new IllegalArgumentException("Unavailable result-card fields must not carry values.");
            }
        }

        /**
         * Returns a diagnostic-safe representation that omits raw display values.
         *
         * @return bounded field status and value-presence summary
         */
        @Override
        public String toString() {
            return "ResultCardField[status=" + status + ", hasValue=" + (value != null) + ']';
        }
    }

    /**
     * Snippet or projection result summary.
     *
     * @param status closed snippet status such as {@code NO_PROJECTION}
     * @param reason closed snippet reason
     */
    public record SnippetSummary(String status, String reason) {

        /**
         * Creates a snippet result summary.
         */
        public SnippetSummary {
            status = requireToken(status, "status", 96);
            reason = requireToken(reason, "reason", 96);
        }
    }

    /**
     * Safe audit event emitted by source-key route operations.
     *
     * @param operation operation name
     * @param outcome audit outcome
     * @param reason bounded operation reason
     * @param actorSubjectId safe actor subject id
     * @param securityDomainId safe security-domain id
     * @param domainId Kappa domain id
     * @param itemId optional opaque item id for audit custody only
     * @param itemVersionId optional opaque item-version token
     * @param fileEntryId optional opaque file-entry token
     * @param byteCount safe byte count
     * @param versionCount safe version count
     * @param policyFingerprint safe policy fingerprint
     * @param requestId safe request id
     * @param correlationId safe correlation id
     */
    public record AuditEvent(
            String operation,
            String outcome,
            String reason,
            String actorSubjectId,
            String securityDomainId,
            String domainId,
            String itemId,
            String itemVersionId,
            String fileEntryId,
            long byteCount,
            int versionCount,
            String policyFingerprint,
            String requestId,
            String correlationId) {

        /**
         * Creates a validated safe audit event.
         */
        public AuditEvent {
            operation = requireToken(operation, "operation", 96);
            outcome = requireToken(outcome, "outcome", 64);
            reason = requireToken(reason, "reason", 96);
            actorSubjectId = requireToken(actorSubjectId, "actorSubjectId", 128);
            securityDomainId = requireToken(securityDomainId, "securityDomainId", 128);
            domainId = requireToken(domainId, "domainId", 96);
            itemId = optionalToken(itemId, "itemId", 96);
            itemVersionId = optionalToken(itemVersionId, "itemVersionId", 96);
            fileEntryId = optionalToken(fileEntryId, "fileEntryId", 96);
            if (byteCount < 0L) {
                throw new IllegalArgumentException("byteCount must be non-negative.");
            }
            if (versionCount < 0) {
                throw new IllegalArgumentException("versionCount must be non-negative.");
            }
            policyFingerprint = requireToken(policyFingerprint, "policyFingerprint", 80);
            requestId = requireToken(requestId, "requestId", 128);
            correlationId = requireToken(correlationId, "correlationId", 128);
        }
    }

    /**
     * Strict audit sink for source-key route operations.
     *
     * <p>Implementations must record or durably reject the supplied safe event. Throwing
     * {@link IOException} causes K11e to fail closed before mutation or disclosure where the audit
     * event is required.</p>
     */
    @FunctionalInterface
    public interface AuditSink {

        /**
         * Records one safe audit event.
         *
         * @param event safe audit event
         * @throws IOException if the event cannot be recorded
         */
        void record(AuditEvent event) throws IOException;
    }

    private static final class AppendOnlyAuditSink implements AuditSink {

        private final Path auditPath;
        private final ReentrantLock lock;

        AppendOnlyAuditSink(final Path auditPath) {
            this.auditPath = Objects.requireNonNull(auditPath, "auditPath");
            this.lock = new ReentrantLock();
        }

        @Override
        public void record(final AuditEvent event) throws IOException {
            lock.lock();
            try {
                final Path parent = auditPath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(
                        auditPath,
                        auditJson(event) + '\n',
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE,
                        StandardOpenOption.APPEND);
            } finally {
                lock.unlock();
            }
        }

        private static String auditJson(final AuditEvent event) {
            final StringBuilder builder = new StringBuilder(384);
            builder.append('{');
            append(builder, "operation", event.operation());
            append(builder, "outcome", event.outcome());
            append(builder, "reason", event.reason());
            append(builder, "actorSubjectId", event.actorSubjectId());
            append(builder, "securityDomainId", event.securityDomainId());
            append(builder, "domainId", event.domainId());
            append(builder, "itemId", event.itemId());
            append(builder, "itemVersionId", event.itemVersionId());
            append(builder, "fileEntryId", event.fileEntryId());
            appendNumber(builder, "byteCount", event.byteCount());
            appendNumber(builder, "versionCount", event.versionCount());
            append(builder, "policyFingerprint", event.policyFingerprint());
            append(builder, "requestId", event.requestId());
            append(builder, "correlationId", event.correlationId());
            builder.append('}');
            return builder.toString();
        }

        private static void append(final StringBuilder builder, final String name, final String value) {
            if (builder.length() > 1) {
                builder.append(',');
            }
            builder.append('"').append(name).append("\":");
            if (value == null) {
                builder.append("null");
            } else {
                builder.append('"').append(json(value)).append('"');
            }
        }

        private static void appendNumber(final StringBuilder builder, final String name, final long value) {
            if (builder.length() > 1) {
                builder.append(',');
            }
            builder.append('"').append(name).append("\":").append(value);
        }

        private static String json(final String value) {
            final StringBuilder builder = new StringBuilder(value.length() + 8);
            for (int index = 0; index < value.length(); index++) {
                final char character = value.charAt(index);
                if (character == '"' || character == '\\') {
                    builder.append('\\').append(character);
                } else if (character >= 0x20 && character <= 0x7e) {
                    builder.append(character);
                } else {
                    builder.append("\\u");
                    final String hex = Integer.toHexString(character);
                    for (int padding = hex.length(); padding < 4; padding++) {
                        builder.append('0');
                    }
                    builder.append(hex);
                }
            }
            return builder.toString();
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

    private static String optionalDisplayValue(final String value, final String name, final int maxUtf8Bytes) {
        if (value == null) {
            return null;
        }
        final String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.getBytes(StandardCharsets.UTF_8).length > maxUtf8Bytes) {
            throw new IllegalArgumentException(name + " is outside the supported bound.");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            if (Character.isISOControl(trimmed.charAt(index))) {
                throw new IllegalArgumentException(name + " contains a control character.");
            }
        }
        return trimmed;
    }

    private static byte[] copyPayload(final byte[] payload) {
        if (payload == null) {
            return new byte[0];
        }
        return payload.clone();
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
