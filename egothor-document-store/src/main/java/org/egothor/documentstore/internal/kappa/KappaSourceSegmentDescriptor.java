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

import java.util.List;
import java.util.Objects;

/**
 * Immutable descriptor for a validated sealed Kappa source segment artifact.
 *
 * @param domainId owning document-store domain
 * @param generationId owning Kappa catalog generation
 * @param segmentId source segment artifact id
 * @param fileName deterministic artifact file name
 * @param totalLength artifact byte length
 * @param payloadRegionOffset absolute file offset of the payload region
 * @param payloadRegionLength payload region byte length
 * @param segmentFingerprint SHA-256 fingerprint covering the complete sealed segment
 * @param records ordered payload record descriptors
 */
record KappaSourceSegmentDescriptor(
        DocumentStoreDomainId domainId,
        KappaCatalogGenerationId generationId,
        KappaSourceSegmentId segmentId,
        String fileName,
        long totalLength,
        long payloadRegionOffset,
        long payloadRegionLength,
        KappaSha256Fingerprint segmentFingerprint,
        List<KappaSourcePayloadRecord> records) {

    KappaSourceSegmentDescriptor {
        domainId = Objects.requireNonNull(domainId, "domainId");
        generationId = Objects.requireNonNull(generationId, "generationId");
        segmentId = Objects.requireNonNull(segmentId, "segmentId");
        final KappaSourceSegmentFileName parsedFileName = KappaSourceSegmentId.parseFileName(
                Objects.requireNonNull(fileName, "fileName"));
        if (!parsedFileName.ownerGenerationId().equals(generationId) || !parsedFileName.segmentId().equals(segmentId)) {
            throw new IllegalArgumentException("Source segment descriptor file name does not match segment binding.");
        }
        fileName = parsedFileName.fileName();
        totalLength = KappaValidation.validateNonNegativeLong(totalLength, "totalLength");
        payloadRegionOffset = KappaValidation.validateNonNegativeLong(payloadRegionOffset, "payloadRegionOffset");
        payloadRegionLength = KappaValidation.validateNonNegativeLong(payloadRegionLength, "payloadRegionLength");
        KappaValidation.validateExtent(payloadRegionOffset, payloadRegionLength, "source segment payload region");
        segmentFingerprint = Objects.requireNonNull(segmentFingerprint, "segmentFingerprint");
        Objects.requireNonNull(records, "records");
        if (records.isEmpty()) {
            throw new IllegalArgumentException("Source segment descriptor must contain at least one payload record.");
        }
        records = List.copyOf(records);
        if (payloadRegionOffset + payloadRegionLength > totalLength) {
            throw new IllegalArgumentException("Source segment payload region must fit inside the artifact.");
        }
        for (int index = 0; index < records.size(); index++) {
            final KappaSourcePayloadRecord record = records.get(index);
            if (record.recordOrdinal() != index) {
                throw new IllegalArgumentException("Source segment records must use sequential ordinals.");
            }
            if (!record.domainId().equals(domainId)
                    || !record.generationId().equals(generationId)
                    || !record.segmentId().equals(segmentId)) {
                throw new IllegalArgumentException("Source segment record binding is inconsistent.");
            }
            if (record.payloadOffset() + record.storedLength() > payloadRegionLength) {
                throw new IllegalArgumentException("Source segment record must fit inside the payload region.");
            }
            if (index > 0) {
                final KappaSourcePayloadRecord previous = records.get(index - 1);
                if (record.payloadOffset() < previous.payloadOffset() + previous.storedLength()) {
                    throw new IllegalArgumentException("Source segment records must not overlap.");
                }
            }
        }
    }

    KappaSourcePayloadRecord record(final int ordinal) {
        if (ordinal < 0 || ordinal >= records.size()) {
            throw new IllegalArgumentException("Source segment record ordinal is outside the segment record count.");
        }
        return records.get(ordinal);
    }
}
