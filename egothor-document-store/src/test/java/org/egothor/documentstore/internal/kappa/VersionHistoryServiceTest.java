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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the package-internal K9 version-history and mutation slice.
 */
final class VersionHistoryServiceTest {

    private static final VersionHistoryService SERVICE = new VersionHistoryService();
    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final KappaSha256Fingerprint POLICY_FINGERPRINT = KappaSha256Fingerprint.digestUtf8("k9-policy");
    private static final String LINEAGE_ID = "lineage-contract";
    private static final String WEAKER_LINEAGE_ID = "lineage-contract-public";
    private static final String HOLD_ID = "crh-contract";

    @Test
    void currentLatestVersionIsDirectlyReadableWithoutUnboundedDeltaReplay() {
        final VersionHistoryState state = twoVersionState(PayloadContentClass.UTF8_TEXT);
        final VersionLineage lineage = state.lineage(LINEAGE_ID);

        assertEquals(version(2), lineage.currentVersionId());
        assertEquals(2L, lineage.current().commitSequence());
        assertTrue(lineage.current().directlyReadable());
        assertEquals(KappaVersionStorageKind.FULL_PAYLOAD, lineage.current().storageKind());
        assertArrayEquals(payload("current"), SERVICE.readCurrentPayload(
                state,
                LINEAGE_ID,
                VersionHistoryPolicy.fullHistoryTextDeltas()));
    }

    @Test
    void historicalTextPayloadMayUseBoundedDeltaWhenPolicyPermitsAndBeneficial() {
        final VersionHistoryState state = twoVersionState(PayloadContentClass.UTF8_TEXT);
        final VersionRecord historical = state.lineage(LINEAGE_ID).version(version(1));

        assertEquals(KappaVersionStorageKind.REVERSE_DELTA, historical.storageKind());
        assertEquals(1, historical.deltaChainDepth());
        assertArrayEquals(payload("historical"), SERVICE.readVersionPayload(
                state,
                LINEAGE_ID,
                version(1),
                VersionHistoryPolicy.fullHistoryTextDeltas()));
    }

    @Test
    void nonTextOrUnsupportedPayloadsFallBackToFullPayloadStorage() {
        final List<PayloadContentClass> classes = List.of(
                PayloadContentClass.BINARY,
                PayloadContentClass.ENCRYPTED,
                PayloadContentClass.COMPRESSED,
                PayloadContentClass.ARCHIVE_CONTAINER,
                PayloadContentClass.AMBIGUOUS,
                PayloadContentClass.UNSUPPORTED,
                PayloadContentClass.MALFORMED,
                PayloadContentClass.OVERSIZED);

        for (final PayloadContentClass contentClass : classes) {
            final String lineageId = "lineage-" + contentClass.name().toLowerCase(Locale.ROOT).replace('_', '-');
            VersionHistoryState state = VersionHistoryState.empty();
            state = commit(state, lineageId, version(1), payload("historical"), contentClass).state();
            state = commit(state, lineageId, version(2), payload("current"), contentClass).state();

            assertEquals(KappaVersionStorageKind.FULL_PAYLOAD, state.lineage(lineageId)
                    .version(version(1))
                    .storageKind());
        }
    }

    @Test
    void deltaChainDepthIsBoundedAndForcesCheckpoint() {
        VersionHistoryState state = VersionHistoryState.empty();
        state = commit(state, LINEAGE_ID, version(1), payload("one"), PayloadContentClass.UTF8_TEXT).state();
        state = commit(state, LINEAGE_ID, version(2), payload("two"), PayloadContentClass.UTF8_TEXT).state();
        state = commit(state, LINEAGE_ID, version(3), payload("three"), PayloadContentClass.UTF8_TEXT).state();

        assertEquals(KappaVersionStorageKind.CHECKPOINT, state.lineage(LINEAGE_ID)
                .version(version(2))
                .storageKind());
        assertTrue(state.lineage(LINEAGE_ID).version(version(2)).directlyReadable());
    }

