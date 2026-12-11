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

import java.util.Objects;

/**
 * Immutable configuration profile for one ingestion compiler and its reusable workspace.
 *
 * <p>The profile fixes buffer starting capacities, integer evidence range, dropped-token behavior,
 * and field-length measurement. Buffer capacities are initial capacities only; workspace buffers may
 * grow when a document exceeds the configured starting size.</p>
 *
 * @param initialTokenCapacity initial per-document lexical occurrence capacity
 * @param initialByteCapacity initial normalized-term scratch byte capacity
 * @param initialFieldCapacity initial target-field state capacity
 * @param maxEvidenceWeight maximum positive compact evidence weight accepted from variant producers
 * @param droppedTokenPolicy policy controlling target-position effects of rejected tokens
 * @param fieldLengthPolicy field-length measurement policy
 */
public record IngestProfile(
        int initialTokenCapacity,
        int initialByteCapacity,
        int initialFieldCapacity,
        int maxEvidenceWeight,
        DroppedTokenPolicy droppedTokenPolicy,
        FieldLengthPolicy fieldLengthPolicy) {

    /** Default compact evidence range maximum used by {@link #defaultProfile()}. */
    public static final int DEFAULT_MAX_EVIDENCE_WEIGHT = 1023;

    /**
     * Creates a validated profile.
     *
     * @throws NullPointerException if a policy argument is {@code null}
     * @throws IllegalArgumentException if a capacity is not positive or {@code maxEvidenceWeight}
     *         is outside {@code 1..65535}
     */
    public IngestProfile {
        if (initialTokenCapacity <= 0) {
            throw new IllegalArgumentException("initialTokenCapacity must be positive: " + initialTokenCapacity);
        }
        if (initialByteCapacity <= 0) {
            throw new IllegalArgumentException("initialByteCapacity must be positive: " + initialByteCapacity);
        }
        if (initialFieldCapacity <= 0) {
            throw new IllegalArgumentException("initialFieldCapacity must be positive: " + initialFieldCapacity);
        }
        if (maxEvidenceWeight <= 0 || maxEvidenceWeight > 65_535) {
            throw new IllegalArgumentException("maxEvidenceWeight must be in range 1..65535: " + maxEvidenceWeight);
        }
        droppedTokenPolicy = Objects.requireNonNull(droppedTokenPolicy, "droppedTokenPolicy");
        fieldLengthPolicy = Objects.requireNonNull(fieldLengthPolicy, "fieldLengthPolicy");
    }

    /**
     * Returns the default profile for compact full-text ingestion experiments.
     *
     * @return default profile using removed stop-word positions and accepted-position length accounting
     */
    public static IngestProfile defaultProfile() {
        return new IngestProfile(
                256,
                4096,
                16,
                DEFAULT_MAX_EVIDENCE_WEIGHT,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
    }
}
