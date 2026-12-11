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

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.query.SearchDiagnostics;

record QueryStringBindingResult(
        QueryStringExecutionStatus status,
        BoundExactBooleanQuery exactQuery,
        BoundPhraseProximityClause[] phraseProximityVerifierInputs,
        int exactFallbackCount,
        int noExecutableCount,
        int failClosedCount,
        SearchDiagnostics diagnostics) {

    QueryStringBindingResult {
        status = Objects.requireNonNull(status, "status");
        phraseProximityVerifierInputs = Objects.requireNonNull(
                phraseProximityVerifierInputs,
                "phraseProximityVerifierInputs");
        diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        if (exactFallbackCount < 0) {
            throw new IllegalArgumentException("exactFallbackCount must be non-negative: " + exactFallbackCount);
        }
        if (noExecutableCount < 0) {
            throw new IllegalArgumentException("noExecutableCount must be non-negative: " + noExecutableCount);
        }
        if (failClosedCount < 0) {
            throw new IllegalArgumentException("failClosedCount must be non-negative: " + failClosedCount);
        }
        phraseProximityVerifierInputs = Arrays.copyOf(
                phraseProximityVerifierInputs,
                phraseProximityVerifierInputs.length);
        for (int index = 0; index < phraseProximityVerifierInputs.length; index++) {
            Objects.requireNonNull(phraseProximityVerifierInputs[index], "phraseProximityVerifierInputs[" + index + "]");
        }
    }

    int phraseProximityVerifierInputCount() {
        return this.phraseProximityVerifierInputs.length;
    }

    BoundPhraseProximityClause phraseProximityVerifierInput(final int index) {
        Objects.checkIndex(index, this.phraseProximityVerifierInputs.length);
        return this.phraseProximityVerifierInputs[index];
    }

    @Override
    public BoundPhraseProximityClause[] phraseProximityVerifierInputs() {
        return Arrays.copyOf(this.phraseProximityVerifierInputs, this.phraseProximityVerifierInputs.length);
    }
}
