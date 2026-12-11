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

import java.util.Objects;

/**
 * Bounded safe diagnostics for one G10d lifecycle-trigger evaluation.
 */
record ResidentDynamizationTriggerResult(
        ResidentDynamizationTriggerResultStatus status,
        ResidentDynamizationTrigger trigger,
        boolean enabled,
        boolean recursiveSuppressed,
        ResidentDynamizationStrategyFamily strategyFamily,
        ResidentReorganizationPlanStatus planStatus,
        ResidentDynamizationTriggerExecutionStatus executionStatus,
        int targetGroupCount,
        int sourceCount,
        int retainedCount,
        long publishedManifestGeneration,
        ResidentReorganizationExecutionLockingMode lockingMode,
        String reason) {

    ResidentDynamizationTriggerResult {
        status = Objects.requireNonNull(status, "status");
        trigger = Objects.requireNonNull(trigger, "trigger");
        strategyFamily = Objects.requireNonNull(strategyFamily, "strategyFamily");
        planStatus = Objects.requireNonNull(planStatus, "planStatus");
        executionStatus = Objects.requireNonNull(executionStatus, "executionStatus");
        if (targetGroupCount < 0 || sourceCount < 0 || retainedCount < 0) {
            throw new IllegalArgumentException("Trigger diagnostic counts must be non-negative.");
        }
        if (publishedManifestGeneration < -1L) {
            throw new IllegalArgumentException("publishedManifestGeneration must be -1 or non-negative.");
        }
        reason = requireSafeReason(reason);
    }

    static ResidentDynamizationTriggerResult disabled(
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy) {
        return skipped(ResidentDynamizationTriggerResultStatus.DISABLED, trigger, policy, false, "disabled");
    }

    static ResidentDynamizationTriggerResult triggerNotEnabled(
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy) {
        return skipped(
                ResidentDynamizationTriggerResultStatus.TRIGGER_NOT_ENABLED,
                trigger,
                policy,
                false,
                "trigger-not-enabled");
    }

    static ResidentDynamizationTriggerResult recursionSuppressed(
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy) {
        return skipped(
                ResidentDynamizationTriggerResultStatus.SUPPRESSED_RECURSION,
                trigger,
                policy,
                true,
                "recursive-trigger-suppressed");
    }

    static ResidentDynamizationTriggerResult noAction(
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy,
            final ResidentReorganizationPlan plan) {
        return new ResidentDynamizationTriggerResult(
                ResidentDynamizationTriggerResultStatus.NO_ACTION,
                trigger,
                policy.enabled(),
                false,
                policy.strategyFamily(),
                plan.status(),
                ResidentDynamizationTriggerExecutionStatus.NO_ACTION,
                plan.targetGroups().size(),
                plan.sourceBarrelIds().length,
                plan.retainedBarrelIds().length,
                -1L,
                null,
                "no-action-plan");
    }

    static ResidentDynamizationTriggerResult rejected(
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy,
            final ResidentReorganizationPlan plan,
            final String reason) {
        return new ResidentDynamizationTriggerResult(
                ResidentDynamizationTriggerResultStatus.REJECTED,
                trigger,
                policy.enabled(),
                false,
                policy.strategyFamily(),
                plan.status(),
                ResidentDynamizationTriggerExecutionStatus.NOT_EXECUTED,
                plan.targetGroups().size(),
                plan.sourceBarrelIds().length,
                plan.retainedBarrelIds().length,
                -1L,
                null,
                reason);
    }

    static ResidentDynamizationTriggerResult executed(
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy,
            final ResidentReorganizationPlan plan,
            final ResidentReorganizationExecutionResult executionResult) {
        return new ResidentDynamizationTriggerResult(
                ResidentDynamizationTriggerResultStatus.EXECUTED,
                trigger,
                policy.enabled(),
                false,
                policy.strategyFamily(),
                plan.status(),
                ResidentDynamizationTriggerExecutionStatus.PUBLISHED,
                executionResult.targetGroupCount(),
                executionResult.sourceCount(),
                executionResult.retainedCount(),
                executionResult.publishedManifestGeneration(),
                executionResult.lockingMode(),
                "executed");
    }

    static ResidentDynamizationTriggerResult failed(
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy,
            final ResidentReorganizationPlan plan,
            final RuntimeException failure) {
        return new ResidentDynamizationTriggerResult(
                ResidentDynamizationTriggerResultStatus.FAILED,
                trigger,
                policy.enabled(),
                false,
                policy.strategyFamily(),
                plan == null ? ResidentReorganizationPlanStatus.NO_ACTION : plan.status(),
                ResidentDynamizationTriggerExecutionStatus.FAILED,
                plan == null ? 0 : plan.targetGroups().size(),
                plan == null ? 0 : plan.sourceBarrelIds().length,
                plan == null ? 0 : plan.retainedBarrelIds().length,
                -1L,
                null,
                failure.getClass().getSimpleName());
    }

    private static ResidentDynamizationTriggerResult skipped(
            final ResidentDynamizationTriggerResultStatus status,
            final ResidentDynamizationTrigger trigger,
            final ResidentLifecycleDynamizationPolicy policy,
            final boolean recursiveSuppressed,
            final String reason) {
        return new ResidentDynamizationTriggerResult(
                status,
                trigger,
                policy.enabled(),
                recursiveSuppressed,
                policy.strategyFamily(),
                ResidentReorganizationPlanStatus.NO_ACTION,
                ResidentDynamizationTriggerExecutionStatus.NOT_EXECUTED,
                0,
                0,
                0,
                -1L,
                null,
                reason);
    }

    private static String requireSafeReason(final String value) {
        final String required = Objects.requireNonNull(value, "reason");
        if (required.isBlank() || required.length() > 96) {
            throw new IllegalArgumentException("reason must be non-blank and at most 96 characters.");
        }
        return required;
    }
}
