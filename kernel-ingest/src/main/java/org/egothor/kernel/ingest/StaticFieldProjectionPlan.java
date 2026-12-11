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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable ordered projection plan suitable for small and medium schemas.
 *
 * <p>The implementation stores projection rules in an array and performs a linear scan when routes
 * are requested. This keeps the implementation simple and allocation-free after construction. Large
 * schemas can replace it with a pre-indexed implementation without changing the compiler contract.</p>
 */
public final class StaticFieldProjectionPlan implements FieldProjectionPlan {

    private final FieldProjection[] projections;

    /**
     * Creates a projection plan from deterministic projection rules.
     *
     * @param projections non-empty ordered list of projection rules
     * @throws NullPointerException if {@code projections} or any element is {@code null}
     * @throws IllegalArgumentException if {@code projections} is empty
     */
    public StaticFieldProjectionPlan(final List<FieldProjection> projections) {
        Objects.requireNonNull(projections, "projections");
        if (projections.isEmpty()) {
            throw new IllegalArgumentException("projections must not be empty.");
        }
        final ArrayList<FieldProjection> copy = new ArrayList<>(projections.size());
        int projectionIndex = 0;
        for (FieldProjection projection : projections) {
            copy.add(Objects.requireNonNull(projection, "projections[" + projectionIndex + "]"));
            projectionIndex++;
        }
        this.projections = copy.toArray(new FieldProjection[0]);
    }

    /**
     * Returns the number of configured routes for a source field.
     *
     * @param sourceFieldName source field name
     * @return non-negative route count
     * @throws NullPointerException if {@code sourceFieldName} is {@code null}
     */
    @Override
    public int routeCount(final String sourceFieldName) {
        Objects.requireNonNull(sourceFieldName, "sourceFieldName");
        int count = 0;
        for (FieldProjection projection : this.projections) {
            if (projection.sourceFieldName().equals(sourceFieldName)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Returns a configured route for a source field.
     *
     * @param sourceFieldName source field name
     * @param routeOrdinal zero-based route ordinal
     * @return matching projection rule
     * @throws NullPointerException if {@code sourceFieldName} is {@code null}
     * @throws IndexOutOfBoundsException if {@code routeOrdinal} is outside the matching route range
     */
    @Override
    public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
        Objects.requireNonNull(sourceFieldName, "sourceFieldName");
        if (routeOrdinal < 0) {
            throw new IndexOutOfBoundsException("routeOrdinal must be non-negative: " + routeOrdinal);
        }
        int current = 0;
        for (FieldProjection projection : this.projections) {
            if (projection.sourceFieldName().equals(sourceFieldName)) {
                if (current == routeOrdinal) {
                    return projection;
                }
                current++;
            }
        }
        throw new IndexOutOfBoundsException(
                "routeOrdinal is outside the projection route range: " + routeOrdinal);
    }
}
