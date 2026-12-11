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

package org.egothor.kernel.query.execution;

/**
 * Primitive cell reader for the built-in measured {@code int32} field-length statistics profile.
 *
 * <p>This interface is not an independent query-execution field-length port. Storage adapters use it
 * only while binding {@link ExecutionFieldLengthView} from scoped
 * {@link ExecutionScoringStatistics}. Query execution code obtains field length through the bound
 * scorer-facing view, not by asking an {@link ExecutionBarrel} for raw field-length evidence.</p>
 *
 * <p>Implementations must distinguish unavailable evidence from a valid measured zero length by
 * returning {@link #FIELD_LENGTH_UNAVAILABLE} only for unavailable evidence. Instances are read-only
 * views over immutable barrel evidence. Implementations are expected to be thread-safe when the
 * owning barrel snapshot is thread-safe. The lookup method must not allocate heap objects and must
 * not throw exceptions for unavailable length evidence.</p>
 */
public interface ExecutionFieldLengths {

    /**
     * Field-length sentinel used when no authoritative measured length is available.
     */
    int FIELD_LENGTH_UNAVAILABLE = -1;

    /**
     * Returns measured {@code int32} field-length evidence for a local document.
     *
     * @param localDocId local document id to read
     * @return non-negative measured field length, including valid zero length, or
     *         {@link #FIELD_LENGTH_UNAVAILABLE} when authoritative evidence is unavailable
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the owner barrel range
     */
    int lengthOrUnavailable(int localDocId);
}
