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
 * Provisional execution view over the active immutable barrels in one reader snapshot.
 *
 * <p>The interface is a Gamma G7 query execution port. Implementations expose only indexed access
 * to active barrel views so query execution can fan out over a pinned snapshot without depending on
 * resident or other storage modules. Ownership and close semantics remain storage-specific; callers
 * must follow the lifecycle documented by the concrete adapter that supplies an instance.</p>
 */
public interface ExecutionSnapshot {

    /**
     * Authenticates complete prefix associations issued by this snapshot. Implementations with
     * a private enumeration capability can check it through {@link PrefixExpansionResult#hasCoverageFrom}.
     *
     * @param expansion result whose local associations would restrict numeric posting lookup
     * @return true if the associations were established for the current snapshot and result
     * @implSpec The default returns false so a provider without complete evidence uses full lookup.
     */
    default boolean acceptsPrefixCoverage(final PrefixExpansionResult expansion) {
        return false;
    }


    /**
     * Returns the number of active barrels in this execution snapshot.
     *
     * @return non-negative active barrel count
     */
    int barrelCount();

    /**
     * Returns an execution view for an active barrel by snapshot order.
     *
     * @param index zero-based barrel index
     * @return immutable execution barrel view
     * @throws IndexOutOfBoundsException if {@code index} is outside {@code [0, barrelCount())}
     */
    ExecutionBarrel barrel(int index);
}
