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
import java.util.Optional;
import org.egothor.kernel.api.query.PhraseProximityOptions;

final class PhraseProximityExecutionContext implements AutoCloseable {

    private final ExecutionPositionalSnapshot snapshot;
    private final PhraseProximityOptions options;
    private final PhraseProximityVerificationBudget budget;
    private final BarrelScope scope = new BarrelScope();
    private Optional<ExecutionPositionAccess> access = Optional.empty();
    private Optional<PhraseProximityVerifier> verifier = Optional.empty();
    private int activeOrdinal = -1;
    private final int clauseCount;
    private final int retainedTermSlotCount;
    private boolean closed;
    private RuntimeException cleanupFailure;

    PhraseProximityExecutionContext(
            final ExecutionPositionalSnapshot snapshot,
            final PhraseProximityOptions options,
            final int clauseCount,
            final int retainedTermSlotCount) {
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.options = Objects.requireNonNull(options, "options");
        if (clauseCount < 0) {
            throw new IllegalArgumentException("clauseCount must be non-negative: " + clauseCount);
        }
        if (retainedTermSlotCount < 0) {
            throw new IllegalArgumentException("retainedTermSlotCount must be non-negative: " + retainedTermSlotCount);
        }
        if (retainedTermSlotCount > this.options.maxRetainedTermsPerPhrase()) {
            throw new IllegalArgumentException("retainedTermSlotCount exceeds options maximum: "
                    + retainedTermSlotCount);
        }
        this.clauseCount = clauseCount;
        this.retainedTermSlotCount = retainedTermSlotCount;
        this.budget = new PhraseProximityVerificationBudget(this.options);
    }

    /** Per-barrel lifetime for serial snapshot execution, reusable after close. */
    final class BarrelScope implements AutoCloseable {
        @Override
        public void close() {
            final Optional<ExecutionPositionAccess> completed = access;
            access = Optional.empty();
            verifier = Optional.empty();
            activeOrdinal = -1;
            completed.ifPresent(ExecutionPositionAccess::close);
        }
    }

    BarrelScope enterBarrel(final int barrelOrdinal) {
        ensureOpen();
        Objects.checkIndex(barrelOrdinal, this.snapshot.barrelCount());
        if (this.activeOrdinal != barrelOrdinal) {
            this.scope.close();
            this.activeOrdinal = barrelOrdinal;
        }
        return this.scope;
    }

    PhraseProximityVerifier verifier(final int barrelOrdinal) {
        enterBarrel(barrelOrdinal);
        if (this.verifier.isEmpty()) {
            final ExecutionPositionAccess opened = this.snapshot.openPositionAccess(barrelOrdinal);
            this.access = Optional.of(opened);
            this.verifier = Optional.of(new PhraseProximityVerifier(opened, this.options, this.clauseCount,
                    this.budget, this.retainedTermSlotCount));
        }
        return this.verifier.orElseThrow();
    }

    int verifiedCandidates() {
        return this.budget.verifiedCandidates();
    }

    int decodedPositions() {
        return this.budget.decodedPositions();
    }

    PhraseProximityVerificationStatus budgetStatus() {
        return this.budget.status();
    }

    /** Releases the failed barrel now so cleanup cannot replace its primary verification status. */
    // A provider can throw any unchecked exception while closing. Preserve the typed primary
    // result across that SPI boundary and expose a separate safe cleanup diagnostic.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    static ExactBooleanExecutionResult finishFailure(final PhraseProximityExecutionContext context,
            final ExactBooleanExecutionResult primary) {
        if (context != null) {
            try {
                context.scope.close();
            } catch (final RuntimeException exception) {
                context.cleanupFailure = exception;
            }
        }
        return primary;
    }

    boolean cleanupFailed() {
        return this.cleanupFailure != null;
    }

    private void ensureOpen() {
        if (this.closed) {
            throw new IllegalStateException("Phrase/proximity execution context is closed.");
        }
    }

    @Override
    public void close() {
        this.closed = true;
        this.scope.close();
    }

    static int retainedTermSlotCount(final BoundExactBooleanQuery query) {
        Objects.requireNonNull(query, "query");
        return query.maxPhraseProximityRetainedTermCount();
    }

    static int clauseCount(final BoundExactBooleanQuery query) {
        Objects.requireNonNull(query, "query");
        return query.phraseProximityClauseCount();
    }

    static PhraseProximityExecutionContext forQuery(
            final ExecutionPositionalSnapshot snapshot,
            final PhraseProximityOptions options,
            final BoundExactBooleanQuery query) {
        return new PhraseProximityExecutionContext(
                snapshot,
                options,
                clauseCount(query),
                retainedTermSlotCount(query));
    }

    int retainedTermSlotCount() {
        return this.retainedTermSlotCount;
    }

    int clauseCount() {
        return this.clauseCount;
    }

    int openedAccessCount() {
        return this.access.isEmpty() ? 0 : 1;
    }
}
