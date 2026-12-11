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
 * EGOTHOR v4 analyzer compatibility checker backed by the known analyzer compatibility catalog.
 *
 * <p>The checker delegates to an immutable catalog and owns no analyzer runtime state, file handle,
 * model handle, registry lookup, or posting/scoring resource. The default instance is thread-safe
 * when used with the built-in catalog. Decisions are deterministic for the supplied descriptors and
 * capability.</p>
 */
public final class EgothorV4AnalyzerCompatibilityChecker implements AnalyzerCompatibilityChecker {

    /**
     * Shared checker instance backed by {@link KnownAnalyzerCompatibilityCatalog#EGOTHOR_V4}.
     */
    public static final EgothorV4AnalyzerCompatibilityChecker INSTANCE =
            new EgothorV4AnalyzerCompatibilityChecker();

    private final AnalyzerCompatibilityCatalog catalog;

    /**
     * Creates a checker backed by {@link KnownAnalyzerCompatibilityCatalog#EGOTHOR_V4}.
     *
     * <p>The created checker is resource-free and safe for concurrent use.</p>
     */
    public EgothorV4AnalyzerCompatibilityChecker() {
        this(KnownAnalyzerCompatibilityCatalog.EGOTHOR_V4);
    }

    /**
     * Creates a checker backed by an explicit catalog.
     *
     * @param catalog authoritative catalog; the checker keeps the reference and delegates each
     *        check to it
     * @throws NullPointerException if {@code catalog} is {@code null}
     */
    public EgothorV4AnalyzerCompatibilityChecker(final AnalyzerCompatibilityCatalog catalog) {
        this.catalog = java.util.Objects.requireNonNull(catalog, "catalog");
    }

    @Override
    public AnalyzerQueryCompatibilityDecision check(
            final AnalyzerProfileDescriptor targetIndexAnalyzer,
            final AnalyzerProfileDescriptor queryAnalyzer,
            final AnalyzerQueryCapability capability) {
        return catalog.check(targetIndexAnalyzer, queryAnalyzer, capability);
    }
}
