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
 * Bounded payload-location descriptor for later Kappa segment, pack, container, or spill records.
 *
 * @param domainId owning document-store domain
 * @param containerId owning segment, pack, container, or spill artifact id
 * @param containerKind physical Kappa-owned container kind
 * @param versionStorageKind logical version storage representation
 * @param compressionKind storage compression representation
 * @param offset byte offset inside the container
 * @param storedLength stored byte length inside the container
 * @param uncompressedLength logical uncompressed payload length
 * @param contentFingerprint SHA-256 fingerprint of the canonical content or reconstructed version
 * @param storedRepresentationFingerprint SHA-256 fingerprint of the stored representation bytes
 */
record KappaPayloadReference(
        DocumentStoreDomainId domainId,
        KappaSegmentId containerId,
        KappaPayloadContainerKind containerKind,
        KappaVersionStorageKind versionStorageKind,
        KappaCompressionKind compressionKind,
        long offset,
        long storedLength,
        long uncompressedLength,
        KappaSha256Fingerprint contentFingerprint,
        KappaSha256Fingerprint storedRepresentationFingerprint) {

    KappaPayloadReference {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(containerId, "containerId");
        Objects.requireNonNull(containerKind, "containerKind");
        Objects.requireNonNull(versionStorageKind, "versionStorageKind");
        Objects.requireNonNull(compressionKind, "compressionKind");
        offset = KappaValidation.validateNonNegativeLong(offset, "offset");
        storedLength = KappaValidation.validateNonNegativeLong(storedLength, "storedLength");
        uncompressedLength = KappaValidation.validateNonNegativeLong(uncompressedLength, "uncompressedLength");
        KappaValidation.validateExtent(offset, storedLength, "payload extent");
        Objects.requireNonNull(contentFingerprint, "contentFingerprint");
        Objects.requireNonNull(storedRepresentationFingerprint, "storedRepresentationFingerprint");
        if (containerKind == KappaPayloadContainerKind.LARGE_OBJECT_SPILL && offset != 0L) {
            throw new IllegalArgumentException("large-object spill payload references must start at offset zero.");
        }
        if (versionStorageKind == KappaVersionStorageKind.LARGE_OBJECT_SPILL
                && containerKind != KappaPayloadContainerKind.LARGE_OBJECT_SPILL) {
            throw new IllegalArgumentException("large-object spill versions must use a spill container.");
        }
    }
}
