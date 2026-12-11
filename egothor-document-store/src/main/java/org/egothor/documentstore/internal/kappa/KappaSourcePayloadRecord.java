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
 * Immutable descriptor for one raw source payload record inside a sealed Kappa source segment.
 *
 * @param domainId owning document-store domain
 * @param generationId owning Kappa catalog generation
 * @param segmentId owning source segment artifact
 * @param recordOrdinal zero-based record ordinal inside the segment
 * @param payloadOffset byte offset relative to the segment payload region
 * @param storedLength stored byte length
 * @param originalLength original uncompressed byte length
 * @param versionStorageKind storage representation kind
 * @param compressionKind compression kind; this slice supports only {@link KappaCompressionKind#NONE}
 * @param sourceContentFingerprint SHA-256 fingerprint of original source bytes
 * @param storedPayloadFingerprint SHA-256 fingerprint of stored bytes
 */
record KappaSourcePayloadRecord(
        DocumentStoreDomainId domainId,
        KappaCatalogGenerationId generationId,
        KappaSourceSegmentId segmentId,
        int recordOrdinal,
        long payloadOffset,
        long storedLength,
        long originalLength,
        KappaVersionStorageKind versionStorageKind,
        KappaCompressionKind compressionKind,
        KappaSha256Fingerprint sourceContentFingerprint,
        KappaSha256Fingerprint storedPayloadFingerprint) {

    KappaSourcePayloadRecord {
        domainId = Objects.requireNonNull(domainId, "domainId");
        generationId = Objects.requireNonNull(generationId, "generationId");
        segmentId = Objects.requireNonNull(segmentId, "segmentId");
        recordOrdinal = KappaValidation.validateNonNegativeInt(recordOrdinal, "recordOrdinal");
        payloadOffset = KappaValidation.validateNonNegativeLong(payloadOffset, "payloadOffset");
        storedLength = KappaValidation.validateNonNegativeLong(storedLength, "storedLength");
        originalLength = KappaValidation.validateNonNegativeLong(originalLength, "originalLength");
        KappaValidation.validateExtent(payloadOffset, storedLength, "source segment payload extent");
        versionStorageKind = Objects.requireNonNull(versionStorageKind, "versionStorageKind");
        compressionKind = Objects.requireNonNull(compressionKind, "compressionKind");
        sourceContentFingerprint = Objects.requireNonNull(sourceContentFingerprint, "sourceContentFingerprint");
        storedPayloadFingerprint = Objects.requireNonNull(storedPayloadFingerprint, "storedPayloadFingerprint");
        if (versionStorageKind != KappaVersionStorageKind.FULL_PAYLOAD) {
            throw new IllegalArgumentException("Source segment payload records support only full-payload storage.");
        }
        if (compressionKind != KappaCompressionKind.NONE) {
            throw new IllegalArgumentException("Source segment payload records currently support only uncompressed bytes.");
        }
        if (storedLength != originalLength) {
            throw new IllegalArgumentException("Uncompressed source segment records require equal stored and original length.");
        }
        if (!sourceContentFingerprint.equals(storedPayloadFingerprint)) {
            throw new IllegalArgumentException(
                    "Uncompressed source segment records require matching source and stored fingerprints.");
        }
    }
}
