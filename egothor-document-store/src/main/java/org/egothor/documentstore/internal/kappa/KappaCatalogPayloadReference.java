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
 * Immutable catalog reference from a current file version to one source segment payload record.
 *
 * @param domainId owning document-store domain
 * @param segmentOwnerGenerationId generation recorded in the sealed source segment artifact
 * @param segmentId selected source segment id
 * @param recordOrdinal zero-based payload record ordinal inside the source segment
 * @param payloadOffset payload byte offset relative to the segment payload region
 * @param storedLength stored payload byte length
 * @param originalLength original payload byte length
 * @param versionStorageKind storage representation; this slice supports only full payloads
 * @param compressionKind compression representation; this slice supports only uncompressed bytes
 * @param sourceContentFingerprint SHA-256 fingerprint of original source bytes
 * @param storedPayloadFingerprint SHA-256 fingerprint of stored payload bytes
 */
record KappaCatalogPayloadReference(
        DocumentStoreDomainId domainId,
        KappaCatalogGenerationId segmentOwnerGenerationId,
        KappaSourceSegmentId segmentId,
        int recordOrdinal,
        long payloadOffset,
        long storedLength,
        long originalLength,
        KappaVersionStorageKind versionStorageKind,
        KappaCompressionKind compressionKind,
        KappaSha256Fingerprint sourceContentFingerprint,
        KappaSha256Fingerprint storedPayloadFingerprint) {

    KappaCatalogPayloadReference {
        domainId = Objects.requireNonNull(domainId, "domainId");
        segmentOwnerGenerationId = Objects.requireNonNull(segmentOwnerGenerationId, "segmentOwnerGenerationId");
        segmentId = Objects.requireNonNull(segmentId, "segmentId");
        recordOrdinal = KappaValidation.validateNonNegativeInt(recordOrdinal, "recordOrdinal");
        payloadOffset = KappaValidation.validateNonNegativeLong(payloadOffset, "payloadOffset");
        storedLength = KappaValidation.validateNonNegativeLong(storedLength, "storedLength");
        originalLength = KappaValidation.validateNonNegativeLong(originalLength, "originalLength");
        KappaValidation.validateExtent(payloadOffset, storedLength, "catalog payload reference extent");
        versionStorageKind = Objects.requireNonNull(versionStorageKind, "versionStorageKind");
        compressionKind = Objects.requireNonNull(compressionKind, "compressionKind");
        sourceContentFingerprint = Objects.requireNonNull(sourceContentFingerprint, "sourceContentFingerprint");
        storedPayloadFingerprint = Objects.requireNonNull(storedPayloadFingerprint, "storedPayloadFingerprint");
        if (versionStorageKind != KappaVersionStorageKind.FULL_PAYLOAD) {
            throw new IllegalArgumentException("Catalog payload references support only full-payload storage.");
        }
        if (compressionKind != KappaCompressionKind.NONE) {
            throw new IllegalArgumentException("Catalog payload references currently support only uncompressed bytes.");
        }
        if (storedLength != originalLength) {
            throw new IllegalArgumentException("Uncompressed catalog payload references require equal stored and original length.");
        }
        if (!sourceContentFingerprint.equals(storedPayloadFingerprint)) {
            throw new IllegalArgumentException(
                    "Uncompressed catalog payload references require matching source and stored fingerprints.");
        }
    }

    static KappaCatalogPayloadReference fromRecord(final KappaSourcePayloadRecord record) {
        Objects.requireNonNull(record, "record");
        return new KappaCatalogPayloadReference(
                record.domainId(),
                record.generationId(),
                record.segmentId(),
                record.recordOrdinal(),
                record.payloadOffset(),
                record.storedLength(),
                record.originalLength(),
                record.versionStorageKind(),
                record.compressionKind(),
                record.sourceContentFingerprint(),
                record.storedPayloadFingerprint());
    }
}
