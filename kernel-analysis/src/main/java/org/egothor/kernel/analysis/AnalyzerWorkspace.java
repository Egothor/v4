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

package org.egothor.kernel.analysis;

import org.egothor.kernel.analysis.internal.AnalyzerTokenWorkspace;

/**
 * Opaque reusable workspace for one compiled analyzer plan.
 *
 * <p>A workspace owns mutable byte buffers used while tokenizing and filtering field values.
 * Instances are intended to be reused by one worker thread across many analyzer invocations.
 * Workspaces are mutable and not thread-safe, but their mutation methods are intentionally not
 * part of the exported public API. Public callers obtain workspaces from
 * {@link CompiledAnalyzerPlan#newWorkspace()} and pass them back to
 * {@link CompiledAnalyzerPlan#analyzeToSink(int, byte[], int, int,
 * org.egothor.kernel.api.analysis.TokenZoneKind, float, AnalyzerWorkspace,
 * org.egothor.kernel.api.analysis.WeightedTokenSink)}.</p>
 *
 * <p>The workspace owns no I/O resource and does not require closing. It does not expose
 * workspace-owned arrays, byte arenas, token buffers, or emission hooks. A workspace must not be
 * shared concurrently between analyzer invocations.</p>
 */
public final class AnalyzerWorkspace {

    private final AnalyzerTokenWorkspace tokenWorkspace;

    AnalyzerWorkspace(
            final int initialTermCapacity,
            final int maxStemAlternatives,
            final int maxTokenUtf8Bytes) {
        this.tokenWorkspace = new AnalyzerTokenWorkspace(
                initialTermCapacity,
                maxStemAlternatives,
                maxTokenUtf8Bytes);
    }

    AnalyzerTokenWorkspace tokenWorkspace() {
        return this.tokenWorkspace;
    }

    void clearRuntimeState() {
        this.tokenWorkspace.clear();
    }
}
