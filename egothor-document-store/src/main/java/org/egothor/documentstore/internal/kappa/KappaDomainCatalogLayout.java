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

import java.nio.file.Path;
import java.util.Objects;

/**
 * Deterministic Kappa-owned filesystem layout for one document-store domain catalog.
 */
record KappaDomainCatalogLayout(KappaStorageRoot storageRoot, DocumentStoreDomainId domainId, Path domainRoot) {

    KappaDomainCatalogLayout {
        storageRoot = Objects.requireNonNull(storageRoot, "storageRoot");
        domainId = Objects.requireNonNull(domainId, "domainId");
        domainRoot = Objects.requireNonNull(domainRoot, "domainRoot").normalize();
        if (!domainRoot.startsWith(storageRoot.root())) {
            throw new IllegalArgumentException("domainRoot must remain under the document-store root.");
        }
    }

    static KappaDomainCatalogLayout forDefaultRoot(
            final KappaStorageRoot storageRoot,
            final DocumentStoreDomainId domainId) {
        Objects.requireNonNull(storageRoot, "storageRoot");
        Objects.requireNonNull(domainId, "domainId");
        return new KappaDomainCatalogLayout(storageRoot, domainId, storageRoot.defaultDomainRoot(domainId));
    }

    Path currentPointerFile() {
        return domainRoot.resolve("current");
    }

    Path generationsDirectory() {
        return domainRoot.resolve("generations");
    }

    Path segmentsDirectory() {
        return domainRoot.resolve("segments");
    }

    Path catalogPagesDirectory() {
        return domainRoot.resolve("catalog-pages");
    }

    Path generationFile(final KappaCatalogGenerationId generationId) {
        Objects.requireNonNull(generationId, "generationId");
        return generationFile(generationId.fileName());
    }

    Path generationFile(final String fileName) {
        final KappaCatalogGenerationId generationId = KappaCatalogGenerationId.parseFileName(fileName);
        final Path target = generationsDirectory().resolve(generationId.fileName()).normalize();
        if (!target.startsWith(generationsDirectory())) {
            throw new IllegalArgumentException("Catalog generation file name must not escape generations directory.");
        }
        return target;
    }

    Path stagingDirectory() {
        return domainRoot.resolve("staging");
    }

    Path generationStagingFile(final KappaCatalogGenerationId generationId) {
        Objects.requireNonNull(generationId, "generationId");
        return stagingDirectory().resolve(generationId.fileName() + ".staging");
    }

    Path catalogPageFile(final KappaCatalogPageDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        return catalogPageFile(descriptor.fileName());
    }

    Path catalogPageFile(final String fileName) {
        final Path target = catalogPagesDirectory().resolve(fileName).normalize();
        if (!target.startsWith(catalogPagesDirectory()) || fileName.indexOf('/') >= 0 || fileName.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("Catalog page file name must not escape catalog-pages directory.");
        }
        return target;
    }

    Path catalogPageStagingFile(
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaCatalogPageKind kind,
            final int bucket,
            final int slot) {
        return stagingDirectory().resolve(KappaCatalogPageDescriptor.fileName(ownerGenerationId, kind, bucket, slot)
                + ".staging");
    }

    Path currentStagingFile() {
        return stagingDirectory().resolve("current.staging");
    }

    Path sourceSegmentFile(
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaSourceSegmentId segmentId) {
        Objects.requireNonNull(ownerGenerationId, "ownerGenerationId");
        Objects.requireNonNull(segmentId, "segmentId");
        return sourceSegmentFile(segmentId.fileName(ownerGenerationId));
    }

    Path sourceSegmentFile(final String fileName) {
        final KappaSourceSegmentFileName parsedFileName = KappaSourceSegmentId.parseFileName(fileName);
        final Path target = segmentsDirectory().resolve(parsedFileName.fileName()).normalize();
        if (!target.startsWith(segmentsDirectory())) {
            throw new IllegalArgumentException("Source segment file name must not escape segments directory.");
        }
        return target;
    }

    Path sourceSegmentStagingFile(
            final KappaCatalogGenerationId ownerGenerationId,
            final KappaSourceSegmentId segmentId) {
        Objects.requireNonNull(ownerGenerationId, "ownerGenerationId");
        Objects.requireNonNull(segmentId, "segmentId");
        return stagingDirectory().resolve(segmentId.fileName(ownerGenerationId) + ".staging");
    }
}
