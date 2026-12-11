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

import java.util.Objects;

/**
 * One K9 version-history record.
 *
 * @param versionId item version id
 * @param commitSequence Kappa-owned monotonically increasing model commit sequence
 * @param storageKind selected storage representation
 * @param tier storage tier hint
 * @param contentFingerprint reconstructed content fingerprint
 * @param fullPayload full payload bytes for direct records
 * @param textDelta reverse text delta for historical delta records
 * @param deltaChainDepth reconstruction delta depth
 */
record VersionRecord(
        StoredItemVersionId versionId,
        long commitSequence,
        KappaVersionStorageKind storageKind,
        HistoryStorageTier tier,
        KappaSha256Fingerprint contentFingerprint,
        byte[] fullPayload,
        TextDeltaRecord textDelta,
        int deltaChainDepth) {

    VersionRecord {
        versionId = Objects.requireNonNull(versionId, "versionId");
        if (commitSequence <= 0L) {
            throw new IllegalArgumentException("Version commit sequence must be positive.");
        }
        storageKind = Objects.requireNonNull(storageKind, "storageKind");
        tier = Objects.requireNonNull(tier, "tier");
        contentFingerprint = Objects.requireNonNull(contentFingerprint, "contentFingerprint");
        deltaChainDepth = KappaValidation.validateNonNegativeInt(deltaChainDepth, "deltaChainDepth");
        if (storageKind == KappaVersionStorageKind.REVERSE_DELTA) {
            if (textDelta == null || fullPayload != null) {
                throw new IllegalArgumentException("Reverse-delta version records require only delta evidence.");
            }
        } else if (storageKind == KappaVersionStorageKind.FULL_PAYLOAD
                || storageKind == KappaVersionStorageKind.CHECKPOINT) {
            fullPayload = Objects.requireNonNull(fullPayload, "fullPayload").clone();
            if (textDelta != null || !KappaSha256Fingerprint.digest(fullPayload).equals(contentFingerprint)) {
                throw new IllegalArgumentException("Direct version records require matching full payload evidence.");
            }
            deltaChainDepth = 0;
        } else {
            throw new IllegalArgumentException("K9 version history does not support this storage kind.");
        }
    }

    static VersionRecord full(
            final StoredItemVersionId versionId,
            final long commitSequence,
            final byte[] payload,
            final HistoryStorageTier tier) {
        return new VersionRecord(
                versionId,
                commitSequence,
                KappaVersionStorageKind.FULL_PAYLOAD,
                tier,
                KappaSha256Fingerprint.digest(payload),
                payload,
                null,
                0);
    }

    static VersionRecord checkpoint(
            final StoredItemVersionId versionId,
            final long commitSequence,
            final byte[] payload,
            final HistoryStorageTier tier) {
        return new VersionRecord(
                versionId,
                commitSequence,
                KappaVersionStorageKind.CHECKPOINT,
                tier,
                KappaSha256Fingerprint.digest(payload),
                payload,
                null,
                0);
    }

    static VersionRecord delta(
            final StoredItemVersionId versionId,
            final long commitSequence,
            final TextDeltaRecord textDelta,
            final int deltaChainDepth) {
        return new VersionRecord(
                versionId,
                commitSequence,
                KappaVersionStorageKind.REVERSE_DELTA,
                HistoryStorageTier.COLD,
                textDelta.targetPayloadFingerprint(),
                null,
                textDelta,
                deltaChainDepth);
    }

    boolean directlyReadable() {
        return storageKind == KappaVersionStorageKind.FULL_PAYLOAD || storageKind == KappaVersionStorageKind.CHECKPOINT;
    }

    @Override
    public byte[] fullPayload() {
        return fullPayload == null ? null : fullPayload.clone();
    }
}
