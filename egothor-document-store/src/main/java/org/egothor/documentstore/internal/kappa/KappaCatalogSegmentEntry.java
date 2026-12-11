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
 * Immutable entry in a Kappa domain generation segment directory.
 *
 * @param domainId owning document-store domain
 * @param catalogGenerationId Kappa catalog generation that selects this entry
 * @param segmentOwnerGenerationId Kappa catalog generation recorded in the sealed source segment artifact
 * @param segmentId referenced sealed source segment id
 * @param fileName deterministic sealed source segment artifact file name
 * @param artifactLength sealed source segment artifact byte length
 * @param recordCount number of payload records declared by the source segment
 * @param segmentFormatVersion source segment artifact format version
 * @param segmentFingerprint SHA-256 fingerprint covering the sealed source segment
 * @param domainBindingFingerprint SHA-256 domain binding recorded in the catalog entry
 */
record KappaCatalogSegmentEntry(
        DocumentStoreDomainId domainId,
        KappaCatalogGenerationId catalogGenerationId,
        KappaCatalogGenerationId segmentOwnerGenerationId,
        KappaSourceSegmentId segmentId,
        String fileName,
        long artifactLength,
        int recordCount,
        int segmentFormatVersion,
        KappaSha256Fingerprint segmentFingerprint,
        KappaSha256Fingerprint domainBindingFingerprint) {

    KappaCatalogSegmentEntry {
        domainId = Objects.requireNonNull(domainId, "domainId");
        catalogGenerationId = Objects.requireNonNull(catalogGenerationId, "catalogGenerationId");
        segmentOwnerGenerationId = Objects.requireNonNull(segmentOwnerGenerationId, "segmentOwnerGenerationId");
        segmentId = Objects.requireNonNull(segmentId, "segmentId");
        final String safeFileName = Objects.requireNonNull(fileName, "fileName");
        final KappaSourceSegmentFileName parsedFileName = KappaSourceSegmentId.parseFileName(safeFileName);
        if (!parsedFileName.ownerGenerationId().equals(segmentOwnerGenerationId)
                || !parsedFileName.segmentId().equals(segmentId)) {
            throw new IllegalArgumentException("Catalog segment entry file name does not match segment binding.");
        }
        fileName = parsedFileName.fileName();
        if (artifactLength <= 0L || artifactLength > KappaSourceSegmentFormat.MAX_SEGMENT_LENGTH) {
            throw new IllegalArgumentException("Catalog segment entry artifact length is outside the supported bound.");
        }
        if (recordCount <= 0 || recordCount > KappaSourceSegmentFormat.MAX_RECORD_COUNT) {
            throw new IllegalArgumentException("Catalog segment entry record count is outside the supported bound.");
        }
        if (segmentFormatVersion != KappaSourceSegmentFormat.FORMAT_VERSION) {
            throw new IllegalArgumentException("Catalog segment entry source segment format version is unsupported.");
        }
        segmentFingerprint = Objects.requireNonNull(segmentFingerprint, "segmentFingerprint");
        domainBindingFingerprint = Objects.requireNonNull(domainBindingFingerprint, "domainBindingFingerprint");
        final KappaSha256Fingerprint expectedDomainBinding = KappaSha256Fingerprint.fromBytes(
                KappaCatalogFormat.domainBindingBytes(domainId));
        if (!domainBindingFingerprint.equals(expectedDomainBinding)) {
            throw new IllegalArgumentException("Catalog segment entry domain binding is inconsistent.");
        }
    }

    static KappaCatalogSegmentEntry fromDescriptor(final KappaSourceSegmentDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        return fromDescriptor(descriptor.generationId(), descriptor);
    }

    static KappaCatalogSegmentEntry fromDescriptor(
            final KappaCatalogGenerationId catalogGenerationId,
            final KappaSourceSegmentDescriptor descriptor) {
        Objects.requireNonNull(catalogGenerationId, "catalogGenerationId");
        Objects.requireNonNull(descriptor, "descriptor");
        return new KappaCatalogSegmentEntry(
                descriptor.domainId(),
                catalogGenerationId,
                descriptor.generationId(),
                descriptor.segmentId(),
                descriptor.fileName(),
                descriptor.totalLength(),
                descriptor.records().size(),
                KappaSourceSegmentFormat.FORMAT_VERSION,
                descriptor.segmentFingerprint(),
                KappaSha256Fingerprint.fromBytes(KappaCatalogFormat.domainBindingBytes(descriptor.domainId())));
    }
}
