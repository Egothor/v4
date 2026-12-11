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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for the first internal Kappa document-store substrate model.
 */
final class KappaModelTest {

    private static final String SHA256_ABC =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @TempDir
    private Path temporaryDirectory;

    @Test
    void identifiersAreOpaqueBoundedMachineTokens() {
        assertEquals("kds-alpha-domain", new DocumentStoreDomainId(" kds-alpha-domain ").value());
        assertEquals("col-general", new CollectionId("col-general").value());
        assertEquals("acc-import-01", new AccessionBatchId("acc-import-01").value());
        assertEquals("itm-contract", new StoredItemId("itm-contract").value());
        assertEquals("ivn-current", new StoredItemVersionId("ivn-current").value());
        assertEquals("fle-main", new StoredFileEntryId("fle-main").value());
        assertEquals("fvn-main-v1", new StoredFileVersionId("fvn-main-v1").value());
        assertEquals("seg-aabb", new KappaSegmentId("seg-aabb").value());
        assertEquals("pay-first", new KappaPayloadRecordId("pay-first").value());
        assertEquals("prj-text", new KappaProjectionId("prj-text").value());
        assertEquals("ddp-content", new KappaDedupeRecordId("ddp-content").value());
        assertEquals(
                "kds-" + "a".repeat(KappaValidation.MAX_IDENTIFIER_LENGTH - "kds-".length()),
                new DocumentStoreDomainId(
                        "kds-" + "a".repeat(KappaValidation.MAX_IDENTIFIER_LENGTH - "kds-".length()))
                        .value());

        assertThrows(IllegalArgumentException.class, () -> new DocumentStoreDomainId("dom-alpha"));
        assertThrows(IllegalArgumentException.class, () -> new CollectionId("col-Upper"));
        assertThrows(IllegalArgumentException.class, () -> new StoredItemId("itm-a--b"));
        assertThrows(IllegalArgumentException.class, () -> new StoredFileEntryId("fle-"));
        assertThrows(IllegalArgumentException.class, () -> new KappaSegmentId("seg-raw/path"));
        assertThrows(IllegalArgumentException.class, () -> new DocumentStoreDomainId(
                "kds-" + "a".repeat(KappaValidation.MAX_IDENTIFIER_LENGTH - "kds-".length() + 1)));
    }

    @Test
    void sha256FingerprintParsesFormatsAndCopiesDefensively() {
        final KappaSha256Fingerprint expected = KappaSha256Fingerprint.parse(SHA256_ABC);
        final KappaSha256Fingerprint prefixed = KappaSha256Fingerprint.parse("sha256:" + SHA256_ABC);
        final KappaSha256Fingerprint digested = KappaSha256Fingerprint.digestUtf8("abc");
        final byte[] bytes = digested.bytes();

        bytes[0] = 0;

        assertEquals(expected, prefixed);
        assertEquals(expected, digested);
        assertEquals("sha256:" + SHA256_ABC, digested.toString());
        assertEquals(SHA256_ABC, digested.toHex());
        assertArrayEquals(expected.bytes(), digested.bytes());
        assertThrows(IllegalArgumentException.class, () -> KappaSha256Fingerprint.parse("ABC"));
        assertThrows(IllegalArgumentException.class, () ->
                KappaSha256Fingerprint.parse(SHA256_ABC.toUpperCase(Locale.ROOT)));
        assertThrows(IllegalArgumentException.class, () -> KappaSha256Fingerprint.fromBytes(new byte[31]));
    }

    @Test
    void storageRootDerivesDomainPathsWithoutDirectoryScanningOrEscape() {
        final KappaStorageRoot root = new KappaStorageRoot(temporaryDirectory.resolve("store"));
        final DocumentStoreDomainId domainId = new DocumentStoreDomainId("kds-finance");
        final Path domainRoot = root.defaultDomainRoot(domainId);

        assertTrue(domainRoot.startsWith(root.root()));
        assertTrue(domainRoot.endsWith(Path.of("kds-finance")));
        assertEquals(root.root().resolve("kappa-store.catalog"), root.storeCatalogFile());
        assertEquals(root.root().resolve("kappa-store.current"), root.storeCurrentFile());
        assertEquals(root.root().resolve(Path.of("segments", "seg-aa")),
                root.resolveOwnedRelative(Path.of("segments", "seg-aa")));
        assertThrows(IllegalArgumentException.class, () -> root.resolveOwnedRelative(Path.of("../outside")));
        assertThrows(IllegalArgumentException.class, () -> root.resolveOwnedRelative(root.root()));
        assertThrows(IllegalArgumentException.class, () -> new KappaStorageRoot(Path.of("/")));
        assertThrows(IllegalArgumentException.class, () -> new KappaStorageRoot(Path.of("relative-store")));
    }