    @Test
    void reconstructionValidatesChecksumsAndFailsClosedOnMismatch() {
        final VersionHistoryPolicy policy = VersionHistoryPolicy.fullHistoryTextDeltas();
        final byte[] historicalPayload = payload("historical");
        final byte[] currentPayload = payload("current");
        final TextDeltaRecord delta = TextDeltaRecord.create(version(2), historicalPayload, currentPayload, policy);
        final TextDeltaRecord corruptDelta = new TextDeltaRecord(
                delta.baseVersionId(),
                delta.basePayloadFingerprint(),
                delta.targetPayloadFingerprint(),
                delta.prefixLength(),
                delta.suffixLength(),
                delta.literalBytes(),
                delta.deltaPayloadChecksum() + 1L,
                delta.reconstructedLength());
        final VersionHistoryState state = stateWithRecords(
                label(ClassificationLevel.CONFIDENTIAL),
                version(2),
                List.of(
                        VersionRecord.delta(version(1), 1L, corruptDelta, 1),
                        VersionRecord.full(version(2), 2L, currentPayload, HistoryStorageTier.HOT)));

        assertArrayEquals(currentPayload, SERVICE.readCurrentPayload(state, LINEAGE_ID, policy));
        assertThrows(IllegalArgumentException.class, () -> SERVICE.readVersionPayload(
                state,
                LINEAGE_ID,
                version(1),
                policy));
    }

    @Test
    void equalOrStricterReclassificationSucceedsOnlyWithCompatibleRetainedEvidence() {
        final VersionHistoryState state = twoVersionState(PayloadContentClass.UTF8_TEXT);
        final SecurityDomainLabel secretLabel = label(ClassificationLevel.SECRET);
        final VersionHistoryMutationResult accepted = SERVICE.reclassify(
                state,
                reclassificationRequest(secretLabel, ReclassificationDisposition.NONE, true, null, null));
        final VersionHistoryMutationResult rejected = SERVICE.reclassify(
                state,
                reclassificationRequest(secretLabel, ReclassificationDisposition.NONE, false, null, null));

        assertEquals(VersionHistoryMutationStatus.MODEL_RECLASSIFIED, accepted.status());
        assertEquals(VersionHistoryMutationDurability.MODEL_ONLY, accepted.durability());
        assertEquals(secretLabel, accepted.state().lineage(LINEAGE_ID).label());
        assertEquals(VersionHistoryMutationStatus.REJECTED, rejected.status());
        assertEquals(VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED, rejected.durability());
        assertTrue(rejected.reasons().contains(VersionHistoryMutationReason.RETAINED_EVIDENCE_INCOMPATIBLE));
    }

    @Test
    void downgradeCannotCompleteAsSimpleMetadataRewrite() {
        final VersionHistoryState state = stateWithLabel(label(ClassificationLevel.SECRET));

        final VersionHistoryMutationResult result = SERVICE.reclassify(
                state,
                reclassificationRequest(
                        label(ClassificationLevel.CONFIDENTIAL),
                        ReclassificationDisposition.NONE,
                        true,
                        null,
                        null));

        assertEquals(VersionHistoryMutationStatus.REJECTED, result.status());
        assertEquals(VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED, result.durability());
        assertTrue(result.reasons().contains(VersionHistoryMutationReason.DOWNGRADE_REQUIRES_GOVERNED_DISPOSITION));
        assertEquals(ClassificationLevel.SECRET, result.state().lineage(LINEAGE_ID).label().classificationLevel());
    }

    @Test
    void downgradeSplitCreatesNewVisibleLineageWithoutStrongerHistoryReachability() {
        final VersionHistoryState state = stateWithLabel(label(ClassificationLevel.SECRET));

        final VersionHistoryMutationResult result = SERVICE.reclassify(
                state,
                reclassificationRequest(
                        label(ClassificationLevel.CONFIDENTIAL),
                        ReclassificationDisposition.SPLIT_LINEAGE,
                        true,
                        WEAKER_LINEAGE_ID,
                        null));

        assertEquals(VersionHistoryMutationStatus.MODEL_LINEAGE_SPLIT_PREPARED, result.status());
        assertEquals(VersionHistoryMutationDurability.MODEL_ONLY, result.durability());
        assertTrue(result.state().containsLineage(LINEAGE_ID));
        assertTrue(result.state().containsLineage(WEAKER_LINEAGE_ID));
        assertEquals(1, result.state().lineage(WEAKER_LINEAGE_ID).versions().size());
        assertFalse(SERVICE.weakerLineageCanReachStrongerHistory(result.state(), WEAKER_LINEAGE_ID));
        assertThrows(IllegalArgumentException.class, () -> SERVICE.readVersionPayload(
                result.state(),
                WEAKER_LINEAGE_ID,
                version(1),
                VersionHistoryPolicy.fullHistoryTextDeltas()));
    }

