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

package org.egothor.kernel.analysis.internal;

import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;

/**
 * Compiled tokenizer stage for the non-exported analyzer runtime pipeline.
 *
 * <p>A compiled tokenizer receives validated primitive runtime configuration. It emits primitive
 * token metadata to a {@link TokenEmitter} and must not traverse descriptors, maps, service
 * registries, or resource handles while tokenizing input.</p>
 */
public interface CompiledTokenizer {

    /**
     * Tokenizes one UTF-8 input slice.
     *
     * @param emitter compiled downstream token emitter
     * @param fieldId field identifier
     * @param bytes UTF-8 input bytes
     * @param offset first input byte
     * @param length input byte length
     * @param zoneKind emitted token zone
     * @param effectiveWeight emitted token weight
     * @param workspace mutable token workspace
     * @param sink token sink
     * @return number of source token positions consumed by the tokenizer input slice
     */
    int tokenize(
            TokenEmitter emitter,
            int fieldId,
            byte[] bytes,
            int offset,
            int length,
            TokenZoneKind zoneKind,
            float effectiveWeight,
            AnalyzerTokenWorkspace workspace,
            WeightedTokenSink sink);
}
