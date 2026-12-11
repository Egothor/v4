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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class ResidentCandidateReferenceTest {

    @Test
    void retainsOnlyDetachedPrimitivePhysicalEvidence() {
        final ResidentCandidateSource source = new ResidentCandidateSource();
        final ResidentCandidateReference reference = new ResidentCandidateReference(source, 1L, 2, 3L, 4L, 5);
        assertSame(source, reference.source());
        assertEquals(1L, reference.manifestGeneration());
        assertEquals(2, reference.barrelOrder());
        assertEquals(3L, reference.barrelId());
        assertEquals(4L, reference.barrelGeneration());
        assertEquals(5, reference.localDocId());
    }

    @Test
    void rejectsNegativeIdentifiersIncludingEachBoundary() {
        final ResidentCandidateSource source = new ResidentCandidateSource();
        assertThrows(NullPointerException.class,
                () -> new ResidentCandidateReference(null, 0L, 0, 0L, 0L, 0));
        assertThrows(IllegalArgumentException.class, () -> new ResidentCandidateReference(source, -1L, 0, 0L, 0L, 0));
        assertThrows(IllegalArgumentException.class, () -> new ResidentCandidateReference(source, 0L, -1, 0L, 0L, 0));
        assertThrows(IllegalArgumentException.class, () -> new ResidentCandidateReference(source, 0L, 0, -1L, 0L, 0));
        assertThrows(IllegalArgumentException.class, () -> new ResidentCandidateReference(source, 0L, 0, 0L, -1L, 0));
        assertThrows(IllegalArgumentException.class, () -> new ResidentCandidateReference(source, 0L, 0, 0L, 0L, -1));
        assertEquals(0, new ResidentCandidateReference(source, 0L, 0, 0L, 0L, 0).localDocId());
    }
}
