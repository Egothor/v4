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
 * Resolved K9 version-history, retention, delta, and alignment policy.
 *
 * @param historyMode selected history retention mode
 * @param textDeltasEnabled whether bounded UTF-8 text deltas may be selected for historical versions
 * @param maxDeltaChainDepth maximum reconstruction delta depth
 * @param checkpointInterval full/checkpoint interval used to bound reconstruction chains
 * @param maxDeltaBytes maximum encoded delta payload bytes
 * @param maxReconstructionBytes maximum reconstructed payload bytes
 * @param maxPayloadBytes maximum input payload bytes
 * @param physicalPurgeAllowed whether policy permits complete physical purge from reachable state
 * @param logicalTombstoneAllowed whether logical tombstone/removal is allowed
 * @param zeroEchoEncryptedPayloads whether affected payloads are actually ZeroEcho-encrypted
 * @param payloadAlignmentPolicy optional lower-filesystem dedupe-friendly payload alignment policy
 */
record VersionHistoryPolicy(
        VersionHistoryMode historyMode,
        boolean textDeltasEnabled,
        int maxDeltaChainDepth,
        int checkpointInterval,
        int maxDeltaBytes,
        int maxReconstructionBytes,
        int maxPayloadBytes,
        boolean physicalPurgeAllowed,
        boolean logicalTombstoneAllowed,
        boolean zeroEchoEncryptedPayloads,
        PayloadAlignmentPolicy payloadAlignmentPolicy) {

    VersionHistoryPolicy {
        historyMode = Objects.requireNonNull(historyMode, "historyMode");
        maxDeltaChainDepth = positive(maxDeltaChainDepth, "maxDeltaChainDepth");
        checkpointInterval = positive(checkpointInterval, "checkpointInterval");
        maxDeltaBytes = positive(maxDeltaBytes, "maxDeltaBytes");
        maxReconstructionBytes = positive(maxReconstructionBytes, "maxReconstructionBytes");
        maxPayloadBytes = positive(maxPayloadBytes, "maxPayloadBytes");
        payloadAlignmentPolicy = Objects.requireNonNull(payloadAlignmentPolicy, "payloadAlignmentPolicy");
    }

    static VersionHistoryPolicy fullHistoryTextDeltas() {
        return new VersionHistoryPolicy(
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
                PayloadAlignmentPolicy.none());
    }

    static VersionHistoryPolicy currentOnly() {
        return new VersionHistoryPolicy(
                VersionHistoryMode.CURRENT_ONLY,
                false,
                1,
                1,
                4096,
                1024 * 1024,
                1024 * 1024,
                false,
                true,
                false,
                PayloadAlignmentPolicy.none());
    }

    private static int positive(final int value, final String fieldName) {
        if (value <= 0) {
            throw new IllegalArgumentException(fieldName + " must be positive.");
        }
        return value;
    }
}
