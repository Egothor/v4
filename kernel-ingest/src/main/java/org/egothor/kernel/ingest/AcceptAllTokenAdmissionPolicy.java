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

package org.egothor.kernel.ingest;

import java.util.Objects;

/**
 * Token admission policy that accepts every non-empty token slice.
 *
 * <p>The policy is implemented as an enum singleton to avoid redundant instances while preserving a
 * normal object identity for configuration. The hot-path method performs range validation only and
 * does not allocate.</p>
 *
 * <p><strong>Thread safety:</strong> the singleton is immutable and thread-safe.</p>
 */
public enum AcceptAllTokenAdmissionPolicy implements TokenAdmissionPolicy {

    /** Singleton instance of the accept-all policy. */
    INSTANCE;

    /**
     * Tests whether the supplied token slice is non-empty.
     *
     * @param sourceBytes byte array containing the token slice
     * @param offset first byte of the token slice
     * @param length number of bytes in the token slice
     * @return {@code true} if {@code length} is greater than zero
     * @throws NullPointerException if {@code sourceBytes} is {@code null}
     * @throws IndexOutOfBoundsException if the token slice is outside {@code sourceBytes}
     */
    @Override
    public boolean accept(final byte[] sourceBytes, final int offset, final int length) {
        Objects.requireNonNull(sourceBytes, "sourceBytes");
        if (offset < 0 || length < 0 || offset > sourceBytes.length - length) {
            throw new IndexOutOfBoundsException("Token slice is outside the source byte array.");
        }
        return length > 0;
    }
}
