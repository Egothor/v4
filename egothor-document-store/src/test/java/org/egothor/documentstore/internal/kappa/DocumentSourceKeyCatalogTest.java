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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for Kappa source-key canonicalization and collision-safe persistent mapping.
 */
final class DocumentSourceKeyCatalogTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-source");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT =
            KappaSha256Fingerprint.digestUtf8("k11a-policy");
    private static final StoredFileEntryId FILE = new StoredFileEntryId("fle-main");
    private static final DocumentSourceKeyHashStrategy FORCED_HASH = new FixedHashStrategy();
    private static final int PAGE_TOTAL_LENGTH_OFFSET = Integer.BYTES + Short.BYTES + Short.BYTES + Integer.BYTES;
    private static final int SOURCE_KEY_RECORD_START = KappaScalableCatalogFormat.PAGE_HEADER_LENGTH
            + KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH;
    private static final int RECORD_LENGTH_RELATIVE_OFFSET = 0;
    private static final int NEXT_RECORD_RELATIVE_OFFSET = Integer.BYTES;
    private static final int RECORD_VERSION_RELATIVE_OFFSET = Integer.BYTES + Integer.BYTES;
    private static final int RECORD_FLAGS_RELATIVE_OFFSET = RECORD_VERSION_RELATIVE_OFFSET + Short.BYTES;
    private static final int RECORD_KIND_RELATIVE_OFFSET = RECORD_FLAGS_RELATIVE_OFFSET
            + Short.BYTES
            + DocumentSourceKeyHash.BYTE_LENGTH;
    private static final int RECORD_CANONICALIZATION_RELATIVE_OFFSET = RECORD_KIND_RELATIVE_OFFSET + Short.BYTES;
    private static final int RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET =
            RECORD_CANONICALIZATION_RELATIVE_OFFSET + Short.BYTES;
    private static final int RECORD_CANONICAL_LENGTH_RELATIVE_OFFSET =
            RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET + Short.BYTES;

    @TempDir
    private Path temporaryDirectory;

    @Test
    void urlLikeSourceKeyIsAcceptedWhileStoredItemIdStillRejectsRawUrl() {
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey("https://example.invalid/docs/page.html");

        assertEquals(DocumentSourceKeyKind.CALLER_KEY, sourceKey.kind());
        assertEquals(
                DocumentSourceKeyCanonicalizationVersion.EXACT_UTF8_V1,
                sourceKey.canonicalizationVersion());
        assertThrows(IllegalArgumentException.class, () -> new StoredItemId("https://example.invalid/docs/page.html"));
    }

    @Test
    void urlLikeSourceKeyLongerThanFormerBoundIsAccepted() {
        final String sourceKeyText = asciiSourceKey("https://example.invalid/long?", 300);

        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey(sourceKeyText);

        assertEquals(300, sourceKey.canonicalByteLength());
        assertTrue(sourceKeyText.length() > 256);
        assertThrows(IllegalArgumentException.class, () -> new StoredItemId(sourceKeyText));
    }

    @Test
    void shortSourceKeyPageUsesEightByteSlotAndVariableRecord() {
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(1L);
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey("https://example.invalid/short");
        final DocumentSourceKeyHash sourceKeyHash = FORCED_HASH.hash(DOMAIN_ID, sourceKey);
        final KappaSourceKeyCatalogEntry entry = new KappaSourceKeyCatalogEntry(
                DOMAIN_ID,
                sourceKeyHash,
                sourceKey,
                new StoredItemId("itm-short-source"));

        final byte[] pageBytes = KappaScalableCatalogFormat.encodeSourceKeyPage(
                DOMAIN_ID,
                generationId,
                sourceKeyHash.bucket(),
                sourceKeyHash.slot(),
                List.of(entry),
                null);
        final KappaCatalogPageDescriptor descriptor = sourceKeyPageDescriptor(
                generationId,
                sourceKeyHash,
                pageBytes);
        final List<KappaSourceKeyCatalogEntry> decoded = KappaScalableCatalogFormat.decodeSourceKeyPage(
                pageBytes,
                DOMAIN_ID,
                descriptor);

        assertEquals(8, KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH);
        assertEquals(
                KappaScalableCatalogFormat.PAGE_HEADER_LENGTH
                        + KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH
                        + KappaScalableCatalogFormat.SOURCE_KEY_RECORD_HEADER_LENGTH
                        + utf8Length(entry.itemId().value())
                        + sourceKey.canonicalByteLength(),
                pageBytes.length);
        assertEquals(entry.itemId(), decoded.getFirst().itemId());
        assertTrue(decoded.getFirst().sourceKey().canonicalBytesEqual(sourceKey));
    }

    @Test
    void manyShortSourceKeysUseCompactSlotTableAndVariableRecords() {
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(1L);
        final ArrayList<KappaSourceKeyCatalogEntry> entries = new ArrayList<>();
        for (int index = 0; index < 12; index++) {
            final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey(
                    "https://example.invalid/many-short-" + index);
            entries.add(new KappaSourceKeyCatalogEntry(
                    DOMAIN_ID,
                    FORCED_HASH.hash(DOMAIN_ID, sourceKey),
                    sourceKey,
                    new StoredItemId("itm-many-short-" + index)));
        }

        final byte[] pageBytes = KappaScalableCatalogFormat.encodeSourceKeyPage(
                DOMAIN_ID,
                generationId,
                entries.getFirst().sourceKeyHash().bucket(),
                entries.getFirst().sourceKeyHash().slot(),
                entries,
                null);
        final KappaCatalogPageDescriptor descriptor = sourceKeyPageDescriptor(
                generationId,
                entries.getFirst().sourceKeyHash(),
                pageBytes);
        final List<KappaSourceKeyCatalogEntry> decoded = KappaScalableCatalogFormat.decodeSourceKeyPage(
                pageBytes,
                DOMAIN_ID,
                descriptor);
        final int rejectedDirectoryLength = KappaScalableCatalogFormat.PAGE_HEADER_LENGTH
                + (entries.size() * 160);

        assertEquals(expectedSourceKeyPageLength(entries), pageBytes.length);
        assertTrue(pageBytes.length < rejectedDirectoryLength);
        assertEquals(entries.size(), decoded.size());
        assertEquals(entries.getLast().itemId(), decoded.getLast().itemId());
    }

    @Test
    void maximumLengthSourceKeySupportsStorageHistoryListingAndReopen() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey(
                asciiSourceKey("https://example.invalid/maximum-a?", DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES));
        final DocumentSourceKey differentSourceKey = DocumentSourceKey.callerKey(
                asciiSourceKey("https://example.invalid/maximum-b?", DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES));

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                version(1),
                List.of(file(1, "maximum-old")));
        final DocumentSourceKeyResolution firstResolution = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                sourceKey);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                version(2),
                List.of(file(2, "maximum-current")));
        final DocumentSourceKeyResolution secondResolution = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                sourceKey);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                differentSourceKey,
                version(3),
                List.of(file(3, "different-maximum")));

        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES, sourceKey.canonicalByteLength());
        assertEquals(firstResolution.itemId(), secondResolution.itemId());
        assertNotEquals(
                secondResolution.itemId(),
                KappaDomainStore.resolveSourceKey(root, DOMAIN_ID, differentSourceKey).itemId());
        assertEquals(reopened, KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID));
        assertArrayEquals(bytes("maximum-current"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FILE).payload());
        assertArrayEquals(bytes("maximum-old"), KappaDomainStore.readHistoricalFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                version(1),
                FILE).payload());
        assertEquals(List.of(version(2), version(1)), KappaDomainStore.listItemVersionsBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey));
    }

    @Test
    void oversizedSourceKeyFailsClosedWithBoundedDiagnostic() {
        final String sourceKeyText = asciiSourceKey(
                "https://example.invalid/oversized?",
                DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES + 1);

        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentSourceKey.callerKey(sourceKeyText));

        assertTrue(exception.getMessage().contains("8,192 canonical UTF-8 bytes"));
        assertFalse(exception.getMessage().contains("https://example.invalid"));
    }

    @Test
    void multibyteSourceKeyLimitIsMeasuredInCanonicalUtf8Bytes() {
        final String maximumSourceKeyText = multibyteSourceKey(DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES);
        final String oversizedSourceKeyText = maximumSourceKeyText + "x";

        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey(maximumSourceKeyText);
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> DocumentSourceKey.callerKey(oversizedSourceKeyText));

        assertEquals(DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES, utf8Length(maximumSourceKeyText));
        assertTrue(maximumSourceKeyText.length() < DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES);
        assertEquals(DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES, sourceKey.canonicalByteLength());
        assertTrue(exception.getMessage().contains("8,192 canonical UTF-8 bytes"));
    }

    @Test
    void sameSourceKeyResolvesToSameInternalItemId() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey("https://example.invalid/case");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                version(1),
                List.of(file(1, "first")),
                FORCED_HASH);
        final DocumentSourceKeyResolution first = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                version(2),
                List.of(file(2, "second")),
                FORCED_HASH);
        final DocumentSourceKeyResolution second = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FORCED_HASH);

        assertEquals(first.itemId(), second.itemId());
        assertArrayEquals(bytes("second"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FILE,
                FORCED_HASH).payload());
        assertEquals(List.of(version(2), version(1)), KappaDomainStore.listItemVersionsBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FORCED_HASH));
    }

    @Test
    void differentSourceKeysResolveToDifferentInternalItemIds() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey first = DocumentSourceKey.callerKey("https://example.invalid/one");
        final DocumentSourceKey second = DocumentSourceKey.callerKey("https://example.invalid/two");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                first,
                version(1),
                List.of(file(1, "one")));
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                second,
                version(2),
                List.of(file(2, "two")));

        assertNotEquals(
                KappaDomainStore.resolveSourceKey(root, DOMAIN_ID, first).itemId(),
                KappaDomainStore.resolveSourceKey(root, DOMAIN_ID, second).itemId());
    }

    @Test
    void prefixedSourceKeysRemainDistinctSourceIdentities() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey secret = DocumentSourceKey.callerKey("secret:https://example.invalid/page");
        final DocumentSourceKey topSecret = DocumentSourceKey.callerKey("top-secret:https://example.invalid/page");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                secret,
                version(1),
                List.of(file(1, "secret")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                topSecret,
                version(2),
                List.of(file(2, "top-secret")),
                FORCED_HASH);

        assertNotEquals(
                KappaDomainStore.resolveSourceKey(root, DOMAIN_ID, secret, FORCED_HASH).itemId(),
                KappaDomainStore.resolveSourceKey(root, DOMAIN_ID, topSecret, FORCED_HASH).itemId());
    }

    @Test
    void forcedSameHashWithDifferentCanonicalBytesCreatesDistinctCollisionEntries() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey first = DocumentSourceKey.callerKey("https://example.invalid/collide-a");
        final DocumentSourceKey second = DocumentSourceKey.callerKey("https://example.invalid/collide-b");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                first,
                version(1),
                List.of(file(1, "alpha")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                second,
                version(2),
                List.of(file(2, "bravo")),
                FORCED_HASH);

        final DocumentSourceKeyResolution firstResolution = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                first,
                FORCED_HASH);
        final DocumentSourceKeyResolution secondResolution = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                second,
                FORCED_HASH);

        assertEquals(firstResolution.sourceKeyHash(), secondResolution.sourceKeyHash());
        assertNotEquals(firstResolution.itemId(), secondResolution.itemId());
        assertArrayEquals(bytes("alpha"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                first,
                FILE,
                FORCED_HASH).payload());
        assertArrayEquals(bytes("bravo"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                second,
                FILE,
                FORCED_HASH).payload());
    }

    @Test
    void forcedCollisionLookupDoesNotReturnMismatchedSourceKey() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey first = DocumentSourceKey.callerKey("https://example.invalid/first-collision");
        final DocumentSourceKey second = DocumentSourceKey.callerKey("https://example.invalid/second-collision");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                first,
                version(1),
                List.of(file(1, "first-payload")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                second,
                version(2),
                List.of(file(2, "second-payload")),
                FORCED_HASH);

        assertArrayEquals(bytes("second-payload"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                second,
                FILE,
                FORCED_HASH).payload());
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                DocumentSourceKey.callerKey("https://example.invalid/not-present"),
                FORCED_HASH));
    }

    @Test
    void longSourceKeyForcedCollisionLookupIsByteExact() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey first = DocumentSourceKey.callerKey(
                asciiSourceKeyWithSuffix("https://example.invalid/long-collision?", 700, "-a"));
        final DocumentSourceKey second = DocumentSourceKey.callerKey(
                asciiSourceKeyWithSuffix("https://example.invalid/long-collision?", 700, "-b"));
        final DocumentSourceKey missing = DocumentSourceKey.callerKey(
                asciiSourceKeyWithSuffix("https://example.invalid/long-collision?", 700, "-c"));

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                first,
                version(4),
                List.of(file(4, "long-old-a")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                second,
                version(5),
                List.of(file(5, "long-current-b")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                first,
                version(6),
                List.of(file(6, "long-current-a")),
                FORCED_HASH);

        final DocumentSourceKeyResolution firstResolution = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                first,
                FORCED_HASH);
        final DocumentSourceKeyResolution secondResolution = KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                second,
                FORCED_HASH);

        assertEquals(firstResolution.sourceKeyHash(), secondResolution.sourceKeyHash());
        assertNotEquals(firstResolution.itemId(), secondResolution.itemId());
        assertArrayEquals(bytes("long-current-a"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                first,
                FILE,
                FORCED_HASH).payload());
        assertArrayEquals(bytes("long-current-b"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                second,
                FILE,
                FORCED_HASH).payload());
        assertArrayEquals(bytes("long-old-a"), KappaDomainStore.readHistoricalFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                first,
                version(4),
                FILE,
                FORCED_HASH).payload());
        assertEquals(List.of(version(6), version(4)), KappaDomainStore.listItemVersionsBySourceKey(
                root,
                DOMAIN_ID,
                first,
                FORCED_HASH));
        assertThrows(IllegalArgumentException.class, () -> KappaDomainStore.resolveSourceKey(
                root,
                DOMAIN_ID,
                missing,
                FORCED_HASH));
    }

    @Test
    void mixedShortAndLongSourceKeysSurviveReopenWithHistoryInSameCollisionBucket() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey shortSourceKey = DocumentSourceKey.callerKey("https://example.invalid/mixed-short");
        final DocumentSourceKey longSourceKey = DocumentSourceKey.callerKey(
                asciiSourceKey("https://example.invalid/mixed-long?", 700));

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                shortSourceKey,
                version(7),
                List.of(file(7, "short-old")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                longSourceKey,
                version(8),
                List.of(file(8, "long-old")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                shortSourceKey,
                version(9),
                List.of(file(9, "short-current")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                longSourceKey,
                version(10),
                List.of(file(10, "long-current")),
                FORCED_HASH);

        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(reopened, KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID));
        assertArrayEquals(bytes("short-current"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                shortSourceKey,
                FILE,
                FORCED_HASH).payload());
        assertArrayEquals(bytes("short-old"), KappaDomainStore.readHistoricalFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                shortSourceKey,
                version(7),
                FILE,
                FORCED_HASH).payload());
        assertEquals(List.of(version(9), version(7)), KappaDomainStore.listItemVersionsBySourceKey(
                root,
                DOMAIN_ID,
                shortSourceKey,
                FORCED_HASH));
        assertArrayEquals(bytes("long-current"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                longSourceKey,
                FILE,
                FORCED_HASH).payload());
        assertArrayEquals(bytes("long-old"), KappaDomainStore.readHistoricalFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                longSourceKey,
                version(8),
                FILE,
                FORCED_HASH).payload());
        assertEquals(List.of(version(10), version(8)), KappaDomainStore.listItemVersionsBySourceKey(
                root,
                DOMAIN_ID,
                longSourceKey,
                FORCED_HASH));
    }

    @Test
    void malformedSourceKeyRecordCycleFailsClosed() {
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(1L);
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey("https://example.invalid/cycle");
        final KappaSourceKeyCatalogEntry entry = new KappaSourceKeyCatalogEntry(
                DOMAIN_ID,
                FORCED_HASH.hash(DOMAIN_ID, sourceKey),
                sourceKey,
                new StoredItemId("itm-cycle"));
        final byte[] pageBytes = KappaScalableCatalogFormat.encodeSourceKeyPage(
                DOMAIN_ID,
                generationId,
                entry.sourceKeyHash().bucket(),
                entry.sourceKeyHash().slot(),
                List.of(entry),
                null);
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(KappaScalableCatalogFormat.PAGE_HEADER_LENGTH
                        + KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH
                        + Integer.BYTES, 1);
        refreshPageFingerprint(pageBytes);
        final KappaCatalogPageDescriptor descriptor = sourceKeyPageDescriptor(
                generationId,
                entry.sourceKeyHash(),
                pageBytes);

        assertThrows(IllegalArgumentException.class, () -> KappaScalableCatalogFormat.decodeSourceKeyPage(
                pageBytes,
                DOMAIN_ID,
                descriptor));
    }

    @Test
    void malformedSourceKeyRecordVersionFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/bad-record-version",
                "itm-bad-record-version");

        putShort(fixture.pageBytes(), RECORD_VERSION_RELATIVE_OFFSET, 2);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyRecordFlagsFailClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/bad-record-flags",
                "itm-bad-record-flags");

        putShort(fixture.pageBytes(), RECORD_FLAGS_RELATIVE_OFFSET, 1);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyKindFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/bad-kind",
                "itm-bad-kind");

        putShort(fixture.pageBytes(), RECORD_KIND_RELATIVE_OFFSET, 99);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyCanonicalizationVersionFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/bad-canonicalization",
                "itm-bad-canon");

        putShort(fixture.pageBytes(), RECORD_CANONICALIZATION_RELATIVE_OFFSET, 99);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyInvalidItemIdLengthFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/bad-item-id-length",
                "itm-bad-item-id-length");

        putShort(fixture.pageBytes(), RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET, 0);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyTruncatedItemIdBytesFailClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/truncated-item-id",
                "itm-truncated-item-id");
        final int originalItemIdLength = unsignedShort(fixture.pageBytes(), RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET);
        final int originalRecordLength = recordLength(fixture.pageBytes());

        putShort(fixture.pageBytes(), RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET, originalItemIdLength + 1);
        putInt(fixture.pageBytes(), RECORD_LENGTH_RELATIVE_OFFSET, originalRecordLength + 1);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyInvalidCanonicalLengthFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/zero-canonical-length",
                "itm-zero-canon");

        putShort(fixture.pageBytes(), RECORD_CANONICAL_LENGTH_RELATIVE_OFFSET, 0);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyCanonicalLengthAboveLimitFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/canonical-above-limit",
                "itm-canon-above-limit");

        putShort(
                fixture.pageBytes(),
                RECORD_CANONICAL_LENGTH_RELATIVE_OFFSET,
                DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES + 1);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyInvalidUtf8CanonicalBytesFailClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/invalid-utf8-canonical",
                "itm-invalid-utf8");

        putByte(fixture.pageBytes(), canonicalBytesAbsoluteOffset(fixture.pageBytes()), 0xc0);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyControlCharacterCanonicalBytesFailClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/control-canonical",
                "itm-control-canon");

        putByte(fixture.pageBytes(), canonicalBytesAbsoluteOffset(fixture.pageBytes()), 0x01);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyTruncatedCanonicalBytesFailClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/truncated-canonical",
                "itm-truncated-canon");
        final byte[] truncated = Arrays.copyOf(fixture.pageBytes(), fixture.pageBytes().length - 1);
        putPageTotalLength(truncated, truncated.length);
        final SourceKeyPageFixture truncatedFixture = new SourceKeyPageFixture(
                fixture.generationId(),
                fixture.sourceKeyHash(),
                truncated);

        assertSourceKeyPageDecodeFails(truncatedFixture);
    }

    @Test
    void malformedSourceKeyTooSmallRecordLengthFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/small-record",
                "itm-small-record");

        putInt(
                fixture.pageBytes(),
                RECORD_LENGTH_RELATIVE_OFFSET,
                KappaScalableCatalogFormat.SOURCE_KEY_RECORD_HEADER_LENGTH - 1);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyRecordLengthPastPageBoundsFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/long-record",
                "itm-long-record");

        putInt(fixture.pageBytes(), RECORD_LENGTH_RELATIVE_OFFSET, recordAreaLength(fixture.pageBytes()) + 1);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyNextRecordOffsetOutOfBoundsFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/bad-next-offset",
                "itm-bad-next-offset");

        putInt(fixture.pageBytes(), NEXT_RECORD_RELATIVE_OFFSET, recordAreaLength(fixture.pageBytes()) + 1);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyNextRecordOffsetIntoRecordBodyFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/next-into-body",
                "itm-next-into-body");

        putInt(fixture.pageBytes(), NEXT_RECORD_RELATIVE_OFFSET, 2);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyOverlappingRecordRegionsFailClosed() {
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(1L);
        final DocumentSourceKey firstSourceKey = DocumentSourceKey.callerKey("https://example.invalid/overlap-a");
        final DocumentSourceKey secondSourceKey = DocumentSourceKey.callerKey("https://example.invalid/overlap-b");
        final DocumentSourceKeyHash sourceKeyHash = FORCED_HASH.hash(DOMAIN_ID, firstSourceKey);
        final KappaSourceKeyCatalogEntry first = new KappaSourceKeyCatalogEntry(
                DOMAIN_ID,
                sourceKeyHash,
                firstSourceKey,
                new StoredItemId("itm-overlap-a"));
        final KappaSourceKeyCatalogEntry second = new KappaSourceKeyCatalogEntry(
                DOMAIN_ID,
                sourceKeyHash,
                secondSourceKey,
                new StoredItemId("itm-overlap-b"));
        final byte[] pageBytes = KappaScalableCatalogFormat.encodeSourceKeyPage(
                DOMAIN_ID,
                generationId,
                sourceKeyHash.bucket(),
                sourceKeyHash.slot(),
                List.of(first, second),
                null);
        final int firstCanonicalLength = unsignedShort(pageBytes, RECORD_CANONICAL_LENGTH_RELATIVE_OFFSET);
        final int firstRecordLength = recordLength(pageBytes);
        putShort(pageBytes, RECORD_CANONICAL_LENGTH_RELATIVE_OFFSET, firstCanonicalLength + 1);
        putInt(pageBytes, RECORD_LENGTH_RELATIVE_OFFSET, firstRecordLength + 1);
        final SourceKeyPageFixture fixture = new SourceKeyPageFixture(generationId, sourceKeyHash, pageBytes);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeySlotOffsetIntoRecordBodyFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/slot-into-body",
                "itm-slot-into-body");

        putLong(fixture.pageBytes(), KappaScalableCatalogFormat.PAGE_HEADER_LENGTH, 2L);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeyEmptySlotWithRecordBytesFailsClosed() {
        final SourceKeyPageFixture fixture = sourceKeyPageFixture(
                "https://example.invalid/empty-slot-with-record",
                "itm-empty-slot-record");

        putLong(fixture.pageBytes(), KappaScalableCatalogFormat.PAGE_HEADER_LENGTH, 0L);

        assertSourceKeyPageDecodeFails(fixture);
    }

    @Test
    void malformedSourceKeySlotOffsetFailsClosed() {
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(1L);
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey("https://example.invalid/bad-slot");
        final KappaSourceKeyCatalogEntry entry = new KappaSourceKeyCatalogEntry(
                DOMAIN_ID,
                FORCED_HASH.hash(DOMAIN_ID, sourceKey),
                sourceKey,
                new StoredItemId("itm-bad-slot"));
        final byte[] pageBytes = KappaScalableCatalogFormat.encodeSourceKeyPage(
                DOMAIN_ID,
                generationId,
                entry.sourceKeyHash().bucket(),
                entry.sourceKeyHash().slot(),
                List.of(entry),
                null);
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putLong(KappaScalableCatalogFormat.PAGE_HEADER_LENGTH, pageBytes.length);
        refreshPageFingerprint(pageBytes);
        final KappaCatalogPageDescriptor descriptor = sourceKeyPageDescriptor(
                generationId,
                entry.sourceKeyHash(),
                pageBytes);

        assertThrows(IllegalArgumentException.class, () -> KappaScalableCatalogFormat.decodeSourceKeyPage(
                pageBytes,
                DOMAIN_ID,
                descriptor));
    }

    @Test
    void historicalLookupBySourceKeyWorksAcrossForcedCollision() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey first = DocumentSourceKey.callerKey("https://example.invalid/history-a");
        final DocumentSourceKey second = DocumentSourceKey.callerKey("https://example.invalid/history-b");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                first,
                version(1),
                List.of(file(1, "old-a")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                second,
                version(2),
                List.of(file(2, "current-b")),
                FORCED_HASH);
        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                first,
                version(3),
                List.of(file(3, "current-a")),
                FORCED_HASH);

        assertArrayEquals(bytes("old-a"), KappaDomainStore.readHistoricalFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                first,
                version(1),
                FILE,
                FORCED_HASH).payload());
        assertEquals(List.of(version(3), version(1)), KappaDomainStore.listItemVersionsBySourceKey(
                root,
                DOMAIN_ID,
                first,
                FORCED_HASH));
    }

    @Test
    void sourceKeyMappingSurvivesReopen() throws IOException {
        final KappaStorageRoot root = root();
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey("unicode:/legal/\u010Derven\u00FD");

        KappaDomainStore.storeCurrentItemBySourceKey(
                root,
                DOMAIN_ID,
                POLICY_FINGERPRINT,
                sourceKey,
                version(1),
                List.of(file(1, "payload")),
                FORCED_HASH);
        final KappaScalableDomainSnapshot reopened = KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID);

        assertEquals(reopened, KappaScalableCatalogStore.openCurrentDomain(root, DOMAIN_ID));
        assertArrayEquals(bytes("payload"), KappaDomainStore.readCurrentFilePayloadBySourceKey(
                root,
                DOMAIN_ID,
                sourceKey,
                FILE,
                FORCED_HASH).payload());
    }

    @Test
    void invalidSourceKeysFailClosedBeforeCanonicalization() {
        assertThrows(NullPointerException.class, () -> DocumentSourceKey.callerKey(null));
        assertThrows(IllegalArgumentException.class, () -> DocumentSourceKey.callerKey(""));
        assertThrows(IllegalArgumentException.class, () -> DocumentSourceKey.callerKey("\n"));
        assertThrows(IllegalArgumentException.class, () -> DocumentSourceKey.callerKey("bad\u0001key"));
        assertThrows(IllegalArgumentException.class, () -> DocumentSourceKey.callerKey("bad\uD800key"));
        assertThrows(IllegalArgumentException.class, () -> DocumentSourceKey.callerKey("x".repeat(
                DocumentSourceKey.MAX_CANONICAL_UTF8_BYTES + 1)));
    }

    private KappaStorageRoot root() {
        return new KappaStorageRoot(temporaryDirectory.resolve("kappa-root"));
    }

    private static SourceKeyPageFixture sourceKeyPageFixture(
            final String sourceKeyText,
            final String itemIdText) {
        final KappaCatalogGenerationId generationId = new KappaCatalogGenerationId(1L);
        final DocumentSourceKey sourceKey = DocumentSourceKey.callerKey(sourceKeyText);
        final DocumentSourceKeyHash sourceKeyHash = FORCED_HASH.hash(DOMAIN_ID, sourceKey);
        final KappaSourceKeyCatalogEntry entry = new KappaSourceKeyCatalogEntry(
                DOMAIN_ID,
                sourceKeyHash,
                sourceKey,
                new StoredItemId(itemIdText));
        final byte[] pageBytes = KappaScalableCatalogFormat.encodeSourceKeyPage(
                DOMAIN_ID,
                generationId,
                sourceKeyHash.bucket(),
                sourceKeyHash.slot(),
                List.of(entry),
                null);
        return new SourceKeyPageFixture(generationId, sourceKeyHash, pageBytes);
    }

    private static void assertSourceKeyPageDecodeFails(final SourceKeyPageFixture fixture) {
        refreshPageFingerprint(fixture.pageBytes());
        final KappaCatalogPageDescriptor descriptor = sourceKeyPageDescriptor(
                fixture.generationId(),
                fixture.sourceKeyHash(),
                fixture.pageBytes());

        assertThrows(IllegalArgumentException.class, () -> KappaScalableCatalogFormat.decodeSourceKeyPage(
                fixture.pageBytes(),
                DOMAIN_ID,
                descriptor));
    }

    private static int recordLength(final byte[] pageBytes) {
        return ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .getInt(SOURCE_KEY_RECORD_START + RECORD_LENGTH_RELATIVE_OFFSET);
    }

    private static int recordAreaLength(final byte[] pageBytes) {
        return pageBytes.length - SOURCE_KEY_RECORD_START;
    }

    private static int unsignedShort(final byte[] pageBytes, final int relativeOffset) {
        return Short.toUnsignedInt(ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .getShort(SOURCE_KEY_RECORD_START + relativeOffset));
    }

    private static int canonicalBytesAbsoluteOffset(final byte[] pageBytes) {
        return SOURCE_KEY_RECORD_START
                + KappaScalableCatalogFormat.SOURCE_KEY_RECORD_HEADER_LENGTH
                + unsignedShort(pageBytes, RECORD_ITEM_ID_LENGTH_RELATIVE_OFFSET);
    }

    private static void putByte(final byte[] pageBytes, final int absoluteOffset, final int value) {
        pageBytes[absoluteOffset] = (byte) value;
    }

    private static void putShort(final byte[] pageBytes, final int relativeOffset, final int value) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putShort(SOURCE_KEY_RECORD_START + relativeOffset, (short) value);
    }

    private static void putInt(final byte[] pageBytes, final int relativeOffset, final int value) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(SOURCE_KEY_RECORD_START + relativeOffset, value);
    }

    private static void putLong(final byte[] pageBytes, final int absoluteOffset, final long value) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putLong(absoluteOffset, value);
    }

    private static void putPageTotalLength(final byte[] pageBytes, final int totalLength) {
        ByteBuffer.wrap(pageBytes)
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(PAGE_TOTAL_LENGTH_OFFSET, totalLength);
    }

    private static KappaStoreFileInput file(final int version, final String text) {
        return new KappaStoreFileInput(FILE, fileVersion(version), bytes(text));
    }

    private static StoredItemVersionId version(final int version) {
        return new StoredItemVersionId("ivn-source-v" + version);
    }

    private static StoredFileVersionId fileVersion(final int version) {
        return new StoredFileVersionId("fvn-source-v" + version);
    }

    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static int utf8Length(final String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static String asciiSourceKey(final String prefix, final int canonicalBytes) {
        final int prefixBytes = utf8Length(prefix);
        if (prefixBytes > canonicalBytes) {
            throw new IllegalArgumentException("Test source-key prefix is longer than the requested byte length.");
        }
        return prefix + "x".repeat(canonicalBytes - prefixBytes);
    }

    private static String asciiSourceKeyWithSuffix(
            final String prefix,
            final int canonicalBytes,
            final String suffix) {
        final int fixedBytes = Math.addExact(utf8Length(prefix), utf8Length(suffix));
        if (fixedBytes > canonicalBytes) {
            throw new IllegalArgumentException("Test source-key fixed text is longer than the requested byte length.");
        }
        return prefix + "x".repeat(canonicalBytes - fixedBytes) + suffix;
    }

    private static KappaCatalogPageDescriptor sourceKeyPageDescriptor(
            final KappaCatalogGenerationId generationId,
            final DocumentSourceKeyHash sourceKeyHash,
            final byte[] pageBytes) {
        return new KappaCatalogPageDescriptor(
                DOMAIN_ID,
                generationId,
                generationId,
                KappaCatalogPageKind.SOURCE_KEYS,
                sourceKeyHash.bucket(),
                sourceKeyHash.slot(),
                KappaScalableCatalogFormat.encodedPageEntryCount(pageBytes),
                KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH,
                pageBytes.length,
                KappaCatalogPageDescriptor.fileName(
                        generationId,
                        KappaCatalogPageKind.SOURCE_KEYS,
                        sourceKeyHash.bucket(),
                        sourceKeyHash.slot()),
                KappaSha256Fingerprint.digest(pageBytes));
    }

    private static int expectedSourceKeyPageLength(final List<KappaSourceKeyCatalogEntry> entries) {
        int length = KappaScalableCatalogFormat.PAGE_HEADER_LENGTH + KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH;
        for (final KappaSourceKeyCatalogEntry entry : entries) {
            length = Math.addExact(
                    length,
                    KappaScalableCatalogFormat.SOURCE_KEY_RECORD_HEADER_LENGTH);
            length = Math.addExact(length, utf8Length(entry.itemId().value()));
            length = Math.addExact(length, entry.sourceKey().canonicalByteLength());
        }
        return length;
    }

    private static void refreshPageFingerprint(final byte[] pageBytes) {
        final KappaSha256Fingerprint fingerprint = KappaScalableCatalogFormat.fingerprint(
                pageBytes,
                KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET);
        System.arraycopy(
                fingerprint.bytes(),
                0,
                pageBytes,
                KappaScalableCatalogFormat.PAGE_FINGERPRINT_OFFSET,
                KappaSha256Fingerprint.BYTE_LENGTH);
    }

    private static String multibyteSourceKey(final int canonicalBytes) {
        final String prefix = "unicode:/";
        int remainingBytes = canonicalBytes - utf8Length(prefix);
        if (remainingBytes < 0) {
            throw new IllegalArgumentException("Test source-key prefix is longer than the requested byte length.");
        }
        final StringBuilder builder = new StringBuilder(prefix.length() + (remainingBytes / 2) + 1);
        builder.append(prefix);
        while (remainingBytes >= 2) {
            builder.append('\u010D');
            remainingBytes -= 2;
        }
        if (remainingBytes == 1) {
            builder.append('x');
        }
        return builder.toString();
    }

    private static final class FixedHashStrategy implements DocumentSourceKeyHashStrategy {
        private static final byte FILL = (byte) 0xab;

        @Override
        public DocumentSourceKeyHash hash(
                final DocumentStoreDomainId domainId,
                final DocumentSourceKey sourceKey) {
            final byte[] bytes = new byte[DocumentSourceKeyHash.BYTE_LENGTH];
            for (int index = 0; index < bytes.length; index++) {
                bytes[index] = FILL;
            }
            return new DocumentSourceKeyHash(bytes);
        }
    }

    private record SourceKeyPageFixture(
            KappaCatalogGenerationId generationId,
            DocumentSourceKeyHash sourceKeyHash,
            byte[] pageBytes) {
    }
}
