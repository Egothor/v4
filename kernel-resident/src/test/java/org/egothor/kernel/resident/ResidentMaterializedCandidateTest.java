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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.term.TermHash;
import org.junit.jupiter.api.Test;

final class ResidentMaterializedCandidateTest {

    @Test
    void scoreOnlyAndMarkerOnlyPayloadsNeedNoDocumentKey() {
        final ResidentMaterializedCandidate scoreOnly = new ResidentMaterializedCandidate(false, null, null);
        assertFalse(scoreOnly.documentKeyPresent());
        assertNull(scoreOnly.documentKey());
        assertNull(scoreOnly.metadata());
        final ResidentMaterializedCandidate markerOnly = new ResidentMaterializedCandidate(true, null, null);
        assertTrue(markerOnly.documentKeyPresent());
        assertNull(markerOnly.documentKey());
    }

    @Test
    void returnedKeyRequiresPresenceMarker() {
        final DocumentKey key = DocumentKey.fromUtf8("default-document-key", "id-1", new TermHash(0L, 1L));
        assertThrows(IllegalArgumentException.class, () -> new ResidentMaterializedCandidate(false, key, null));
        assertTrue(new ResidentMaterializedCandidate(true, key, null).documentKeyPresent());
    }
}
