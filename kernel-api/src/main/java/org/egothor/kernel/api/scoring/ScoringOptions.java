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

package org.egothor.kernel.api.scoring;

import java.util.Objects;

/**
 * Immutable scoring configuration for search requests.
 *
 * <p>This record is a public control-plane contract. It selects one of the kernel's built-in
 * scoring models and carries model parameters for the supported Gamma G9 exact, Boolean, prefix,
 * phrase, and proximity scoring paths where the selected built-in model applies.
 * Instances do not hold resolved scorer objects, posting cursors, statistics snapshots, document
 * metadata, callbacks, plugin handles, native resources, or mutable execution workspaces.</p>
 *
 * <p>The default Gamma G9 contract is BM25 with {@code k1 = 1.2} and {@code b = 0.75}. Missing
 * statistics required by BM25 or TF-IDF must fail closed when those models are executed; the kernel
 * must not silently fall back to the older G7 baseline score, a constant-length assumption, or a
 * no-IDF formula unless the caller explicitly selects a model whose contract permits that
 * behavior.</p>
 *
 * <p>Instances are immutable, thread-safe, and resource-free. Construction validates parameter
 * ranges only; it does not inspect barrels, open snapshots, compute statistics, or allocate scorer
 * workspaces. User-defined per-hit scoring callbacks are intentionally not part of this API because
 * arbitrary callbacks in posting or scoring hot loops would violate the kernel's data-plane
 * invariants.</p>
 *
 * @param model built-in scoring model; must not be {@code null}
 * @param bm25K1 BM25 term-frequency saturation parameter; must be finite and greater than
 *        {@code 0.0}
 * @param bm25B BM25 field-length normalization parameter; must be finite and in the closed range
 *        {@code [0.0, 1.0]}
 */
public record ScoringOptions(
        ScoringModel model,
        double bm25K1,
        double bm25B) {

    /**
     * Default BM25 {@code k1} parameter used by {@link #defaults()}.
     */
    public static final double DEFAULT_BM25_K1 = 1.2D;

    /**
     * Default BM25 {@code b} parameter used by {@link #defaults()}.
     */
    public static final double DEFAULT_BM25_B = 0.75D;

    private static final ScoringOptions DEFAULTS =
            new ScoringOptions(ScoringModel.BM25, DEFAULT_BM25_K1, DEFAULT_BM25_B);

    /**
     * Creates validated immutable scoring options.
     *
     * @param model built-in scoring model; must not be {@code null}
     * @param bm25K1 BM25 term-frequency saturation parameter; must be finite and greater than
     *        {@code 0.0}
     * @param bm25B BM25 field-length normalization parameter; must be finite and in the closed
     *        range {@code [0.0, 1.0]}
     * @throws NullPointerException if {@code model} is {@code null}
     * @throws IllegalArgumentException if a BM25 parameter is outside its valid range
     */
    public ScoringOptions {
        model = Objects.requireNonNull(model, "model");
        validateBm25K1(bm25K1);
        validateBm25B(bm25B);
    }

    /**
     * Returns the default Gamma G9 scoring contract.
     *
     * <p>The returned options select {@link ScoringModel#BM25} with {@link #DEFAULT_BM25_K1} and
     * {@link #DEFAULT_BM25_B}. The value is immutable and may be shared freely between requests.</p>
     *
     * @return immutable default scoring options
     */
    public static ScoringOptions defaults() {
        return DEFAULTS;
    }

    /**
     * Returns BM25 scoring options with explicit parameters.
     *
     * @param k1 BM25 term-frequency saturation parameter; must be finite and greater than
     *        {@code 0.0}
     * @param b BM25 field-length normalization parameter; must be finite and in the closed range
     *        {@code [0.0, 1.0]}
     * @return immutable BM25 scoring options
     * @throws IllegalArgumentException if a BM25 parameter is outside its valid range
     */
    public static ScoringOptions bm25(final double k1, final double b) {
        return new ScoringOptions(ScoringModel.BM25, k1, b);
    }

    /**
     * Returns TF-IDF scoring options.
     *
     * <p>The BM25 parameter accessors retain their default values so callers can switch models
     * without losing a valid BM25 configuration. The parameters have no semantic effect while
     * {@link #model()} is {@link ScoringModel#TF_IDF}.</p>
     *
     * @return immutable TF-IDF scoring options
     */
    public static ScoringOptions tfIdf() {
        return new ScoringOptions(ScoringModel.TF_IDF, DEFAULT_BM25_K1, DEFAULT_BM25_B);
    }

    /**
     * Returns Boolean/filter scoring options.
     *
     * <p>The BM25 parameter accessors retain their default values so callers can switch models
     * without losing a valid BM25 configuration. The parameters have no semantic effect while
     * {@link #model()} is {@link ScoringModel#BOOLEAN_FILTER}.</p>
     *
     * @return immutable Boolean/filter scoring options
     */
    public static ScoringOptions booleanFilter() {
        return new ScoringOptions(ScoringModel.BOOLEAN_FILTER, DEFAULT_BM25_K1, DEFAULT_BM25_B);
    }

    /**
     * Returns a copy with the supplied scoring model.
     *
     * @param scoringModel built-in scoring model; must not be {@code null}
     * @return immutable scoring options
     * @throws NullPointerException if {@code scoringModel} is {@code null}
     */
    public ScoringOptions withModel(final ScoringModel scoringModel) {
        return new ScoringOptions(scoringModel, this.bm25K1, this.bm25B);
    }

    /**
     * Returns a copy with explicit BM25 parameters.
     *
     * @param k1 BM25 term-frequency saturation parameter; must be finite and greater than
     *        {@code 0.0}
     * @param b BM25 field-length normalization parameter; must be finite and in the closed range
     *        {@code [0.0, 1.0]}
     * @return immutable scoring options
     * @throws IllegalArgumentException if a BM25 parameter is outside its valid range
     */
    public ScoringOptions withBm25Parameters(final double k1, final double b) {
        return new ScoringOptions(this.model, k1, b);
    }

    private static void validateBm25K1(final double value) {
        if (!Double.isFinite(value) || value <= 0.0D) {
            throw new IllegalArgumentException("bm25K1 must be finite and greater than 0.0: " + value);
        }
    }

    private static void validateBm25B(final double value) {
        if (!Double.isFinite(value) || value < 0.0D || value > 1.0D) {
            throw new IllegalArgumentException("bm25B must be finite and in the range [0.0, 1.0]: " + value);
        }
    }
}
