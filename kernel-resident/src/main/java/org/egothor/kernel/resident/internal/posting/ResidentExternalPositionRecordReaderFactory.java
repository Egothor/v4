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

import org.egothor.kernel.resident.ResidentG5PositionMixedStorageMode;

/**
 * Factory for operation-scoped external position-record readers.
 *
 * <p>Replacement and merge code opens one reader per positional source cursor. Implementations may
 * own file channels or other bounded I/O state, but must not expose public positional APIs.</p>
 */
public interface ResidentExternalPositionRecordReaderFactory {

    /**
     * Opens a new operation-scoped reader.
     *
     * <p>The ordinary replacement and merge path uses this reader after normal reopen has accepted
     * the structural descriptor. Implementations must validate each requested record on demand and
     * must not perform whole-artifact checksum verification merely to open the reader.</p>
     *
     * @return external position-record reader
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if the reader cannot be
     *         opened safely
     */
    ResidentExternalPositionRecordReader openReader();

    /**
     * Opens a new operation-scoped reader after verifying the referenced artifact checksum.
     *
     * <p>This stronger open path is reserved for explicit deep validation, diagnostics, and tests
     * that intentionally require whole-artifact checksum verification. Ordinary replacement and
     * merge preservation use {@link #openReader()} and validate only the live records they need on
     * demand.</p>
     *
     * @return checksum-verified external position-record reader
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if the reader cannot be
     *         opened safely
     */
    ResidentExternalPositionRecordReader openChecksumVerifiedReader();

    /**
     * Validates a caller-owned decode buffer size before replacement allocates scratch storage.
     *
     * @param positionCount requested position value count
     * @throws IllegalArgumentException if {@code positionCount} is unsupported by the source
     *         resource bounds
     */
    void validateDecodeBufferValues(int positionCount);

    /**
     * Validates the source primary position-reference lane against the external position records for
     * explicit deep validation, diagnostics, or separately selected rewrite validation.
     *
     * <p>Ordinary replacement and merge preservation must not call this method as a preflight step.
     * Normal persistent reopen must not call it either because implementations may scan external
     * positional records to prove exact record-start alignment.</p>
     *
     * @param postingIndex source posting index containing primary G5 position-reference offsets
     * @throws NullPointerException if {@code postingIndex} is {@code null}
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if the primary references
     *         are not in exact lockstep with the external position records
     */
    void validatePrimaryReferences(ResidentEncodedPostingIndex postingIndex);

    /**
     * Validates source primary position references with the supplied mixed-page storage convention.
     *
     * <p>Optimized mixed pages reference only external-selector records in {@code .gdbpos}; mirrored
     * mixed pages preserve the historical one-record-per-positional-posting stream.</p>
     *
     * @param postingIndex source posting index containing primary G5 position-reference offsets
     * @param mixedStorageMode mixed page storage convention used by the source barrel
     * @throws NullPointerException if {@code postingIndex} or {@code mixedStorageMode} is {@code null}
     * @throws org.egothor.kernel.api.exception.CorruptBarrelException if the primary references
     *         are not in exact lockstep with the external position records
     */
    default void validatePrimaryReferences(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentG5PositionMixedStorageMode mixedStorageMode) {
        validatePrimaryReferences(postingIndex);
    }
}
