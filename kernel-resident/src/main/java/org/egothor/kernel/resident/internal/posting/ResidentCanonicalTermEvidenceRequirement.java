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

package org.egothor.kernel.resident.internal.posting;

import java.util.Arrays;
import java.util.Objects;

/**
 * Replacement-time declaration of posting fields that require canonical term evidence.
 *
 * <p>The declaration is an internal control-plane carrier used while publishing replacement
 * barrels. It does not participate in exact query execution and is not a query-path cache. A source
 * term whose field is declared here must contribute valid canonical term evidence when that source
 * emits live postings for the term into a replacement barrel.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and safe to share between replacement
 * planning and publication code.</p>
 */
public final class ResidentCanonicalTermEvidenceRequirement {

    /**
     * Empty requirement for exact-only sources.
     */
    public static final ResidentCanonicalTermEvidenceRequirement EMPTY =
            new ResidentCanonicalTermEvidenceRequirement(new int[0]);

    private final int[] fieldIds;

    private ResidentCanonicalTermEvidenceRequirement(final int[] fieldIds) {
        this.fieldIds = fieldIds;
    }

    /**
     * Builds a requirement from field identifiers.
     *
     * @param requiredFieldIds field identifiers whose surviving terms require canonical evidence
     * @return immutable replacement-time evidence requirement
     * @throws NullPointerException if {@code requiredFieldIds} is {@code null}
     * @throws IllegalArgumentException if a field identifier is negative
     */
    public static ResidentCanonicalTermEvidenceRequirement fromRequiredFieldIds(final int[] requiredFieldIds) {
        Objects.requireNonNull(requiredFieldIds, "requiredFieldIds");
        if (requiredFieldIds.length == 0) {
            return EMPTY;
        }
        final int[] copy = requiredFieldIds.clone();
        Arrays.sort(copy);
        int uniqueCount = 0;
        int previous = -1;
        for (final int fieldId : copy) {
            if (fieldId < 0) {
                throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
            }
            if (uniqueCount == 0 || fieldId != previous) {
                copy[uniqueCount] = fieldId;
                uniqueCount++;
                previous = fieldId;
            }
        }
        if (uniqueCount == 0) {
            return EMPTY;
        }
        return new ResidentCanonicalTermEvidenceRequirement(Arrays.copyOf(copy, uniqueCount));
    }

    /**
     * Builds a field-level requirement from existing source canonical evidence.
     *
     * <p>This is used for pre-B8c barrels that do not yet carry durable per-scope lazy-prefix
     * capability metadata. It preserves fail-closed behavior for fields that are known to have
     * canonical evidence in the source barrel while exact-only barrels remain evidence-free.</p>
     *
     * @param evidence source canonical term evidence
     * @return field-level evidence requirement
     * @throws NullPointerException if {@code evidence} is {@code null}
     */
    public static ResidentCanonicalTermEvidenceRequirement fromCanonicalEvidence(
            final ResidentCanonicalTermEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        if (evidence.count() == 0) {
            return EMPTY;
        }
        final int[] fieldIds = new int[evidence.count()];
        for (int index = 0; index < evidence.count(); index++) {
            fieldIds[index] = evidence.fieldIdAt(index);
        }
        return fromRequiredFieldIds(fieldIds);
    }

    /**
     * Returns a requirement that contains all fields from both inputs.
     *
     * @param left first requirement
     * @param right second requirement
     * @return immutable union requirement
     * @throws NullPointerException if an argument is {@code null}
     */
    public static ResidentCanonicalTermEvidenceRequirement union(
            final ResidentCanonicalTermEvidenceRequirement left,
            final ResidentCanonicalTermEvidenceRequirement right) {
        Objects.requireNonNull(left, "left");
        Objects.requireNonNull(right, "right");
        if (left.fieldIds.length == 0) {
            return right;
        }
        if (right.fieldIds.length == 0) {
            return left;
        }
        final int[] merged = new int[Math.addExact(left.fieldIds.length, right.fieldIds.length)];
        System.arraycopy(left.fieldIds, 0, merged, 0, left.fieldIds.length);
        System.arraycopy(right.fieldIds, 0, merged, left.fieldIds.length, right.fieldIds.length);
        return fromRequiredFieldIds(merged);
    }

    /**
     * Returns whether surviving source terms in the supplied field require canonical evidence.
     *
     * @param fieldId non-negative posting field identifier
     * @return {@code true} if the field requires canonical evidence
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public boolean requiresField(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        return Arrays.binarySearch(this.fieldIds, fieldId) >= 0;
    }

    /**
     * Returns whether this requirement is empty.
     *
     * @return {@code true} if no field requires canonical evidence
     */
    public boolean isEmpty() {
        return this.fieldIds.length == 0;
    }
}
