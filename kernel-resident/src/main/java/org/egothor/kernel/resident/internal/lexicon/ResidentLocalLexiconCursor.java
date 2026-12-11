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

package org.egothor.kernel.resident.internal.lexicon;

import java.io.IOException;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Internal cursor over barrel-local canonical term evidence.
 *
 * <p>This interface is public only for use by sibling packages inside the non-exported resident
 * module. It is not part of the supported public API. A cursor is positioned by
 * {@link #seekCeiling(int, AnalyzerId, byte[], int, int)} within one field/analyzer scope and then
 * advances sequentially with {@link #next()} until the scope is exhausted. Callers that perform
 * prefix scans should stop when {@link #currentTermHasPrefix(byte[], int, int)} returns
 * {@code false}.</p>
 *
 * <p><strong>Thread safety:</strong> cursor instances are mutable and not thread-safe. Callers must
 * not share one cursor concurrently. Implementations avoid per-term object materialization in the
 * seek and scan paths; term bytes are copied only into caller-owned buffers.</p>
 *
 * <p><strong>Resource ownership:</strong> heap-backed cursors may have no external resource to
 * release. Persistent cursors may own a read session and must be closed when no longer needed.</p>
 */
public interface ResidentLocalLexiconCursor extends AutoCloseable {

    /**
     * Seeks to the first canonical term greater than or equal to the supplied byte prefix within
     * one field/analyzer scope.
     *
     * @param fieldId non-negative field identifier
     * @param analyzerId full analyzer scope identifier
     * @param prefix canonical normalized prefix bytes
     * @param offset first prefix byte offset
     * @param length number of prefix bytes; zero seeks to the first term in the scope
     * @return {@code true} when the cursor is positioned at a term in the requested scope;
     *         {@code false} when no ceiling term exists in that scope
     * @throws IOException if a persistent cursor cannot read validated term bytes
     * @throws NullPointerException if {@code prefix} is {@code null}
     * @throws NullPointerException if {@code analyzerId} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative
     * @throws IndexOutOfBoundsException if the prefix byte range is outside {@code prefix}
     */
    boolean seekCeiling(int fieldId, AnalyzerId analyzerId, byte[] prefix, int offset, int length) throws IOException;

    /**
     * Advances to the next canonical term in the active field/analyzer scope.
     *
     * @return {@code true} when the cursor remains positioned at a valid term; {@code false} when
     *         the cursor reached the end of the active scope or the evidence
     * @throws IOException if a persistent cursor cannot read validated term bytes
     */
    boolean next() throws IOException;

    /**
     * Returns whether this cursor is currently positioned at a canonical term.
     *
     * @return {@code true} when positioned at a term
     */
    boolean isValid();

    /**
     * Returns the current field identifier.
     *
     * @return current field identifier
     * @throws IllegalStateException if the cursor is not valid
     */
    int currentFieldId();

    /**
     * Returns the current analyzer scope identifier.
     *
     * @return current full analyzer identifier
     * @throws IllegalStateException if the cursor is not valid
     */
    AnalyzerId currentAnalyzerId();

    /**
     * Returns the high 64 bits of the current canonical term hash.
     *
     * @return current term hash high word
     * @throws IllegalStateException if the cursor is not valid
     */
    long currentTermHashHigh();

    /**
     * Returns the low 64 bits of the current canonical term hash.
     *
     * @return current term hash low word
     * @throws IllegalStateException if the cursor is not valid
     */
    long currentTermHashLow();

    /**
     * Returns the physical posting count for the current term.
     *
     * <p>The value is read from the barrel posting dictionary metadata. It does not decode posting
     * payloads and may include documents later excluded by {@code liveDocs}.</p>
     *
     * @return non-negative physical posting count
     * @throws IllegalStateException if the cursor is not valid or the owning posting dictionary
     *         does not contain the current evidence term
     */
    int currentPostingCount();

    /**
     * Returns the current canonical term byte length.
     *
     * @return positive current term byte length
     * @throws IllegalStateException if the cursor is not valid
     */
    int currentTermByteLength();

    /**
     * Copies the current canonical term bytes into a caller-owned array.
     *
     * @param destination destination byte array
     * @param offset first destination offset
     * @return number of copied bytes
     * @throws IOException if a persistent cursor cannot read validated term bytes
     * @throws NullPointerException if {@code destination} is {@code null}
     * @throws IndexOutOfBoundsException if the destination range is too small
     * @throws IllegalStateException if the cursor is not valid
     */
    int copyCurrentTermBytes(byte[] destination, int offset) throws IOException;

    /**
     * Compares the current canonical term bytes with a caller-supplied byte slice using unsigned
     * lexicographic byte order.
     *
     * @param bytes bytes to compare
     * @param offset first byte offset
     * @param length number of bytes to compare
     * @return a negative value, zero, or a positive value as the current term is less than, equal
     *         to, or greater than the supplied byte slice
     * @throws IOException if a persistent cursor cannot read validated term bytes
     * @throws NullPointerException if {@code bytes} is {@code null}
     * @throws IndexOutOfBoundsException if the byte slice is outside {@code bytes}
     * @throws IllegalStateException if the cursor is not valid
     */
    int compareCurrentTermBytes(byte[] bytes, int offset, int length) throws IOException;

    /**
     * Tests whether the current canonical term has the supplied byte prefix.
     *
     * @param prefix prefix bytes
     * @param offset first prefix byte offset
     * @param length number of prefix bytes; zero matches every current term
     * @return {@code true} when the current term starts with the supplied prefix
     * @throws IOException if a persistent cursor cannot read validated term bytes
     * @throws NullPointerException if {@code prefix} is {@code null}
     * @throws IndexOutOfBoundsException if the prefix byte range is outside {@code prefix}
     * @throws IllegalStateException if the cursor is not valid
     */
    boolean currentTermHasPrefix(byte[] prefix, int offset, int length) throws IOException;

    /**
     * Releases cursor-owned resources.
     *
     * @throws IOException if a persistent read session cannot be closed
     */
    @Override
    void close() throws IOException;
}
