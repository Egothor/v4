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
 * Internal runtime accounting summary for barrel-local {@code FieldTermKey} lookup accelerators.
 *
 * <p>This record is resident-internal and belongs to a non-exported package. It separates
 * persistent optional sidecar bytes from retained runtime lookup bytes so diagnostics and tests do
 * not confuse an owner-bound {@code .gdbftk} file with Java heap retained by the reopened posting
 * index. The byte counts describe lookup-owned primitive payloads and descriptor buffers; they do
 * not include JVM object headers, alignment, file-system cache residency, construction scratch
 * files, or temporary publication staging.</p>
 *
 * @param fullHashLookupActive {@code true} when a full-hash lookup view is attached
 * @param fullHashLookupDisabled {@code true} when an attached full-hash lookup view was disabled
 *         after shallow locator failure
 * @param fullHashPersistentBytes persistent file bytes for an attached file-backed full-hash
 *         sidecar, or zero for heap-only or absent views
 * @param fullHashRuntimeBytes retained descriptor or heap-image bytes owned by an attached
 *         full-hash lookup view
 * @param partialHashLookupActive {@code true} when the runtime-only partial-hash lookup is active
 * @param partialHashRuntimeBytes retained primitive bucket payload bytes owned by the runtime-only
 *         partial-hash lookup
 */
public record ResidentFieldTermKeyLookupRuntimeAccounting(
        boolean fullHashLookupActive,
        boolean fullHashLookupDisabled,
        long fullHashPersistentBytes,
        int fullHashRuntimeBytes,
        boolean partialHashLookupActive,
        int partialHashRuntimeBytes) {

    /**
     * Creates a validated runtime accounting summary.
     */
    public ResidentFieldTermKeyLookupRuntimeAccounting {
        if (fullHashPersistentBytes < 0L) {
            throw new IllegalArgumentException(
                    "fullHashPersistentBytes must be non-negative: " + fullHashPersistentBytes);
        }
        validateNonNegative("fullHashRuntimeBytes", fullHashRuntimeBytes);
        validateNonNegative("partialHashRuntimeBytes", partialHashRuntimeBytes);
        if (!fullHashLookupActive
                && (fullHashLookupDisabled || fullHashPersistentBytes != 0L || fullHashRuntimeBytes != 0)) {
            throw new IllegalArgumentException(
                    "Inactive full-hash lookup must not report disabled state or retained bytes.");
        }
        if (!partialHashLookupActive && partialHashRuntimeBytes != 0) {
            throw new IllegalArgumentException("Inactive partial-hash lookup must not report retained bytes.");
        }
        if (fullHashLookupActive && partialHashLookupActive) {
            throw new IllegalArgumentException("Full-hash and partial-hash lookup accelerators are mutually exclusive.");
        }
    }

    /**
     * Returns retained runtime bytes owned by active lookup accelerators.
     *
     * <p>The total deliberately excludes persistent sidecar file bytes, file-system cache residency,
     * construction scratch, and temporary publication staging.</p>
     *
     * @return non-negative retained runtime byte count
     */
    public int retainedRuntimeBytes() {
        return Math.addExact(this.fullHashRuntimeBytes, this.partialHashRuntimeBytes);
    }

    private static void validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}
