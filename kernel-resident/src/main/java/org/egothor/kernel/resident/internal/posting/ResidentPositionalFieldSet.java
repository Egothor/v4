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
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.SchemaSnapshot;

/**
 * Internal primitive field selector for build-side positional evidence.
 *
 * <p>The selector is resolved from schema control-plane state before resident posting aggregation.
 * It is intentionally not inferred from analyzer identity, local lexicons, prefix capability, or the
 * incidental presence of token positions in resident occurrence arrays.</p>
 */
final class ResidentPositionalFieldSet {

    static final ResidentPositionalFieldSet EMPTY = new ResidentPositionalFieldSet(new int[0], false);

    private final int[] fieldIds;

    private ResidentPositionalFieldSet(final int[] fieldIds, final boolean copy) {
        this.fieldIds = copy ? Arrays.copyOf(fieldIds, fieldIds.length) : fieldIds;
        validateSortedUnique(this.fieldIds);
    }

    static ResidentPositionalFieldSet of(final int... fieldIds) {
        Objects.requireNonNull(fieldIds, "fieldIds");
        if (fieldIds.length == 0) {
            return EMPTY;
        }
        final int[] copy = Arrays.copyOf(fieldIds, fieldIds.length);
        sort(copy);
        final int unique = deduplicateSorted(copy);
        return new ResidentPositionalFieldSet(Arrays.copyOf(copy, unique), false);
    }

    static ResidentPositionalFieldSet fromSchema(final SchemaSnapshot schema) {
        Objects.requireNonNull(schema, "schema");
        final List<FieldDefinition> fields = schema.fields();
        int positionalCount = 0;
        for (final FieldDefinition field : fields) {
            if (field.capabilities().contains(FieldCapability.POSITIONAL_SEARCH)) {
                positionalCount++;
            }
        }
        if (positionalCount == 0) {
            return EMPTY;
        }
        final int[] positionalFieldIds = new int[positionalCount];
        int index = 0;
        for (final FieldDefinition field : fields) {
            if (field.capabilities().contains(FieldCapability.POSITIONAL_SEARCH)) {
                positionalFieldIds[index] = field.fieldId().value();
                index++;
            }
        }
        return of(positionalFieldIds);
    }

    static ResidentPositionalFieldSet fromEvidence(final ResidentSealedPositionalEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        final int termCount = evidence.termCount();
        if (termCount == 0) {
            return EMPTY;
        }
        final int[] positionalFieldIds = new int[termCount];
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            positionalFieldIds[termIndex] = evidence.termFieldId(termIndex);
        }
        return of(positionalFieldIds);
    }

    boolean isEmpty() {
        return this.fieldIds.length == 0;
    }

    int count() {
        return this.fieldIds.length;
    }

    int fieldIdAt(final int index) {
        if (index < 0 || index >= this.fieldIds.length) {
            throw new IndexOutOfBoundsException("field index is outside the positional field range: " + index);
        }
        return this.fieldIds[index];
    }

    boolean contains(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        int low = 0;
        int high = this.fieldIds.length - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int current = this.fieldIds[middle];
            if (current < fieldId) {
                low = middle + 1;
            } else if (current > fieldId) {
                high = middle - 1;
            } else {
                return true;
            }
        }
        return false;
    }

    int[] copyFieldIds() {
        return Arrays.copyOf(this.fieldIds, this.fieldIds.length);
    }

    private static void validateSortedUnique(final int[] values) {
        int previous = -1;
        for (int index = 0; index < values.length; index++) {
            final int value = values[index];
            if (value < 0) {
                throw new IllegalArgumentException("positional field id must be non-negative: " + value);
            }
            if (index > 0 && value <= previous) {
                throw new IllegalArgumentException("positional field ids must be strictly increasing.");
            }
            previous = value;
        }
    }

    private static int deduplicateSorted(final int[] values) {
        int unique = 0;
        int previous = -1;
        for (int index = 0; index < values.length; index++) {
            final int value = values[index];
            if (value < 0) {
                throw new IllegalArgumentException("positional field id must be non-negative: " + value);
            }
            if (index == 0 || value != previous) {
                values[unique] = value;
                unique++;
                previous = value;
            }
        }
        return unique;
    }

    private static void sort(final int[] values) {
        final int count = values.length;
        for (int start = (count >>> 1) - 1; start >= 0; start--) {
            siftDown(values, start, count);
        }
        for (int end = count - 1; end > 0; end--) {
            swap(values, 0, end);
            siftDown(values, 0, end);
        }
    }

    private static void siftDown(final int[] values, final int start, final int end) {
        int root = start;
        while (true) {
            final int leftChild = (root << 1) + 1;
            if (leftChild >= end) {
                return;
            }
            int larger = root;
            if (values[larger] < values[leftChild]) {
                larger = leftChild;
            }
            final int rightChild = leftChild + 1;
            if (rightChild < end && values[larger] < values[rightChild]) {
                larger = rightChild;
            }
            if (larger == root) {
                return;
            }
            swap(values, root, larger);
            root = larger;
        }
    }

    private static void swap(final int[] values, final int left, final int right) {
        final int value = values[left];
        values[left] = values[right];
        values[right] = value;
    }
}
