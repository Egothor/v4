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
import org.egothor.kernel.analysis.internal.RadixorModelLoader;
import org.egothor.kernel.analysis.internal.RadixorStemFilter;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.egothor.stemmer.FrequencyTrie;
import org.egothor.stemmer.ReductionMode;
import org.egothor.stemmer.WordTraversalDirection;

/**
 * Immutable handle for a preloaded Radixor stemming model.
 *
 * <p>A handle is runtime payload for {@link CompiledAnalyzerPlan} compilation. It owns a resolved
 * read-only Radixor trie and stable descriptor-visible identity metadata, but it does not define
 * analyzer compatibility by Java object identity. Analyzer identity is derived from the
 * {@link TokenFilterDescriptor} supplied by the caller; compilation accepts this handle only when
 * its language, model identifier, logical resource identifier, reduction mode, and Radixor
 * trie-provided fingerprint match the descriptor exactly.</p>
 *
 * <p>Instances are immutable and thread-safe after construction. The underlying Radixor trie is
 * treated as immutable read-only state and may be shared by multiple compiled analyzer plans. The
 * class owns no file handle, memory mapping, thread, or closeable resource after construction.</p>
 *
 * <p>Callers that want to prepare models during application bootstrap can create handles through
 * the provided factory methods and pass them to a {@link RadixorModelRegistry} used during analyzer
 * plan compilation. Factories accepting {@link FrequencyTrie} expose the Radixor runtime type only
 * from {@code kernel-analysis}; {@code kernel-api} remains descriptor-only and Radixor-free.</p>
 */
public final class RadixorModelHandle {

    private final AnalyzerLanguage language;
    private final String modelIdentifier;
    private final String modelResource;
    private final String modelFingerprint;
    private final String reductionMode;
    private final FrequencyTrie<String> trie;
    private final WordTraversalDirection traversalDirection;

    RadixorModelHandle(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String modelResource,
            final String reductionMode,
            final FrequencyTrie<String> trie) {
        this(language, modelIdentifier, modelResource, null, reductionMode, trie);
    }

    RadixorModelHandle(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String modelResource,
            final String expectedFingerprint,
            final String reductionMode,
            final FrequencyTrie<String> trie) {
        this.language = Objects.requireNonNull(language, "language");
        this.modelIdentifier = RadixorModelLoader.requireStableModelText(modelIdentifier, "modelIdentifier");
        this.modelResource = RadixorModelLoader.requireStableModelText(modelResource, "modelResource");
        RadixorModelLoader.requirePortableResourceIdentifier(this.modelResource);
        this.reductionMode = RadixorModelLoader.requireStableModelText(reductionMode, "reductionMode");
        this.trie = Objects.requireNonNull(trie, "trie");
        this.traversalDirection = trie.traversalDirection();
        RadixorModelLoader.validateModelMetadata(this.trie.metadata(), ReductionMode.valueOf(this.reductionMode));
        this.modelFingerprint = RadixorModelLoader.fingerprintTrie(this.trie);
        if (expectedFingerprint != null) {
            final String assertion = TokenFilterDescriptor.radixorStemPreloadedModel(
                    "1",
                    language,
                    expectedFingerprint,
                    this.modelIdentifier,
                    this.modelResource,
                    1,
                    this.reductionMode).fingerprint();
            if (!this.modelFingerprint.equals(assertion)) {
                throw new IllegalArgumentException(
                        "Radixor preloaded model fingerprint assertion does not match trie fingerprint.");
            }
        }
    }

    /**
     * Loads a bundled Radixor language model now and returns it as a reusable preloaded model
     * handle.
     *
     * <p>The returned handle uses {@link FrequencyTrie#getFingerprint()} as its model fingerprint.
     * The resource identifier is a portable classpath resource name from Radixor's bundled model
     * set, not a local filesystem path.</p>
     *
     * @param language analyzer language associated with the model
     * @param modelIdentifier stable Radixor bundled language identifier, for example {@code US_UK}
     * @param modelResource bundled Radixor classpath resource identifier
     * @param reductionMode stable Radixor reduction mode name
     * @return immutable preloaded model handle
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if descriptor text is invalid, the language is unsupported,
     *         or the model cannot be loaded
     */
    public static RadixorModelHandle preloadBundledLanguage(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String modelResource,
            final String reductionMode) {
        final FrequencyTrie<String> trie = RadixorModelLoader.loadBundledTrie(
                language,
                modelIdentifier,
                modelResource,
                reductionMode);
        return new RadixorModelHandle(
                language,
                modelIdentifier,
                modelResource,
                reductionMode,
                trie);
    }

    /**
     * Loads a bundled Radixor language model now and verifies its trie fingerprint against an
     * explicit compatibility assertion.
     *
     * <p>The supplied fingerprint is a manual assertion, not an override. The method fails if the
     * assertion differs from {@link FrequencyTrie#getFingerprint()} on the loaded trie.</p>
     *
     * @param language analyzer language associated with the model
     * @param modelIdentifier stable Radixor bundled language identifier, for example {@code US_UK}
     * @param modelResource bundled Radixor classpath resource identifier
     * @param modelFingerprint expected SHA-256 fingerprint of the bundled model trie
     * @param reductionMode stable Radixor reduction mode name
     * @return immutable preloaded model handle
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if descriptor text is invalid, the fingerprint does not
     *         match, the language is unsupported, or the model cannot be loaded
     */
    public static RadixorModelHandle preloadBundledLanguage(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String modelResource,
            final String modelFingerprint,
            final String reductionMode) {
        final FrequencyTrie<String> trie = RadixorModelLoader.loadBundledTrie(
                language,
                modelIdentifier,
                modelResource,
                modelFingerprint,
                reductionMode);
        return new RadixorModelHandle(
                language,
                modelIdentifier,
                modelResource,
                modelFingerprint,
                reductionMode,
                trie);
    }

