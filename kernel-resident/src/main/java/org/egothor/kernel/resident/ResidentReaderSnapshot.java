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

package org.egothor.kernel.resident;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.manifest.ManifestSnapshot;
import org.egothor.kernel.api.manifest.ReaderSnapshot;

/**
 * Internal snapshot adapter over an immutable manifest state.
 *
 * <p>The snapshot does not own mutable payload, and pin release is protected by idempotent
 * close semantics.</p>
 */
final class ResidentReaderSnapshot implements ReaderSnapshot {

    /**
     * Manifest state pinned for the lifetime of this snapshot.
     */
    private final ResidentManifestState state;
    /**
     * Atomic close guard to ensure snapshot pin release happens once.
     */
    private final AtomicBoolean closed;

    /**
     * Creates a read snapshot bound to an immutable manifest state.
     *
     * <p>Snapshot pinning is established by the caller; this constructor merely binds that pin
     * to a concrete manifest state for the snapshot lifetime.</p>
     *
     * @param state manifest state shared across readers
     */
    ResidentReaderSnapshot(final ResidentManifestState state) {
        this.state = state;
        this.closed = new AtomicBoolean();
    }

    /**
     * Returns a stable manifest snapshot view for this read epoch.
     *
     * @return manifest snapshot
     */
    @Override
    public ManifestSnapshot manifestSnapshot() {
        return this.state.manifestSnapshot();
    }

    /**
     * Releases the manifest pin when the reader snapshot closes.
     */
    @Override
    public void close() {
        if (this.closed.compareAndSet(false, true)) {
            this.state.releaseSnapshot();
        }
    }

    /**
     * Returns the pinned manifest state.
     *
     * @return manifest state
     */
    ResidentManifestState state() {
        return this.state;
    }

    /**
     * Returns readers corresponding to the pinned manifest generation.
     *
     * @return immutable barrel readers list
     */
    List<BarrelReader> readers() {
        return this.state.readers();
    }
}
