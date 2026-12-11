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

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Configures and opens a persistent resident tanker kernel.
 *
 * <p>Each strategy selection replaces any previous selection on the same builder.
 * Builders are mutable and are not thread-safe. The caller owns each kernel
 * returned by {@link #build()} and must close it.</p>
 *
 * <p>For example, to open a kernel using four-way K-merge dynamization:</p>
 * <pre>{@code
 * try (ResidentTankerKernel kernel = ResidentTankerKernelBuilder.persistent(indexRoot, openOptions)
 *         .withKMergeCapacityDynamization(4)
 *         .build()) {
 *     // Read or mutate the index through kernel.
 * }
 * }</pre>
 */
public final class ResidentTankerKernelBuilder {

    private final Path storageDirectory;
    private final ResidentPersistentOpenOptions openOptions;
    private ResidentLifecycleDynamizationPolicy lifecycleDynamizationPolicy;
    private ResidentTransactionPlanner transactionPlanner;
    private boolean useAddMutationBuffering;

    private ResidentTankerKernelBuilder(
            final Path storageDirectory,
            final ResidentPersistentOpenOptions openOptions) {
        this.storageDirectory = Objects.requireNonNull(storageDirectory, "storageDirectory");
        this.openOptions = Objects.requireNonNull(openOptions, "openOptions");
    }

    /**
     * Creates a persistent tanker builder for the supplied storage directory and open options.
     *
     * @param storageDirectory persistent index root path
     * @param openOptions public persistent open options used for index publication
     * @return configured builder
     * @throws NullPointerException if either argument is {@code null}
     */
    public static ResidentTankerKernelBuilder persistent(
            final Path storageDirectory,
            final ResidentPersistentOpenOptions openOptions) {
        return new ResidentTankerKernelBuilder(storageDirectory, openOptions);
    }

    /**
     * Enables or disables add-only mutation buffering.
     *
     * <p>When buffering is enabled, add-only mutation paths compile and assemble documents into
     * barrel groups before publication. When disabled, add-or-update and other document-add paths
     * compile each input document as a separate in-memory barrel before publication, preserving legacy
     * one-barrel-per-document behavior.</p>
     *
     * @param useAddMutationBuffering whether to use buffered add/document-key assembly
     * @return this builder
     */
    public ResidentTankerKernelBuilder withAddMutationBuffering(final boolean useAddMutationBuffering) {
        this.useAddMutationBuffering = useAddMutationBuffering;
        return this;
    }

    /**
     * Enables capacity-stratified K-merge lifecycle dynamization and configures the matching
     * transaction planner.
     *
     * <p>The arity is validated immediately. The selected lifecycle policy and transaction
     * planner are installed on the kernel when {@link #build()} is called.</p>
     *
     * @param kMergeArity K-merge arity, from 2 through 64 inclusive
     * @return this builder
     * @throws IllegalArgumentException if {@code kMergeArity} is outside the supported range
     */
    public ResidentTankerKernelBuilder withKMergeCapacityDynamization(final int kMergeArity) {
        return withKMergeCapacityDynamization(ResidentKMergeTransactionPolicy.of(kMergeArity));
    }

    /**
     * Enables capacity-stratified K-merge lifecycle dynamization and configures the matching
     * transaction planner using the supplied policy.
     *
     * @param kMergePolicy validated K-merge planner policy
     * @return this builder
     */
    private ResidentTankerKernelBuilder withKMergeCapacityDynamization(
            final ResidentKMergeTransactionPolicy kMergePolicy) {
        this.lifecycleDynamizationPolicy = createKMergeCapacityDynamizationPolicy(
                Objects.requireNonNull(kMergePolicy, "kMergePolicy"));
        this.transactionPlanner = new ResidentKMergeTransactionPlanner(kMergePolicy);
        return this;
    }

    /**
     * Enables Galambos-1998 lifecycle dynamization using default policy values and matching
     * transaction planner.
     *
     * @return this builder
     */
    public ResidentTankerKernelBuilder withGalambos1998Dynamization() {
        return withGalambos1998Dynamization(ResidentGalambos1998TransactionPolicy.defaults());
    }

    /**
     * Enables Galambos-1998 lifecycle dynamization using the supplied policy and matching
     * transaction planner.
     *
     * @param galambosPolicy validated Galambos-1998 planner policy
     * @return this builder
     */
    private ResidentTankerKernelBuilder withGalambos1998Dynamization(
            final ResidentGalambos1998TransactionPolicy galambosPolicy) {
        this.lifecycleDynamizationPolicy = createGalambos1998DynamizationPolicy(
                Objects.requireNonNull(galambosPolicy, "galambosPolicy"));
        this.transactionPlanner = new ResidentGalambos1998TransactionPlanner(galambosPolicy);
        return this;
    }

    /**
     * Opens, configures, and returns a resident tanker kernel instance.
     *
     * <p>Lifecycle and transaction setup is applied immediately after opening so callers can
     * begin mutation operations without an additional configuration phase.</p>
     *
     * @return opened and configured resident tanker kernel, owned by the caller
     * @throws IOException when persistent open fails
     */
    public ResidentTankerKernel build() throws IOException {
        final ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.storageDirectory, this.openOptions);
        kernel.configureAddMutationBuffering(this.useAddMutationBuffering);
        if (this.lifecycleDynamizationPolicy != null) {
            kernel.configureLifecycleDynamization(this.lifecycleDynamizationPolicy);
        }
        if (this.transactionPlanner != null) {
            kernel.configureTransactionPlanner(this.transactionPlanner);
        }
        return kernel;
    }

    private static ResidentLifecycleDynamizationPolicy createKMergeCapacityDynamizationPolicy(
            final ResidentKMergeTransactionPolicy kMergePolicy) {
        final ResidentDynamizationPolicyConfig defaults = ResidentDynamizationPolicyConfig.defaults();
        final int maxSourceBarrelsPerTargetGroup = Math.min(
                kMergePolicy.maxSourceFanIn(),
                ResidentLifecycleDynamizationPolicy.MAX_SOURCE_BARRELS_PER_TARGET_GROUP_LIMIT);
        return new ResidentLifecycleDynamizationPolicy(
                true,
                ResidentDynamizationStrategyFamily.K_MERGE_CAPACITY_STRATIFIED,
                new ResidentDynamizationPolicyConfig(
                        kMergePolicy.k(),
                        defaults.maxTargetGroups(),
                        defaults.stratumWidth(),
                        defaults.budgetedDeleteRatioThresholdBasisPoints(),
                        defaults.budgetedActiveBarrelCountThreshold(),
                        defaults.budgetedRewriteBudget()),
                ResidentLifecycleDynamizationPolicy.MAX_SOURCE_BARRELS_PER_PLAN_LIMIT,
                maxSourceBarrelsPerTargetGroup,
                true,
                true,
                true,
                true,
                true);
    }

    private static ResidentLifecycleDynamizationPolicy createGalambos1998DynamizationPolicy(
            final ResidentGalambos1998TransactionPolicy galambosPolicy) {
        final ResidentDynamizationPolicyConfig defaults = ResidentDynamizationPolicyConfig.defaults();
        final int maxSourceBarrelsPerTargetGroup = Math.min(
                galambosPolicy.maxFlatMergeFanIn(),
                ResidentLifecycleDynamizationPolicy.MAX_SOURCE_BARRELS_PER_TARGET_GROUP_LIMIT);
        return new ResidentLifecycleDynamizationPolicy(
                true,
                ResidentDynamizationStrategyFamily.GALAMBOS1998,
                new ResidentDynamizationPolicyConfig(
                        defaults.tieredK(),
                        defaults.maxTargetGroups(),
                        defaults.stratumWidth(),
                        defaults.budgetedDeleteRatioThresholdBasisPoints(),
                        defaults.budgetedActiveBarrelCountThreshold(),
                        defaults.budgetedRewriteBudget()),
                Math.min(
                        galambosPolicy.maxSourceViews(),
                        ResidentLifecycleDynamizationPolicy.MAX_SOURCE_BARRELS_PER_PLAN_LIMIT),
                maxSourceBarrelsPerTargetGroup,
                true,
                true,
                true,
                true,
                true);
    }
}
