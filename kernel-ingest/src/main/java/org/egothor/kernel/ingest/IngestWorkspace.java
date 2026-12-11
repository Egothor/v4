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

import java.util.Arrays;
import java.util.Objects;

/**
 * Reusable mutable workspace owned by one ingestion worker.
 *
 * <p>The workspace contains all document-scoped mutable state used by the default compiler:
 * normalized-term scratch bytes, target-field position and length state, and a primitive prepared
 * document builder. It is reset between documents and is intentionally not synchronized.</p>
 *
 * <p>No reference to workspace-owned mutable arrays may be retained by a sealed
 * {@link ResidentBarrel} or immutable {@link PreparedIngestDocument} unless the data has been
 * copied or explicitly transferred.</p>
 *
 * <p><strong>Thread safety:</strong> instances are not thread-safe. Allocate one workspace per
 * ingestion worker.</p>
 */
public final class IngestWorkspace {

    private static final int MAX_ARRAY_CAPACITY = 1_073_741_824;

    private byte[] scratch;
    private int scratchSize;

    final long[] hashScratch;
    final FieldState fields;
    final PreparedDocumentBuilder builder;

    /**
     * Creates a workspace from an ingestion profile.
     *
     * @param profile profile defining initial workspace capacities
     * @throws NullPointerException if {@code profile} is {@code null}
     */
    public IngestWorkspace(final IngestProfile profile) {
        Objects.requireNonNull(profile, "profile");
        this.scratch = new byte[profile.initialByteCapacity()];
        this.hashScratch = new long[2];
        this.fields = new FieldState(profile.initialFieldCapacity());
        this.builder = new PreparedDocumentBuilder(
                profile.initialTokenCapacity(),
                profile.initialFieldCapacity());
    }

    /** Resets document-scoped mutable state before compiling another document. */
    public void resetForDocument() {
        this.scratchSize = 0;
        this.fields.clear();
        this.builder.clear();
    }

    /**
     * Returns the workspace-owned mutable term scratch byte array.
     *
     * @return mutable scratch byte array
     */
    @SuppressWarnings("PMD.MethodReturnsInternalArray")
    public byte[] termScratchBytes() {
        return this.scratch;
    }

    /**
     * Returns the current number of valid scratch bytes.
     *
     * @return number of bytes written into {@link #termScratchBytes()}
     */
    public int termScratchSize() {
        return this.scratchSize;
    }

    /**
     * Appends one byte to the term scratch buffer, growing the buffer when necessary.
     *
     * @param value byte to append
     * @throws IllegalStateException if the buffer cannot grow within supported Java array limits
     */
    public void appendTermScratchByte(final byte value) {
        ensureScratch(this.scratchSize + 1);
        this.scratch[this.scratchSize] = value;
        this.scratchSize++;
    }

    private void ensureScratch(final int required) {
        if (required <= this.scratch.length) {
            return;
        }
        int capacity = this.scratch.length;
        while (capacity < required) {
            capacity = grow(capacity);
        }
        this.scratch = Arrays.copyOf(this.scratch, capacity);
    }

    static int grow(final int current) {
        if (current >= MAX_ARRAY_CAPACITY) {
            throw new IllegalStateException(
                    "Buffer capacity cannot grow without exceeding supported array limits.");
        }
        return current + (current >>> 1) + 1;
    }
}
