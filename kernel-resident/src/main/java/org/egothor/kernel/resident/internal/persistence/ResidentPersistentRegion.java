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

package org.egothor.kernel.resident.internal.persistence;

import java.util.Objects;

/**
 * Immutable byte-region triple used while validating and mapping persistent file sections.
 * <p>
 * Offsets and lengths are validated for non-negativity and additive overflow before use.
 * </p>
 *
 * @param kind region role in layout validation
 * @param offset region start offset relative to file start
 * @param length region length in bytes
 */
record ResidentPersistentRegion(ResidentPersistentRegionKind kind, long offset, long length) {

    /**
     * Creates a validated region tuple used during persistent layout validation.
     *
     * @param kind logical region kind
     * @param offset absolute file offset
     * @param length non-negative region length in bytes
     */
    ResidentPersistentRegion {
        kind = Objects.requireNonNull(kind, "kind");
        if (offset < 0L) {
            throw new IllegalArgumentException("offset must be non-negative: " + offset);
        }
        if (length < 0L) {
            throw new IllegalArgumentException("length must be non-negative: " + length);
        }
    }

    long endExclusive() {
        try {
            return Math.addExact(this.offset, this.length);
        } catch (final ArithmeticException exception) {
            throw new IllegalArgumentException("Persistent region end overflows signed long range: kind="
                    + this.kind + ", offset=" + this.offset + ", length=" + this.length, exception);
        }
    }
}
