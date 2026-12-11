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

package org.egothor.kernel.resident.internal.persistence;

import org.egothor.kernel.resident.ResidentG5PositionMixedStorageMode;

/**
 * Typed fixed-width barrel build attributes persisted in the manifest entry.
 *
 * <p>The record is intentionally small and bounded. It is not a general property map; E1c uses it
 * to preserve durable lossy positional evidence diagnostics across reopen, cleanup, and retained
 * live-doc publications.</p>
 */
record ResidentBarrelStaticAttributes(
        int version,
        int flags,
        long positionalTruncatedRecordCount,
        long positionalTruncatedPositionValueCount) {

    static final int VERSION = 1;
    static final int LOSSY_POSITIONAL_EVIDENCE_FLAG = 1;
    static final int POSITION_MIXED_OPTIMIZED_FLAG = 1 << 1;
    static final int POSITION_MIXED_MIRRORED_FLAG = 1 << 2;
    private static final int SUPPORTED_FLAGS = LOSSY_POSITIONAL_EVIDENCE_FLAG
            | POSITION_MIXED_OPTIMIZED_FLAG
            | POSITION_MIXED_MIRRORED_FLAG;

    private static final ResidentBarrelStaticAttributes ABSENT =
            new ResidentBarrelStaticAttributes(0, 0, 0L, 0L);

    static ResidentBarrelStaticAttributes absent() {
        return ABSENT;
    }

    static ResidentBarrelStaticAttributes lossyPositionalEvidence(
            final long truncatedRecordCount,
            final long truncatedPositionValueCount) {
        return of(false, null, truncatedRecordCount, truncatedPositionValueCount);
    }

    static ResidentBarrelStaticAttributes of(
            final boolean hasMixedPositionPages,
            final ResidentG5PositionMixedStorageMode mixedStorageMode,
            final long truncatedRecordCount,
            final long truncatedPositionValueCount) {
        int flags = 0;
        if (truncatedRecordCount > 0L || truncatedPositionValueCount > 0L) {
            flags |= LOSSY_POSITIONAL_EVIDENCE_FLAG;
        }
        if (hasMixedPositionPages) {
            if (mixedStorageMode == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED) {
                flags |= POSITION_MIXED_OPTIMIZED_FLAG;
            } else if (mixedStorageMode == ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED) {
                flags |= POSITION_MIXED_MIRRORED_FLAG;
            } else {
                throw new NullPointerException("mixedStorageMode");
            }
        }
        if (flags == 0) {
            return absent();
        }
        return new ResidentBarrelStaticAttributes(
                VERSION,
                flags,
                truncatedRecordCount,
                truncatedPositionValueCount);
    }

    ResidentBarrelStaticAttributes {
        if (version == 0) {
            if (flags != 0 || positionalTruncatedRecordCount != 0L
                    || positionalTruncatedPositionValueCount != 0L) {
                throw new IllegalArgumentException("Absent barrel static attributes must have zero payload.");
            }
        } else if (version != VERSION) {
            throw new IllegalArgumentException("Unsupported barrel static attributes version: " + version);
        }
        if ((flags & ~SUPPORTED_FLAGS) != 0) {
            throw new IllegalArgumentException("Unsupported barrel static attributes flags: " + flags);
        }
        if ((flags & POSITION_MIXED_OPTIMIZED_FLAG) != 0 && (flags & POSITION_MIXED_MIRRORED_FLAG) != 0) {
            throw new IllegalArgumentException("Mixed position storage flags are mutually exclusive.");
        }
        if (positionalTruncatedRecordCount < 0L) {
            throw new IllegalArgumentException(
                    "positionalTruncatedRecordCount must be non-negative: " + positionalTruncatedRecordCount);
        }
        if (positionalTruncatedPositionValueCount < 0L) {
            throw new IllegalArgumentException(
                    "positionalTruncatedPositionValueCount must be non-negative: "
                            + positionalTruncatedPositionValueCount);
        }
        if ((flags & LOSSY_POSITIONAL_EVIDENCE_FLAG) == 0
                && (positionalTruncatedRecordCount != 0L || positionalTruncatedPositionValueCount != 0L)) {
            throw new IllegalArgumentException("Positional truncation counters require the lossy evidence flag.");
        }
    }

    boolean hasAttributes() {
        return this.version != 0;
    }

    boolean lossyPositionalEvidence() {
        return (this.flags & LOSSY_POSITIONAL_EVIDENCE_FLAG) != 0;
    }

    boolean hasMixedPositionPages() {
        return (this.flags & (POSITION_MIXED_OPTIMIZED_FLAG | POSITION_MIXED_MIRRORED_FLAG)) != 0;
    }

    ResidentG5PositionMixedStorageMode mixedStorageMode() {
        if ((this.flags & POSITION_MIXED_MIRRORED_FLAG) != 0) {
            return ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED;
        }
        return ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED;
    }
}
