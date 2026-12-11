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

package org.egothor.kernel.api.identity;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.term.TermHash;
import org.junit.jupiter.api.Test;

final class DocumentIdentityContractsTest {

    @Test
    void documentKeyCopiesMutableInputAndDoesNotExposeInternalBytes() {
        final byte[] source = "external-1".getBytes(StandardCharsets.UTF_8);
        final DocumentKey key = DocumentKey.of("policy-a", source, hash(1L));
        source[0] = 'X';

        final byte[] firstCopy = key.copyNormalizedKeyBytes();
        firstCopy[0] = 'Y';

        assertArrayEquals("external-1".getBytes(StandardCharsets.UTF_8), key.copyNormalizedKeyBytes());
        assertEquals("policy-a", key.keyPolicyId());
        assertEquals(hash(1L), key.keyHash());
        assertEquals("external-1".length(), key.normalizedKeyByteLength());
        assertFalse(key.toString().contains("external-1"));
    }

    @Test
    void documentKeyValidationRejectsInvalidInputsWithoutLeakingKeyContents() {
        assertThrows(NullPointerException.class, () -> DocumentKey.of(null, bytes("a"), hash(1L)));
        assertThrows(IllegalArgumentException.class, () -> DocumentKey.of(" ", bytes("a"), hash(1L)));
        assertThrows(IllegalArgumentException.class, () -> DocumentKey.of("policy", new byte[0], hash(1L)));
        assertThrows(NullPointerException.class, () -> DocumentKey.of("policy", null, hash(1L)));
        assertThrows(NullPointerException.class, () -> DocumentKey.of("policy", bytes("a"), null));
        assertThrows(IllegalArgumentException.class, () -> DocumentKey.fromUtf8("policy", " ", hash(1L)));
    }

