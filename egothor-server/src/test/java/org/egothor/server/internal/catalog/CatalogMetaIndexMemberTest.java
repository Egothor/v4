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

package org.egothor.server.internal.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

final class CatalogMetaIndexMemberTest {

    @Test
    void acceptsDefaultAndBoundaryWeights() {
        assertEquals(BigDecimal.ONE,
                new CatalogMetaIndexMember("phys-a", "inc-a", BigDecimal.ONE).weight());
        assertEquals(new BigDecimal("0.000001"),
                new CatalogMetaIndexMember("phys-a", "inc-a", new BigDecimal("0.000001")).weight());
        assertEquals(new BigDecimal("1000000"),
                new CatalogMetaIndexMember("phys-a", "inc-a", new BigDecimal("1000000")).weight());
        assertEquals(new BigDecimal("1000"),
                new CatalogMetaIndexMember("phys-a", "inc-a", new BigDecimal("1E+3")).weight());
    }

    @Test
    void rejectsInvalidIdentityAndWeight() {
        assertThrows(ServerCatalogFormatException.class,
                () -> new CatalogMetaIndexMember("A", "inc-a", BigDecimal.ONE));
        assertThrows(ServerCatalogFormatException.class,
                () -> new CatalogMetaIndexMember("phys-a", "inc-a", BigDecimal.ZERO));
        assertThrows(ServerCatalogFormatException.class,
                () -> new CatalogMetaIndexMember("phys-a", "inc-a", new BigDecimal("1.0000001")));
    }

    @Test
    void diagnosticTextRedactsPhysicalIdentityAndWeight() {
        final String text = new CatalogMetaIndexMember(
                "phys-secret", "inc-secret", new BigDecimal("3")).toString();
        assertFalse(text.contains("phys-secret"));
        assertFalse(text.contains("inc-secret"));
        assertFalse(text.contains("3"));
    }
}
