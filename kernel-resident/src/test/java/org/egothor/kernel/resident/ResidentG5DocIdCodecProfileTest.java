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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class ResidentG5DocIdCodecProfileTest {

    @Test
    void defaultProfileEnablesAllStableDocIdCodecs() {
        final ResidentG5DocIdCodecProfile profile = ResidentG5DocIdCodecProfile.defaults();

        assertTrue(profile.enables(ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7));
        assertTrue(profile.enables(ResidentG5DocIdPageCodec.DOCID_BITMAP));
        assertTrue(profile.enables(ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL));
    }

    @Test
    void supportsFocusedCodecSetsForTestsAndBenchmarks() {
        final ResidentG5DocIdCodecProfile deltaOnly = ResidentG5DocIdCodecProfile.deltaOnly();
        final ResidentG5DocIdCodecProfile bitmapOnly =
                ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_BITMAP);
        final ResidentG5DocIdCodecProfile contiguousOnly =
                ResidentG5DocIdCodecProfile.of(ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL);
        final ResidentG5DocIdCodecProfile deltaBitmap = ResidentG5DocIdCodecProfile.of(
                EnumSet.of(
                        ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7,
                        ResidentG5DocIdPageCodec.DOCID_BITMAP));
        final ResidentG5DocIdCodecProfile deltaContiguous = ResidentG5DocIdCodecProfile.of(
                EnumSet.of(
                        ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7,
                        ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL));

        assertTrue(deltaOnly.enables(ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7));
        assertFalse(deltaOnly.enables(ResidentG5DocIdPageCodec.DOCID_BITMAP));
        assertTrue(bitmapOnly.enables(ResidentG5DocIdPageCodec.DOCID_BITMAP));
        assertFalse(bitmapOnly.enables(ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7));
        assertTrue(contiguousOnly.enables(ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL));
        assertTrue(deltaBitmap.enables(ResidentG5DocIdPageCodec.DOCID_BITMAP));
        assertTrue(deltaContiguous.enables(ResidentG5DocIdPageCodec.DOCID_CONTIGUOUS_ALL));
    }

    @Test
    void rejectsEmptyAndNullProfileValues() {
        assertThrows(IllegalArgumentException.class, () -> ResidentG5DocIdCodecProfile.of(Set.of()));
        assertThrows(NullPointerException.class, () -> ResidentG5DocIdCodecProfile.of((Set<ResidentG5DocIdPageCodec>) null));
        assertThrows(NullPointerException.class, () -> ResidentG5DocIdCodecProfile.of(
                ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7,
                (ResidentG5DocIdPageCodec) null));
    }
}
