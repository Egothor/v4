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

package org.egothor.kernel.api.analysis.compatibility;

import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;

/**
 * Checks whether a query analyzer descriptor is authorized for a target index analyzer descriptor.
 *
 * <p>Checkers are control-plane components used before query-produced canonical bytes are bound to
 * term hashes. A checker must not execute analyzers, perform posting lookup, inspect mutable
 * runtime analyzer state, or depend on analyzer names. Implementations are expected to be
 * thread-safe and resource-free unless documented otherwise.</p>
 */
public interface AnalyzerCompatibilityChecker {

    /**
     * Returns the compatibility decision for one query analyzer descriptor, target index analyzer
     * descriptor, and query capability.
     *
     * @param targetIndexAnalyzer analyzer descriptor that defines the indexed field term-space
     * @param queryAnalyzer analyzer descriptor proposed for query canonicalization
     * @param capability requested query capability
     * @return immutable accepted or rejected compatibility decision; accepted decisions expose the
     *         target indexed analyzer id for term hashing
     * @throws NullPointerException if any parameter is {@code null}
     */
    AnalyzerQueryCompatibilityDecision check(
            AnalyzerProfileDescriptor targetIndexAnalyzer,
            AnalyzerProfileDescriptor queryAnalyzer,
            AnalyzerQueryCapability capability);
}
