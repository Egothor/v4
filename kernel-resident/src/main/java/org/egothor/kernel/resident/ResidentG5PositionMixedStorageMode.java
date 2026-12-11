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

/**
 * Selects how {@link ResidentG5PositionMode#POSITION_MIXED} pages relate inline position records to
 * the companion {@code .gdbpos} artifact.
 *
 * <p>The storage mode is a persistent build-profile decision for newly published resident barrels.
 * It does not change public query semantics: exact, prefix, and Boolean traversal still avoid
 * positional evidence, and phrase/proximity verification sees the same ordered position streams in
 * both modes.</p>
 *
 * <p><strong>Thread safety:</strong> enum constants are immutable and thread-safe.</p>
 */
public enum ResidentG5PositionMixedStorageMode {

    /**
     * Stores inline records in the primary {@code .gdbb} page and keeps a complete sequential
     * {@code .gdbpos} record stream for all positional postings.
     *
     * <p>This mode is useful for conservative validation and replacement paths that prefer a full
     * mirror of positional evidence in the sidecar artifact.</p>
     */
    POSITION_MIXED_MIRRORED,

    /**
     * Stores inline records only in the primary {@code .gdbb} page and emits {@code .gdbpos} records
     * only for postings selected as external inside mixed pages.
     *
     * <p>This is the default mode for new mixed positional barrels. External references in the
     * primary page point into the compact external-only {@code .gdbpos} stream.</p>
     */
    POSITION_MIXED_OPTIMIZED
}