    /**
     * Creates a preloaded model handle from a caller-supplied immutable Radixor trie.
     *
     * <p>The trie is retained directly and is not cloned. Callers must supply a trie that is safe
     * for concurrent read-only use for at least as long as any compiled analyzer plan that uses this
     * handle. The handle obtains the model fingerprint from {@link FrequencyTrie#getFingerprint()}
     * during construction; no token processing path recomputes or consults the fingerprint.</p>
     *
     * @param language analyzer language associated with the model
     * @param modelIdentifier stable caller-assigned model identifier
     * @param modelResource stable portable logical model resource identifier
     * @param reductionMode stable Radixor reduction mode name
     * @param trie immutable Radixor trie to retain as runtime payload
     * @return immutable preloaded model handle
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if descriptor text is invalid, model metadata is
     *         incompatible, or Radixor exposes an invalid trie fingerprint
     */
    public static RadixorModelHandle preloadTrie(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String modelResource,
            final String reductionMode,
            final FrequencyTrie<String> trie) {
        return new RadixorModelHandle(
                language,
                modelIdentifier,
                modelResource,
                reductionMode,
                trie);
    }

    /**
     * Creates a preloaded model handle and verifies its Radixor-provided fingerprint.
     *
     * <p>The supplied fingerprint is a compatibility assertion. It must match
     * {@link FrequencyTrie#getFingerprint()} exactly after canonicalization and never overrides the
     * trie-provided fingerprint.</p>
     *
     * @param language analyzer language associated with the model
     * @param modelIdentifier stable caller-assigned model identifier
     * @param modelResource stable portable logical model resource identifier
     * @param modelFingerprint expected SHA-256 fingerprint of the trie
     * @param reductionMode stable Radixor reduction mode name
     * @param trie immutable Radixor trie to retain as runtime payload
     * @return immutable preloaded model handle
     * @throws NullPointerException if a required reference is {@code null}
     * @throws IllegalArgumentException if descriptor text is invalid, model metadata is
     *         incompatible, Radixor exposes an invalid trie fingerprint, or the assertion does not
     *         match the trie fingerprint
     */
    public static RadixorModelHandle preloadTrieWithFingerprintAssertion(
            final AnalyzerLanguage language,
            final String modelIdentifier,
            final String modelResource,
            final String modelFingerprint,
            final String reductionMode,
            final FrequencyTrie<String> trie) {
        return new RadixorModelHandle(
                language,
                modelIdentifier,
                modelResource,
                modelFingerprint,
                reductionMode,
                trie);
    }

    /**
     * Creates a Radixor filter descriptor matching this preloaded model handle.
     *
     * <p>The descriptor includes this handle's Radixor-provided fingerprint and all behavior
     * affecting E2b Radixor adapter policy fields. The returned descriptor is immutable and can be
     * stored in an analyzer profile; the runtime handle itself remains payload supplied through a
     * {@link RadixorModelRegistry} at compile time.</p>
     *
     * @param version stable Radixor filter descriptor version
     * @param maxAlternatives maximum number of Radixor alternatives selected per token
     * @return descriptor matching this preloaded model handle
     * @throws NullPointerException if {@code version} is {@code null}
     * @throws IllegalArgumentException if {@code version} is invalid or {@code maxAlternatives} is
     *         not positive
     */
    public TokenFilterDescriptor toTokenFilterDescriptor(final String version, final int maxAlternatives) {
        return TokenFilterDescriptor.radixorStemPreloadedModel(
                version,
                this.language,
                this.modelFingerprint,
                this.modelIdentifier,
                this.modelResource,
                maxAlternatives,
                this.reductionMode);
    }

    /**
     * Returns the language associated with this model.
     *
     * @return analyzer language
     */
    public AnalyzerLanguage language() {
        return this.language;
    }

    /**
     * Returns the stable model identifier.
     *
     * @return model identifier
     */
    public String modelIdentifier() {
        return this.modelIdentifier;
    }

    /**
     * Returns the stable logical resource identifier.
     *
     * @return logical model resource identifier
     */
    public String modelResource() {
        return this.modelResource;
    }

    /**
     * Returns the deterministic model fingerprint.
     *
     * @return model fingerprint
     */
    public String modelFingerprint() {
        return this.modelFingerprint;
    }

    /**
     * Returns the Radixor reduction mode name associated with this model.
     *
     * @return reduction mode name
     */
    public String reductionMode() {
        return this.reductionMode;
    }

    RadixorStemFilter createFilter(final int maxTokenUtf8Bytes, final int maxStemAlternatives) {
        return new RadixorStemFilter(this.trie, this.traversalDirection, maxTokenUtf8Bytes, maxStemAlternatives);
    }

    FrequencyTrie<String> trie() {
        return this.trie;
    }

    WordTraversalDirection traversalDirection() {
        return this.traversalDirection;
    }

    boolean matches(
            final AnalyzerLanguage expectedLanguage,
            final String expectedModelIdentifier,
            final String expectedModelResource,
            final String expectedModelFingerprint,
            final String expectedReductionMode) {
        return this.language.equals(expectedLanguage)
                && this.modelIdentifier.equals(expectedModelIdentifier)
                && this.modelResource.equals(expectedModelResource)
                && this.modelFingerprint.equals(expectedModelFingerprint)
                && this.reductionMode.equals(expectedReductionMode);
    }
}
