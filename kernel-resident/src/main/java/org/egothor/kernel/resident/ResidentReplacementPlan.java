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

package org.egothor.kernel.resident;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable replacement plan derived from current manifest state.
 *
 * <p>Plans are deterministic with respect to the provided state and include source barrel ids,
 * replacement strategy shape, and zero-live handling policy for fully deleted source barrels.</p>
 */
final class ResidentReplacementPlan {

    /**
     * Manifest generation expected when this plan is applied.
     */
    private final long expectedBaseGeneration;
    /**
     * Next barrel id to allocate for replacement output.
     */
    private final long expectedNextBarrelId;
    /**
     * Replacement kind (compaction versus merge).
     */
    private final ResidentReplacementKind kind;
    /**
     * Maximum number of source barrels the replacement pipeline should consume.
     */
    private final int maxInputBarrels;
    /**
     * Policy for handling all-deleted source barrels.
     */
    private final ResidentZeroLiveReplacementPolicy zeroLivePolicy;
    /**
     * Source barrel identifiers selected for replacement.
     */
    private final long[] inputBarrelIds;

    /**
     * Creates a validated replacement plan.
     *
     * @param expectedBaseGeneration manifest generation expected by the plan publisher
     * @param expectedNextBarrelId next barrel id reserved for replacement output
     * @param kind replacement operation kind
     * @param maxInputBarrels maximum number of source barrels allowed
     * @param zeroLivePolicy policy for fully deleted source barrels
     * @param inputBarrelIds selected source barrel ids
     */
    ResidentReplacementPlan(
            final long expectedBaseGeneration,
            final long expectedNextBarrelId,
            final ResidentReplacementKind kind,
            final int maxInputBarrels,
            final ResidentZeroLiveReplacementPolicy zeroLivePolicy,
            final long... inputBarrelIds) {
        if (expectedBaseGeneration < 0L) {
            throw new IllegalArgumentException("expectedBaseGeneration must be non-negative: " + expectedBaseGeneration);
        }
        if (expectedNextBarrelId < 0L) {
            throw new IllegalArgumentException("expectedNextBarrelId must be non-negative: " + expectedNextBarrelId);
        }
        if (maxInputBarrels <= 0) {
            throw new IllegalArgumentException("maxInputBarrels must be positive: " + maxInputBarrels);
        }
        this.expectedBaseGeneration = expectedBaseGeneration;
        this.expectedNextBarrelId = expectedNextBarrelId;
        this.kind = Objects.requireNonNull(kind, "kind");
        this.maxInputBarrels = maxInputBarrels;
        this.zeroLivePolicy = Objects.requireNonNull(zeroLivePolicy, "zeroLivePolicy");
        this.inputBarrelIds = Objects.requireNonNull(inputBarrelIds, "inputBarrelIds").clone();
    }

    /**
     * Creates a one-barrel compaction plan.
     *
     * @param expectedBaseGeneration manifest generation expected by the plan publisher
     * @param expectedNextBarrelId next barrel id reserved for compaction output
     * @param maxInputBarrels maximum input barrel count
     * @param inputBarrelId source barrel id
     * @return compaction replacement plan
     */
    static ResidentReplacementPlan compact(
            final long expectedBaseGeneration,
            final long expectedNextBarrelId,
            final int maxInputBarrels,
            final long inputBarrelId) {
        return new ResidentReplacementPlan(
                expectedBaseGeneration,
                expectedNextBarrelId,
                ResidentReplacementKind.ONE_BARREL_COMPACTION,
                maxInputBarrels,
                ResidentZeroLiveReplacementPolicy.RETIRE_WITHOUT_REPLACEMENT,
                inputBarrelId);
    }

    /**
     * Creates a fan-in merge plan from multiple source barrels.
     *
     * @param expectedBaseGeneration manifest generation expected by the plan publisher
     * @param expectedNextBarrelId next barrel id reserved for merge output
     * @param maxInputBarrels maximum number of barrels to merge
     * @param inputBarrelIds source barrel ids
     * @return merge replacement plan
     */
    static ResidentReplacementPlan merge(
            final long expectedBaseGeneration,
            final long expectedNextBarrelId,
            final int maxInputBarrels,
            final long... inputBarrelIds) {
        return new ResidentReplacementPlan(
                expectedBaseGeneration,
                expectedNextBarrelId,
                ResidentReplacementKind.MULTI_BARREL_MERGE,
                maxInputBarrels,
                ResidentZeroLiveReplacementPolicy.RETIRE_WITHOUT_REPLACEMENT,
                inputBarrelIds);
    }

    /**
     * Expected manifest generation before executing the replacement.
     *
     * @return expected manifest generation
     */
    long expectedBaseGeneration() {
        return this.expectedBaseGeneration;
    }

    /**
     * Expected next barrel id for output publication.
     *
     * @return next barrel id
     */
    long expectedNextBarrelId() {
        return this.expectedNextBarrelId;
    }

    /**
     * Replacement shape selected for this plan.
     *
     * @return replacement kind
     */
    ResidentReplacementKind kind() {
        return this.kind;
    }

    /**
     * Maximum number of input barrels accepted by execution path.
     *
     * @return fan-in bound
     */
    int maxInputBarrels() {
        return this.maxInputBarrels;
    }

    /**
     * Fully deleted barrel policy for this plan.
     *
     * @return zero-live handling policy
     */
    ResidentZeroLiveReplacementPolicy zeroLivePolicy() {
        return this.zeroLivePolicy;
    }

    /**
     * Input barrel ids selected for replacement, in deterministic ordered form.
     *
     * @return defensive copy of source barrel identifiers
     */
    long[] inputBarrelIds() {
        return this.inputBarrelIds.clone();
    }

    /**
     * Number of input barrels selected for this replacement.
     *
     * @return input barrel count
     */
    int inputCount() {
        return this.inputBarrelIds.length;
    }

    @Override
    public String toString() {
        return "ResidentReplacementPlan[kind=" + this.kind
                + ", expectedBaseGeneration=" + this.expectedBaseGeneration
                + ", expectedNextBarrelId=" + this.expectedNextBarrelId
                + ", maxInputBarrels=" + this.maxInputBarrels
                + ", zeroLivePolicy=" + this.zeroLivePolicy
                + ", inputBarrelIds=" + Arrays.toString(this.inputBarrelIds)
                + ']';
    }
}
