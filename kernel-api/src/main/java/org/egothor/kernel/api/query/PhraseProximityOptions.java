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

package org.egothor.kernel.api.query;

/**
 * Immutable phrase and proximity query policy for public query-string search.
 *
 * <p>Gamma G8 uses these values as caller-supplied soft limits for phrase and proximity parsing,
 * binding, diagnostics, positional verification, and reusable position-window sizing. Each soft
 * limit is bounded by a public hard maximum defined by this record. Implementations must fail
 * closed with safe query diagnostics when a phrase or proximity clause would exceed the effective
 * limits; they must not silently weaken phrase semantics, read positions for unrelated exact or
 * prefix paths, or perform full-scan negative execution.</p>
 *
 * <p>The options are intentionally resource-free. Constructing an instance does not bind fields,
 * open barrels, read positions, allocate execution workspaces, or inspect analyzers. Instances are
 * immutable and thread-safe and may be shared freely across concurrent searches.</p>
 *
 * <p>Gamma uses these options for public query-string phrase and proximity execution when the
 * active execution context provides positional evidence. Contexts that do not provide phrase,
 * proximity, or position-access services continue to fail closed with diagnostics.</p>
 *
 * @param maxPhraseProximityClausesPerQuery maximum phrase/proximity clauses allowed in one query;
 *        must be positive and at most {@link #HARD_MAX_PHRASE_PROXIMITY_CLAUSES_PER_QUERY}
 * @param maxRetainedPhraseProximityTermsPerQuery maximum retained phrase/proximity terms allowed
 *        across one query after query analysis; must be positive and at most
 *        {@link #HARD_MAX_RETAINED_PHRASE_PROXIMITY_TERMS_PER_QUERY}
 * @param maxRetainedTermsPerPhrase maximum retained terms allowed in one phrase after query
 *        analysis; must be positive and at most {@link #HARD_MAX_RETAINED_TERMS_PER_PHRASE}
 * @param maxDecodedPositionsPerQuery maximum decoded positions allowed during phrase/proximity
 *        verification for one query; must be positive and at most
 *        {@link #HARD_MAX_DECODED_POSITIONS_PER_QUERY}
 * @param maxVerifiedCandidatesPerQuery maximum candidate documents allowed to undergo positional
 *        verification for one query; must be positive and at most
 *        {@link #HARD_MAX_VERIFIED_CANDIDATES_PER_QUERY}
 * @param maxProximityDistance maximum accepted proximity distance {@code N}; zero is valid and
 *        means that only adjacent ordered proximity such as {@code [a 0 b]} is allowed; the value
 *        must be at most {@link #HARD_MAX_PROXIMITY_DISTANCE}
 * @param maxPhraseProximityDiagnosticsPerQuery maximum phrase/proximity diagnostics retained for
 *        one query; must be positive and at most
 *        {@link #HARD_MAX_PHRASE_PROXIMITY_DIAGNOSTICS_PER_QUERY}
 * @param positionWindowSize requested reusable primitive position window size; must be positive
 *        and at most {@link #HARD_MAX_POSITION_WINDOW_SIZE}
 */
