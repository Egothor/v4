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

package org.egothor.kernel.analysis;

import java.util.Objects;
import java.util.Optional;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;

/**
 * Caller-owned bounded repository for standard bundled Radixor models.
 *
 * <p>The repository is a control-plane helper for analyzer setup. It wraps one
 * {@link RadixorModelRegistry} and does not maintain a second cache. Applications may use it to
 * create explicit bundled Radixor descriptors, inspect cached handles, load a handle without
 * populating the cache, or load and retain a standard bundled model for reuse across
 * {@link CompiledAnalyzerPlan#compile(org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor,
 * RadixorModelRegistry)} calls.</p>
 *
 * <p>Instances are thread-safe. All cache state is caller-owned and bounded by the capacity passed
 * to {@link #create(int)}. A capacity of zero disables cached repository loading while still
 * allowing {@link #loadUncached(RadixorBundledModel)} and {@link #asRegistry()} for ownerless
 * compile-time model resolution. When the cache is full, {@link #getOrLoadCached(RadixorBundledModel)}
 * fails before loading a new model; it does not evict existing handles. Already compiled analyzer
 * plans retain their resolved immutable trie state and are not affected by later repository
 * mutations.</p>
 *
 * <p>The repository performs no token processing and is never consulted by analyzer token loops.
 * Model identity remains descriptor-derived: the runtime handle object, repository object, cache
 * insertion order, and Java object identity do not contribute to {@code AnalyzerId}.</p>
 */
public final class RadixorBundledModelRepository {

    private final RadixorModelRegistry registry;

    private RadixorBundledModelRepository(final int maxCachedModels) {
        this.registry = RadixorModelRegistry.create(maxCachedModels);
    }

    /**
     * Creates a repository with a bounded bundled model cache.
     *
     * @param maxCachedModels maximum number of bundled model handles retained by this repository;
     *        zero disables cached loading
     * @return new caller-owned repository
     * @throws IllegalArgumentException if the capacity is negative or exceeds the implementation
     *         maximum
     */
    public static RadixorBundledModelRepository create(final int maxCachedModels) {
        return new RadixorBundledModelRepository(maxCachedModels);
    }

    /**
     * Returns the registry view owned by this repository.
     *
     * <p>The returned registry is the repository's only cache owner, not a copy. Passing it to
     * {@link CompiledAnalyzerPlan#compile(org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor,
     * RadixorModelRegistry)} lets compiled plans reuse handles retained by this repository during
     * plan compilation. The registry must not be used as a token-loop dependency.</p>
     *
     * @return caller-owned registry view
     */
    public RadixorModelRegistry asRegistry() {
        return this.registry;
    }

    /**
     * Creates the explicit descriptor for a standard bundled model.
     *
     * <p>This method expands the selected preset into explicit descriptor fields and does not load
     * a model or mutate the cache. The descriptor fingerprint is the pinned Radixor 2.2.2
     * {@code FrequencyTrie.getFingerprint()} value for the selected bundled model.</p>
     *
     * @param model standard bundled model
     * @param version stable Radixor filter descriptor version
     * @param maxAlternatives maximum number of stem candidates selected per token
     * @return explicit Radixor filter descriptor
     * @throws NullPointerException if {@code model} or {@code version} is {@code null}
     * @throws IllegalArgumentException if {@code version} is invalid or {@code maxAlternatives} is
     *         not positive
     */
    public TokenFilterDescriptor toTokenFilterDescriptor(
            final RadixorBundledModel model,
            final String version,
            final int maxAlternatives) {
        return Objects.requireNonNull(model, "model").toTokenFilterDescriptor(version, maxAlternatives);
    }

    /**
     * Finds a cached bundled model without loading or mutating repository state.
     *
     * @param model standard bundled model
     * @return cached handle, or {@link Optional#empty()} when the handle is not cached
     * @throws NullPointerException if {@code model} is {@code null}
     */
    public Optional<RadixorModelHandle> findCached(final RadixorBundledModel model) {
        return this.registry.findCachedBundledModel(Objects.requireNonNull(model, "model"));
    }

    /**
     * Loads a bundled model without adding it to the repository cache.
     *
     * <p>This method is intended for applications that want to own a custom cache or lifecycle. It
     * validates the loaded trie and returns an immutable handle whose fingerprint is obtained from
     * Radixor 2.2.2 {@code FrequencyTrie.getFingerprint()}.</p>
     *
     * @param model standard bundled model
     * @return immutable preloaded model handle
     * @throws NullPointerException if {@code model} is {@code null}
     * @throws IllegalArgumentException if the bundled model cannot be loaded or validated
     */
    public RadixorModelHandle loadUncached(final RadixorBundledModel model) {
        return RadixorModelRegistry.loadUncachedBundledModel(Objects.requireNonNull(model, "model"));
    }

    /**
     * Returns a cached bundled handle, loading and caching it when absent.
     *
     * <p>If the selected model is already cached, the cached handle is returned. If it is absent and
     * the repository cache has remaining capacity, the method loads, validates, caches, and returns
     * a new handle. If the cache is full, the method fails before loading a model. Loading failures
     * leave the cache unchanged.</p>
     *
     * @param model standard bundled model
     * @return cached or newly loaded immutable model handle
     * @throws NullPointerException if {@code model} is {@code null}
     * @throws IllegalStateException if the cache is disabled or full for a new model
     * @throws IllegalArgumentException if the bundled model cannot be loaded or validated
     */
    public RadixorModelHandle getOrLoadCached(final RadixorBundledModel model) {
        return this.registry.getOrLoadCachedBundledModel(Objects.requireNonNull(model, "model"));
    }

    /**
     * Returns the current number of cached bundled handles.
     *
     * @return cached model count
     */
    public int cachedModelCount() {
        return this.registry.bundledModelCount();
    }

    /**
     * Returns the maximum number of bundled handles this repository may cache.
     *
     * @return cache capacity
     */
    public int maxCachedModelCount() {
        return this.registry.maxBundledModelCount();
    }
}