    @Test
    void compartmentedRetentionHoldPreservesOriginalBoundaryAndCreatesWeakerVisibleLineage() {
        final SecurityDomainLabel originalLabel = label(ClassificationLevel.SECRET);
        final VersionHistoryState state = stateWithLabel(originalLabel);

        final VersionHistoryMutationResult result = SERVICE.reclassify(
                state,
                reclassificationRequest(
                        label(ClassificationLevel.CONFIDENTIAL),
                        ReclassificationDisposition.COMPARTMENTED_RETENTION_HOLD,
                        true,
                        WEAKER_LINEAGE_ID,
                        HOLD_ID));
        final VersionLineage held = result.state().lineage(LINEAGE_ID);
        final VersionLineage weaker = result.state().lineage(WEAKER_LINEAGE_ID);

        assertEquals(VersionHistoryMutationStatus.MODEL_CRH_STATE_PREPARED, result.status());
        assertEquals(VersionHistoryMutationDurability.MODEL_ONLY, result.durability());
        assertEquals(originalLabel, held.label());
        assertTrue(held.compartmentedRetentionHold());
        assertEquals(HOLD_ID, held.holdId());
        assertFalse(held.visible());
        assertTrue(weaker.visible());
        assertEquals(ClassificationLevel.CONFIDENTIAL, weaker.label().classificationLevel());
        assertFalse(SERVICE.weakerLineageCanReachStrongerHistory(result.state(), WEAKER_LINEAGE_ID));
    }

    @Test
    void physicalPurgeIsRejectedWhenPolicyForbidsDeletion() {
        final VersionHistoryState state = twoVersionState(PayloadContentClass.UTF8_TEXT);

        final VersionHistoryMutationResult result = SERVICE.applyRetention(
                state,
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                new RetentionMutationRequest(LINEAGE_ID, RetentionAction.PHYSICAL_PURGE));

        assertEquals(VersionHistoryMutationStatus.REJECTED, result.status());
        assertEquals(VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED, result.durability());
        assertTrue(result.state().containsLineage(LINEAGE_ID));
        assertTrue(result.reasons().contains(VersionHistoryMutationReason.PHYSICAL_PURGE_FORBIDDEN));
    }

    @Test
    void physicalPurgeRemovesDocumentAndCompleteHistoryWhenPolicyPermitsDeletion() {
        final VersionHistoryState state = twoVersionState(PayloadContentClass.UTF8_TEXT);

        final VersionHistoryMutationResult result = SERVICE.applyRetention(
                state,
                purgeAllowedPolicy(),
                new RetentionMutationRequest(LINEAGE_ID, RetentionAction.PHYSICAL_PURGE));

        assertEquals(VersionHistoryMutationStatus.MODEL_REACHABLE_HISTORY_REMOVED, result.status());
        assertEquals(VersionHistoryMutationDurability.MODEL_ONLY, result.durability());
        assertFalse(result.state().containsLineage(LINEAGE_ID));
        assertThrows(IllegalArgumentException.class, () -> result.state().lineage(LINEAGE_ID));
    }

    @Test
    void logicalTombstoneDoesNotClaimPhysicalPurge() {
        final VersionHistoryState state = twoVersionState(PayloadContentClass.UTF8_TEXT);

        final VersionHistoryMutationResult result = SERVICE.applyRetention(
                state,
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                new RetentionMutationRequest(LINEAGE_ID, RetentionAction.LOGICAL_TOMBSTONE));

        assertEquals(VersionHistoryMutationStatus.MODEL_TOMBSTONE_RECORDED, result.status());
        assertEquals(VersionHistoryMutationDurability.MODEL_ONLY, result.durability());
        assertTrue(result.state().containsLineage(LINEAGE_ID));
        assertTrue(result.state().lineage(LINEAGE_ID).tombstoned());
        assertEquals(2, result.state().lineage(LINEAGE_ID).versions().size());
        assertEquals(1, result.state().tombstones().size());
    }