public record PhraseProximityOptions(
        int maxPhraseProximityClausesPerQuery,
        int maxRetainedPhraseProximityTermsPerQuery,
        int maxRetainedTermsPerPhrase,
        int maxDecodedPositionsPerQuery,
        int maxVerifiedCandidatesPerQuery,
        int maxProximityDistance,
        int maxPhraseProximityDiagnosticsPerQuery,
        int positionWindowSize) {

    /** Hard maximum phrase/proximity clauses per query. */
    public static final int HARD_MAX_PHRASE_PROXIMITY_CLAUSES_PER_QUERY = 16;

    /** Hard maximum retained phrase/proximity terms per query after query analysis. */
    public static final int HARD_MAX_RETAINED_PHRASE_PROXIMITY_TERMS_PER_QUERY = 64;

    /** Hard maximum retained terms in a single phrase after query analysis. */
    public static final int HARD_MAX_RETAINED_TERMS_PER_PHRASE = 16;

    /** Hard maximum decoded positions per query. */
    public static final int HARD_MAX_DECODED_POSITIONS_PER_QUERY = 262_144;

    /** Hard maximum candidates verified positionally per query. */
    public static final int HARD_MAX_VERIFIED_CANDIDATES_PER_QUERY = 65_536;

    /** Hard maximum proximity distance parameter. */
    public static final int HARD_MAX_PROXIMITY_DISTANCE = 256;

    /** Hard maximum phrase/proximity diagnostics retained per query. */
    public static final int HARD_MAX_PHRASE_PROXIMITY_DIAGNOSTICS_PER_QUERY = 64;

    /** Hard maximum reusable primitive position window size. */
    public static final int HARD_MAX_POSITION_WINDOW_SIZE = 1024;

    /** Default phrase/proximity clauses per query. */
    public static final int DEFAULT_MAX_PHRASE_PROXIMITY_CLAUSES_PER_QUERY =
            HARD_MAX_PHRASE_PROXIMITY_CLAUSES_PER_QUERY;

    /** Default retained phrase/proximity terms per query after query analysis. */
    public static final int DEFAULT_MAX_RETAINED_PHRASE_PROXIMITY_TERMS_PER_QUERY =
            HARD_MAX_RETAINED_PHRASE_PROXIMITY_TERMS_PER_QUERY;

    /** Default retained terms in a single phrase after query analysis. */
    public static final int DEFAULT_MAX_RETAINED_TERMS_PER_PHRASE = HARD_MAX_RETAINED_TERMS_PER_PHRASE;

    /** Default decoded positions per query. */
    public static final int DEFAULT_MAX_DECODED_POSITIONS_PER_QUERY = HARD_MAX_DECODED_POSITIONS_PER_QUERY;

    /** Default candidates verified positionally per query. */
    public static final int DEFAULT_MAX_VERIFIED_CANDIDATES_PER_QUERY = HARD_MAX_VERIFIED_CANDIDATES_PER_QUERY;

    /** Default maximum proximity distance parameter. */
    public static final int DEFAULT_MAX_PROXIMITY_DISTANCE = HARD_MAX_PROXIMITY_DISTANCE;

    /** Default phrase/proximity diagnostics retained per query. */
    public static final int DEFAULT_MAX_PHRASE_PROXIMITY_DIAGNOSTICS_PER_QUERY =
            HARD_MAX_PHRASE_PROXIMITY_DIAGNOSTICS_PER_QUERY;

    /** Default reusable primitive position window size. */
    public static final int DEFAULT_POSITION_WINDOW_SIZE = 128;

    private static final PhraseProximityOptions DEFAULTS = new PhraseProximityOptions(
            DEFAULT_MAX_PHRASE_PROXIMITY_CLAUSES_PER_QUERY,
            DEFAULT_MAX_RETAINED_PHRASE_PROXIMITY_TERMS_PER_QUERY,
            DEFAULT_MAX_RETAINED_TERMS_PER_PHRASE,
            DEFAULT_MAX_DECODED_POSITIONS_PER_QUERY,
            DEFAULT_MAX_VERIFIED_CANDIDATES_PER_QUERY,
            DEFAULT_MAX_PROXIMITY_DISTANCE,
            DEFAULT_MAX_PHRASE_PROXIMITY_DIAGNOSTICS_PER_QUERY,
            DEFAULT_POSITION_WINDOW_SIZE);

    /**
     * Creates validated immutable phrase/proximity options.
     *
     * @throws IllegalArgumentException if a positive limit is zero or negative, if
     *         {@code maxProximityDistance} is negative, or if any soft limit exceeds its hard
     *         maximum
     */
    public PhraseProximityOptions {
        requirePositiveWithinHard(
                "maxPhraseProximityClausesPerQuery",
                maxPhraseProximityClausesPerQuery,
                HARD_MAX_PHRASE_PROXIMITY_CLAUSES_PER_QUERY);
        requirePositiveWithinHard(
                "maxRetainedPhraseProximityTermsPerQuery",
                maxRetainedPhraseProximityTermsPerQuery,
                HARD_MAX_RETAINED_PHRASE_PROXIMITY_TERMS_PER_QUERY);
        requirePositiveWithinHard(
                "maxRetainedTermsPerPhrase",
                maxRetainedTermsPerPhrase,
                HARD_MAX_RETAINED_TERMS_PER_PHRASE);
        requirePositiveWithinHard(
                "maxDecodedPositionsPerQuery",
                maxDecodedPositionsPerQuery,
                HARD_MAX_DECODED_POSITIONS_PER_QUERY);
        requirePositiveWithinHard(
                "maxVerifiedCandidatesPerQuery",
                maxVerifiedCandidatesPerQuery,
                HARD_MAX_VERIFIED_CANDIDATES_PER_QUERY);
        requireNonNegativeWithinHard(
                "maxProximityDistance",
                maxProximityDistance,
                HARD_MAX_PROXIMITY_DISTANCE);
        requirePositiveWithinHard(
                "maxPhraseProximityDiagnosticsPerQuery",
                maxPhraseProximityDiagnosticsPerQuery,
                HARD_MAX_PHRASE_PROXIMITY_DIAGNOSTICS_PER_QUERY);
        requirePositiveWithinHard(
                "positionWindowSize",
                positionWindowSize,
                HARD_MAX_POSITION_WINDOW_SIZE);
    }

    /**
     * Returns the default phrase/proximity policy.
     *
     * <p>The defaults match the documented G8 hard limits for query-wide phrase/proximity work
     * except for the reusable position window, whose default is {@code 128} and whose hard maximum
     * is {@code 1024}. The returned value is immutable and may be shared safely.</p>
     *
     * @return immutable default phrase/proximity options
     */
    public static PhraseProximityOptions defaults() {
        return DEFAULTS;
    }

    /**
     * Returns a copy with the supplied maximum proximity distance.
     *
     * <p>A distance of {@code 0} is valid and admits only adjacent ordered proximity. The receiver
     * is not modified.</p>
     *
     * @param distance maximum accepted proximity distance
     * @return immutable options with the supplied proximity distance
     * @throws IllegalArgumentException if {@code distance} is negative or greater than
     *         {@link #HARD_MAX_PROXIMITY_DISTANCE}
     */
    public PhraseProximityOptions withMaxProximityDistance(final int distance) {
        return new PhraseProximityOptions(
                this.maxPhraseProximityClausesPerQuery,
                this.maxRetainedPhraseProximityTermsPerQuery,
                this.maxRetainedTermsPerPhrase,
                this.maxDecodedPositionsPerQuery,
                this.maxVerifiedCandidatesPerQuery,
                distance,
                this.maxPhraseProximityDiagnosticsPerQuery,
                this.positionWindowSize);
    }

    /**
     * Returns a copy with the supplied phrase/proximity diagnostic cap.
     *
     * <p>The cap limits phrase/proximity diagnostics retained for one query. It does not
     * authorize unsafe disclosure of stored text, document content, or unbounded query excerpts.</p>
     *
     * @param count maximum retained phrase/proximity diagnostics
     * @return immutable options with the supplied diagnostic cap
     * @throws IllegalArgumentException if {@code count} is zero, negative, or greater than
     *         {@link #HARD_MAX_PHRASE_PROXIMITY_DIAGNOSTICS_PER_QUERY}
     */
    public PhraseProximityOptions withMaxPhraseProximityDiagnosticsPerQuery(final int count) {
        return new PhraseProximityOptions(
                this.maxPhraseProximityClausesPerQuery,
                this.maxRetainedPhraseProximityTermsPerQuery,
                this.maxRetainedTermsPerPhrase,
                this.maxDecodedPositionsPerQuery,
                this.maxVerifiedCandidatesPerQuery,
                this.maxProximityDistance,
                count,
                this.positionWindowSize);
    }

    /**
     * Returns a copy with the supplied reusable primitive position window size.
     *
     * <p>The receiver is not modified. Positional verification uses the value to size bounded
     * reusable primitive windows for query-local phrase/proximity verifier workspaces.</p>
     *
     * @param size requested window size
     * @return immutable options with the supplied position window size
     * @throws IllegalArgumentException if {@code size} is zero, negative, or greater than
     *         {@link #HARD_MAX_POSITION_WINDOW_SIZE}
     */
    public PhraseProximityOptions withPositionWindowSize(final int size) {
        return new PhraseProximityOptions(
                this.maxPhraseProximityClausesPerQuery,
                this.maxRetainedPhraseProximityTermsPerQuery,
                this.maxRetainedTermsPerPhrase,
                this.maxDecodedPositionsPerQuery,
                this.maxVerifiedCandidatesPerQuery,
                this.maxProximityDistance,
                this.maxPhraseProximityDiagnosticsPerQuery,
                size);
    }

    private static void requirePositiveWithinHard(final String name, final int value, final int hardMaximum) {
        if (value < 1) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        if (value > hardMaximum) {
            throw new IllegalArgumentException(name + " must not exceed hard maximum " + hardMaximum + ": "
                    + value);
        }
    }

    private static void requireNonNegativeWithinHard(final String name, final int value, final int hardMaximum) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be zero or positive: " + value);
        }
        if (value > hardMaximum) {
            throw new IllegalArgumentException(name + " must not exceed hard maximum " + hardMaximum + ": "
                    + value);
        }
    }
}
