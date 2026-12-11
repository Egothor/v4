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
 * Operation-scoped position access for one execution barrel.
 *
 * <p>The access object is a Gamma G8 provisional storage-facing port. It is obtained explicitly
 * from an {@link ExecutionPositionalSnapshot} and owns any storage resources needed for positional
 * access in one barrel, such as random-access record readers. Exact and prefix query execution do
 * not receive or use this object, which keeps their posting cursors position-free.</p>
 *
 * <p>Implementations may be resource-owning and should be closed when no more position cursors are
 * needed. Closing an access object invalidates cursors opened from it unless a concrete adapter
 * documents a stronger lifecycle. Instances are mutable and generally not thread-safe.</p>
 */
public interface ExecutionPositionAccess extends AutoCloseable {

    /**
     * Returns the zero-based barrel ordinal in the owning execution snapshot.
     *
     * @return non-negative barrel ordinal
     */
    int barrelOrdinal();

    /**
     * Opens a mutable position cursor for this barrel.
     *
     * <p>Callers should open one cursor per phrase/proximity slot and reuse it for candidate
     * documents. Implementations should allocate cursor state at this call rather than per
     * candidate.</p>
     *
     * @return mutable position cursor
     */
    ExecutionPositionCursor openCursor();

    /**
     * Releases resources owned by this position access object.
     */
    @Override
    void close();
}