    @Test
    void payloadReferencePreservesSegmentAndSpillInvariants() {
        final DocumentStoreDomainId domainId = new DocumentStoreDomainId("kds-finance");
        final KappaSegmentId segmentId = new KappaSegmentId("seg-001");
        final KappaSha256Fingerprint content = KappaSha256Fingerprint.digestUtf8("content");
        final KappaSha256Fingerprint stored = KappaSha256Fingerprint.digestUtf8("stored-content");
        final KappaPayloadReference reference = new KappaPayloadReference(
                domainId,
                segmentId,
                KappaPayloadContainerKind.SEGMENT,
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.GZIP,
                16L,
                32L,
                64L,
                content,
                stored);

        assertEquals(16L, reference.offset());
        assertEquals(KappaCompressionKind.GZIP, reference.compressionKind());
        assertThrows(IllegalArgumentException.class, () -> new KappaPayloadReference(
                domainId,
                segmentId,
                KappaPayloadContainerKind.LARGE_OBJECT_SPILL,
                KappaVersionStorageKind.LARGE_OBJECT_SPILL,
                KappaCompressionKind.NONE,
                1L,
                32L,
                64L,
                content,
                stored));
        assertThrows(IllegalArgumentException.class, () -> new KappaPayloadReference(
                domainId,
                segmentId,
                KappaPayloadContainerKind.SEGMENT,
                KappaVersionStorageKind.LARGE_OBJECT_SPILL,
                KappaCompressionKind.NONE,
                0L,
                32L,
                64L,
                content,
                stored));
        assertThrows(IllegalArgumentException.class, () -> new KappaPayloadReference(
                domainId,
                segmentId,
                KappaPayloadContainerKind.SEGMENT,
                KappaVersionStorageKind.FULL_PAYLOAD,
                KappaCompressionKind.NONE,
                Long.MAX_VALUE,
                1L,
                64L,
                content,
                stored));
    }

    @Test
    void dedupeScopeSeparatesConfidentialityIntegrityAndPolicyEquivalence() {
        final KappaSecurityScope first = scope(
                "kds-finance",
                "confidential",
                20,
                "trusted",
                30,
                KappaSha256Fingerprint.digestUtf8("policy-a"));
        final KappaSecurityScope sameWithUnsortedCompartments = new KappaSecurityScope(
                new DocumentStoreDomainId("kds-finance"),
                "confidential",
                20,
                "trusted",
                30,
                List.of("legal", "finance"),
                "conflict-alpha",
                "realm-a",
                "full-history",
                "standard-provenance",
                "erase-a",
                KappaSha256Fingerprint.digestUtf8("policy-a"));
        final KappaSecurityScope differentIntegrity = scope(
                "kds-finance",
                "confidential",
                20,
                "untrusted",
                5,
                KappaSha256Fingerprint.digestUtf8("policy-a"));
        final KappaSecurityScope differentPolicy = scope(
                "kds-finance",
                "confidential",
                20,
                "trusted",
                30,
                KappaSha256Fingerprint.digestUtf8("policy-b"));
        final KappaDedupeKey firstKey = new KappaDedupeKey(KappaSha256Fingerprint.digestUtf8("payload"), 7L, first);
        final KappaDedupeKey sameKey =
                new KappaDedupeKey(KappaSha256Fingerprint.digestUtf8("payload"), 7L, sameWithUnsortedCompartments);

        assertEquals(first, sameWithUnsortedCompartments);
        assertEquals(List.of("finance", "legal"), first.compartments());
        assertEquals(firstKey, sameKey);
        assertNotEquals(first, differentIntegrity);
        assertNotEquals(first, differentPolicy);
        assertNotEquals(first, scope(
                "kds-other",
                "confidential",
                20,
                "trusted",
                30,
                KappaSha256Fingerprint.digestUtf8("policy-a")));
        assertThrows(IllegalArgumentException.class, () -> scope(
                "kds-finance",
                "confidential",
                -1,
                "trusted",
                30,
                KappaSha256Fingerprint.digestUtf8("policy-a")));
        assertThrows(IllegalArgumentException.class, () -> new KappaSecurityScope(
                new DocumentStoreDomainId("kds-finance"),
                "confidential",
                20,
                "trusted",
                30,
                List.of("finance", "finance"),
                "conflict-alpha",
                "realm-a",
                "full-history",
                "standard-provenance",
                "erase-a",
                KappaSha256Fingerprint.digestUtf8("policy-a")));
    }

    private static KappaSecurityScope scope(
            final String domainId,
            final String classificationLevel,
            final int classificationRank,
            final String integrityLevel,
            final int integrityRank,
            final KappaSha256Fingerprint policyFingerprint) {
        return new KappaSecurityScope(
                new DocumentStoreDomainId(domainId),
                classificationLevel,
                classificationRank,
                integrityLevel,
                integrityRank,
                List.of("finance", "legal"),
                "conflict-alpha",
                "realm-a",
                "full-history",
                "standard-provenance",
                "erase-a",
                policyFingerprint);
    }
}
