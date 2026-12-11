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
 * Barrel-local scoring statistics access used by Gamma G9 scorer preparation.
 *
 * <p>The interface is a storage-neutral execution port. Implementations expose immutable
 * accumulator inputs for the physical barrel snapshot across field, term, and document-field
 * scopes. Statistics are not liveDocs-aware in first G9: deleted documents remain part of the
 * statistics until a replacement barrel is built from live survivors. G9 exact, Boolean, prefix,
 * phrase, and proximity scorer paths consume these methods during query/scorer preparation, not in
 * per-posting hot loops.</p>
 */
public interface ExecutionScoringStatistics {

    /**
     * Returns a fail-closed statistics view for storage that cannot provide scoring evidence.
     *
     * @return unavailable scoring statistics view
     */
    static ExecutionScoringStatistics unavailable() {
        return UnavailableExecutionScoringStatistics.INSTANCE;
    }

    /**
     * Returns BARREL-scope statistics root metadata.
     *
     * @return BARREL-scope statistics descriptor
     */
    ExecutionScoringBarrelStatistics barrelStatistics();

    /**
     * Returns barrel-local field statistics for a schema field.
     *
     * @param fieldId non-negative field identifier
     * @return field statistics status and accumulator inputs
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    ExecutionScoringFieldStatistics fieldStatistics(int fieldId);

    /**
     * Returns document-field profile metadata for one schema field.
     *
     * @param fieldId non-negative field identifier
     * @return document-field statistics profile descriptor
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    ExecutionDocumentFieldStatistics documentFieldStatistics(int fieldId);

    /**
     * Returns the exact physical document frequency for a structural field-term key when
     * available.
     *
     * <p>A return value of {@code 0} means the term is known to be absent from the barrel. A return
     * value of {@link ExecutionTermEntry#TERM_DOCUMENT_FREQUENCY_UNKNOWN} means the storage implementation cannot
     * provide authoritative term document frequency without unsupported work.</p>
     *
     * @param fieldId non-negative field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return non-negative physical document frequency, or
     *         {@link ExecutionTermEntry#TERM_DOCUMENT_FREQUENCY_UNKNOWN}
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    long termDocumentFrequency(int fieldId, long termHashHigh, long termHashLow);

    /**
     * Returns the physical document frequency from an already-bound term entry.
     *
     * <p>Scorer preparation should prefer this method when posting traversal has already bound the
     * same term entry. The default implementation reads the value directly from the entry and does not
     * perform a second storage lookup.</p>
     *
     * @param termEntry bound term entry
     * @return non-negative physical document frequency, {@code 0} for a miss, or
     *         {@link ExecutionTermEntry#TERM_DOCUMENT_FREQUENCY_UNKNOWN}
     * @throws NullPointerException if {@code termEntry} is {@code null}
     */
    default long termDocumentFrequency(final ExecutionTermEntry termEntry) {
        java.util.Objects.requireNonNull(termEntry, "termEntry");
        return termEntry.termDocumentFrequency();
    }

    /**
     * Binds a reusable field-length view for a supported document-field profile.
     *
     * <p>The binding step is scorer-preparation work. Implementations must resolve profile
     * compatibility here and return {@code false} for unsupported, absent, unavailable, or corrupt
     * evidence so callers can fail closed before posting traversal.</p>
     *
     * @param fieldId non-negative field identifier
     * @param target reusable target view owned by caller
     * @return {@code true} when a supported view was bound
     * @throws NullPointerException if {@code target} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    boolean bindFieldLengthView(int fieldId, ExecutionFieldLengthView target);

    /**
     * Binds a reusable scoring view for a field.
     *
     * <p>The default implementation supports the first Gamma G9b1 view,
     * {@link ExecutionScoringViewId#FIELD_LENGTH}, through {@link #bindFieldLengthView(int,
     * ExecutionFieldLengthView)}. Implementations may support additional view identities later, but
     * binding must remain preparation-time work.</p>
     *
     * @param fieldId non-negative field identifier
     * @param viewId requested semantic view identity
     * @param target caller-owned reusable target view
     * @return {@code true} when the requested view was bound
     * @throws NullPointerException if {@code viewId} or {@code target} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative or {@code target} cannot accept
     *         {@code viewId}
     */
    default boolean bindView(
            final int fieldId,
            final ExecutionScoringViewId viewId,
            final ExecutionScoringView target) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        java.util.Objects.requireNonNull(viewId, "viewId");
        java.util.Objects.requireNonNull(target, "target");
        if (target.viewId() != viewId) {
            throw new IllegalArgumentException("target view identity does not match requested view identity.");
        }
        if (viewId == ExecutionScoringViewId.FIELD_LENGTH && target instanceof ExecutionFieldLengthView fieldLengthView) {
            return bindFieldLengthView(fieldId, fieldLengthView);
        }
        target.clear();
        return false;
    }
}

final class UnavailableExecutionScoringStatistics implements ExecutionScoringStatistics {

    static final UnavailableExecutionScoringStatistics INSTANCE = new UnavailableExecutionScoringStatistics();

    private UnavailableExecutionScoringStatistics() {
    }

    @Override
    public ExecutionScoringBarrelStatistics barrelStatistics() {
        return ExecutionScoringBarrelStatistics.unavailable();
    }

    @Override
    public ExecutionScoringFieldStatistics fieldStatistics(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        return ExecutionScoringFieldStatistics.unavailable();
    }

    @Override
    public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        return ExecutionDocumentFieldStatistics.unavailable();
    }

    @Override
    public long termDocumentFrequency(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        return ExecutionTermEntry.TERM_DOCUMENT_FREQUENCY_UNKNOWN;
    }

    @Override
    public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        java.util.Objects.requireNonNull(target, "target");
        target.clear();
        return false;
    }
}
