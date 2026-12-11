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

package org.egothor.kernel.api.configuration;

import java.util.Objects;

/**
 * Barrel capacity and health policy assumptions used by dynamization strategies.
 *
 * @param capacityClass symbolic capacity class selected by deployment policy
 * @param minTargetFillRatio lower desired live-fill ratio, inclusive
 * @param maxTargetFillRatio upper desired live-fill ratio, inclusive
 * @param maxDeletedRatio maximum tolerated deleted-document ratio before rebuild becomes attractive
 */
public record BarrelProfile(String capacityClass, double minTargetFillRatio, double maxTargetFillRatio,
                            double maxDeletedRatio) {

    /**
     * Creates a validated barrel profile.
     */
    public BarrelProfile {
        capacityClass = Objects.requireNonNull(capacityClass, "capacityClass");
        if (capacityClass.isBlank()) {
            throw new IllegalArgumentException("capacityClass must not be blank.");
        }
        validateRatio(minTargetFillRatio, "minTargetFillRatio");
        validateRatio(maxTargetFillRatio, "maxTargetFillRatio");
        validateRatio(maxDeletedRatio, "maxDeletedRatio");
        if (minTargetFillRatio > maxTargetFillRatio) {
            throw new IllegalArgumentException("minTargetFillRatio must not exceed maxTargetFillRatio.");
        }
    }

    private static void validateRatio(final double value, final String name) {
        if (!Double.isFinite(value) || value < 0.0D || value > 1.0D) {
            throw new IllegalArgumentException(name + " must be a finite ratio in [0.0, 1.0]: " + value);
        }
    }
}
