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

import java.util.Arrays;
import java.util.Objects;
import java.util.zip.CRC32C;

/**
 * Bounded reverse text-delta record that reconstructs a target version from a newer base version.
 *
 * @param baseVersionId base version id
 * @param basePayloadFingerprint expected base payload fingerprint
 * @param targetPayloadFingerprint expected reconstructed target payload fingerprint
 * @param prefixLength copied prefix byte count from the base payload
 * @param suffixLength copied suffix byte count from the base payload
 * @param literalBytes replacement literal bytes
 * @param deltaPayloadChecksum CRC32C checksum over delta control bytes and literals
 * @param reconstructedLength expected reconstructed byte length
 */
record TextDeltaRecord(
        StoredItemVersionId baseVersionId,
        KappaSha256Fingerprint basePayloadFingerprint,
        KappaSha256Fingerprint targetPayloadFingerprint,
        int prefixLength,
        int suffixLength,
        byte[] literalBytes,
        long deltaPayloadChecksum,
        int reconstructedLength) {

    TextDeltaRecord {
        baseVersionId = Objects.requireNonNull(baseVersionId, "baseVersionId");
        basePayloadFingerprint = Objects.requireNonNull(basePayloadFingerprint, "basePayloadFingerprint");
        targetPayloadFingerprint = Objects.requireNonNull(targetPayloadFingerprint, "targetPayloadFingerprint");
        prefixLength = KappaValidation.validateNonNegativeInt(prefixLength, "prefixLength");
        suffixLength = KappaValidation.validateNonNegativeInt(suffixLength, "suffixLength");
        literalBytes = Objects.requireNonNull(literalBytes, "literalBytes").clone();
        reconstructedLength = KappaValidation.validateNonNegativeInt(reconstructedLength, "reconstructedLength");
        if (prefixLength > reconstructedLength || suffixLength > reconstructedLength
                || prefixLength + suffixLength > reconstructedLength) {
            throw new IllegalArgumentException("Text delta copy ranges exceed the reconstructed payload length.");
        }
    }

    static TextDeltaRecord create(
            final StoredItemVersionId baseVersionId,
            final byte[] targetPayload,
            final byte[] basePayload,
            final VersionHistoryPolicy policy) {
        Objects.requireNonNull(baseVersionId, "baseVersionId");
        Objects.requireNonNull(targetPayload, "targetPayload");
        Objects.requireNonNull(basePayload, "basePayload");
        Objects.requireNonNull(policy, "policy");
        int prefix = 0;
        final int sharedLimit = Math.min(targetPayload.length, basePayload.length);
        while (prefix < sharedLimit && targetPayload[prefix] == basePayload[prefix]) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < sharedLimit - prefix
                && targetPayload[targetPayload.length - 1 - suffix] == basePayload[basePayload.length - 1 - suffix]) {
            suffix++;
        }
        final byte[] literal = Arrays.copyOfRange(targetPayload, prefix, targetPayload.length - suffix);
        final int deltaBytes = Math.addExact(literal.length, Integer.BYTES * 3);
        if (deltaBytes > policy.maxDeltaBytes() || deltaBytes >= targetPayload.length) {
            return null;
        }
        return new TextDeltaRecord(
                baseVersionId,
                KappaSha256Fingerprint.digest(basePayload),
                KappaSha256Fingerprint.digest(targetPayload),
                prefix,
                suffix,
                literal,
                checksum(prefix, suffix, targetPayload.length, literal),
                targetPayload.length);
    }

    byte[] reconstruct(final byte[] basePayload, final int maxReconstructionBytes) {
        Objects.requireNonNull(basePayload, "basePayload");
        if (reconstructedLength > maxReconstructionBytes) {
            throw new IllegalArgumentException("Text delta reconstruction exceeds the configured byte bound.");
        }
        if (!KappaSha256Fingerprint.digest(basePayload).equals(basePayloadFingerprint)) {
            throw new IllegalArgumentException("Text delta base payload fingerprint mismatch.");
        }
        if (deltaPayloadChecksum != checksum(prefixLength, suffixLength, reconstructedLength, literalBytes)) {
            throw new IllegalArgumentException("Text delta payload checksum mismatch.");
        }
        if (prefixLength > basePayload.length || suffixLength > basePayload.length
                || prefixLength + suffixLength > basePayload.length) {
            throw new IllegalArgumentException("Text delta base copy range exceeds the base payload length.");
        }
        final byte[] reconstructed = new byte[reconstructedLength];
        System.arraycopy(basePayload, 0, reconstructed, 0, prefixLength);
        System.arraycopy(literalBytes, 0, reconstructed, prefixLength, literalBytes.length);
        System.arraycopy(
                basePayload,
                basePayload.length - suffixLength,
                reconstructed,
                reconstructed.length - suffixLength,
                suffixLength);
        if (!KappaSha256Fingerprint.digest(reconstructed).equals(targetPayloadFingerprint)) {
            throw new IllegalArgumentException("Text delta reconstructed payload fingerprint mismatch.");
        }
        return reconstructed;
    }

    int encodedLength() {
        return Math.addExact(literalBytes.length, Integer.BYTES * 3);
    }

    @Override
    public byte[] literalBytes() {
        return literalBytes.clone();
    }

    private static long checksum(
            final int prefixLength,
            final int suffixLength,
            final int reconstructedLength,
            final byte[] literalBytes) {
        final CRC32C crc32c = new CRC32C();
        updateInt(crc32c, prefixLength);
        updateInt(crc32c, suffixLength);
        updateInt(crc32c, reconstructedLength);
        crc32c.update(literalBytes, 0, literalBytes.length);
        return crc32c.getValue();
    }

    private static void updateInt(final CRC32C crc32c, final int value) {
        crc32c.update((value >>> 24) & 0xff);
        crc32c.update((value >>> 16) & 0xff);
        crc32c.update((value >>> 8) & 0xff);
        crc32c.update(value & 0xff);
    }
}
