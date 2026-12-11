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

package org.egothor.kernel.query.execution;

import java.util.Objects;

/**
 * Explicit execution context for query-string binding and execution.
 *
 * <p>The context carries prefix-related services that must be associated with the same pinned
 * snapshot used for posting execution. The {@link PrefixExpansionContext} is itself an
 * {@link ExecutionSnapshot}, so Gamma G7f prefix Boolean execution consumes accepted term
 * identities and snapshot-order barrel participation without relying on hidden {@code instanceof}
 * coupling between a plain snapshot and an unrelated prefix port.</p>
 *
 * <p>The prefix normalizer and phrase/proximity normalizer are separate from exact-term
 * normalization because those atoms have stricter binding contracts. Prefix atoms are executable
 * only when query analysis produces exactly one compatible canonical prefix. Phrase/proximity
 * atoms use a whole-clause analyzer-owner port so query execution does not split phrase text,
 * perform analyzer transformations, or call exact normalization once per retained token. Public
 * phrase/proximity execution additionally requires an explicit {@link ExecutionPositionalSnapshot}
 * tied to the same pinned reader snapshot and barrel order as the posting execution snapshot. The
 * query execution layer still owns AST interpretation, Boolean execution, scoring, positive-anchor
 * validation, and top-N retention; resident and other storage implementations use this context
 * only to provide snapshot-bound query-analysis and position-access services.</p>
 *
 * <p>Instances are immutable, thread-safe when their supplied services are thread-safe, and
 * resource-free. The context does not own or close the supplied snapshot; callers remain
 * responsible for the concrete snapshot lifecycle.</p>
 */
public final class QueryStringExecutionContext {

    private final PrefixExpansionContext prefixExpansionContext;
    private final PrefixNormalizer prefixNormalizer;
    private final PhraseProximityNormalizer phraseProximityNormalizer;
    private final ExecutionPositionalSnapshot positionalSnapshot;

    /**
     * Creates an explicit query-string execution context.
     *
     * @param prefixExpansionContext snapshot-bound prefix expansion context
     * @param prefixNormalizer prefix atom normalization adapter
     * @throws NullPointerException if an argument is {@code null}
     */
    public QueryStringExecutionContext(
            final PrefixExpansionContext prefixExpansionContext,
            final PrefixNormalizer prefixNormalizer) {
        this.prefixExpansionContext = Objects.requireNonNull(prefixExpansionContext, "prefixExpansionContext");
        this.prefixNormalizer = Objects.requireNonNull(prefixNormalizer, "prefixNormalizer");
        this.phraseProximityNormalizer = null;
        this.positionalSnapshot = null;
    }

    /**
     * Creates an explicit query-string execution context with phrase/proximity binding support.
     *
     * @param prefixExpansionContext snapshot-bound prefix expansion context
     * @param prefixNormalizer prefix atom normalization adapter
     * @param phraseProximityNormalizer whole-clause phrase/proximity normalization adapter
     * @throws NullPointerException if {@code prefixExpansionContext}, {@code prefixNormalizer}, or
     *         {@code phraseProximityNormalizer} is {@code null}
     */
    public QueryStringExecutionContext(
            final PrefixExpansionContext prefixExpansionContext,
            final PrefixNormalizer prefixNormalizer,
            final PhraseProximityNormalizer phraseProximityNormalizer) {
        this.prefixExpansionContext = Objects.requireNonNull(prefixExpansionContext, "prefixExpansionContext");
        this.prefixNormalizer = Objects.requireNonNull(prefixNormalizer, "prefixNormalizer");
        this.phraseProximityNormalizer = Objects.requireNonNull(
                phraseProximityNormalizer,
                "phraseProximityNormalizer");
        this.positionalSnapshot = null;
    }

