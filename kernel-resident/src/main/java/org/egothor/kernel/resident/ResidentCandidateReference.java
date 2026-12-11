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
 * Detached physical reference for one displayed candidate.
 *
 * <p>The reference is meaningful only for the resident kernel instance and exact manifest
 * generation that produced it. It is not a durable document identifier or a routing map entry.
 * It contains no key, metadata, cursor or reader lease.</p>
 *
 * @param source opaque kernel instance that produced the candidate
 * @param manifestGeneration pinned generation used for query execution
 * @param barrelOrder source position in that generation's active barrel list
 * @param barrelId source barrel identifier
 * @param barrelGeneration immutable source barrel generation
 * @param localDocId barrel-local document identifier
 */
public record ResidentCandidateReference(
        ResidentCandidateSource source,
        long manifestGeneration,
        int barrelOrder,
        long barrelId,
        long barrelGeneration,
        int localDocId) {

    /** Creates a structurally valid detached reference. */
    public ResidentCandidateReference {
        source = java.util.Objects.requireNonNull(source, "source");
        if (manifestGeneration < 0L || barrelOrder < 0 || barrelId < 0L
                || barrelGeneration < 0L || localDocId < 0) {
            throw new IllegalArgumentException("Resident candidate reference is invalid.");
        }
    }
}
