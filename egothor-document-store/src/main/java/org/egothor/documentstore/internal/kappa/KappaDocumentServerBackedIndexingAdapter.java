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
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.internal.identity.DocumentServerBackedIndexingAccess;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.term.TermHash;

/**
 * K11g package-internal adapter for trusted document-server-backed indexing and result cards.
 */
final class KappaDocumentServerBackedIndexingAdapter {

    static final int DEFAULT_SOURCE_REGISTRY_LIMIT = 1_024;

    private static final byte[] TOKEN_DOMAIN =
            "egothor-kappa-document-server-backed-index-token-v2".getBytes(StandardCharsets.UTF_8);

    private KappaDocumentServerBackedIndexingAdapter() {
        throw new AssertionError("No instances of KappaDocumentServerBackedIndexingAdapter are allowed.");
    }

    static KappaDocumentServerBackedIndexingResult prepareCurrentSourceForIndexing(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final String keyPolicyId,
            final TermHash documentKeyHash,
            final String indexFieldName,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return prepareCurrentSourceForIndexing(
                storageRoot,
                domainId,
                sourceKey,
                fileEntryId,
                keyPolicyId,
                documentKeyHash,
                indexFieldName,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaDocumentServerBackedIndexingResult prepareCurrentSourceForIndexing(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId,
            final String keyPolicyId,
            final TermHash documentKeyHash,
            final String indexFieldName,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        final KappaSourceKeyDocumentOperationResult source = KappaSourceKeyDocumentServerOperations
                .indexCurrentSourceBySourceKey(
                        storageRoot,
                        domainId,
                        sourceKey,
                        fileEntryId,
                        authorityEvidence,
                        authorizationPolicy,
                        auditPolicy,
                        auditSink,
                        hashStrategy);
        if (source.status() != KappaDocumentOperationStatus.SUCCEEDED) {
            return KappaDocumentServerBackedIndexingResult.fromSourceOperation(source);
        }
        final String token = materializationToken(domainId, sourceKey, fileEntryId);
        final DocumentKey documentKey = DocumentServerBackedIndexingAccess.documentKey(
                keyPolicyId,
                token,
                Objects.requireNonNull(documentKeyHash, "documentKeyHash"));
        final DocumentInput documentInput = DocumentServerBackedIndexingAccess.documentInput(
                "document-server-backed-" + token.substring(0, 16),
                List.of(new DocumentField(
                        SafeText.requireKey(indexFieldName, "indexFieldName"),
                        source.payload().payload())),
                documentKey,
                token);
        return KappaDocumentServerBackedIndexingResult.succeeded(
                new KappaDocumentServerBackedIndexEntry(documentInput, sourceKey, fileEntryId, token));
    }

    static KappaDocumentServerBackedResultCard materialize(
            final SearchHit hit,
            final KappaDocumentServerBackedSourceRegistry sourceRegistry,
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return materialize(
                hit,
                sourceRegistry,
                storageRoot,
                domainId,
                null,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaDocumentServerBackedResultCard materialize(
            final SearchHit hit,
            final KappaDocumentServerBackedSourceRegistry sourceRegistry,
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink) {
        return materialize(
                hit,
                sourceRegistry,
                storageRoot,
                domainId,
                fileEntryId,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                DocumentSourceKeyHashStrategy.sha256());
    }

    static KappaDocumentServerBackedResultCard materialize(
            final SearchHit hit,
            final KappaDocumentServerBackedSourceRegistry sourceRegistry,
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId,
            final StoredFileEntryId fileEntryId,
            final KappaDocumentServerAuthorityEvidence authorityEvidence,
            final KappaDocumentServerAuthorizationPolicy authorizationPolicy,
            final KappaDocumentAuditPolicy auditPolicy,
            final KappaDocumentAuditSink auditSink,
            final DocumentSourceKeyHashStrategy hashStrategy) {
        Objects.requireNonNull(hit, "hit");
        Objects.requireNonNull(sourceRegistry, "sourceRegistry");
        if (!hit.hasDocumentKey()
                || !DocumentKey.hasDocumentServerBackedIndexingPrefix(hit.documentKey().copyNormalizedKeyBytes())) {
            return KappaDocumentServerBackedResultCard.ordinaryHit();
        }
        if (!hasMaterializationPermission(authorityEvidence)) {
            return KappaDocumentServerBackedResultCard.denied();
        }
        final KappaDocumentServerBackedSourceRegistry.MaterializationEvidence evidence =
                sourceRegistry.resolveMaterialization(hit.documentKey());
        if (evidence == null) {
            return KappaDocumentServerBackedResultCard.denied();
        }
        if (fileEntryId != null && !fileEntryId.equals(evidence.fileEntryId())) {
            return KappaDocumentServerBackedResultCard.denied();
        }
        final DocumentSourceKey sourceKey = evidence.sourceKey();
        final StoredFileEntryId effectiveFileEntryId = evidence.fileEntryId();
        final KappaSourceKeyDocumentOperationResult metadata = KappaSourceKeyDocumentServerOperations
                .readSafeMetadataBySourceKey(
                        storageRoot,
                        domainId,
                        sourceKey,
                        authorityEvidence,
                        authorizationPolicy,
                        auditPolicy,
                        auditSink,
                        hashStrategy);
        if (metadata.status() == KappaDocumentOperationStatus.AUDIT_UNAVAILABLE) {
            return KappaDocumentServerBackedResultCard.auditUnavailable();
        }
        if (metadata.status() != KappaDocumentOperationStatus.SUCCEEDED) {
            return KappaDocumentServerBackedResultCard.denied();
        }
        final KappaSourceKeyDocumentOperationResult snippet = KappaSourceKeyDocumentServerOperations.snippetBySourceKey(
                storageRoot,
                domainId,
                sourceKey,
                effectiveFileEntryId,
                authorityEvidence,
                authorizationPolicy,
                auditPolicy,
                auditSink,
                hashStrategy);
        if (snippet.status() == KappaDocumentOperationStatus.AUDIT_UNAVAILABLE) {
            return KappaDocumentServerBackedResultCard.auditUnavailable();
        }
        if (snippet.status() != KappaDocumentOperationStatus.SUCCEEDED) {
            return KappaDocumentServerBackedResultCard.denied();
        }
        return KappaDocumentServerBackedResultCard.materialized(
                metadata.metadata(),
                snippet.snippetResult());
    }

    static String materializationToken(
            final DocumentStoreDomainId domainId,
            final DocumentSourceKey sourceKey,
            final StoredFileEntryId fileEntryId) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(sourceKey, "sourceKey");
        Objects.requireNonNull(fileEntryId, "fileEntryId");
        final byte[] domainBytes = domainId.value().getBytes(StandardCharsets.UTF_8);
        final byte[] sourceBytes = sourceKey.canonicalBytes();
        final byte[] fileEntryBytes = fileEntryId.value().getBytes(StandardCharsets.US_ASCII);
        final int length = Math.addExact(
                Math.addExact(Integer.BYTES, TOKEN_DOMAIN.length),
                Math.addExact(
                        Math.addExact(Integer.BYTES, domainBytes.length),
                        Math.addExact(
                                Integer.BYTES * 3,
                                Math.addExact(sourceBytes.length, Integer.BYTES + fileEntryBytes.length))));
        final ByteBuffer buffer = ByteBuffer.allocate(length).order(ByteOrder.BIG_ENDIAN);
        putLengthPrefixed(buffer, TOKEN_DOMAIN);
        putLengthPrefixed(buffer, domainBytes);
        buffer.putInt(sourceKey.kind().code());
        buffer.putInt(sourceKey.canonicalizationVersion().code());
        putLengthPrefixed(buffer, sourceBytes);
        putLengthPrefixed(buffer, fileEntryBytes);
        return KappaSha256Fingerprint.digest(buffer.array()).toHex();
    }

    static String requireMaterializationToken(final String token) {
        Objects.requireNonNull(token, "token");
        if (!isMaterializationToken(token)) {
            throw new IllegalArgumentException(
                    "Document-server-backed materialization token must be bounded lowercase hexadecimal text.");
        }
        return token;
    }

    static boolean isMaterializationToken(final String token) {
        if (token == null || token.length() != DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH) {
            return false;
        }
        for (int index = 0; index < token.length(); index++) {
            final char character = token.charAt(index);
            if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f'))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasMaterializationPermission(
            final KappaDocumentServerAuthorityEvidence authorityEvidence) {
        return authorityEvidence != null
                && authorityEvidence.accepted()
                && authorityEvidence.securityContext().hasPermission(KappaDocumentPermission.DOCUMENT_MATERIALIZE_RESULT);
    }

    private static void putLengthPrefixed(final ByteBuffer buffer, final byte[] bytes) {
        buffer.putInt(bytes.length);
        buffer.put(bytes);
    }
}
