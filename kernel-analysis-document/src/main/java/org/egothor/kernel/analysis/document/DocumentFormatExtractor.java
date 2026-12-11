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

package org.egothor.kernel.analysis.document;

/**
 * Extracts bounded static text/value streams from one source document.
 *
 * <p>An extractor is a pre-ingest control-plane component. It converts bounded source bytes into
 * ordered field/value streams that can later be passed to an analyzer. It must not tokenize text
 * into search terms, compute analyzer identity, compute term hashes, own posting layout, execute
 * queries, score results, route documents, publish persistent storage, fetch external resources, or
 * execute active content.</p>
 *
 * <p>Implementations are expected to be stateless and thread-safe unless their own documentation
 * states a stricter lifecycle. Returned results must not retain parser workspaces, parser objects,
 * mutable caller-owned buffers, or raw source bytes.</p>
 */
public interface DocumentFormatExtractor {

    /**
     * Returns the immutable extractor descriptor.
     *
     * @return extractor descriptor
     */
    ExtractorDescriptor descriptor();

    /**
     * Extracts selected field/value text streams from one source document.
     *
     * @param request immutable extraction request
     * @return closed extraction result
     * @throws NullPointerException if {@code request} is {@code null}
     */
    ExtractionResult extract(ExtractionRequest request);
}