    @Test
    void cryptographicErasureDoesNotPretendToEraseUnencryptedPayloads() {
        final VersionHistoryState state = twoVersionState(PayloadContentClass.UTF8_TEXT);

        final VersionHistoryMutationResult result = SERVICE.applyRetention(
                state,
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                new RetentionMutationRequest(LINEAGE_ID, RetentionAction.CRYPTOGRAPHIC_ERASURE));

        assertEquals(VersionHistoryMutationStatus.CRYPTOGRAPHIC_ERASURE_UNAVAILABLE, result.status());
        assertEquals(VersionHistoryMutationDurability.REJECTED_FAIL_CLOSED, result.durability());
        assertTrue(result.reasons()
                .contains(VersionHistoryMutationReason.CRYPTOGRAPHIC_ERASURE_REQUIRES_ZEROECHO_ENCRYPTED_PAYLOADS));
    }

    @Test
    void persistentCatalogMutationRequirementIsExplicitWhenZeroEchoCatalogRewriteWouldBeNeeded() {
        final VersionHistoryMutationResult result = SERVICE.applyRetention(
                twoVersionState(PayloadContentClass.UTF8_TEXT),
                zeroEchoPolicy(),
                new RetentionMutationRequest(LINEAGE_ID, RetentionAction.CRYPTOGRAPHIC_ERASURE));

        assertEquals(VersionHistoryMutationStatus.REQUIRES_PERSISTENT_CATALOG_MUTATION, result.status());
        assertEquals(VersionHistoryMutationDurability.REQUIRES_PERSISTENT_CATALOG_MUTATION, result.durability());
        assertTrue(result.reasons().contains(VersionHistoryMutationReason.PERSISTENT_CATALOG_REWRITE_DEFERRED));
    }

    @Test
    void versionRecordsReceiveKappaOwnedMonotonicCommitSequence() {
        VersionHistoryState state = VersionHistoryState.empty();
        state = commit(state, LINEAGE_ID, version(1), payload("one"), PayloadContentClass.UTF8_TEXT).state();
        state = commit(state, LINEAGE_ID, version(2), payload("two"), PayloadContentClass.UTF8_TEXT).state();
        state = commit(state, LINEAGE_ID, version(3), payload("three"), PayloadContentClass.UTF8_TEXT).state();

        assertEquals(4L, state.nextCommitSequence());
        assertEquals(1L, state.lineage(LINEAGE_ID).version(version(1)).commitSequence());
        assertEquals(2L, state.lineage(LINEAGE_ID).version(version(2)).commitSequence());
        assertEquals(3L, state.lineage(LINEAGE_ID).version(version(3)).commitSequence());
        assertEquals(3L, state.lineage(LINEAGE_ID).current().commitSequence());
    }

    @Test
    void currentSelectionUsesExplicitCurrentPointerNotAccidentalListOrder() {
        final VersionRecord first = VersionRecord.full(
                version(1),
                1L,
                payload("historical"),
                HistoryStorageTier.COLD);
        final VersionRecord second = VersionRecord.full(
                version(2),
                2L,
                payload("current"),
                HistoryStorageTier.HOT);
        final VersionHistoryState state = stateWithRecords(
                label(ClassificationLevel.CONFIDENTIAL),
                version(2),
                List.of(second, first));

        assertEquals(version(2), state.lineage(LINEAGE_ID).currentVersionId());
        assertEquals(2L, state.lineage(LINEAGE_ID).current().commitSequence());
        assertArrayEquals(payload("current"), SERVICE.readCurrentPayload(
                state,
                LINEAGE_ID,
                VersionHistoryPolicy.fullHistoryTextDeltas()));
    }

    @Test
    void filesystemDedupeModeNoneDoesNotAddAlignmentPadding() {
        final byte[] bytes = KappaSourceSegmentFormat.encode(
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                new KappaSourceSegmentId(1L),
                List.of(bytes("alpha"), bytes("bravo")),
                PayloadAlignmentPolicy.none());
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentFormat.decode(
                bytes,
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                new KappaSourceSegmentId(1L));

        assertEquals(0L, descriptor.record(0).payloadOffset());
        assertEquals(bytes("alpha").length, descriptor.record(1).payloadOffset());
    }

