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

package org.egothor.server.internal.index;

import java.util.Objects;
import java.util.Set;

/**
 * Index-local field descriptor persisted by T10.
 *
 * @param fieldName external field name
 * @param fieldId numeric kernel field id
 * @param fieldType product field type
 * @param searchable whether the field can be searched by later milestones
 * @param stored whether metadata/materialization is retained for later milestones
 * @param multiValue whether multiple values are allowed
 * @param required whether the field is required by product configuration
 * @param pipelineSnapshotRef local pipeline snapshot id
 * @param capabilities field capabilities
 */
record IndexFieldDescriptor(
        String fieldName,
        int fieldId,
        IndexFieldType fieldType,
        boolean searchable,
        boolean stored,
        boolean multiValue,
        boolean required,
        String pipelineSnapshotRef,
        Set<IndexCapability> capabilities) {

    IndexFieldDescriptor {
        fieldName = IndexValidation.validateFieldName(fieldName);
        fieldId = IndexValidation.validatePositiveInt(fieldId + 1, "fieldId") - 1;
        fieldType = Objects.requireNonNull(fieldType, "fieldType");
        pipelineSnapshotRef = IndexValidation.validateMachineId(pipelineSnapshotRef, "pipelineSnapshotRef");
        capabilities = IndexValidation.validateCapabilities(capabilities);
    }
}
