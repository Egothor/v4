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
 * Internal sequential view of sealed positional occurrence records.
 *
 * <p>This interface is public only for sibling packages inside the non-exported resident module.
 * It is not part of the supported public API. Implementations expose one logical record per sealed
 * positional posting group, in deterministic {@code FieldTermKey -> localDocId} order, without
 * exposing term identity, document identity, or mutable backing arrays.</p>
 */
public interface ResidentPositionalRecordSource {

    /**
     * Returns whether this source contains at least one positional record.
     *
     * @return {@code true} when the source contains positional evidence
     */
    boolean hasPositions();

    /**
     * Returns the number of positional records.
     *
     * @return non-negative positional record count
     */
    int positionRecordCount();

    /**
     * Returns the total number of position values across all records.
     *
     * @return non-negative total position value count
     */
    int positionValueCount();

    /**
     * Returns the number of positions in a record.
     *
     * @param recordIndex zero-based positional record index
     * @return positive position count for the record
     */
    int positionCountAt(int recordIndex);

    /**
     * Returns a position value from a record.
     *
     * @param recordIndex zero-based positional record index
     * @param positionIndex zero-based position index inside the record
     * @return non-negative absolute analyzer position
     */
    int positionAt(int recordIndex, int positionIndex);
}