    @Test
    void filesystemDedupeAlignmentAlignsFullPayloadStartsToConfiguredBoundary() {
        final int alignment = 4096;
        final byte[] bytes = KappaSourceSegmentFormat.encode(
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                new KappaSourceSegmentId(1L),
                List.of(bytes("alpha"), bytes("bravo")),
                PayloadAlignmentPolicy.alignPayloadRecords(alignment));
        final KappaSourceSegmentDescriptor descriptor = KappaSourceSegmentFormat.decode(
                bytes,
                DOMAIN_ID,
                new KappaCatalogGenerationId(1L),
                new KappaSourceSegmentId(1L));

        assertEquals(0L, (descriptor.payloadRegionOffset() + descriptor.record(0).payloadOffset()) % alignment);
        assertEquals(0L, (descriptor.payloadRegionOffset() + descriptor.record(1).payloadOffset()) % alignment);
    }

    @Test
    void invalidAlignmentValuesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> PayloadAlignmentPolicy.alignPayloadRecords(1));
        assertThrows(IllegalArgumentException.class, () -> PayloadAlignmentPolicy.alignPayloadRecords(4097));
        assertThrows(IllegalArgumentException.class, () -> PayloadAlignmentPolicy.alignPayloadRecords(131072));
        assertThrows(IllegalArgumentException.class, () -> new PayloadAlignmentPolicy(
                FilesystemDeduplicationMode.NONE,
                4096));
    }

    @Test
    void alignmentAppliesToFullPayloadRecordsAndNotDeltaStreams() {
        final VersionHistoryPolicy alignedPolicy = new VersionHistoryPolicy(
                VersionHistoryMode.FULL_HISTORY,
                true,
                4,
                4,
                64 * 1024,
                1024 * 1024,
                1024 * 1024,
                false,
                true,
                false,
                PayloadAlignmentPolicy.alignPayloadRecords(4096));
        final TextDeltaRecord delta = TextDeltaRecord.create(
                version(2),
                payload("historical"),
                payload("current"),
                alignedPolicy);

        assertTrue(delta.encodedLength() < payload("historical").length);
    }

    @Test
    void directLogicalContentDedupeRefcountsAndReachabilityMapsAreNotImplemented() {
        assertTrue(List.of(VersionHistoryMutationReason.values())
                .contains(VersionHistoryMutationReason.DIRECT_LOGICAL_DEDUPE_NOT_IMPLEMENTED));
        assertEquals(FilesystemDeduplicationMode.ALIGN_PAYLOAD_RECORDS,
                PayloadAlignmentPolicy.alignPayloadRecords(4096).mode());
        assertEquals(FilesystemDeduplicationMode.NONE, PayloadAlignmentPolicy.none().mode());
    }

    @Test
    void diagnosticsAreClosedCodeBoundedAndRejectUnsafeDetails() {
        final VersionHistoryMutationResult result = SERVICE.applyRetention(
                twoVersionState(PayloadContentClass.UTF8_TEXT),
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                new RetentionMutationRequest(LINEAGE_ID, RetentionAction.PHYSICAL_PURGE));

        assertEquals(1, result.diagnostics().size());
        assertEquals(SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                result.diagnostics().getFirst().code());
        assertTrue(result.diagnostics().getFirst().detail().length() < 80);
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainCompatibilityDiagnostic(
                SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                "payload bytes " + "target-" + "index schema-id"));
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainCompatibilityDiagnostic(
                SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                "egothor-" + "server-backend endpoint"));
        assertThrows(IllegalArgumentException.class, () -> new SecurityDomainCompatibilityDiagnostic(
                SecurityDomainCompatibilityDiagnosticCode.SAFE_INFORMATION,
                "source segment storage root"));
    }

    private static VersionHistoryState stateWithLabel(final SecurityDomainLabel label) {
        final VersionHistoryState state = SERVICE.commitVersion(VersionHistoryState.empty(),
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                new VersionCommitRequest(LINEAGE_ID, version(1), label, payload("historical"),
                        PayloadContentClass.UTF8_TEXT)).state();
        return SERVICE.commitVersion(
                state,
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                new VersionCommitRequest(LINEAGE_ID, version(2), label, payload("current"),
                        PayloadContentClass.UTF8_TEXT)).state();
    }

    private static VersionHistoryState twoVersionState(final PayloadContentClass contentClass) {
        VersionHistoryState state = VersionHistoryState.empty();
        state = commit(state, LINEAGE_ID, version(1), payload("historical"), contentClass).state();
        return commit(state, LINEAGE_ID, version(2), payload("current"), contentClass).state();
    }

    private static VersionHistoryMutationResult commit(
            final VersionHistoryState state,
            final String lineageId,
            final StoredItemVersionId versionId,
            final byte[] payload,
            final PayloadContentClass contentClass) {
        return SERVICE.commitVersion(
                state,
                VersionHistoryPolicy.fullHistoryTextDeltas(),
                new VersionCommitRequest(lineageId, versionId, label(ClassificationLevel.CONFIDENTIAL), payload,
                        contentClass));
    }

    private static VersionHistoryState stateWithRecords(
            final SecurityDomainLabel label,
            final StoredItemVersionId currentVersionId,
            final List<VersionRecord> records) {
        return new VersionHistoryState(List.of(new VersionLineage(
                LINEAGE_ID,
                label,
                currentVersionId,
                records,
                true,
                false,
                null,
                false)), List.of(), nextSequence(records));
    }

    private static ReclassificationMutationRequest reclassificationRequest(
            final SecurityDomainLabel targetLabel,
            final ReclassificationDisposition disposition,
            final boolean retainedEvidenceCompatible,
            final String targetLineageId,
            final String holdId) {
        return new ReclassificationMutationRequest(
                LINEAGE_ID,
                targetLineageId,
                holdId,
                targetLabel,
                new RetainedEvidence(false, false, false, false, false, false),
                disposition,
                retainedEvidenceCompatible);
    }

    private static VersionHistoryPolicy purgeAllowedPolicy() {
        return new VersionHistoryPolicy(
                VersionHistoryMode.FULL_HISTORY,
                true,
                4,
                4,
                64 * 1024,
                1024 * 1024,
                1024 * 1024,
                true,
                true,
                false,
                PayloadAlignmentPolicy.none());
    }

    private static VersionHistoryPolicy zeroEchoPolicy() {
        return new VersionHistoryPolicy(
                VersionHistoryMode.FULL_HISTORY,
                true,
                4,
                4,
                64 * 1024,
                1024 * 1024,
                1024 * 1024,
                true,
                true,
                true,
                PayloadAlignmentPolicy.none());
    }

    private static SecurityDomainLabel label(final ClassificationLevel classificationLevel) {
        return new SecurityDomainLabel(
                DOMAIN_ID,
                "sdom-finance",
                classificationLevel,
                new CompartmentSet(List.of("finance")),
                IntegrityLevel.STANDARD,
                new ConflictDomain("client-a"),
                new KeyRealmReference("realm-a", "erase-realm-a"),
                new CompartmentSet(List.of()),
                "security-regulated",
                "retention-full-history",
                "authority-regulated",
                1L,
                POLICY_FINGERPRINT);
    }

    private static StoredItemVersionId version(final int value) {
        return new StoredItemVersionId("ivn-000" + value);
    }

    private static byte[] payload(final String versionName) {
        if ("historical".equals(versionName)) {
            return bytes("kappa-history-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa-old-tail");
        }
        if ("current".equals(versionName)) {
            return bytes("kappa-history-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa-new-tail");
        }
        if ("one".equals(versionName)) {
            return bytes("kappa-chain-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa-one");
        }
        if ("two".equals(versionName)) {
            return bytes("kappa-chain-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa-two");
        }
        if ("three".equals(versionName)) {
            return bytes("kappa-chain-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa-three");
        }
        throw new IllegalArgumentException("Unknown test payload.");
    }

    private static byte[] bytes(final String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static long nextSequence(final List<VersionRecord> records) {
        long highest = 0L;
        for (final VersionRecord record : records) {
            highest = Math.max(highest, record.commitSequence());
        }
        return Math.addExact(highest, 1L);
    }
}