    /**
     * Creates an explicit query-string execution context with phrase/proximity execution support.
     *
     * <p>The positional snapshot must be backed by the same pinned reader snapshot and barrel order
     * as {@code prefixExpansionContext}. This constructor validates observable barrel count,
     * barrel identifier, barrel generation, and {@code maxDoc} alignment so accidental mismatches
     * fail before execution, but it does not open position access. Position access remains lazy and
     * is opened only when a bound phrase/proximity leaf is evaluated.</p>
     *
     * @param prefixExpansionContext snapshot-bound prefix expansion context
     * @param prefixNormalizer prefix atom normalization adapter
     * @param phraseProximityNormalizer whole-clause phrase/proximity normalization adapter
     * @param positionalSnapshot explicit positional access snapshot for phrase/proximity execution
     * @throws NullPointerException if any argument is {@code null}
     * @throws IllegalArgumentException if the posting and positional snapshots are not aligned by
     *         barrel count, barrel identity, generation, and {@code maxDoc}
     */
    public QueryStringExecutionContext(
            final PrefixExpansionContext prefixExpansionContext,
            final PrefixNormalizer prefixNormalizer,
            final PhraseProximityNormalizer phraseProximityNormalizer,
            final ExecutionPositionalSnapshot positionalSnapshot) {
        this.prefixExpansionContext = Objects.requireNonNull(prefixExpansionContext, "prefixExpansionContext");
        this.prefixNormalizer = Objects.requireNonNull(prefixNormalizer, "prefixNormalizer");
        this.phraseProximityNormalizer = Objects.requireNonNull(
                phraseProximityNormalizer,
                "phraseProximityNormalizer");
        this.positionalSnapshot = Objects.requireNonNull(positionalSnapshot, "positionalSnapshot");
        validateAlignedSnapshots(this.prefixExpansionContext, this.positionalSnapshot);
    }

    /**
     * Returns the snapshot used for exact posting execution.
     *
     * @return snapshot-bound prefix expansion context as an execution snapshot
     */
    public ExecutionSnapshot snapshot() {
        return this.prefixExpansionContext;
    }

    /**
     * Returns the snapshot-bound prefix expansion context.
     *
     * @return prefix expansion context
     */
    public PrefixExpansionContext prefixExpansionContext() {
        return this.prefixExpansionContext;
    }

    /**
     * Returns the prefix atom normalization adapter.
     *
     * @return prefix normalizer
     */
    public PrefixNormalizer prefixNormalizer() {
        return this.prefixNormalizer;
    }

    /**
     * Returns whether this context carries a phrase/proximity normalizer.
     *
     * @return {@code true} when phrase/proximity binding services are available; otherwise
     *         {@code false}
     */
    public boolean hasPhraseProximityNormalizer() {
        return this.phraseProximityNormalizer != null;
    }

    /**
     * Returns the phrase/proximity normalization adapter, if present.
     *
     * <p>The method returns {@code null} when this source-compatible context was created before the
     * Gamma G8 phrase/proximity binding port was supplied. Callers must check
     * {@link #hasPhraseProximityNormalizer()} before invoking the returned adapter.</p>
     *
     * @return phrase/proximity normalizer, or {@code null} when phrase/proximity services are not
     *         present
     */
    public PhraseProximityNormalizer phraseProximityNormalizer() {
        return this.phraseProximityNormalizer;
    }

    /**
     * Returns whether this context carries an explicit positional execution snapshot.
     *
     * <p>A present positional snapshot only declares that phrase/proximity execution may open
     * position access if the bound query contains positional clauses. Exact and prefix-only
     * execution must not open position access merely because this method returns {@code true}.</p>
     *
     * @return {@code true} when positional execution services are available; otherwise
     *         {@code false}
     */
    public boolean hasPositionalSnapshot() {
        return this.positionalSnapshot != null;
    }

    /**
     * Returns the explicit positional execution snapshot, if present.
     *
     * <p>The method returns {@code null} when this source-compatible context does not carry
     * position-access services. Callers must check {@link #hasPositionalSnapshot()} before invoking
     * the returned adapter.</p>
     *
     * @return positional execution snapshot, or {@code null} when phrase/proximity execution is not
     *         available
     */
    public ExecutionPositionalSnapshot positionalSnapshot() {
        return this.positionalSnapshot;
    }

    private static void validateAlignedSnapshots(
            final ExecutionSnapshot postingSnapshot,
            final ExecutionSnapshot positionSnapshot) {
        final int barrelCount = postingSnapshot.barrelCount();
        if (barrelCount != positionSnapshot.barrelCount()) {
            throw new IllegalArgumentException("Positional snapshot barrel count must match posting snapshot.");
        }
        for (int index = 0; index < barrelCount; index++) {
            final ExecutionBarrel postingBarrel = postingSnapshot.barrel(index);
            final ExecutionBarrel positionBarrel = positionSnapshot.barrel(index);
            if (postingBarrel.barrelId() != positionBarrel.barrelId()
                    || postingBarrel.barrelGeneration() != positionBarrel.barrelGeneration()
                    || postingBarrel.maxDoc() != positionBarrel.maxDoc()) {
                throw new IllegalArgumentException(
                        "Positional snapshot barrel identity must match posting snapshot at ordinal " + index + ".");
            }
        }
    }
}
