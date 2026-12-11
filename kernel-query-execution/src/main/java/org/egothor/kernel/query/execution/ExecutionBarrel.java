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

/**
 * Provisional storage-facing execution view of one immutable barrel snapshot.
 *
 * <p>The interface is a Gamma execution port. It provides the storage substrate for bound exact term
 * entries, live-document membership, scoped scoring statistics, and local hit identity without
 * exposing storage internals.</p>
 *
 * <p>Implementations represent an immutable snapshot. Methods are expected to be allocation-aware:
 * term binding may allocate one bound entry and cursor opening may allocate one cursor object, but
 * cursor traversal, live-doc checks, and scoring-statistics reads must not allocate per posting or
 * per hit. Field-length evidence is available only through
 * {@link ExecutionScoringStatistics#bindFieldLengthView(int, ExecutionFieldLengthView)}.</p>
 */
public interface ExecutionBarrel {

    /**
     * Returns the storage-assigned barrel identifier.
     *
     * @return non-negative barrel identifier
     */
    long barrelId();

    /**
     * Returns the generation of the immutable barrel represented by this view.
     *
     * @return non-negative barrel generation
     */
    long barrelGeneration();

    /**
     * Returns the exclusive upper bound for valid local document ids in this barrel.
     *
     * @return non-negative maximum local document count
     */
    int maxDoc();

    /**
     * Binds a structural field-term key to a barrel-local term entry.
     *
     * <p>The bound entry is the only current execution path for exact posting cursor opening and
     * TERM-scope document-frequency access. The returned entry is valid only for this immutable
     * barrel snapshot.</p>
     *
     * @param fieldId non-negative target field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return bound term entry, or an absent entry for a known miss
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    ExecutionTermEntry bindExactTerm(int fieldId, long termHashHigh, long termHashLow);

    /**
     * Returns whether a local document id is visible to the current snapshot.
     *
     * @param localDocId local document id to test
     * @return {@code true} when the document is live in this snapshot
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the barrel range
     */
    boolean isLive(int localDocId);

    /**
     * Opens a live-document predicate for candidates visited in nondecreasing local document order.
     * Each returned predicate belongs to one traversal of this pinned barrel. Concurrent traversals
     * must obtain separate predicates. The caller keeps the owning snapshot open during traversal.
     *
     * @return a predicate accepting valid barrel-local IDs, including repeated calls for the same ID
     * @implSpec The default implementation delegates to {@link #isLive(int)}.
     */
    default java.util.function.IntPredicate ascendingLiveDocs() {
        return this::isLive;
    }

    /**
     * Returns barrel-local physical scoring statistics for later scorer preparation.
     *
     * <p>Implementations must return authoritative scoped statistics. Missing or unsupported
     * statistics are represented by an unavailable statistics object and must fail closed when a
     * query path requires them.</p>
     *
     * @return scoring statistics view for this barrel
     */
    ExecutionScoringStatistics scoringStatistics();

    /**
     * Materializes a local hit identity through a primitive callback.
     *
     * <p>The callback is a placeholder for later G7/G9 result-materialization integration. It must
     * not perform scoring or top-N ordering.</p>
     *
     * @param localDocId local document id to materialize
     * @param sink callback receiving barrel and local document identity
     * @throws NullPointerException if {@code sink} is {@code null}
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the barrel range
     */
    void materializeLocalHit(int localDocId, ExecutionHitSink sink);
}
