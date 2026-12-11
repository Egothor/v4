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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.egothor.kernel.query.execution.ExactBooleanExecutionHit;
import org.junit.jupiter.api.Test;

final class ResidentCandidateWindowTest {

    @Test
    void copiesPrimitiveEvidenceInLocalRankOrder() {
        final ResidentCandidateSource source = new ResidentCandidateSource();
        final ResidentCandidateWindow window = new ResidentCandidateWindow(source, 7L, List.of(
                new ExactBooleanExecutionHit(11L, 0, 3L, 2, 4.5D),
                new ExactBooleanExecutionHit(12L, 1, 4L, 5, 1.25D)));
        assertEquals(7L, window.manifestGeneration());
        assertSame(source, window.source());
        assertEquals(2, window.size());
        assertEquals(11L, window.barrelId(0));
        assertEquals(1, window.barrelOrder(1));
        assertEquals(4L, window.barrelGeneration(1));
        assertEquals(2, window.localDocId(0));
        assertEquals(1.25D, window.score(1));
    }

    @Test
    void emptyWindowHasNoCandidateOrMutableArraySurface() {
        final ResidentCandidateSource source = new ResidentCandidateSource();
        final ResidentCandidateWindow window = new ResidentCandidateWindow(source, 0L, List.of());
        assertSame(source, window.source());
        assertNotSame(new ResidentCandidateSource(), window.source());
        assertEquals(0L, window.manifestGeneration());
        assertEquals(0, window.size());
        assertThrows(IndexOutOfBoundsException.class, () -> window.barrelId(0));
        assertThrows(IndexOutOfBoundsException.class, () -> window.barrelOrder(0));
        assertThrows(IndexOutOfBoundsException.class, () -> window.barrelGeneration(0));
        assertThrows(IndexOutOfBoundsException.class, () -> window.localDocId(0));
        assertThrows(IndexOutOfBoundsException.class, () -> window.score(0));
    }

    @Test
    void negativeGenerationAndRankFailClosed() {
        final ResidentCandidateSource source = new ResidentCandidateSource();
        assertThrows(NullPointerException.class,
                () -> new ResidentCandidateWindow(null, 0L, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new ResidentCandidateWindow(source, -1L, List.of()));
        final ResidentCandidateWindow window = new ResidentCandidateWindow(source, 1L,
                List.of(new ExactBooleanExecutionHit(1L, 0, 1L, 0, 0.0D)));
        assertThrows(IndexOutOfBoundsException.class, () -> window.barrelId(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> window.barrelOrder(1));
        assertThrows(IndexOutOfBoundsException.class, () -> window.barrelGeneration(1));
        assertThrows(IndexOutOfBoundsException.class, () -> window.localDocId(1));
        assertThrows(IndexOutOfBoundsException.class, () -> window.score(1));
        final ResidentCandidateWindow nonFinite = new ResidentCandidateWindow(source, 1L,
                List.of(new ExactBooleanExecutionHit(1L, 0, 1L, 0, Double.POSITIVE_INFINITY)));
        assertEquals(Double.POSITIVE_INFINITY, nonFinite.score(0));
    }
}
