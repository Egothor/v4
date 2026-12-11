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

package org.egothor.kernel.resident.internal.posting;

/**
 * Resettable cursor that fills primitive windows from one externally stored position record.
 *
 * <p>The cursor is resident-internal and stateful. It is designed for future G8 phrase/proximity
 * evaluation, where posting cursors first identify a candidate {@code localDocId} and positional
 * windows are opened only for candidate documents that require positional filtering.</p>
 */
public interface ResidentPositionWindowCursor {

    /**
     * Resets this cursor to a trusted primary position reference.
     *
     * @param reference trusted internal primary-layer position reference
     * @param positionShift constant transform shift carried by filled windows
     * @throws NullPointerException if {@code reference} is {@code null}
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if the accessed record is
     *         structurally malformed or inconsistent with the expected occurrence count
     */
    void reset(ResidentTrustedPositionReference reference, int positionShift);

    /**
     * Fills the next bounded window from the current record.
     *
     * @param window caller-owned primitive output window
     * @return number of positions filled, or {@code 0} after exhaustion
     * @throws NullPointerException if {@code window} is {@code null}
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if decoding fails
     */
    int fillNext(ResidentPositionWindow window);

    /**
     * Advances to the first remaining transformed position greater than or equal to a target and
     * fills a bounded window from that point.
     *
     * <p>Positions skipped while advancing are decoded and validated, but are not materialized into
     * the output window.</p>
     *
     * @param transformedTarget target in shifted position space
     * @param window caller-owned primitive output window
     * @return number of positions filled, or {@code 0} after exhaustion
     * @throws NullPointerException if {@code window} is {@code null}
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if decoding fails
     */
    int advanceTo(int transformedTarget, ResidentPositionWindow window);
}
