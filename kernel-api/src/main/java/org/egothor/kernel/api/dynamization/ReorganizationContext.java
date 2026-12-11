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

package org.egothor.kernel.api.dynamization;

import java.util.Map;
import java.util.Objects;

/**
 * Immutable strategy input snapshot consumed by {@link DynamizationStrategy} implementations.
 *
 * <p>The active-barrel map is defensively copied. Map keys are barrel identifiers and must match
 * the identifier stored in each corresponding {@link BarrelHealthSnapshot}. This explicit check
 * prevents strategies from planning against ambiguous or inconsistent topology metadata.
 *
 * @param activeBarrels immutable mapping from barrel identifier to health snapshot for all active
 *        barrels in the manifest snapshot considered by the strategy
 */
public record ReorganizationContext(Map<Long, BarrelHealthSnapshot> activeBarrels) {

    /**
     * Creates a validated immutable reorganization context.
     */
    public ReorganizationContext {
        Objects.requireNonNull(activeBarrels, "activeBarrels");
        for (Map.Entry<Long, BarrelHealthSnapshot> entry : activeBarrels.entrySet()) {
            long barrelId = Objects.requireNonNull(entry.getKey(), "activeBarrels key");
            BarrelHealthSnapshot snapshot = Objects.requireNonNull(entry.getValue(), "activeBarrels value");
            if (barrelId < 0L) {
                throw new IllegalArgumentException("activeBarrels contains a negative barrel id: " + barrelId);
            }
            if (barrelId != snapshot.barrelId()) {
                throw new IllegalArgumentException(
                        "activeBarrels key must match snapshot barrelId: key=" + barrelId
                                + ", snapshot=" + snapshot.barrelId());
            }
        }
        activeBarrels = Map.copyOf(activeBarrels);
    }
}