    @Test
    void documentKeyRejectsReservedDocumentServerBackedPrefix() {
        final IllegalArgumentException byteKeyFailure = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.of("policy", bytes("ds:secret-key"), hash(1L)));
        final IllegalArgumentException textKeyFailure = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.fromUtf8("policy", "ds:secret-text-key", hash(2L)));
        final IllegalArgumentException preimageFailure = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.copyHashPreimageBytes("policy", bytes("ds:secret-preimage")));

        assertTrue(DocumentKey.hasDocumentServerBackedIndexingPrefix(bytes("ds:")));
        assertTrue(DocumentKey.hasDocumentServerBackedIndexingPrefix(bytes("ds:key")));
        assertFalse(DocumentKey.hasDocumentServerBackedIndexingPrefix(bytes("prefix-ds:key")));
        assertFalse(DocumentKey.hasDocumentServerBackedIndexingPrefix(bytes("DS:key")));
        assertEquals("prefix-ds:key",
                new String(
                        DocumentKey.fromUtf8("policy", "prefix-ds:key", hash(3L)).copyNormalizedKeyBytes(),
                        StandardCharsets.UTF_8));
        assertFalse(byteKeyFailure.getMessage().contains("ds:secret-key"));
        assertFalse(textKeyFailure.getMessage().contains("ds:secret-text-key"));
        assertFalse(preimageFailure.getMessage().contains("ds:secret-preimage"));
    }

    @Test
    void documentServerBackedKeyFactoryRejectsOrdinaryPublicCallers() {
        final String token = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        final byte[] preimage = DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes("policy", token);
        final NullPointerException failure = assertThrows(
                NullPointerException.class,
                () -> DocumentKey.forDocumentServerBackedIndexing("policy", token, hash(44L), null));

        assertEquals(Integer.BYTES * 3
                + "gdbs-document-key-v1".length()
                + "policy".length()
                + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_PREFIX.length()
                + DocumentKey.DOCUMENT_SERVER_BACKED_INDEXING_TOKEN_HEX_LENGTH,
                preimage.length);
        assertFalse(failure.getMessage().contains(token));
    }

    @Test
    void trustedDocumentServerBackedConstructionDoesNotUseCallerInspection() throws IOException {
        final String documentKeySource = readKernelApiSource(
                "src/main/java/org/egothor/kernel/api/identity/DocumentKey.java");
        final String documentInputSource = readKernelApiSource(
                "src/main/java/org/egothor/kernel/api/indexing/DocumentInput.java");

        assertFalse(documentKeySource.contains("StackWalker"));
        assertFalse(documentKeySource.contains("getStackTrace"));
        assertFalse(documentKeySource.contains("TRUSTED_"));
        assertFalse(documentInputSource.contains("StackWalker"));
        assertFalse(documentInputSource.contains("getStackTrace"));
        assertFalse(documentInputSource.contains("TRUSTED_"));
    }

    @Test
    void trustedDocumentServerBackedKeyFactoryDoesNotAcceptRawSourceMaterial() {
        final IllegalArgumentException shortToken = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(
                        "policy",
                        "https://example.invalid/source"));
        final IllegalArgumentException uppercaseToken = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(
                        "policy",
                        "ABCDEFabcdef0123456789abcdef0123456789abcdef0123456789abcdef0123"));
        final IllegalArgumentException punctuationToken = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentKey.copyDocumentServerBackedIndexingHashPreimageBytes(
                        "policy",
                        "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcde-"));

        assertFalse(shortToken.getMessage().contains("example.invalid"));
        assertFalse(uppercaseToken.getMessage().contains("ABCDEF"));
        assertFalse(punctuationToken.getMessage().contains("abcde-"));
    }

    @Test
    void documentInputAcceptsKeyMetadataAndMixedMaterialization() {
        final DocumentKey key = DocumentKey.of("policy-a", bytes("key-a"), hash(7L));
        final DocumentMetadata metadata = DocumentMetadata.utf8("metadata-a");
        final DocumentInput metadataOnly = DocumentInput.withDocumentMetadata(
                "doc-0",
                List.of(field("body", "alpha")),
                metadata);
        final DocumentInput keyed = metadataOnly.withDocumentKey(key);
        final DocumentInput factoryKeyed = DocumentInput.withDocumentKey(
                "doc-1",
                List.of(field("body", "beta")),
                key);
        final DocumentInput factoryMixed = DocumentInput.withDocumentKeyAndMetadata(
                "doc-2",
                List.of(field("body", "gamma")),
                key,
                metadata);

        assertFalse(metadataOnly.hasDocumentKey());
        assertTrue(metadataOnly.hasMetadata());
        assertEquals(metadata, metadataOnly.metadata());
        assertThrows(IllegalStateException.class, metadataOnly::documentKey);
        assertTrue(keyed.hasDocumentKey());
        assertTrue(keyed.hasMetadata());
        assertEquals(key, keyed.documentKey());
        assertEquals(metadata, keyed.metadata());
        assertEquals("doc-0", keyed.externalId());
        assertEquals(metadataOnly.fields(), keyed.fields());
        assertEquals(key, factoryKeyed.documentKey());
        assertFalse(factoryKeyed.hasMetadata());
        assertEquals(key, factoryMixed.documentKey());
        assertEquals(metadata, factoryMixed.metadata());
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentInput("doc-invalid", List.of(field("body", "delta"))));
        assertThrows(NullPointerException.class, () -> metadataOnly.withDocumentKey(null));
        assertThrows(NullPointerException.class, () -> metadataOnly.withDocumentMetadata(null));
        assertThrows(NullPointerException.class, () -> DocumentInput.withDocumentKey("doc-2", List.of(), null));
    }

    @Test
    void documentKeyHashPreimageIsLengthSeparated() {
        final byte[] first = DocumentKey.copyHashPreimageBytes("ab", bytes("c"));
        final byte[] second = DocumentKey.copyHashPreimageBytes("a", bytes("bc"));

        assertNotEquals(new String(first, StandardCharsets.ISO_8859_1),
                new String(second, StandardCharsets.ISO_8859_1));
        assertArrayEquals(first, DocumentKey.of("ab", bytes("c"), hash(1L)).copyHashPreimageBytes());
    }

    @Test
    void addOrUpdateResultRejectsInconsistentLogicalCounts() {
        assertEquals(3L, new DocumentKeyAddOrUpdateResult(
                3L,
                2L,
                1L,
                1L,
                1L,
                3L,
                1,
                1,
                2).inputDocumentCount());

        assertThrows(IllegalArgumentException.class,
                () -> new DocumentKeyAddOrUpdateResult(3L, 1L, 1L, 0L, 0L, 3L, 0, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentKeyAddOrUpdateResult(2L, 1L, 1L, 0L, 0L, 1L, 0, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentKeyAddOrUpdateResult(1L, 1L, 0L, 2L, 0L, 1L, 0, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentKeyAddOrUpdateResult(1L, 1L, 0L, 0L, 0L, 1L, 1, 1, 1));
    }

    @Test
    void identityPolicyDefinesDuplicateSemantics() {
        final DocumentIdentityPolicy unique = DocumentIdentityPolicy.of(
                "policy-a",
                DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK);
        final DocumentIdentityPolicy duplicates = DocumentIdentityPolicy.of(
                "policy-b",
                DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY);

        assertFalse(unique.permitsDuplicateLiveCandidates(DocumentMutationOperation.DELETE, true));
        assertTrue(duplicates.permitsDuplicateLiveCandidates(DocumentMutationOperation.DELETE, true));
        assertFalse(duplicates.permitsDuplicateLiveCandidates(DocumentMutationOperation.DELETE, false));
        assertFalse(duplicates.permitsDuplicateLiveCandidates(DocumentMutationOperation.UPDATE, true));
    }

    @Test
    void resolverProfileValidationRejectsInvalidCombinations() {
        final DocumentIdentityPolicy fastPolicy = DocumentIdentityPolicy.of(
                "policy-a",
                DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY);
        final DocumentIdentityPolicy strictPolicy = DocumentIdentityPolicy.of(
                "policy-b",
                DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK);
        final DocumentMutationExactKeywordFallback unverifiedExact =
                new DocumentMutationExactKeywordFallback(2, false);

        assertThrows(IllegalArgumentException.class, () -> new DocumentMutationResolverProfile(
                fastPolicy,
                List.of(DocumentMutationResolverStrategy.NONE),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                1));
        assertThrows(IllegalArgumentException.class, () -> new DocumentMutationResolverProfile(
                fastPolicy,
                List.of(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                1));
        assertThrows(IllegalArgumentException.class, () -> DocumentMutationResolverProfile.exactKeyword(
                strictPolicy,
                unverifiedExact,
                1));
        assertThrows(IllegalArgumentException.class, () -> DocumentMutationResolverProfile.exactKeyword(
                fastPolicy,
                unverifiedExact,
                0));
        assertThrows(IllegalArgumentException.class, () -> new DocumentMutationResolverProfile(
                fastPolicy,
                List.of(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                1,
                DocumentKeyCandidateFilterType.BLOCKED_BLOOM,
                DocumentKeyCandidateFilterPolicy.STATIC_NONE));
        assertThrows(IllegalArgumentException.class, () -> new DocumentMutationResolverProfile(
                fastPolicy,
                List.of(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                1,
                DocumentKeyCandidateFilterType.NONE,
                DocumentKeyCandidateFilterPolicy.STATIC_EAGER));
        assertThrows(IllegalArgumentException.class, () -> new DocumentMutationResolverProfile(
                fastPolicy,
                List.of(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP),
                DocumentMutationResolverStrategy.NONE,
                false,
                null,
                1,
                DocumentKeyCandidateFilterType.NONE,
                DocumentKeyCandidateFilterPolicy.STATIC_LAZY));
    }

    @Test
    void resolverProfileSupportsExplicitExactFallbackAndBoundedCandidates() {
        final DocumentIdentityPolicy policy = DocumentIdentityPolicy.of(
                "policy-a",
                DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY);
        final DocumentMutationResolverProfile profile = DocumentMutationResolverProfile.exactKeyword(
                policy,
                new DocumentMutationExactKeywordFallback(2, false),
                7);
        final DocumentMutationResolverDiagnostics diagnostics = profile.diagnostics(
                3,
                DocumentMutationFallbackReason.NONE,
                "none");

        assertTrue(profile.resolutionEnabled());
        assertEquals(7, profile.maxCandidateCount());
        assertTrue(profile.containsStrategy(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY));
        assertEquals(2, profile.exactKeywordFallback().fieldId());
        assertEquals(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY, diagnostics.strategyUsed());
        assertEquals(DocumentMutationResolverStrategy.NONE, diagnostics.fallbackStrategy());
        assertEquals(3, diagnostics.activeBarrelCountScanned());
        assertEquals(0, diagnostics.filteredBarrelCount());
        assertEquals(DocumentKeyCollisionPolicy.FAST_HASH_ONLY, diagnostics.collisionPolicy());
        assertEquals(DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES, diagnostics.uniquenessPolicy());
    }

    @Test
    void resolverProfileSupportsCandidateFilterConfiguration() {
        final DocumentIdentityPolicy policy = DocumentIdentityPolicy.of(
                "policy-a",
                DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY);
        final DocumentMutationResolverProfile profile =
                DocumentMutationResolverProfile.filteredLookupWithExactKeywordFallback(
                        policy,
                        new DocumentMutationExactKeywordFallback(2, false),
                        7,
                        DocumentKeyCandidateFilterType.BLOCKED_BLOOM,
                        DocumentKeyCandidateFilterPolicy.ADAPTIVE);
        final DocumentMutationResolverDiagnostics diagnostics = profile.diagnostics(
                5,
                DocumentMutationFallbackReason.NONE,
                "none");

        assertTrue(profile.containsStrategy(DocumentMutationResolverStrategy.BARREL_KEY_FILTERED_LOOKUP));
        assertEquals(DocumentKeyCandidateFilterType.BLOCKED_BLOOM, profile.candidateFilterType());
        assertEquals(DocumentKeyCandidateFilterPolicy.ADAPTIVE, profile.candidateFilterPolicy());
        assertEquals(DocumentKeyCandidateFilterType.BLOCKED_BLOOM, diagnostics.candidateFilterType());
        assertEquals(DocumentKeyCandidateFilterPolicy.ADAPTIVE, diagnostics.candidateFilterPolicy());
    }

    @Test
    void resolutionReportsMissingDuplicatesCollisionsStaleAndDeletedCandidates() {
        final DocumentMutationResolverDiagnostics diagnostics = new DocumentMutationResolverDiagnostics(
                DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY,
                List.of(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY),
                DocumentMutationResolverStrategy.NONE,
                1,
                2,
                0,
                0,
                0,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY,
                DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                DocumentMutationFallbackReason.NONE,
                "none");
        final DocumentLocationCandidate live = new DocumentLocationCandidate(
                new ManifestGeneration(4L),
                2L,
                3,
                hash(1L),
                DocumentLocationVerificationState.HASH_MATCH_ONLY,
                DocumentLocationLiveState.LIVE);
        final DocumentLocationCandidate stale = new DocumentLocationCandidate(
                new ManifestGeneration(3L),
                2L,
                3,
                hash(1L),
                DocumentLocationVerificationState.HASH_MATCH_ONLY,
                DocumentLocationLiveState.LIVE);
        final DocumentLocationCandidate deleted = new DocumentLocationCandidate(
                new ManifestGeneration(4L),
                2L,
                3,
                hash(1L),
                DocumentLocationVerificationState.HASH_MATCH_ONLY,
                DocumentLocationLiveState.DELETED);
        final DocumentLocationCandidate unknownLive = new DocumentLocationCandidate(
                new ManifestGeneration(4L),
                2L,
                3,
                hash(1L),
                DocumentLocationVerificationState.HASH_MATCH_ONLY,
                DocumentLocationLiveState.UNKNOWN);
        final DocumentLocationCandidate unverified = new DocumentLocationCandidate(
                new ManifestGeneration(4L),
                2L,
                3,
                hash(1L),
                DocumentLocationVerificationState.UNVERIFIED,
                DocumentLocationLiveState.LIVE);
        final DocumentLocationCandidate rejectedCollision = new DocumentLocationCandidate(
                new ManifestGeneration(4L),
                2L,
                3,
                hash(1L),
                DocumentLocationVerificationState.HASH_COLLISION_REJECTED,
                DocumentLocationLiveState.LIVE);

        assertEquals(
                DocumentMutationResolutionStatus.MISSING_KEY,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.MISSING_KEY,
                        List.of(),
                        diagnostics).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.UNIQUE_HIT,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.UNIQUE_HIT,
                        List.of(live),
                        diagnostics).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.STALE_CANDIDATE,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.UNIQUE_HIT,
                        List.of(stale),
                        diagnostics).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.DELETED_CANDIDATE,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.UNIQUE_HIT,
                        List.of(deleted),
                        diagnostics).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.UNVERIFIED_CANDIDATE,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.UNIQUE_HIT,
                        List.of(unknownLive),
                        diagnostics).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.UNVERIFIED_CANDIDATE,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.UNIQUE_HIT,
                        List.of(unverified),
                        diagnostics).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.HASH_COLLISION_REJECTED,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.UNIQUE_HIT,
                        List.of(rejectedCollision),
                        diagnostics).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.HASH_COLLISION_REJECTED,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.UNIQUE_HIT,
                        List.of(live),
                        strictDiagnostics()).publicationValidationStatus(new ManifestGeneration(4L)));
        assertEquals(
                DocumentMutationResolutionStatus.DUPLICATE_KEY_REJECTED,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.DUPLICATE_KEY_REJECTED,
                        List.of(live, live),
                        diagnostics).status());
        assertEquals(
                DocumentMutationResolutionStatus.HASH_COLLISION_REJECTED,
                new DocumentMutationResolution(
                        DocumentMutationResolutionStatus.HASH_COLLISION_REJECTED,
                        List.of(),
                        diagnostics).status());
    }

    @Test
    void fallbackDiagnosticsReportEffectiveFallbackStrategy() {
        final DocumentIdentityPolicy policy = DocumentIdentityPolicy.of(
                "policy-a",
                DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY);
        final DocumentMutationResolverProfile profile =
                DocumentMutationResolverProfile.barrelLocalIndexWithExactKeywordFallback(
                        policy,
                        new DocumentMutationExactKeywordFallback(2, false),
                        7);

        final DocumentMutationResolverDiagnostics diagnostics = profile.diagnostics(
                4,
                DocumentMutationFallbackReason.MISSING_DOCUMENT_KEY_INDEX,
                "missing local key index");

        assertEquals(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY, diagnostics.strategyUsed());
        assertEquals(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY, diagnostics.fallbackStrategy());
        assertEquals(List.of(DocumentMutationResolverStrategy.BARREL_LOCAL_DOCUMENT_KEY_INDEX),
                diagnostics.strategyChain());
        assertEquals(DocumentMutationFallbackReason.MISSING_DOCUMENT_KEY_INDEX, diagnostics.fallbackReason());
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String readKernelApiSource(final String relativePath) throws IOException {
        final Path moduleRelativePath = Path.of(relativePath);
        if (Files.exists(moduleRelativePath)) {
            return Files.readString(moduleRelativePath, StandardCharsets.UTF_8);
        }
        return Files.readString(Path.of("kernel-api").resolve(relativePath), StandardCharsets.UTF_8);
    }

    private static TermHash hash(final long low) {
        return new TermHash(0L, low);
    }

    private static DocumentField field(final String name, final String value) {
        return new DocumentField(name, bytes(value));
    }

    private static DocumentMutationResolverDiagnostics strictDiagnostics() {
        return new DocumentMutationResolverDiagnostics(
                DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY,
                List.of(DocumentMutationResolverStrategy.EXACT_KEYWORD_QUERY),
                DocumentMutationResolverStrategy.NONE,
                1,
                2,
                0,
                0,
                0,
                DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK,
                DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED,
                DocumentMutationFallbackReason.NONE,
                "none");
    }
}
