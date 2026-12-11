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
 * Bounded reopened descriptor for one scalable Kappa catalog generation.
 */
final class KappaScalableDomainSnapshot {

    private final DocumentStoreDomainId domainId;
    private final KappaCatalogGenerationId generationId;
    private final KappaSha256Fingerprint policyFingerprint;
    private final KappaSha256Fingerprint rootFingerprint;
    private final KappaCatalogAccounting accounting;
    private final List<KappaCatalogPageDescriptor> directoryPageDescriptors;

    KappaScalableDomainSnapshot(
            final DocumentStoreDomainId domainId,
            final KappaCatalogGenerationId generationId,
            final KappaSha256Fingerprint policyFingerprint,
            final KappaSha256Fingerprint rootFingerprint,
            final KappaCatalogAccounting accounting,
            final List<KappaCatalogPageDescriptor> directoryPageDescriptors) {
        this.domainId = Objects.requireNonNull(domainId, "domainId");
        this.generationId = Objects.requireNonNull(generationId, "generationId");
        this.policyFingerprint = Objects.requireNonNull(policyFingerprint, "policyFingerprint");
        this.rootFingerprint = Objects.requireNonNull(rootFingerprint, "rootFingerprint");
        this.accounting = Objects.requireNonNull(accounting, "accounting");
        this.directoryPageDescriptors = List.copyOf(Objects.requireNonNull(
                directoryPageDescriptors,
                "directoryPageDescriptors"));
        if (this.directoryPageDescriptors.size() > KappaScalableCatalogFormat.ROOT_DIRECTORY_DESCRIPTOR_COUNT) {
            throw new IllegalArgumentException("Kappa catalog root descriptor count is outside the supported bound.");
        }
        for (final KappaCatalogPageDescriptor descriptor : this.directoryPageDescriptors) {
            if (!descriptor.domainId().equals(this.domainId)
                    || !descriptor.selectingGenerationId().equals(this.generationId)
                    || descriptor.slot() != KappaCatalogPageDescriptor.DIRECTORY_SLOT) {
                throw new IllegalArgumentException("Kappa catalog root page descriptor is inconsistent.");
            }
        }
    }

    DocumentStoreDomainId domainId() {
        return domainId;
    }

    KappaCatalogGenerationId generationId() {
        return generationId;
    }

    KappaSha256Fingerprint policyFingerprint() {
        return policyFingerprint;
    }

    KappaSha256Fingerprint rootFingerprint() {
        return rootFingerprint;
    }

    KappaCatalogAccounting accounting() {
        return accounting;
    }

    List<KappaCatalogPageDescriptor> directoryPageDescriptors() {
        return directoryPageDescriptors;
    }

    KappaCatalogPageDescriptor directoryPageDescriptor(
            final KappaCatalogPageKind kind,
            final int bucket) {
        Objects.requireNonNull(kind, "kind");
        for (final KappaCatalogPageDescriptor descriptor : directoryPageDescriptors) {
            if (descriptor.kind() == kind && descriptor.bucket() == bucket) {
                return descriptor;
            }
        }
        return null;
    }

    @Override
    public boolean equals(final Object candidate) {
        if (this == candidate) {
            return true;
        }
        if (!(candidate instanceof KappaScalableDomainSnapshot other)) {
            return false;
        }
        return domainId.equals(other.domainId)
                && generationId.equals(other.generationId)
                && policyFingerprint.equals(other.policyFingerprint)
                && rootFingerprint.equals(other.rootFingerprint)
                && accounting.equals(other.accounting)
                && directoryPageDescriptors.equals(other.directoryPageDescriptors);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                domainId,
                generationId,
                policyFingerprint,
                rootFingerprint,
                accounting,
                directoryPageDescriptors);
    }

    @Override
    public String toString() {
        return "KappaScalableDomainSnapshot[domainId="
                + domainId
                + ", generationId="
                + generationId
                + ", accounting="
                + accounting
                + ", directoryPageDescriptorCount="
                + directoryPageDescriptors.size()
                + ']';
    }
}
