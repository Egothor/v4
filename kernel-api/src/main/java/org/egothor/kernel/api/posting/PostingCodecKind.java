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
 * Enumerates built-in posting codec families available to layout planners and barrel readers.
 *
 * <p>The enum identifies codec families, not persistent implementation classes. Persistent barrel
 * metadata must also record the concrete producer and format version when an SPI-provided codec is
 * used. Built-in readers may resolve these constants to direct, allocation-free data-plane code.
 */
public enum PostingCodecKind {
    /** Encodes exactly one posting directly in metadata or compact payload bytes. */
    SINGLETON_INLINE,

    /** Encodes very short posting lists where metadata overhead dominates payload volume. */
    INLINE_SMALL,

    /** Encodes sparse local document identifiers using delta packing with optional packed frequencies. */
    SPARSE_DELTA_PACKED,

    /** Encodes dense local document ranges as bitmap presence evidence. */
    DENSE_BITMAP,

    /** Encodes dense document presence as bitmap and stores scoring evidence in a separate frequency stream. */
    BITSET_WITH_FREQ_STREAM,

    /** Encodes contiguous and near-contiguous local document runs as run-length intervals. */
    RUN_LENGTH,

    /** Encodes mostly regular packed blocks with explicit exception handling for outliers. */
    PATCHED_PACKED
}
