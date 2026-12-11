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

package org.egothor.kernel.resident.internal.persistence;

import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Bounded per-barrel binding for persistent local lexicon planning.
 *
 * <p>The binding is attached to one immutable reopened barrel. It may retain a mandatory
 * manifest-referenced local lexicon source, or it may lazily materialize and cache one owner-bound
 * lazy local lexicon source. This is not a global cache: its lifetime is the lifetime of the
 * reopened barrel object that owns it, and its maximum cardinality is one descriptor per barrel.</p>
 *
 * <p><strong>Thread safety:</strong> instances are thread-safe. The lazy source is installed with
 * atomic compare-and-set so concurrent first planners may race safely while all later planners
 * reuse the same validated source.</p>
 */
public final class ResidentPersistentLocalLexiconBinding {

    private final Path storageDirectory;
    private final ResidentPersistentEncodedBarrel owner;
    private final ResidentPersistentLocalLexiconSource mandatorySource;
    private final ResidentPersistentResourceBounds bounds;
    private final AtomicReference<ResidentPersistentLocalLexiconSource> lazySource;

    private ResidentPersistentLocalLexiconBinding(
            final Path storageDirectory,
            final ResidentPersistentEncodedBarrel owner,
            final ResidentPersistentLocalLexiconSource mandatorySource,
            final ResidentPersistentResourceBounds bounds) {
        this.storageDirectory = Objects.requireNonNull(storageDirectory, "storageDirectory");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.mandatorySource = mandatorySource;
        this.bounds = Objects.requireNonNull(bounds, "bounds");
        this.lazySource = new AtomicReference<>();
    }

    /**
     * Creates a binding for one reopened facade barrel.
     *
     * @param storageDirectory persistent storage root
     * @param barrel reopened persistent barrel
     * @param bounds resource bounds associated with the reopened state
     * @return per-barrel local lexicon binding
     * @throws NullPointerException if an argument is {@code null}
     */
    public static ResidentPersistentLocalLexiconBinding fromFacadeBarrel(
            final Path storageDirectory,
            final ResidentPersistentFacadeBarrel barrel,
            final ResidentPersistentResourceBounds bounds) {
        Objects.requireNonNull(barrel, "barrel");
        final ResidentPersistentBarrelFileReference ownerReference = new ResidentPersistentBarrelFileReference(
                barrel.barrelFileName(),
                barrel.barrelId(),
                barrel.barrelGeneration(),
                barrel.maxDoc(),
                barrel.barrelFileLength(),
                barrel.barrelChecksumCrc32c(),
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
        final ResidentPersistentEncodedBarrel owner = new ResidentPersistentEncodedBarrel(
                barrel.barrelId(),
                barrel.barrelGeneration(),
                barrel.postingIndex(),
                ownerReference,
                barrel.canonicalTermEvidence());
        return new ResidentPersistentLocalLexiconBinding(
                storageDirectory,
                owner,
                barrel.mandatoryLocalLexiconSource(),
                bounds);
    }

    /**
     * Returns the mandatory source if the active manifest references one.
     *
     * @return mandatory source, or {@code null} when the barrel has no mandatory local lexicon
     */
    public ResidentPersistentLocalLexiconSource mandatorySource() {
        return this.mandatorySource;
    }

    /**
     * Ensures a lazy owner-bound local lexicon source for this barrel.
     *
     * <p>If a source was already validated for this binding, the cached descriptor is reused
     * without re-running full source-evidence validation. Otherwise this method delegates to the
     * B8c3 materializer exactly once per successful binding and records the resulting source.</p>
     *
     * @return lazy local lexicon planning result
     */
    public ResidentPersistentLocalLexiconPlanResult ensureLazySource() {
        final ResidentPersistentLocalLexiconSource cached = this.lazySource.get();
        if (cached != null) {
            return ResidentPersistentLocalLexiconPlanResult.cached(cached);
        }
        final boolean mandatoryManifestReferenced = this.mandatorySource != null;
        final ResidentPersistentLazyLocalLexiconResult result = ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                this.storageDirectory,
                this.owner,
                mandatoryManifestReferenced,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                this.bounds);
        if (!result.available()) {
            return ResidentPersistentLocalLexiconPlanResult.unavailable(result.status(), result.message());
        }
        final ResidentPersistentLocalLexiconSource source =
                ResidentPersistentLocalLexiconSource.lazy(result.descriptor());
        if (this.lazySource.compareAndSet(null, source)) {
            return ResidentPersistentLocalLexiconPlanResult.available(source, result.status());
        }
        final ResidentPersistentLocalLexiconSource winner = this.lazySource.get();
        return ResidentPersistentLocalLexiconPlanResult.cached(winner);
    }
}
