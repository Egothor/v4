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

package org.egothor.document.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.egothor.documentstore.kappa.DocumentServerIndexFromSourceRuntime;
import org.junit.jupiter.api.Test;

/** Closed HTTP status mapping for source-backed indexing and materialization results. */
final class DocumentServerIndexFromSourceHttpRoutesTest {

    @Test
    void indexStatusesDistinguishMappingConflictAndUnavailable() {
        assertEquals(200, DocumentServerIndexFromSourceHttpRoutes.statusCode(index("SUCCEEDED", "NONE")));
        assertEquals(409, DocumentServerIndexFromSourceHttpRoutes.statusCode(
                index("FAILED", "SOURCE_MAPPING_CONFLICT")));
        assertEquals(503, DocumentServerIndexFromSourceHttpRoutes.statusCode(
                index("FAILED", "MAPPING_UNAVAILABLE")));
        assertEquals(404, DocumentServerIndexFromSourceHttpRoutes.statusCode(index("DENIED", "NONE")));
    }

    @Test
    void materializationStatusesDistinguishUnavailableFromHidden() {
        assertEquals(200, DocumentServerIndexFromSourceHttpRoutes.materializationStatusCode(
                materialization("MATERIALIZED", "NONE")));
        assertEquals(503, DocumentServerIndexFromSourceHttpRoutes.materializationStatusCode(
                materialization("UNAVAILABLE", "MAPPING_UNAVAILABLE")));
        assertEquals(404, DocumentServerIndexFromSourceHttpRoutes.materializationStatusCode(
                materialization("DENIED", "DENIED")));
    }

    private static DocumentServerIndexFromSourceRuntime.IndexFromSourceResult index(
            final String status, final String reason) {
        return new DocumentServerIndexFromSourceRuntime.IndexFromSourceResult(
                status, reason, "NONE", "ALLOWED", "NOT_ATTEMPTED", "request-test", "correlation-test", null,
                "SUCCEEDED".equals(status));
    }

    private static DocumentServerIndexFromSourceRuntime.MaterializationResult materialization(
            final String status, final String reason) {
        return new DocumentServerIndexFromSourceRuntime.MaterializationResult(
                status, reason, "NONE", "ALLOWED", "request-test", "correlation-test", null);
    }
}
