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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.kernel.analysis.internal.RadixorModelLoader;
import org.egothor.kernel.analysis.internal.RadixorStemFilter;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;

/**
 * Caller-owned registry for Radixor model reuse during analyzer plan compilation.
 *
 * <p>The registry is a control-plane object. It is consulted only while compiling
 * {@link CompiledAnalyzerPlan} instances, never while tokenizing field values. It can retain a
 * bounded cache of descriptor-managed bundled Radixor models and a bounded set of caller-supplied
 * {@link RadixorModelHandle preloaded model handles}. The retained handles are immutable read-only
 * runtime payload and may be shared safely by compiled plans.</p>
 *
 * <p>Instances are thread-safe. Mutating and lookup operations synchronize on the registry object.
 * The registry owns no external I/O resources after model loading completes. It has no background
 * threads and no close method; releasing the registry releases its cached model references for
 * garbage collection when no compiled plans still reference them.</p>
 */
public final class RadixorModelRegistry {

    private static final int MAX_PRELOADED_MODELS = 64;
    private static final int MAX_BUNDLED_CACHE_MODELS = 32;

    private final int maxBundledModels;
    private final LinkedHashMap<ModelKey, RadixorModelHandle> bundledModels;
    private final LinkedHashMap<ModelKey, RadixorModelHandle> preloadedModels;
    private final ReentrantLock lock;

    private RadixorModelRegistry(final int maxBundledModels) {
        if (maxBundledModels < 0 || maxBundledModels > MAX_BUNDLED_CACHE_MODELS) {
            throw new IllegalArgumentException(
                    "maxBundledModels must be between 0 and "
                            + MAX_BUNDLED_CACHE_MODELS
                            + ": "
                            + maxBundledModels);
        }
        this.maxBundledModels = maxBundledModels;
        this.bundledModels = new LinkedHashMap<>();
        this.preloadedModels = new LinkedHashMap<>();
        this.lock = new ReentrantLock();
    }

    /**
     * Creates a registry with a bounded cache for descriptor-managed bundled Radixor models.
     *
     * @param maxBundledModels maximum number of bundled models retained by this registry; zero
     *        disables bundled-model caching while still allowing preloaded model registration
     * @return new caller-owned registry
     * @throws IllegalArgumentException if the cache bound is negative or exceeds the implementation
     *         maximum
     */
    public static RadixorModelRegistry create(final int maxBundledModels) {
        return new RadixorModelRegistry(maxBundledModels);
    }

    /**
     * Loads a standard bundled Radixor model without using or mutating any registry cache.
     *
     * @param model standard bundled model
     * @return immutable preloaded model handle
     * @throws NullPointerException if {@code model} is {@code null}
     * @throws IllegalArgumentException if the bundled model cannot be loaded or validated
     */
    public static RadixorModelHandle loadUncachedBundledModel(final RadixorBundledModel model) {
        Objects.requireNonNull(model, "model");
        return RadixorModelHandle.preloadBundledLanguage(
                model.analyzerLanguage(),
                model.modelIdentifier(),
                model.modelResource(),
                model.modelFingerprint(),
                model.reductionMode());
    }

