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

package org.egothor.server.internal.index;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Bounded startup report for index auto-start decisions.
 *
 * @param attempted number of indexes for which startup attempted an open
 * @param opened number of indexes opened or already serving
 * @param skippedByQuota number of indexes skipped because a quota was exhausted
 * @param skippedDisabled number of indexes skipped because auto-start is disabled
 * @param skippedOffline number of offline or archived indexes skipped
 * @param failedKeyProvider number of key/provider failures
 * @param failedConfig number of configuration failures
 * @param failedAuthorizationPolicy number of authorization or policy failures
 * @param failedOpen number of public open failures
 * @param decisions redacted per-index decisions
 */
public record IndexAutoStartReport(
        int attempted,
        int opened,
        int skippedByQuota,
        int skippedDisabled,
        int skippedOffline,
        int failedKeyProvider,
        int failedConfig,
        int failedAuthorizationPolicy,
        int failedOpen,
        List<IndexAutoStartDecision> decisions) {

    /**
     * Creates a bounded startup auto-start report.
     *
     * @throws IndexLifecycleException if any count is negative
     */
    public IndexAutoStartReport {
        attempted = nonNegative(attempted, "attempted");
        opened = nonNegative(opened, "opened");
        skippedByQuota = nonNegative(skippedByQuota, "skippedByQuota");
        skippedDisabled = nonNegative(skippedDisabled, "skippedDisabled");
        skippedOffline = nonNegative(skippedOffline, "skippedOffline");
        failedKeyProvider = nonNegative(failedKeyProvider, "failedKeyProvider");
        failedConfig = nonNegative(failedConfig, "failedConfig");
        failedAuthorizationPolicy = nonNegative(failedAuthorizationPolicy, "failedAuthorizationPolicy");
        failedOpen = nonNegative(failedOpen, "failedOpen");
        decisions = List.copyOf(Objects.requireNonNull(decisions, "decisions"));
    }

    static Builder builder() {
        return new Builder();
    }

    private static int nonNegative(final int value, final String fieldName) {
        if (value < 0) {
            throw new IndexLifecycleException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static final class Builder {

        private int attempted;
        private int opened;
        private int skippedByQuota;
        private int skippedDisabled;
        private int skippedOffline;
        private int failedKeyProvider;
        private int failedConfig;
        private int failedAuthorizationPolicy;
        private int failedOpen;
        private final ArrayList<IndexAutoStartDecision> decisions = new ArrayList<>();

        void record(final IndexAutoStartDecision decision) {
            final IndexAutoStartDecision value = Objects.requireNonNull(decision, "decision");
            decisions.add(value);
            switch (value.status()) {
                case OPENED -> {
                    attempted++;
                    opened++;
                }
                case SKIPPED_BY_QUOTA -> skippedByQuota++;
                case SKIPPED_DISABLED -> skippedDisabled++;
                case SKIPPED_OFFLINE -> skippedOffline++;
                case FAILED_KEY_PROVIDER -> {
                    attempted++;
                    failedKeyProvider++;
                }
                case FAILED_CONFIG -> failedConfig++;
                case FAILED_AUTHORIZATION_POLICY -> {
                    attempted++;
                    failedAuthorizationPolicy++;
                }
                case FAILED_OPEN -> {
                    attempted++;
                    failedOpen++;
                }
            }
        }

        IndexAutoStartReport build() {
            return new IndexAutoStartReport(
                    attempted,
                    opened,
                    skippedByQuota,
                    skippedDisabled,
                    skippedOffline,
                    failedKeyProvider,
                    failedConfig,
                    failedAuthorizationPolicy,
                    failedOpen,
                    decisions);
        }
    }
}
