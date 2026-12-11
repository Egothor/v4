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
 * Immutable descriptor for one catalog directory or leaf page artifact.
 *
 * @param domainId owning document-store domain
 * @param selectingGenerationId generation whose root selects this descriptor
 * @param ownerGenerationId generation that published the immutable page artifact
 * @param kind logical catalog page kind
 * @param bucket deterministic first-level bucket
 * @param slot deterministic second-level slot, or {@code -1} for directory pages
 * @param entryCount number of entries encoded in the page
 * @param entryLength fixed entry width
 * @param artifactLength page artifact byte length
 * @param fileName deterministic page artifact file name
 * @param pageFingerprint SHA-256 fingerprint of the page artifact
 */
record KappaCatalogPageDescriptor(
        DocumentStoreDomainId domainId,
        KappaCatalogGenerationId selectingGenerationId,
        KappaCatalogGenerationId ownerGenerationId,
        KappaCatalogPageKind kind,
        int bucket,
        int slot,
        int entryCount,
        int entryLength,
        long artifactLength,
        String fileName,
        KappaSha256Fingerprint pageFingerprint) {

    static final int DIRECTORY_SLOT = -1;

    KappaCatalogPageDescriptor {
        domainId = Objects.requireNonNull(domainId, "domainId");
        selectingGenerationId = Objects.requireNonNull(selectingGenerationId, "selectingGenerationId");
        ownerGenerationId = Objects.requireNonNull(ownerGenerationId, "ownerGenerationId");
        kind = Objects.requireNonNull(kind, "kind");
        bucket = KappaValidation.validateNonNegativeInt(bucket, "bucket");
        if (bucket >= KappaScalableCatalogFormat.BUCKET_COUNT) {
            throw new IllegalArgumentException("Kappa catalog page bucket is outside the supported bound.");
        }
        if (slot < DIRECTORY_SLOT || slot >= KappaScalableCatalogFormat.SLOT_COUNT) {
            throw new IllegalArgumentException("Kappa catalog page slot is outside the supported bound.");
        }
        entryCount = KappaValidation.validateNonNegativeInt(entryCount, "entryCount");
        if (entryLength <= 0) {
            throw new IllegalArgumentException("entryLength must be positive.");
        }
        if (artifactLength <= 0L) {
            throw new IllegalArgumentException("artifactLength must be positive.");
        }
        fileName = validateFileName(Objects.requireNonNull(fileName, "fileName"));
        pageFingerprint = Objects.requireNonNull(pageFingerprint, "pageFingerprint");
        final int expectedEntryLength = slot == DIRECTORY_SLOT
                ? KappaScalableCatalogFormat.PAGE_DESCRIPTOR_ENTRY_LENGTH
                : kind.entryLength();
        if (entryLength != expectedEntryLength) {
            throw new IllegalArgumentException("Kappa catalog page descriptor entry length is inconsistent.");
        }
        if (!fileName.equals(fileName(ownerGenerationId, kind, bucket, slot))) {
            throw new IllegalArgumentException("Kappa catalog page descriptor file name is inconsistent.");
        }
    }

    KappaCatalogPageDescriptor reselectedBy(final KappaCatalogGenerationId generationId) {
        return new KappaCatalogPageDescriptor(
                domainId,
                generationId,
                ownerGenerationId,
                kind,
                bucket,
                slot,
                entryCount,
                entryLength,
                artifactLength,
                fileName,
                pageFingerprint);
    }

    static String fileName(
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot) {
        Objects.requireNonNull(ownerGenerationId, "ownerGenerationId");
        Objects.requireNonNull(kind, "kind");
        final String slotPart = slot == DIRECTORY_SLOT ? "dir" : pad4(slot);
        return "catalog-page-g" + pad20(ownerGenerationId.sequence())
                + "-k" + pad2(kind.code())
                + "-b" + pad2(bucket)
                + "-s" + slotPart
                + ".kpcp";
    }

    private static String validateFileName(final String candidate) {
        if (candidate.isEmpty()
                || candidate.indexOf('/') >= 0
                || candidate.indexOf('\\') >= 0
                || candidate.startsWith(".")
                || candidate.startsWith("gdb")
                || candidate.startsWith(".gdb")) {
            throw new IllegalArgumentException("Kappa catalog page file name is unsafe.");
        }
        return candidate;
    }

    private static String pad2(final int value) {
        if (value < 0 || value > 99) {
            throw new IllegalArgumentException("Kappa catalog page two-digit field is outside the supported bound.");
        }
        if (value < 10) {
            return "0" + value;
        }
        return Integer.toString(value);
    }

    private static String pad20(final long value) {
        final char[] chars = new char[20];
        long remaining = value;
        for (int index = chars.length - 1; index >= 0; index--) {
            chars[index] = (char) ('0' + (remaining % 10L));
            remaining /= 10L;
        }
        if (remaining != 0L) {
            throw new IllegalArgumentException("Kappa catalog page generation sequence is outside the supported bound.");
        }
        return new String(chars);
    }

    private static String pad4(final int value) {
        if (value < 0 || value > 9999) {
            throw new IllegalArgumentException("Kappa catalog page four-digit field is outside the supported bound.");
        }
        if (value < 10) {
            return "000" + value;
        }
        if (value < 100) {
            return "00" + value;
        }
        if (value < 1000) {
            return "0" + value;
        }
        return Integer.toString(value);
    }
}
