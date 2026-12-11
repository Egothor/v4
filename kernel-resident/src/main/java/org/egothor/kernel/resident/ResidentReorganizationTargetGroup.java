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

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * One read-only target group selected by a G10b planner.
 */
record ResidentReorganizationTargetGroup(
        ResidentReorganizationAction action,
        int compatibilityGroupId,
        long targetStratum,
        long targetDocumentBudget,
        long targetByteBudget,
        long estimatedRewriteCost,
        long estimatedBenefit,
        long[] sourceBarrelIds,
        long[] sourceBarrelGenerations,
        Set<ResidentReorganizationReason> reasonCodes) {

    ResidentReorganizationTargetGroup {
        action = Objects.requireNonNull(action, "action");
        if (compatibilityGroupId < 0 || targetStratum < 0L) {
            throw new IllegalArgumentException("Target group identity values must be non-negative.");
        }
        if (targetDocumentBudget < 0L || targetByteBudget < 0L
                || estimatedRewriteCost < 0L || estimatedBenefit < 0L) {
            throw new IllegalArgumentException("Target group budgets and estimates must be non-negative.");
        }
        sourceBarrelIds = copySources(sourceBarrelIds, "sourceBarrelIds");
        sourceBarrelGenerations = copySources(sourceBarrelGenerations, "sourceBarrelGenerations");
        if (sourceBarrelIds.length != sourceBarrelGenerations.length) {
            throw new IllegalArgumentException("Source barrel id and generation arrays must have matching lengths.");
        }
        if (sourceBarrelIds.length == 0) {
            throw new IllegalArgumentException("Target group must contain at least one source barrel.");
        }
        reasonCodes = immutableReasons(reasonCodes);
    }

    @Override
    public long[] sourceBarrelIds() {
        return this.sourceBarrelIds.clone();
    }

    @Override
    public long[] sourceBarrelGenerations() {
        return this.sourceBarrelGenerations.clone();
    }

    boolean containsSource(final long barrelId) {
        for (final long sourceBarrelId : this.sourceBarrelIds) {
            if (sourceBarrelId == barrelId) {
                return true;
            }
        }
        return false;
    }

    private static long[] copySources(final long[] values, final String name) {
        Objects.requireNonNull(values, name);
        final long[] copy = values.clone();
        long previous = -1L;
        for (final long value : copy) {
            if (value < 0L) {
                throw new IllegalArgumentException(name + " must contain non-negative values.");
            }
            if ("sourceBarrelIds".equals(name) && value <= previous) {
                throw new IllegalArgumentException("Source barrel ids must be strictly increasing.");
            }
            previous = value;
        }
        return copy;
    }

    private static Set<ResidentReorganizationReason> immutableReasons(
            final Set<ResidentReorganizationReason> input) {
        Objects.requireNonNull(input, "reasonCodes");
        final EnumSet<ResidentReorganizationReason> copy = EnumSet.noneOf(ResidentReorganizationReason.class);
        copy.addAll(input);
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("Target group must carry at least one reason code.");
        }
        return Set.copyOf(copy);
    }
}
