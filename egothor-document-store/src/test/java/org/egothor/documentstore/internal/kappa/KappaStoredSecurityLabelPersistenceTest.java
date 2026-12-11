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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for K11b stored-object security-label persistence.
 */
final class KappaStoredSecurityLabelPersistenceTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-labels");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT = KappaSha256Fingerprint.digestUtf8("k11b-policy");
    private static final StoredItemId ITEM = new StoredItemId("itm-labeled");
    private static final StoredItemVersionId VERSION_ONE = new StoredItemVersionId("ivn-labeled-v1");
    private static final StoredItemVersionId VERSION_TWO = new StoredItemVersionId("ivn-labeled-v2");
    private static final StoredFileEntryId FILE = new StoredFileEntryId("fle-main");
    private static final StoredFileVersionId FILE_VERSION_ONE = new StoredFileVersionId("fvn-main-v1");
    private static final StoredFileVersionId FILE_VERSION_TWO = new StoredFileVersionId("fvn-main-v2");
    private static final DocumentSourceKeyHashStrategy FORCED_HASH = (domainId, sourceKey) ->
            new DocumentSourceKeyHash(forcedHashBytes());
    private static final int STORED_LABEL_RECORD_START = KappaScalableCatalogFormat.PAGE_HEADER_LENGTH
            + KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH;
    private static final int PAGE_TOTAL_LENGTH_OFFSET = 12;
    private static final int RECORD_LENGTH_RELATIVE_OFFSET = 0;
    private static final int NEXT_RECORD_OFFSET_PLUS_ONE_RELATIVE_OFFSET = 4;
    private static final int RECORD_VERSION_RELATIVE_OFFSET = 8;
    private static final int RECORD_FLAGS_RELATIVE_OFFSET = 10;
    private static final int RECORD_SCOPE_RELATIVE_OFFSET = 12;
    private static final int RECORD_CLASSIFICATION_RELATIVE_OFFSET = 14;
    private static final int RECORD_INTEGRITY_RELATIVE_OFFSET = 16;
    private static final int RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET = 18;
    private static final int RECORD_ITEM_VERSION_ID_LENGTH_RELATIVE_OFFSET = 20;
    private static final int RECORD_FILE_VERSION_ID_LENGTH_RELATIVE_OFFSET = 24;
    private static final int RECORD_CONFLICT_DOMAIN_LENGTH_RELATIVE_OFFSET = 28;
    private static final int RECORD_KEY_REALM_LENGTH_RELATIVE_OFFSET = 30;
    private static final int RECORD_SECURITY_PROFILE_LENGTH_RELATIVE_OFFSET = 34;
    private static final int RECORD_COMPARTMENT_COUNT_RELATIVE_OFFSET = 40;
    private static final int RECORD_HANDLING_CAVEAT_COUNT_RELATIVE_OFFSET = 42;
    private static final int RECORD_POLICY_FINGERPRINT_RELATIVE_OFFSET = 52;

    @TempDir
    private Path temporaryDirectory;

    @Test
    void regulatedStorePersistsItemVersionAndFileLabelsAcrossReopen() throws IOException {
        final KappaStorageRoot root = root();
        final SecurityDomainLabel itemLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "item");
        final SecurityDomainLabel versionLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "version");
        final SecurityDomainLabel fileLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "file");

        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_ONE, file(FILE, FILE_VERSION_ONE, "payload")),
                KappaStoreSecurityLabelContext.regulated(itemLabel, versionLabel, List.of(fileLabel)));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(itemLabel, KappaDomainStore.readStoredItemSecurityLabel(root, reopened, ITEM));
        assertEquals(versionLabel, KappaDomainStore.readStoredItemVersionSecurityLabel(
                root,
                reopened,
                ITEM,
                VERSION_ONE));
        assertEquals(fileLabel, KappaDomainStore.readStoredFileVersionSecurityLabel(
                root,
                reopened,
                ITEM,
                VERSION_ONE,
                FILE));
    }

    @Test
    void sourceKeyStorePersistsLabelsAndKeepsSourceKeyResolutionAfterReopen() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey("https://example.invalid/labeled");
        final SecurityDomainLabel itemLabel = label(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, "source-item");
        final SecurityDomainLabel versionLabel = label(ClassificationLevel.SECRET, IntegrityLevel.STANDARD,
                "source-version");
        final SecurityDomainLabel fileLabel = label(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, "source-file");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                VERSION_ONE,
                List.of(file(FILE, FILE_VERSION_ONE, "source-payload")),
                FORCED_HASH,
                KappaStoreSecurityLabelContext.regulated(itemLabel, versionLabel, List.of(fileLabel)));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);
        final DocumentSourceKeyResolution resolution = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FORCED_HASH);

        assertEquals(itemLabel, KappaDomainStore.readStoredItemSecurityLabel(root, reopened, resolution.itemId()));
        assertEquals(versionLabel, KappaDomainStore.readStoredItemVersionSecurityLabelBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                VERSION_ONE,
                FORCED_HASH));
        assertEquals(fileLabel, KappaDomainStore.readStoredFileVersionSecurityLabelBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                VERSION_ONE,
                FILE,
                FORCED_HASH));
        assertArrayEquals(bytes("source-payload"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FILE,
                FORCED_HASH).payload());
    }

    @Test
    void historicalVersionsRetainTheirOwnLabelEvidence() throws IOException {
        final KappaStorageRoot root = root();
        final SecurityDomainLabel itemLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "item");
        final SecurityDomainLabel firstVersionLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH,
                "version-one");
        final SecurityDomainLabel secondVersionLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH,
                "version-two");
        final SecurityDomainLabel firstFileLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH,
                "file-one");
        final SecurityDomainLabel secondFileLabel = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH,
                "file-two");

        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_ONE, file(FILE, FILE_VERSION_ONE, "old")),
                KappaStoreSecurityLabelContext.regulated(itemLabel, firstVersionLabel, List.of(firstFileLabel)));
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_TWO, file(FILE, FILE_VERSION_TWO, "new")),
                KappaStoreSecurityLabelContext.regulated(itemLabel, secondVersionLabel, List.of(secondFileLabel)));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(List.of(VERSION_TWO, VERSION_ONE), KappaDomainStore.listItemVersions(root, reopened, ITEM));
        assertEquals(firstVersionLabel, KappaDomainStore.readStoredItemVersionSecurityLabel(
                root,
                reopened,
                ITEM,
                VERSION_ONE));
        assertEquals(secondVersionLabel, KappaDomainStore.readStoredItemVersionSecurityLabel(
                root,
                reopened,
                ITEM,
                VERSION_TWO));
        assertEquals(firstFileLabel, KappaDomainStore.readStoredFileVersionSecurityLabel(
                root,
                reopened,
                ITEM,
                VERSION_ONE,
                FILE));
        assertEquals(secondFileLabel, KappaDomainStore.readStoredFileVersionSecurityLabel(
                root,
                reopened,
                ITEM,
                VERSION_TWO,
                FILE));
        assertArrayEquals(bytes("old"), KappaDomainStore.readHistoricalFilePayload(
                root,
                reopened,
                ITEM,
                VERSION_ONE,
                FILE).payload());
    }

    @Test
    void regulatedStoresRejectMissingOrMalformedRequiredLabelsBeforePublication() {
        final KappaStorageRoot root = root();
        final SecurityDomainLabel label = label(ClassificationLevel.SECRET, IntegrityLevel.HIGH, "required");
        final KappaStoreItemRequest request = request(ITEM, VERSION_ONE, file(FILE, FILE_VERSION_ONE, "payload"));

        assertThrows(NullPointerException.class, () -> KappaStoreSecurityLabelContext.regulated(
                null,
                label,
                List.of(label)));
        assertThrows(NullPointerException.class, () -> KappaStoreSecurityLabelContext.regulated(
                label,
                null,
                List.of(label)));
        assertThrows(IllegalArgumentException.class, () -> KappaStoreSecurityLabelContext.regulated(
                label,
                label,
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request,
                KappaStoreSecurityLabelContext.regulated(label, label, List.of(label, label))));
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainLabel(
                DOMAIN_ID,
                "domain-a",
                ClassificationLevel.SECRET,
                new CompartmentSet(List.of("finance")),
                IntegrityLevel.HIGH,
                new ConflictDomain("client-a"),
                new KeyRealmReference("realm-a", "erase-a"),
                new CompartmentSet(List.of()),
                "security-regulated",
                "retention-full",
                "authority-regulated",
                1L,
                KappaSha256Fingerprint.fromBytes(new byte[1])));
    }

    @Test
    void replacementCannotMutateEstablishedItemLabel() throws IOException {
        final KappaStorageRoot root = root();
        final SecurityDomainLabel first = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "first");
        final SecurityDomainLabel second = label(ClassificationLevel.SECRET, IntegrityLevel.HIGH, "second");

        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_ONE, file(FILE, FILE_VERSION_ONE, "old")),
                KappaStoreSecurityLabelContext.regulated(first, first, List.of(first)));

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_TWO, file(FILE, FILE_VERSION_TWO, "new")),
                KappaStoreSecurityLabelContext.regulated(second, second, List.of(second))));
    }

    @Test
    void callerMetadataDoesNotBecomeSecurityTruth() throws IOException {
        final MetadataEntry metadata = new MetadataEntry(
                MetadataScope.ITEM_VERSION,
                ProvenanceEvidenceKind.USER_METADATA,
                DisclosureClassification.SAFE_DISPLAY,
                "classification",
                "top-secret");
        final KappaStorageRoot root = root();
        final SecurityDomainLabel itemLabel = label(ClassificationLevel.PUBLIC, IntegrityLevel.STANDARD, "metadata");

        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_ONE, file(FILE, FILE_VERSION_ONE, "payload")),
                KappaStoreSecurityLabelContext.regulated(itemLabel, itemLabel, List.of(itemLabel)));

        assertFalse(metadata.isSecurityLabelTruth());
        assertEquals(ClassificationLevel.PUBLIC, KappaDomainStore.readStoredItemSecurityLabel(
                root,
                KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID),
                ITEM).classificationLevel());
    }

    @Test
    void ordinaryStoreDoesNotRequireStoredLabels() throws IOException {
        final KappaStorageRoot root = root();

        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_ONE, file(FILE, FILE_VERSION_ONE, "ordinary")));
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertArrayEquals(bytes("ordinary"), KappaDomainStore.readCurrentFilePayload(root, reopened, ITEM, FILE)
                .payload());
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.readStoredItemSecurityLabel(
                root,
                reopened,
                ITEM));
    }

    @Test
    void malformedStoredLabelRecordVersionFlagsScopeAndLevelsFailClosed() {
        assertMalformedStoredLabelPageFails(RECORD_VERSION_RELATIVE_OFFSET, 2);
        assertMalformedStoredLabelPageFails(RECORD_FLAGS_RELATIVE_OFFSET, 1);
        assertMalformedStoredLabelPageFails(RECORD_SCOPE_RELATIVE_OFFSET, 99);
        assertMalformedStoredLabelPageFails(RECORD_CLASSIFICATION_RELATIVE_OFFSET, 99);
        assertMalformedStoredLabelPageFails(RECORD_INTEGRITY_RELATIVE_OFFSET, 99);
        assertMalformedStoredLabelPageFails(
                RECORD_COMPARTMENT_COUNT_RELATIVE_OFFSET,
                KappaScalableCatalogFormat.STORED_LABEL_MAX_REFERENCE_SET_VALUES + 1);
    }

    @Test
    void malformedStoredLabelIdentifierLengthsAndTruncationFailClosed() {
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putShort(pageBytes, RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET, 0);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> truncatedAt(
                pageBytes,
                variableFieldOffset(pageBytes, RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET) + 1));
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putShort(pageBytes, RECORD_ITEM_VERSION_ID_LENGTH_RELATIVE_OFFSET, 0);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> truncatedAt(
                pageBytes,
                variableFieldOffset(pageBytes, RECORD_ITEM_VERSION_ID_LENGTH_RELATIVE_OFFSET) + 1));
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putShort(pageBytes, RECORD_FILE_VERSION_ID_LENGTH_RELATIVE_OFFSET, 0);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> truncatedAt(
                pageBytes,
                variableFieldOffset(pageBytes, RECORD_FILE_VERSION_ID_LENGTH_RELATIVE_OFFSET) + 1));
    }

    @Test
    void malformedStoredLabelReferenceLengthsAndTruncationFailClosed() {
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putShort(pageBytes, RECORD_CONFLICT_DOMAIN_LENGTH_RELATIVE_OFFSET, 0);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> truncatedAt(
                pageBytes,
                variableFieldOffset(pageBytes, RECORD_CONFLICT_DOMAIN_LENGTH_RELATIVE_OFFSET) + 1));
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putShort(pageBytes, RECORD_KEY_REALM_LENGTH_RELATIVE_OFFSET,
                    KappaValidation.MAX_REFERENCE_LENGTH + 1);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> truncatedAt(
                pageBytes,
                variableFieldOffset(pageBytes, RECORD_KEY_REALM_LENGTH_RELATIVE_OFFSET) + 1));
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putShort(pageBytes, RECORD_SECURITY_PROFILE_LENGTH_RELATIVE_OFFSET, 0);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> truncatedAt(
                pageBytes,
                variableFieldOffset(pageBytes, RECORD_SECURITY_PROFILE_LENGTH_RELATIVE_OFFSET) + 1));
    }

    @Test
    void malformedStoredLabelReferenceSetLengthsAndCountsFailClosed() {
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putAbsoluteShort(pageBytes, firstCompartmentLengthOffset(pageBytes), 0);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putAbsoluteShort(pageBytes, firstCompartmentLengthOffset(pageBytes), KappaValidation.MAX_REFERENCE_LENGTH);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putShort(pageBytes, RECORD_HANDLING_CAVEAT_COUNT_RELATIVE_OFFSET,
                    KappaScalableCatalogFormat.STORED_LABEL_MAX_REFERENCE_SET_VALUES + 1);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putAbsoluteShort(pageBytes, firstHandlingCaveatLengthOffset(pageBytes), 0);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putAbsoluteShort(pageBytes, firstHandlingCaveatLengthOffset(pageBytes), KappaValidation.MAX_REFERENCE_LENGTH);
            return pageBytes;
        });
    }

    @Test
    void malformedStoredLabelRecordLengthSlotAndChainFailClosed() {
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putInt(pageBytes, RECORD_LENGTH_RELATIVE_OFFSET,
                    KappaScalableCatalogFormat.STORED_LABEL_RECORD_HEADER_LENGTH - 1);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putInt(pageBytes, RECORD_LENGTH_RELATIVE_OFFSET, recordAreaLength(pageBytes) + 1);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putInt(pageBytes, RECORD_LENGTH_RELATIVE_OFFSET, recordLength(pageBytes) - 1);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putSlotOffsetPlusOne(pageBytes, recordAreaLength(pageBytes) + 1L);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putSlotOffsetPlusOne(pageBytes, 2L);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putSlotOffsetPlusOne(pageBytes, 0L);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putInt(pageBytes, NEXT_RECORD_OFFSET_PLUS_ONE_RELATIVE_OFFSET, recordAreaLength(pageBytes) + 1);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putInt(pageBytes, NEXT_RECORD_OFFSET_PLUS_ONE_RELATIVE_OFFSET, 2);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(pageBytes -> {
            putInt(pageBytes, NEXT_RECORD_OFFSET_PLUS_ONE_RELATIVE_OFFSET, 1);
            return pageBytes;
        });
        assertMalformedStoredLabelPageFails(KappaStoredSecurityLabelPersistenceTest::duplicateBindingPage);
    }

    @Test
    void malformedStoredLabelFixedPolicyFingerprintTruncationFailsClosed() {
        assertMalformedStoredLabelPageFails(pageBytes -> truncatedAt(
                pageBytes,
                STORED_LABEL_RECORD_START + RECORD_POLICY_FINGERPRINT_RELATIVE_OFFSET + 1));
    }

    @Test
    void persistedStoredLabelPageCorruptionFailsClosedAfterReopen() throws IOException {
        final KappaStorageRoot root = root();
        final SecurityDomainLabel label = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "persisted");
        KappaDomainStore.storeCurrentItem(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                request(ITEM, VERSION_ONE, file(FILE, FILE_VERSION_ONE, "payload")),
                KappaStoreSecurityLabelContext.regulated(label, label, List.of(label)));
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(1L);
        final Path storedLabelPage = KappaDomainCatalogLayout.forDefaultRoot(root, DOMAIN_ID).catalogPageFile(
                KappaCatalogPageDescriptor.fileName(
                        generationId,
                        KappaCatalogPageKind.STORED_LABELS,
                        KappaScalableCatalogFormat.bucketForItem(ITEM),
                        KappaScalableCatalogFormat.slotForItem(ITEM)));
        final byte[] pageBytes = Files.readAllBytes(storedLabelPage);
        putShort(pageBytes, RECORD_VERSION_RELATIVE_OFFSET, 2);
        Files.write(storedLabelPage, pageBytes);
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.readStoredItemSecurityLabel(
                root,
                reopened,
                ITEM));
    }

    private void assertMalformedStoredLabelPageFails(final int relativeOffset, final int value) {
        final StoredLabelPageFixture fixture = storedLabelPageFixture();
        putShort(fixture.pageBytes(), relativeOffset, value);
        refreshPageFingerprint(fixture.pageBytes());
        final KappaCatalogPageDescriptor descriptor = storedLabelPageDescriptor(fixture.pageBytes());

        assertThrows(IllegalArgumentException.class, () -> KappaScalableCatalogFormat.decodeStoredSecurityLabelPage(
                fixture.pageBytes(),
                DOMAIN_ID,
                descriptor));
    }

    private void assertMalformedStoredLabelPageFails(final StoredLabelPageMutation mutation) {
        final byte[] pageBytes = mutation.mutate(fileVersionStoredLabelPageFixture().pageBytes());
        refreshPageFingerprint(pageBytes);
        final KappaCatalogPageDescriptor descriptor = storedLabelPageDescriptor(pageBytes);

        assertThrows(IllegalArgumentException.class, () -> KappaScalableCatalogFormat.decodeStoredSecurityLabelPage(
                pageBytes,
                DOMAIN_ID,
                descriptor));
    }

    private StoredLabelPageFixture storedLabelPageFixture() {
        final SecurityDomainLabel label = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "page");
        final KappaStoredSecurityLabelEntry entry = new KappaStoredSecurityLabelEntry(
                DOMAIN_ID,
                KappaStoredSecurityLabelScope.ITEM,
                ITEM,
                null,
                null,
                null,
                label);
        final byte[] pageBytes = KappaScalableCatalogFormat.encodeStoredSecurityLabelPage(
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                KappaScalableCatalogFormat.bucketForItem(ITEM),
                KappaScalableCatalogFormat.slotForItem(ITEM),
                List.of(entry),
                null);
        return new StoredLabelPageFixture(pageBytes);
    }

    private StoredLabelPageFixture fileVersionStoredLabelPageFixture() {
        final SecurityDomainLabel label = label(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.HIGH, "file-page");
        final KappaStoredSecurityLabelEntry entry = new KappaStoredSecurityLabelEntry(
                DOMAIN_ID,
                KappaStoredSecurityLabelScope.FILE_VERSION,
                ITEM,
                VERSION_ONE,
                FILE,
                FILE_VERSION_ONE,
                label);
        final byte[] pageBytes = KappaScalableCatalogFormat.encodeStoredSecurityLabelPage(
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                KappaScalableCatalogFormat.bucketForItem(ITEM),
                KappaScalableCatalogFormat.slotForItem(ITEM),
                List.of(entry),
                null);
        return new StoredLabelPageFixture(pageBytes);
    }

    private static byte[] duplicateBindingPage(final byte[] ignored) {
        final SecurityDomainLabel label = new SecurityDomainLabel(
                DOMAIN_ID,
                "domain-duplicate",
                ClassificationLevel.CONFIDENTIAL,
                new CompartmentSet(List.of("finance")),
                IntegrityLevel.HIGH,
                new ConflictDomain("client-duplicate"),
                new KeyRealmReference("realm-duplicate", "erase-duplicate"),
                new CompartmentSet(List.of("need-to-know")),
                "security-regulated",
                "retention-full",
                "authority-regulated",
                7L,
                KappaSha256Fingerprint.digestUtf8("label-policy-duplicate"));
        final KappaStoredSecurityLabelEntry entry = new KappaStoredSecurityLabelEntry(
                DOMAIN_ID,
                KappaStoredSecurityLabelScope.ITEM,
                ITEM,
                null,
                null,
                null,
                label);
        return KappaScalableCatalogFormat.encodeStoredSecurityLabelPage(
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                KappaScalableCatalogFormat.bucketForItem(ITEM),
                KappaScalableCatalogFormat.slotForItem(ITEM),
                List.of(entry, entry),
                null);
    }

    private static KappaCatalogPageDescriptor storedLabelPageDescriptor(final byte[] pageBytes) {
        return new KappaCatalogPageDescriptor(
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                new KappaCatalogGenerationId(1L),
                KappaCatalogPageKind.STORED_LABELS,
                KappaScalableCatalogFormat.bucketForItem(ITEM),
                KappaScalableCatalogFormat.slotForItem(ITEM),
                KappaScalableCatalogFormat.STORED_LABEL_SLOT_COUNT,
                KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH,
                pageBytes.length,
                KappaCatalogPageDescriptor.fileName(
                        new KappaCatalogGenerationId(1L),
                        KappaCatalogPageKind.STORED_LABELS,
                        KappaScalableCatalogFormat.bucketForItem(ITEM),
                        KappaScalableCatalogFormat.slotForItem(ITEM)),
                KappaScalableCatalogFormat.fingerprint(pageBytes, KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET));
    }

    private static void refreshPageFingerprint(final byte[] pageBytes) {
        final byte[] zero = new byte[KappaSha256Fingerprint.BYTE_LENGTH];
        System.arraycopy(
                zero,
                0,
                pageBytes,
                KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET,
                zero.length);
        final byte[] fingerprint = KappaScalableCatalogFormat.fingerprint(
                pageBytes,
                KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET).bytes();
        System.arraycopy(
                fingerprint,
                0,
                pageBytes,
                KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET,
                fingerprint.length);
    }

    private static void putShort(final byte[] pageBytes, final int relativeOffset, final int value) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putShort(STORED_LABEL_RECORD_START + relativeOffset, (short) value);
    }

    private static void putAbsoluteShort(final byte[] pageBytes, final int absoluteOffset, final int value) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putShort(absoluteOffset, (short) value);
    }

    private static void putInt(final byte[] pageBytes, final int relativeOffset, final int value) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(STORED_LABEL_RECORD_START + relativeOffset, value);
    }

    private static void putSlotOffsetPlusOne(final byte[] pageBytes, final long value) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putLong(KappaScalableCatalogFormat.PAGE_HEADER_LENGTH, value);
    }

    private static int recordLength(final byte[] pageBytes) {
        return ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .getInt(STORED_LABEL_RECORD_START + RECORD_LENGTH_RELATIVE_OFFSET);
    }

    private static int recordAreaLength(final byte[] pageBytes) {
        return pageBytes.length - STORED_LABEL_RECORD_START;
    }

    private static byte[] truncatedAt(final byte[] pageBytes, final int absoluteOffset) {
        final byte[] truncated = Arrays.copyOf(pageBytes, absoluteOffset);
        ByteBuffer.wrap(truncated)
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(PAGE_TOTAL_LENGTH_OFFSET, truncated.length);
        return truncated;
    }

    private static int variableFieldOffset(final byte[] pageBytes, final int targetLengthRelativeOffset) {
        int offset = STORED_LABEL_RECORD_START + KappaScalableCatalogFormat.STORED_LABEL_RECORD_HEADER_LENGTH;
        for (int relativeOffset = RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET;
                relativeOffset < targetLengthRelativeOffset;
                relativeOffset += Short.BYTES) {
            offset = Math.addExact(offset, unsignedShort(pageBytes, relativeOffset));
        }
        return offset;
    }

    private static int firstCompartmentLengthOffset(final byte[] pageBytes) {
        int offset = STORED_LABEL_RECORD_START + KappaScalableCatalogFormat.STORED_LABEL_RECORD_HEADER_LENGTH;
        for (int relativeOffset = RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET;
                relativeOffset < RECORD_COMPARTMENT_COUNT_RELATIVE_OFFSET;
                relativeOffset += Short.BYTES) {
            offset = Math.addExact(offset, unsignedShort(pageBytes, relativeOffset));
        }
        return offset;
    }

    private static int firstHandlingCaveatLengthOffset(final byte[] pageBytes) {
        int offset = firstCompartmentLengthOffset(pageBytes);
        final int compartmentCount = unsignedShort(pageBytes, RECORD_COMPARTMENT_COUNT_RELATIVE_OFFSET);
        for (int index = 0; index < compartmentCount; index++) {
            final int length = Short.toUnsignedInt(ByteBuffer.wrap(pageBytes)
                    .order(ByteOrder.BIG_ENDIAN)
                    .getShort(offset));
            offset = Math.addExact(offset, Math.addExact(Short.BYTES, length));
        }
        return offset;
    }

    private static int unsignedShort(final byte[] pageBytes, final int relativeOffset) {
        return Short.toUnsignedInt(ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .getShort(STORED_LABEL_RECORD_START + relativeOffset));
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("kappa-root"));
    }

    private static KappaStoreItemRequest request(
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final KappaStoreFileInput file) {
        return new KappaStoreItemRequest(itemId, itemVersionId, List.of(file));
    }

    private static KappaStoreFileInput file(
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId,
            final String payload) {
        return new KappaStoreFileInput(fileEntryId, fileVersionId, bytes(payload));
    }

    private static SecurityDomainLabel label(
            final ClassificationLevel classificationLevel,
            final IntegrityLevel integrityLevel,
            final String suffix) {
        return new SecurityDomainLabel(
                DOMAIN_ID,
                "domain-" + suffix,
                classificationLevel,
                new CompartmentSet(List.of("finance", "records-" + suffix)),
                integrityLevel,
                new ConflictDomain("client-" + suffix),
                new KeyRealmReference("realm-" + suffix, "erase-" + suffix),
                new CompartmentSet(List.of("need-to-know")),
                "security-regulated",
                "retention-full",
                "authority-regulated",
                7L,
                KappaSha256Fingerprint.digestUtf8("label-policy-" + suffix));
    }

    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] forcedHashBytes() {
        final byte[] bytes = new byte[DocumentSourceKeyHash.BYTE_LENGTH];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) 0xaa;
        }
        return bytes;
    }

    private record StoredLabelPageFixture(byte[] pageBytes) {
    }

    @FunctionalInterface
    private interface StoredLabelPageMutation {

        byte[] mutate(byte[] pageBytes);
    }
}
