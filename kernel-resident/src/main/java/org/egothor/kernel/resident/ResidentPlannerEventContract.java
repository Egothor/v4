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

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DeleteByQuery;
import org.egothor.kernel.api.indexing.DocumentMutation;

final class ResidentPlannerEventContract {

    private ResidentPlannerEventContract() {
    }

    static ResidentPlannerEventType classify(final ResidentPlannerEventOperation operation) {
        return Objects.requireNonNull(operation, "operation").eventType();
    }

    static void validateNotDynamizationEvent(final ResidentPlannerEventOperation operation) {
        if (classify(operation) != ResidentPlannerEventType.NOT_A_DYNAMIZATION_EVENT) {
            throw new IllegalArgumentException("Operation is a dynamization event.");
        }
    }

    static ResidentPlannerEventOperation classifyPersistentApplyMutations(
            final List<DocumentMutation> mutations) {
        Objects.requireNonNull(mutations, "mutations");
        if (mutations.isEmpty()) {
            return ResidentPlannerEventOperation.NO_EFFECT_MUTATION_BATCH;
        }
        boolean addOnly = true;
        boolean deleteOnly = true;
        for (final DocumentMutation candidate : mutations) {
            final DocumentMutation mutation = Objects.requireNonNull(candidate, "mutation");
            addOnly = addOnly && mutation instanceof AddDocument;
            deleteOnly = deleteOnly && mutation instanceof DeleteByQuery;
        }
        return classifyPersistentApplyMutationShape(mutations.size(), addOnly, deleteOnly);
    }

    static ResidentPlannerEventOperation classifyPersistentApplyMutationShape(
            final int mutationCount,
            final boolean addOnly,
            final boolean deleteOnly) {
        if (mutationCount < 0) {
            throw new IllegalArgumentException("mutationCount must be non-negative.");
        }
        if (mutationCount == 0) {
            return ResidentPlannerEventOperation.NO_EFFECT_MUTATION_BATCH;
        }
        if (addOnly) {
            return ResidentPlannerEventOperation.APPLY_MUTATIONS_ADD_ONLY;
        }
        if (deleteOnly) {
            return ResidentPlannerEventOperation.APPLY_MUTATIONS_DELETE_ONLY;
        }
        return ResidentPlannerEventOperation.APPLY_MUTATIONS_MIXED_ORDERED;
    }
}