    /**
     * Registers a caller-supplied preloaded Radixor model handle.
     *
     * <p>If an equivalent handle is already registered, this method is a no-op. A different handle
     * with the same stable descriptor identity replaces the previous handle because analyzer
     * identity is derived from the descriptor-visible fingerprint, not object identity.</p>
     *
     * @param handle immutable model handle to register
     * @throws NullPointerException if {@code handle} is {@code null}
     * @throws IllegalStateException if registering a new model would exceed the bounded preloaded
     *         model capacity
     */
    public void registerPreloadedModel(final RadixorModelHandle handle) {
        Objects.requireNonNull(handle, "handle");
        final ModelKey key = ModelKey.fromHandle(handle);
        this.lock.lock();
        try {
            if (!this.preloadedModels.containsKey(key) && this.preloadedModels.size() == MAX_PRELOADED_MODELS) {
                throw new IllegalStateException(
                        "Radixor preloaded model registry is full: " + MAX_PRELOADED_MODELS);
            }
            this.preloadedModels.put(key, handle);
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Returns the current number of retained bundled model handles.
     *
     * <p>This is a bounded control-plane diagnostic intended for tests and operator inspection. It
     * is not consulted during token processing.</p>
     *
     * @return bundled cache size
     */
    public int bundledModelCount() {
        this.lock.lock();
        try {
            return this.bundledModels.size();
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Returns the current number of registered preloaded model handles.
     *
     * @return preloaded registry size
     */
    public int preloadedModelCount() {
        this.lock.lock();
        try {
            return this.preloadedModels.size();
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Returns the configured bundled-model cache capacity.
     *
     * @return maximum retained bundled model count
     */
    public int maxBundledModelCount() {
        return this.maxBundledModels;
    }

    Optional<RadixorModelHandle> findCachedBundledModel(final RadixorBundledModel model) {
        final ModelKey key = ModelKey.fromBundledModel(Objects.requireNonNull(model, "model"));
        this.lock.lock();
        try {
            return Optional.ofNullable(this.bundledModels.get(key));
        } finally {
            this.lock.unlock();
        }
    }

    RadixorModelHandle getOrLoadCachedBundledModel(final RadixorBundledModel model) {
        final ModelKey key = ModelKey.fromBundledModel(Objects.requireNonNull(model, "model"));
        this.lock.lock();
        try {
            final RadixorModelHandle cached = this.bundledModels.get(key);
            if (cached != null) {
                return cached;
            }
            requireBundledCacheCapacityForMiss();
            final RadixorModelHandle loaded = loadUncachedBundledModel(model);
            this.bundledModels.put(key, loaded);
            return loaded;
        } finally {
            this.lock.unlock();
        }
    }

    RadixorStemFilter resolveFilter(
            final TokenFilterDescriptor filter,
            final int maxTokenUtf8Bytes,
            final int maxStemAlternatives) {
        this.lock.lock();
        try {
            final String modelKind = filter.options().get(TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION);
            final ModelKey key = ModelKey.fromDescriptor(filter);
            final RadixorModelHandle handle;
            if (TokenFilterDescriptor.RADIXOR_MODEL_KIND_BUNDLED_LANGUAGE.equals(modelKind)) {
                if (this.maxBundledModels == 0) {
                    handle = loadBundled(filter);
                } else {
                    final RadixorModelHandle cached = this.bundledModels.get(key);
                    if (cached != null) {
                        return cached.createFilter(maxTokenUtf8Bytes, maxStemAlternatives);
                    }
                    requireBundledCacheCapacityForMiss();
                    final RadixorModelHandle loaded = loadBundled(filter);
                    this.bundledModels.put(key, loaded);
                    handle = loaded;
                }
            } else if (TokenFilterDescriptor.RADIXOR_MODEL_KIND_PRELOADED_HANDLE.equals(modelKind)) {
                handle = this.preloadedModels.get(key);
                if (handle == null) {
                    throw new IllegalArgumentException(
                            "RADIXOR_STEM preloaded model descriptor has no matching registered model handle.");
                }
            } else {
                return RadixorModelLoader.loadUnsupportedModelKind(modelKind);
            }
            return handle.createFilter(maxTokenUtf8Bytes, maxStemAlternatives);
        } finally {
            this.lock.unlock();
        }
    }

    private static RadixorModelHandle loadBundled(final TokenFilterDescriptor filter) {
        final Map<String, String> options = filter.options();
        return RadixorModelHandle.preloadBundledLanguage(
                filter.language(),
                options.get(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION),
                options.get(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION),
                filter.fingerprint(),
                options.get(TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION));
    }

    private void requireBundledCacheCapacityForMiss() {
        if (this.maxBundledModels == 0) {
            throw new IllegalStateException("Radixor bundled model cache is disabled.");
        }
        if (this.bundledModels.size() == this.maxBundledModels) {
            throw new IllegalStateException(
                    "Radixor bundled model cache is full: " + this.maxBundledModels);
        }
    }

    private record ModelKey(
            String languageTag,
            String modelIdentifier,
            String modelResource,
            String modelFingerprint,
            String reductionMode) {

        private static ModelKey fromDescriptor(final TokenFilterDescriptor filter) {
            final Map<String, String> options = filter.options();
            return new ModelKey(
                    filter.language().tag(),
                    options.get(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION),
                    options.get(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION),
                    filter.fingerprint(),
                    options.get(TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION));
        }

        private static ModelKey fromHandle(final RadixorModelHandle handle) {
            return new ModelKey(
                    handle.language().tag(),
                    handle.modelIdentifier(),
                    handle.modelResource(),
                    handle.modelFingerprint(),
                    handle.reductionMode());
        }

        private static ModelKey fromBundledModel(final RadixorBundledModel model) {
            return new ModelKey(
                    model.analyzerLanguage().tag(),
                    model.modelIdentifier(),
                    model.modelResource(),
                    model.modelFingerprint(),
                    model.reductionMode());
        }
    }
}
