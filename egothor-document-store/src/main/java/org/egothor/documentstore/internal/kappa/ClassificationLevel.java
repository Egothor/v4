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

package org.egothor.documentstore.internal.kappa;

/**
 * Ordered confidentiality and classification level for a Kappa document-store security domain.
 */
enum ClassificationLevel {
    /**
     * Public or explicitly releasable source material.
     */
    PUBLIC(0),

    /**
     * Internal source material with ordinary organizational disclosure controls.
     */
    INTERNAL(1),

    /**
     * Confidential source material.
     */
    CONFIDENTIAL(2),

    /**
     * Secret source material.
     */
    SECRET(3),

    /**
     * Highest configured source-material classification in the first K8 model slice.
     */
    TOP_SECRET(4);

    private final int rank;

    ClassificationLevel(final int rank) {
        this.rank = rank;
    }

    int code() {
        return rank;
    }

    static ClassificationLevel fromCode(final int code) {
        for (final ClassificationLevel level : values()) {
            if (level.rank == code) {
                return level;
            }
        }
        throw new IllegalArgumentException("Stored security label classification level is unsupported.");
    }

    boolean isAtLeastAsStrictAs(final ClassificationLevel other) {
        return rank >= other.rank;
    }

    boolean isStricterThan(final ClassificationLevel other) {
        return rank > other.rank;
    }
}
