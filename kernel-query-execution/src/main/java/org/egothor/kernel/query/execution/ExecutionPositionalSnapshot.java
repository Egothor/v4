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
 * Execution snapshot that can explicitly open positional access for phrase/proximity work.
 *
 * <p>This is a Gamma G8 provisional extension of {@link ExecutionSnapshot}. It preserves the G7
 * exact/prefix boundary by keeping positional access out of {@link ExecutionBarrel} and
 * {@link ExecutionPostingCursor}. Query execution opens this port only for phrase/proximity
 * verification after candidate documents are known.</p>
 *
 * <p>The barrel ordinal supplied to {@link #openPositionAccess(int)} uses the same snapshot order
 * as {@link #barrel(int)}. Implementations must tie returned access objects to the same pinned
 * snapshot and must not rediscover persistent position artifacts through global state or directory
 * scans. Returned access objects are operation-scoped resources owned by the caller and must be
 * closed independently from the snapshot unless the implementation explicitly documents a narrower
 * lifecycle.</p>
 */
public interface ExecutionPositionalSnapshot extends ExecutionSnapshot {

    /**
     * Opens operation-scoped position access for one snapshot barrel.
     *
     * @param barrelOrdinal zero-based barrel ordinal in this snapshot
     * @return closeable position access object for the requested barrel
     * @throws IndexOutOfBoundsException if {@code barrelOrdinal} is outside
     *         {@code [0, barrelCount())}
     * @throws IllegalStateException if the snapshot is already closed or cannot safely open
     *         positional access for the requested barrel
     * @throws org.egothor.kernel.api.exception.KernelException if the storage adapter cannot open
     *         required position resources; callers must treat such failures as fail-closed query
     *         execution outcomes
     */
    ExecutionPositionAccess openPositionAccess(int barrelOrdinal);
}
