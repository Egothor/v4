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

package org.egothor.server.internal.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AclPrincipalKind;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAclEntry;
import org.egothor.server.internal.authorization.IndexAclPermission;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.IntegrityReadRule;
import org.egothor.server.internal.authorization.IntegrityWriteRule;
import org.egothor.server.internal.secrets.KeyAccessModel;
import org.egothor.server.internal.secrets.KeyReferenceKind;
import org.egothor.server.internal.secrets.KeyReferenceScope;
import org.egothor.server.internal.secrets.KeyVerificationMethod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the T4 product catalog store and catalog-only JSON codec.
 */
final class ServerCatalogStoreTest {

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies explicit empty catalog initialization creates a valid stable server id.
     */
    @Test
    void emptyCatalogInitializationCreatesValidCatalog() {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);

        final ServerCatalog catalog = store.initializeIfAbsent();
        final ServerCatalog loaded = store.load();

        assertTrue(Files.isRegularFile(store.catalogFile()));
        assertTrue(catalog.serverId().startsWith("srv-"));
        assertEquals(0L, catalog.sequence());
        assertEquals(catalog.serverId(), loaded.serverId());
        assertEquals(catalog, loaded);
    }

    /**
     * Verifies save and load round-trip with sequence increment.
     */
    @Test
    void loadSaveRoundTripWorks() {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        final ServerCatalog initial = store.initializeIfAbsent();
        final ServerCatalog next = initial
                .withPipeline(pipeline("pipe-default"))
                .withIndex(index("finance-index"));

        final ServerCatalog stored = store.store(next);
        final ServerCatalog loaded = store.load();

        assertEquals(1L, stored.sequence());
        assertEquals(stored, loaded);
        assertEquals(1, loaded.indexes().size());
        assertEquals(1, loaded.pipelines().size());
    }

    @Test
    void catalogWriteLoopDrainsShortWritingChannel() throws IOException {
        final ByteBuffer buffer = ByteBuffer.wrap(new byte[] {1, 2, 3, 4, 5, 6, 7});
        final ShortWriteChannel channel = new ShortWriteChannel(3);

        ServerCatalogStore.writeFully(channel, buffer);

        assertEquals(7, channel.written());
        assertFalse(buffer.hasRemaining());
    }

    /**
     * Verifies valid sequential stores advance from the active catalog sequence.
     */
    @Test
    void validSequentialStoreAdvancesFromActiveSequence() {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        final ServerCatalog initial = store.initializeIfAbsent();
        final ServerCatalog first = store.store(initial.withIndex(index("finance-index")));
        final ServerCatalog second = store.store(first.withIndex(index("hr-index")));

        assertEquals(1L, first.sequence());
        assertEquals(2L, second.sequence());
        assertEquals(second, store.load());
    }

    /**
     * Verifies stale catalog snapshots are rejected after the active catalog has advanced.
     */
    @Test
    void staleCatalogStoreRejectedAfterActiveCatalogAdvanced() {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        final ServerCatalog initial = store.initializeIfAbsent();
        final ServerCatalog stored = store.store(initial.withIndex(index("finance-index")));
        final ServerCatalog staleReplacement = initial.withIndex(index("hr-index"));

        final ServerCatalogFormatException exception =
                assertThrows(ServerCatalogFormatException.class, () -> store.store(staleReplacement));

        assertTrue(exception.getMessage().contains("stale catalog sequence"));
        assertEquals(stored, store.load());
    }

    /**
     * Verifies stale stores cannot repeat the active sequence or replace active content.
     */
    @Test
    void staleCatalogStoreCannotRepeatActiveSequence() {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        final ServerCatalog initial = store.initializeIfAbsent();
        final ServerCatalog stored = store.store(initial.withIndex(index("finance-index")));

        assertThrows(ServerCatalogFormatException.class, () -> store.store(initial.withIndex(index("finance-index"))));

        final ServerCatalog loaded = store.load();
        assertEquals(1L, loaded.sequence());
        assertEquals(stored, loaded);
    }

    /**
     * Verifies stale stores cannot regress an already advanced active sequence.
     */
    @Test
    void staleCatalogStoreCannotRegressActiveSequence() {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        final ServerCatalog initial = store.initializeIfAbsent();
        final ServerCatalog first = store.store(initial.withIndex(index("finance-index")));
        final ServerCatalog second = store.store(first.withIndex(index("hr-index")));

        assertThrows(ServerCatalogFormatException.class, () -> store.store(first.withIndex(index("audit-index"))));

        final ServerCatalog loaded = store.load();
        assertEquals(2L, loaded.sequence());
        assertEquals(second, loaded);
    }

    /**
     * Verifies catalog snapshots with a mismatched server id are rejected without replacing active content.
     */
    @Test
    void catalogStoreRejectsMismatchedServerId() {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        final ServerCatalog initial = store.initializeIfAbsent();
        final ServerCatalog active = store.store(initial.withIndex(index("finance-index")));
        final ServerCatalog mismatched = new ServerCatalog(
                "srv-55555555-5555-5555-5555-555555555555",
                active.sequence(),
                active.indexes(),
                active.keyReferences(),
                active.pipelines());

        final ServerCatalogFormatException exception =
                assertThrows(ServerCatalogFormatException.class, () -> store.store(mismatched));

        final ServerCatalog loaded = store.load();
        assertTrue(exception.getMessage().contains("incompatible catalog snapshot"));
        assertEquals(active, loaded);
        assertEquals(active.sequence(), loaded.sequence());
        assertEquals(active.serverId(), loaded.serverId());
    }

    /**
     * Verifies equivalent models serialize deterministically.
     */
    @Test
    void deterministicSerializationOfEquivalentCatalogs() {
        final ServerCatalogCodec codec = new ServerCatalogCodec();
        final String serverId = "srv-11111111-1111-1111-1111-111111111111";
        final ServerCatalog first = new ServerCatalog(
                serverId,
                7L,
                List.of(index("zeta-index"), index("alpha-index")),
                List.of(keyReference("zeta-key"), keyReference("alpha-key")),
                List.of(pipeline("zeta-pipe"), pipeline("alpha-pipe")));
        final ServerCatalog second = new ServerCatalog(
                serverId,
                7L,
                List.of(index("alpha-index"), index("zeta-index")),
                List.of(keyReference("alpha-key"), keyReference("zeta-key")),
                List.of(pipeline("alpha-pipe"), pipeline("zeta-pipe")));

        assertEquals(codec.encode(first), codec.encode(second));
    }

    /**
     * Verifies checksum validation succeeds for a valid stored catalog.
     */
    @Test
    void checksumVerificationPassesForValidCatalog() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        final ServerCatalog stored = store.store(store.initializeIfAbsent().withIndex(index("finance-index")));

        final String content = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        final ServerCatalog decoded = new ServerCatalogCodec().decode(content);

        assertEquals(stored, decoded);
        assertTrue(content.contains("\"checksum\":\"sha256:"));
    }

    /**
     * Verifies checksum mismatch fails closed.
     */
    @Test
    void checksumMismatchFailsClosed() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        store.store(store.initializeIfAbsent().withIndex(index("finance-index")));
        final String content = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        Files.writeString(store.catalogFile(), corruptChecksum(content), StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    /**
     * Verifies truncated catalog JSON fails closed.
     */
    @Test
    void truncatedCatalogFailsClosed() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        Files.createDirectories(store.catalogFile().getParent());
        Files.writeString(store.catalogFile(), "{\"format\":\"egothor", StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    /**
     * Verifies malformed catalog JSON fails closed.
     */
    @Test
    void malformedCatalogFailsClosed() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        Files.createDirectories(store.catalogFile().getParent());
        Files.writeString(store.catalogFile(), "{not-json}", StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    /**
     * Verifies unsupported catalog version fails closed.
     */
    @Test
    void unsupportedVersionFailsClosed() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        store.initializeIfAbsent();
        final String content = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        Files.writeString(store.catalogFile(), content.replace("\"version\":6", "\"version\":5"), StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    /**
     * Verifies the active schema requires the T7 authorization descriptor.
     */
    @Test
    void missingAuthorizationDescriptorRejected() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        store.store(store.initializeIfAbsent().withIndex(index("finance-index")));
        final String content = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        final String withoutAuthorization = removeRequiredObjectField(content, "authorization");
        Files.writeString(store.catalogFile(), rewriteChecksum(withoutAuthorization), StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    /**
     * Verifies the active schema requires explicit confidentiality and integrity level registries.
     */
    @Test
    void missingAuthorizationLevelRegistryRejected() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        store.store(store.initializeIfAbsent().withIndex(index("finance-index")));
        final String content = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        final String withoutRegistry = removeRequiredObjectField(content, "confidentialityLevelRegistry");
        Files.writeString(store.catalogFile(), rewriteChecksum(withoutRegistry), StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    /**
     * Verifies invalid level registries fail closed during decode with a valid checksum.
     */
    @Test
    void malformedAuthorizationLevelRegistryRejectedOnDecode() {
        final ServerCatalogCodec codec = new ServerCatalogCodec();
        final ServerCatalog catalog = new ServerCatalog(
                "srv-bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                0L,
                List.of(index("finance-index")),
                List.of(),
                List.of());
        final String malformed = rewriteChecksum(codec.encode(catalog).replace(
                "{\"levelId\":\"ANONYMOUS\",\"rank\":0,\"enabled\":true}",
                "{\"levelId\":\"ANONYMOUS\",\"rank\":1,\"enabled\":true}"));

        assertThrows(ServerCatalogFormatException.class, () -> codec.decode(malformed));
    }

    /**
     * Verifies duplicate index ids fail closed.
     */
    @Test
    void duplicateIndexIdRejected() {
        final String serverId = "srv-22222222-2222-2222-2222-222222222222";

        assertThrows(ServerCatalogFormatException.class, () -> new ServerCatalog(
                serverId,
                0L,
                List.of(index("finance-index"), index("finance-index")),
                List.of(),
                List.of()));
    }

    /**
     * Verifies duplicate pipeline ids fail closed.
     */
    @Test
    void duplicatePipelineIdRejected() {
        final String serverId = "srv-33333333-3333-3333-3333-333333333333";

        assertThrows(ServerCatalogFormatException.class, () -> new ServerCatalog(
                serverId,
                0L,
                List.of(),
                List.of(),
                List.of(pipeline("pipe-default"), pipeline("pipe-default"))));
    }

    /**
     * Verifies duplicate key reference ids fail closed.
     */
    @Test
    void duplicateKeyReferenceIdRejected() {
        final String serverId = "srv-33333333-3333-3333-3333-333333333333";

        assertThrows(ServerCatalogFormatException.class, () -> new ServerCatalog(
                serverId,
                0L,
                List.of(),
                List.of(keyReference("term-key"), keyReference("term-key")),
                List.of()));
    }

    /**
     * Verifies missing owner subject id in stored JSON fails closed.
     */
    @Test
    void missingOwnerSubjectIdRejected() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        store.store(store.initializeIfAbsent().withIndex(index("finance-index")));
        final String content = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        final String missingOwner = removeRequiredStringField(content, "ownerSubjectId", "owner-alpha");
        Files.writeString(store.catalogFile(), missingOwner, StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    /**
     * Verifies invalid index id fails closed.
     */
    @Test
    void invalidIndexIdRejected() {
        assertThrows(ServerCatalogFormatException.class, () -> index("Finance"));
    }

    /**
     * Verifies invalid display name fails closed.
     */
    @Test
    void invalidDisplayNameRejected() {
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogIndexRecord(
                "finance-index",
                "Finance\u0001Index",
                "indexes/finance-index",
                "owner-alpha",
                CatalogIndexState.CLOSED,
                null,
                security(),
                termHash(),
                profiles(),
                List.of()));
    }

    /**
     * Verifies invalid relative storage paths fail closed.
     */
    @Test
    void invalidRelativeStoragePathsRejected() {
        assertThrows(ServerCatalogFormatException.class, () -> indexWithPath("/absolute"));
        assertThrows(ServerCatalogFormatException.class, () -> indexWithPath("indexes/../outside"));
        assertThrows(ServerCatalogFormatException.class, () -> indexWithPath(""));
        assertThrows(ServerCatalogFormatException.class, () -> CatalogValidation.validateRelativeStoragePath(
                "indexes/../../outside",
                temporaryDirectory));
    }

    /**
     * Verifies offline reason rules.
     */
    @Test
    void offlineReasonRulesAreEnforced() {
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogIndexRecord(
                "offline-index",
                "Offline Index",
                "indexes/offline-index",
                "owner-alpha",
                CatalogIndexState.OFFLINE,
                null,
                security(),
                termHash(),
                profiles(),
                List.of()));
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogIndexRecord(
                "closed-index",
                "Closed Index",
                "indexes/closed-index",
                "owner-alpha",
                CatalogIndexState.CLOSED,
                CatalogOfflineReason.KEY_UNAVAILABLE,
                security(),
                termHash(),
                profiles(),
                List.of()));
    }

    /**
     * Verifies key-dependent derivation refs require declared catalog key references.
     */
    @Test
    void keyDependentDerivationRequiresKeyReference() {
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogTermHashDerivationRef(
                "",
                "HMAC_SHA256_TRUNC128",
                1,
                "INDEX",
                "term-key",
                true));
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogTermHashDerivationRef(
                "termhash-v1",
                "HMAC_SHA256_TRUNC128",
                1,
                "INDEX",
                null,
                true));
        assertThrows(ServerCatalogFormatException.class, () -> new ServerCatalog(
                "srv-55555555-5555-5555-5555-555555555555",
                0L,
                List.of(indexWithTermHash("finance-index", keyedTermHash("missing-key"))),
                List.of(),
                List.of()));
    }

    /**
     * Verifies known keyed derivation kinds are classified explicitly and require a key reference.
     */
    @Test
    void knownKeyedDerivationRequiresKeyReferenceByExplicitClassification() {
        final CatalogTermHashDerivationRef reference = keyedTermHash("term-key");

        assertTrue(reference.keyDependent());
        assertEquals("term-key", reference.keyReferenceId());
    }

    /**
     * Verifies unknown or misspelled derivation kinds fail closed instead of being inferred.
     */
    @Test
    void unknownDerivationKindFailsClosed() {
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogTermHashDerivationRef(
                "termhash-v1",
                "SHA256_TRUNC128",
                1,
                "INDEX",
                null,
                true));
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogTermHashDerivationRef(
                "termhash-v1",
                "HASHED_WITH_SECRET",
                1,
                "INDEX",
                "term-key",
                true));
    }

    /**
     * Verifies catalog key references round-trip through deterministic JSON.
     */
    @Test
    void catalogKeyReferencesRoundTrip() {
        final ServerCatalogCodec codec = new ServerCatalogCodec();
        final ServerCatalog catalog = new ServerCatalog(
                "srv-66666666-6666-6666-6666-666666666666",
                0L,
                List.of(indexWithTermHash("finance-index", keyedTermHash("term-key"))),
                List.of(keyReference("term-key")),
                List.of());

        final String encoded = codec.encode(catalog);
        final ServerCatalog decoded = codec.decode(encoded);

        assertEquals(catalog, decoded);
        assertTrue(encoded.contains("\"keyReferences\""));
        assertTrue(encoded.contains("\"keyReferenceId\":\"term-key\""));
    }

    /**
     * Verifies T7 authorization metadata round-trips through deterministic catalog JSON.
     */
    @Test
    void catalogAuthorizationMetadataRoundTrips() {
        final ServerCatalogCodec codec = new ServerCatalogCodec();
        final ServerCatalog catalog = new ServerCatalog(
                "srv-99999999-9999-9999-9999-999999999999",
                0L,
                List.of(index("finance-index")),
                List.of(),
                List.of());

        final String encoded = codec.encode(catalog);
        final ServerCatalog decoded = codec.decode(encoded);

        assertEquals(catalog, decoded);
        assertTrue(encoded.contains("\"authorization\""));
        assertTrue(encoded.contains("\"aclEntries\""));
        assertTrue(encoded.contains("\"INDEX_SEARCH\""));
    }

    /**
     * Verifies duplicate ACL principals fail closed.
     */
    @Test
    void duplicateAclPrincipalRejected() {
        final IndexAclEntry first = new IndexAclEntry(
                AclPrincipalKind.SUBJECT,
                "owner-alpha",
                List.of(IndexAclPermission.INDEX_SEARCH),
                true);
        final IndexAclEntry second = new IndexAclEntry(
                AclPrincipalKind.SUBJECT,
                "owner-alpha",
                List.of(IndexAclPermission.INDEX_READ_DOCUMENT),
                true);

        assertThrows(ServerCatalogFormatException.class, () -> new IndexAuthorizationDescriptor(
                List.of(first, second),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                ConfidentialityPolicy.disabled(),
                IntegrityPolicy.disabled(),
                ConflictPolicy.disabled()));
    }

    /**
     * Verifies malformed authorization policy values fail closed during decode with a valid checksum.
     */
    @Test
    void malformedAuthorizationPolicyRejectedOnDecode() {
        final ServerCatalogCodec codec = new ServerCatalogCodec();
        final ServerCatalog catalog = new ServerCatalog(
                "srv-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                0L,
                List.of(index("finance-index")),
                List.of(),
                List.of());
        final String malformed = rewriteChecksum(codec.encode(catalog).replace(
                "\"readRule\":\"NO_READ_UP\"",
                "\"readRule\":\"UNSUPPORTED\""));

        assertThrows(ServerCatalogFormatException.class, () -> codec.decode(malformed));
    }

    /**
     * Verifies secret-adjacent catalog record string output is redacted.
     */
    @Test
    void keyReferenceRecordToStringRedactsSourceAndVerificationValue() {
        final CatalogKeyReferenceRecord keyReference = hmacKeyReference("term-key");
        final String text = keyReference.toString();

        assertFalse(text.contains("file:/etc/egothor/keys/term-hash.key"));
        assertFalse(text.contains(validHmacTag()));
        assertTrue(text.contains("source=file:<redacted>"));
        assertTrue(text.contains("verificationValue=<redacted>"));
    }

    /**
     * Verifies catalog string output does not expose nested key-reference source or tag material.
     */
    @Test
    void serverCatalogToStringRedactsNestedKeyReferenceMaterial() {
        final ServerCatalog catalog = new ServerCatalog(
                "srv-66666666-6666-6666-6666-666666666666",
                0L,
                List.of(indexWithTermHash("finance-index", keyedTermHash("term-key"))),
                List.of(hmacKeyReference("term-key")),
                List.of());
        final String text = catalog.toString();

        assertFalse(text.contains("file:/etc/egothor/keys/term-hash.key"));
        assertFalse(text.contains(validHmacTag()));
        assertTrue(text.contains("keyReferenceCount=1"));
    }

    /**
     * Verifies malformed HMAC confirmation metadata fails catalog validation.
     */
    @Test
    void malformedHmacVerificationValueRejectedByCatalogRecord() {
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogKeyReferenceRecord(
                "term-key",
                "file:/etc/egothor/keys/term-hash.key",
                KeyReferenceKind.LOCAL_FILE,
                KeyReferenceScope.INDEX,
                KeyVerificationMethod.HMAC_CONFIRMATION_TAG,
                "sha256:not-a-full-lowercase-tag",
                KeyAccessModel.STABLE_PRIMARY_SECRET));
    }

    /**
     * Verifies malformed HMAC confirmation metadata fails during catalog decode with a valid checksum.
     */
    @Test
    void malformedHmacVerificationValueRejectedOnCatalogDecode() {
        final ServerCatalogCodec codec = new ServerCatalogCodec();
        final ServerCatalog catalog = new ServerCatalog(
                "srv-88888888-8888-8888-8888-888888888888",
                0L,
                List.of(indexWithTermHash("finance-index", keyedTermHash("term-key"))),
                List.of(hmacKeyReference("term-key")),
                List.of());
        final String malformed = rewriteChecksum(codec.encode(catalog).replace(
                validHmacTag(),
                "sha256:" + "g".repeat(64)));

        assertThrows(ServerCatalogFormatException.class, () -> codec.decode(malformed));
    }

    /**
     * Verifies standard unkeyed derivation remains valid without key references.
     */
    @Test
    void unkeyedDerivationAllowsMissingKeyReferenceId() {
        final ServerCatalog catalog = new ServerCatalog(
                "srv-77777777-7777-7777-7777-777777777777",
                0L,
                List.of(index("standard-index")),
                List.of(),
                List.of());

        assertTrue(catalog.keyReferences().isEmpty());
        assertEquals(null, catalog.indexes().get(0).termHashDerivation().keyReferenceId());
    }

    /**
     * Verifies inline secret key-reference sources are rejected.
     */
    @Test
    void keyReferenceRecordRejectsInlineSecretSources() {
        assertThrows(ServerCatalogFormatException.class, () -> new CatalogKeyReferenceRecord(
                "term-key",
                "raw:secret",
                KeyReferenceKind.TEST_IN_MEMORY,
                KeyReferenceScope.INDEX,
                KeyVerificationMethod.NONE,
                null,
                KeyAccessModel.STABLE_PRIMARY_SECRET));
    }

    /**
     * Verifies serialized catalog content does not contain raw secret markers.
     */
    @Test
    void catalogDoesNotPersistRawSecretMaterial() {
        final String encoded = new ServerCatalogCodec().encode(new ServerCatalog(
                "srv-44444444-4444-4444-4444-444444444444",
                0L,
                List.of(index("finance-index")),
                List.of(),
                List.of()));

        assertFalse(encoded.contains("secret:"));
        assertFalse(encoded.contains("password"));
        assertFalse(encoded.contains("BEGIN PRIVATE KEY"));
    }

    /**
     * Verifies abandoned temporary files are ignored and are not treated as the active catalog.
     */
    @Test
    void temporaryCatalogFileIsNotAcceptedAsActive() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        Files.createDirectories(store.catalogFile().getParent());
        Files.writeString(
                store.catalogFile().getParent().resolve("catalog-abandoned.tmp"),
                "{malformed}",
                StandardCharsets.UTF_8);

        final ServerCatalog catalog = store.initializeIfAbsent();

        assertTrue(Files.isRegularFile(store.catalogFile()));
        assertTrue(catalog.serverId().startsWith("srv-"));
        assertEquals(catalog, store.load());
    }

    /**
     * Verifies unknown top-level fields are rejected for version 2.
     */
    @Test
    void unknownTopLevelFieldRejected() throws IOException {
        final ServerCatalogStore store = new ServerCatalogStore(temporaryDirectory);
        store.initializeIfAbsent();
        final String content = Files.readString(store.catalogFile(), StandardCharsets.UTF_8);
        Files.writeString(
                store.catalogFile(),
                content.replace("{", "{\"unexpected\":true,"),
                StandardCharsets.UTF_8);

        assertThrows(ServerCatalogFormatException.class, store::load);
    }

    private static CatalogIndexRecord index(final String indexId) {
        return indexWithTermHash(indexId, termHash());
    }

    private static CatalogIndexRecord indexWithTermHash(
            final String indexId,
            final CatalogTermHashDerivationRef termHashDerivation) {
        return CatalogIndexRecord.closedDefault(
                indexId,
                "Display " + indexId,
                "owner-alpha",
                security(),
                termHashDerivation,
                profiles(),
                List.of("pipe-default"));
    }

    private static CatalogIndexRecord indexWithPath(final String relativeStoragePath) {
        return new CatalogIndexRecord(
                "finance-index",
                "Finance Index",
                relativeStoragePath,
                "owner-alpha",
                CatalogIndexState.CLOSED,
                null,
                security(),
                termHash(),
                profiles(),
                List.of());
    }

    private static CatalogPipelineRecord pipeline(final String pipelineId) {
        return new CatalogPipelineRecord(pipelineId, 1, "sha256:1111");
    }

    private static CatalogSecurityDescriptor security() {
        return new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor(
                        "confidential",
                        2,
                        List.of("finance", "regulated")),
                new CatalogIntegrityDescriptor(
                        "trusted",
                        1,
                        true,
                        List.of("trusted-ingest")),
                new CatalogConflictDescriptor("client", "finance"),
                authorization());
    }

    private static IndexAuthorizationDescriptor authorization() {
        return new IndexAuthorizationDescriptor(
                List.of(new IndexAclEntry(
                        AclPrincipalKind.ROLE,
                        "reader-role",
                        List.of(IndexAclPermission.INDEX_READ_DOCUMENT, IndexAclPermission.INDEX_SEARCH),
                        true)),
                ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(),
                new ConfidentialityPolicy(
                        true,
                        ConfidentialityReadRule.NO_READ_UP,
                        ConfidentialityWriteRule.NO_WRITE_DOWN,
                        org.egothor.server.internal.authorization.CompartmentRule.REQUIRE_ALL,
                        "confidential",
                        2,
                        List.of("finance", "regulated")),
                new IntegrityPolicy(
                        true,
                        IntegrityReadRule.READ_UNRESTRICTED,
                        IntegrityWriteRule.NO_WRITE_UP,
                        "trusted",
                        1,
                        true,
                        List.of("trusted-ingest")),
                new ConflictPolicy(true, "client", "finance"));
    }

    private static CatalogTermHashDerivationRef termHash() {
        return new CatalogTermHashDerivationRef(
                "termhash-v1",
                "DEFAULT_UNKEYED",
                1,
                "INDEX",
                null,
                true);
    }

    private static CatalogTermHashDerivationRef keyedTermHash(final String keyReferenceId) {
        return new CatalogTermHashDerivationRef(
                "termhash-v1",
                "HMAC_SHA256_TRUNC128",
                1,
                "INDEX",
                keyReferenceId,
                true);
    }

    private static CatalogKeyReferenceRecord keyReference(final String keyReferenceId) {
        return new CatalogKeyReferenceRecord(
                keyReferenceId,
                "memory:" + keyReferenceId,
                KeyReferenceKind.TEST_IN_MEMORY,
                KeyReferenceScope.INDEX,
                KeyVerificationMethod.NONE,
                null,
                KeyAccessModel.STABLE_PRIMARY_SECRET);
    }

    private static CatalogKeyReferenceRecord hmacKeyReference(final String keyReferenceId) {
        return new CatalogKeyReferenceRecord(
                keyReferenceId,
                "file:/etc/egothor/keys/term-hash.key",
                KeyReferenceKind.LOCAL_FILE,
                KeyReferenceScope.INDEX,
                KeyVerificationMethod.HMAC_CONFIRMATION_TAG,
                validHmacTag(),
                KeyAccessModel.STABLE_PRIMARY_SECRET);
    }

    private static String validHmacTag() {
        return "sha256:" + "a".repeat(64);
    }

    private static CatalogProfileRefs profiles() {
        return new CatalogProfileRefs("audit-standard", "redaction-regulated", "leakage-disclosed");
    }

    private static String corruptChecksum(final String content) {
        final String marker = "\"checksum\":\"sha256:";
        final int start = content.indexOf(marker);
        if (start < 0) {
            throw new AssertionError("Test catalog did not contain a checksum.");
        }
        final int checksumStart = start + marker.length();
        final char replacement = content.charAt(checksumStart) == '0' ? '1' : '0';
        return content.substring(0, checksumStart) + replacement + content.substring(checksumStart + 1);
    }

    private static String removeRequiredStringField(
            final String content,
            final String fieldName,
            final String value) {
        final String field = "\"" + fieldName + "\":\"" + value + "\",";
        final int start = content.indexOf(field);
        if (start < 0) {
            throw new AssertionError("Test catalog did not contain field " + fieldName);
        }
        return content.substring(0, start) + content.substring(start + field.length());
    }

    private static String removeRequiredObjectField(final String content, final String fieldName) {
        final String fieldMarker = "\"" + fieldName + "\":";
        final int fieldStart = content.indexOf(fieldMarker);
        if (fieldStart < 0) {
            throw new AssertionError("Test catalog did not contain field " + fieldName);
        }
        final int valueStart = fieldStart + fieldMarker.length();
        int index = valueStart;
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        while (index < content.length()) {
            final char character = content.charAt(index);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == '"') {
                    inString = false;
                }
            } else if (character == '"') {
                inString = true;
            } else if (character == '{' || character == '[') {
                depth++;
            } else if (character == '}' || character == ']') {
                depth--;
                if (depth == 0) {
                    index++;
                    break;
                }
            }
            index++;
        }
        if (fieldStart > 0 && content.charAt(fieldStart - 1) == ',') {
            return content.substring(0, fieldStart - 1) + content.substring(index);
        }
        if (index < content.length() && content.charAt(index) == ',') {
            return content.substring(0, fieldStart) + content.substring(index + 1);
        }
        return content.substring(0, fieldStart) + content.substring(index);
    }

    private static String rewriteChecksum(final String content) {
        final String payloadMarker = "\"payload\":";
        final String checksumMarker = ",\"checksum\":\"sha256:";
        final int payloadStart = content.indexOf(payloadMarker);
        final int checksumStart = content.indexOf(checksumMarker);
        if (payloadStart < 0 || checksumStart < 0 || checksumStart <= payloadStart) {
            throw new AssertionError("Test catalog did not contain payload and checksum fields.");
        }
        final String payload = content.substring(payloadStart + payloadMarker.length(), checksumStart);
        final int checksumValueStart = checksumStart + checksumMarker.length();
        final int checksumValueEnd = content.indexOf('"', checksumValueStart);
        final String checksum = checksumPayload(payload);
        return content.substring(0, checksumValueStart) + checksum + content.substring(checksumValueEnd);
    }

    private static String checksumPayload(final String payload) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new AssertionError("SHA-256 is required for catalog tests.", exception);
        }
    }

    private static final class ShortWriteChannel implements WritableByteChannel {

        private final int maximumBytesPerWrite;
        private int written;
        private boolean open;

        ShortWriteChannel(final int maximumBytesPerWrite) {
            this.maximumBytesPerWrite = maximumBytesPerWrite;
            this.open = true;
        }

        @Override
        public int write(final ByteBuffer source) {
            final int bytes = Math.min(maximumBytesPerWrite, source.remaining());
            for (int index = 0; index < bytes; index++) {
                source.get();
            }
            written += bytes;
            return bytes;
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void close() {
            open = false;
        }

        int written() {
            return written;
        }
    }
}
