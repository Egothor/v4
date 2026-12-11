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
 * Status returned by provisional positional execution ports.
 *
 * <p>The status is part of the Gamma G8 positional-access boundary. It describes normal
 * query-time states without requiring exceptions for no-position, no-term, exhausted, or
 * resource-control outcomes. Storage adapters may still throw for invalid API use or broken
 * lifecycle ownership, but accessed positional evidence failures should be reported through these
 * values where possible.</p>
 */
public enum ExecutionPositionStatus {

    /**
     * A position cursor was successfully reset or a position window was successfully filled.
     */
    SUCCESS,

    /**
     * The current candidate position stream has been fully consumed.
     */
    EXHAUSTED,

    /**
     * The field is known not to provide positional search evidence.
     */
    FIELD_NOT_POSITIONAL,

    /**
     * No positional evidence is available for the requested candidate through this adapter.
     */
    NO_POSITION_EVIDENCE,

    /**
     * The requested term is absent from the barrel or the requested candidate does not carry it.
     */
    CANDIDATE_DOES_NOT_HAVE_TERM,

    /**
     * Manifest-referenced positional evidence is missing, corrupt, or unavailable to the adapter.
     */
    MISSING_OR_CORRUPT_POSITIONAL_EVIDENCE,

    /**
     * The requested record or query exceeded a configured positional resource limit.
     */
    RESOURCE_LIMIT_EXCEEDED,

    /**
     * An accessed positional record was structurally malformed or inconsistent with primary
     * posting evidence.
     */
    MALFORMED_ACCESSED_RECORD,

    /**
     * A storage adapter could not access positional evidence because of an I/O failure.
     */
    IO_ACCESS_FAILURE,

    /**
     * The position request does not belong to the snapshot or barrel represented by this access
     * object.
     */
    SNAPSHOT_MISMATCH
}
