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

package org.egothor.kernel.api.posting;

/**
 * Buffer-oriented posting codec SPI.
 *
 * <p>Implementations encode and decode document evidence and optional scoring evidence without
 * allocating per-posting objects. SPI resolution happens before query execution; hot loops should
 * call a resolved codec instance directly rather than using registry lookup or reflection.
 */
public interface PostingCodec {

    /**
     * Returns immutable codec metadata and capabilities.
     *
     * @return codec descriptor
     */
    PostingCodecDescriptor descriptor();

    /**
     * Encodes one planned frame.
     *
     * @param input primitive posting evidence input
     * @return encoded payload and frame descriptor metadata
     * @throws NullPointerException if {@code input} is {@code null}
     */
    PostingEncodeResult encode(PostingEncodeInput input);

    /**
     * Decodes postings from one frame into caller-owned primitive buffers.
     *
     * @param input descriptor-based decode input
     * @param localDocIdsOut destination buffer for local document ids
     * @param frequenciesOut destination buffer for frequencies aligned with local document ids
     * @return decode result describing how many postings were written
     * @throws NullPointerException if any argument is {@code null}
     * @throws IllegalArgumentException if output buffers cannot hold at least one decoded posting
     */
    PostingDecodeResult decode(PostingDecodeInput input, int[] localDocIdsOut, int[] frequenciesOut);
}
