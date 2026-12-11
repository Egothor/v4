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

import java.math.BigDecimal;
import java.util.Objects;

/**
 * One immutable physical-index membership in a read-only metaindex definition.
 *
 * @param indexId physical index machine ID
 * @param physicalIncarnationId immutable identity of the referenced physical index incarnation
 * @param weight positive decimal local-score multiplier
 */
public record CatalogMetaIndexMember(String indexId, String physicalIncarnationId, BigDecimal weight) {

    private static final BigDecimal MIN_WEIGHT = new BigDecimal("0.000001");
    private static final BigDecimal MAX_WEIGHT = new BigDecimal("1000000");

    /**
     * Validates a membership without reading the referenced index; the enclosing catalog checks
     * existence and incarnation against its physical records.
     */
    public CatalogMetaIndexMember {
        indexId = CatalogValidation.validateMachineId(indexId, "indexId");
        physicalIncarnationId = CatalogValidation.validateReference(
                physicalIncarnationId, "physicalIncarnationId");
        weight = Objects.requireNonNull(weight, "weight");
        if (weight.scale() > 6 || weight.compareTo(MIN_WEIGHT) < 0 || weight.compareTo(MAX_WEIGHT) > 0) {
            throw new ServerCatalogFormatException("Metaindex member weight is outside the accepted range.");
        }
        weight = weight.stripTrailingZeros();
        if (weight.scale() < 0) {
            weight = weight.setScale(0);
        }
    }

    /**
     * Returns a redacted diagnostic marker that contains no hidden physical identity or weight.
     *
     * @return redacted diagnostic text
     */
    @Override
    public String toString() {
        return "CatalogMetaIndexMember[redacted]";
    }
}
