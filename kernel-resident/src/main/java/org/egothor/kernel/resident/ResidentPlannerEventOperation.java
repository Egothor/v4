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

enum ResidentPlannerEventOperation {
    PERSISTENT_ADD(ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT),
    DELETE_BY_DOCUMENT_KEY(ResidentPlannerEventType.PRE_PUBLICATION_MUTATION_EVENT),
    DELETE_BY_QUERY(ResidentPlannerEventType.PRE_PUBLICATION_MUTATION_EVENT),
    UPDATE_BY_DOCUMENT_KEY(ResidentPlannerEventType.PRE_PUBLICATION_MUTATION_EVENT),
    ADD_OR_UPDATE_DOCUMENTS_BY_DOCUMENT_KEY(ResidentPlannerEventType.PRE_PUBLICATION_MUTATION_EVENT),
    APPLY_MUTATIONS_ADD_ONLY(ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT),
    APPLY_MUTATIONS_DELETE_ONLY(ResidentPlannerEventType.PRE_PUBLICATION_MUTATION_EVENT),
    APPLY_MUTATIONS_MIXED_ORDERED(ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT),
    VOLATILE_DELETE_MUTATION(ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT),
    VOLATILE_UPDATE_BY_DOCUMENT_KEY(ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT),
    VOLATILE_ADD_OR_UPDATE_DOCUMENTS_BY_DOCUMENT_KEY(ResidentPlannerEventType.POST_PUBLICATION_REACTIVE_EVENT),
    INTERNAL_QUERY_TRANSACTION(ResidentPlannerEventType.TEST_ONLY_OR_INTERNAL_SEAM),
    ORDINARY_REORGANIZATION(ResidentPlannerEventType.SNAPSHOT_SAFE_ORDINARY_REORGANIZATION_EVENT),
    TRANSACTION_PLANNER_CONFIGURATION(ResidentPlannerEventType.TEST_ONLY_OR_INTERNAL_SEAM),
    NO_EFFECT_MUTATION_BATCH(ResidentPlannerEventType.NOT_A_DYNAMIZATION_EVENT),
    CLEANUP(ResidentPlannerEventType.NOT_A_DYNAMIZATION_EVENT),
    LAZY_SIDECAR_MATERIALIZATION(ResidentPlannerEventType.NOT_A_DYNAMIZATION_EVENT),
    BACKGROUND_SCHEDULED_DYNAMIZATION(ResidentPlannerEventType.NOT_A_DYNAMIZATION_EVENT);

    private final ResidentPlannerEventType eventType;

    ResidentPlannerEventOperation(final ResidentPlannerEventType eventType) {
        this.eventType = eventType;
    }

    ResidentPlannerEventType eventType() {
        return this.eventType;
    }
}
