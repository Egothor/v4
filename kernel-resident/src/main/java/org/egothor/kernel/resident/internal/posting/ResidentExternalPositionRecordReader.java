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
 * Internal reader for externally stored G5 position records.
 *
 * <p>This interface is a non-exported module boundary between resident posting merge code and
 * persistent {@code .gdbpos} storage. It exposes only record-offset based position decoding; term
 * identity, document identity, and routing metadata remain owned by the primary posting source.</p>
 */
public interface ResidentExternalPositionRecordReader extends AutoCloseable {

    /**
     * Opens a reusable bounded-window cursor over this reader's external position storage.
     *
     * <p>The returned cursor accepts {@link ResidentTrustedPositionReference} values supplied by the
     * primary posting layer. It is intended for future positional query execution and must not be
     * exposed as a public arbitrary-offset API. The cursor borrows this reader's resources and must
     * not be used after the parent reader is closed.</p>
     *
     * @return resettable position window cursor
     */
    ResidentPositionWindowCursor openWindowCursor();

    /**
     * Decodes one position record into caller-owned storage.
     *
     * @param positionRecordOffset file-absolute {@code .gdbpos} record offset
     * @param expectedPositionCount occurrence count expected from the primary posting value lane
     * @param destination caller-owned destination buffer
     * @return decoded position count
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IllegalArgumentException if the destination is too small or the supplied arguments are
     *         outside supported bounds
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if the referenced record is
     *         malformed or inconsistent with the expected count
     */
    int readPositions(int positionRecordOffset, int expectedPositionCount, int[] destination);

    /**
     * Decodes one trusted primary position reference into caller-owned storage.
     *
     * @param reference trusted internal primary-layer position reference
     * @param destination caller-owned destination buffer
     * @return decoded position count
     * @throws NullPointerException if {@code reference} or {@code destination} is {@code null}
     * @throws IllegalArgumentException if the destination is too small or the supplied reference is
     *         outside supported bounds
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if the referenced record is
     *         malformed or inconsistent with the expected count
     */
    int readPositions(ResidentTrustedPositionReference reference, int[] destination);

    /**
     * Closes any resources owned by this reader.
     */
    @Override
    void close();
}
