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

package org.egothor.server.internal.pipeline;

/**
 * Server-level global pipeline registry operations recorded in redacted audit events.
 */
public enum PipelineOperation {
    /**
     * Reads safe pipeline catalog metadata.
     */
    PIPELINE_CATALOG_READ,
    /**
     * Creates a draft pipeline template.
     */
    PIPELINE_CATALOG_CREATE,
    /**
     * Updates a draft pipeline template descriptor.
     */
    PIPELINE_CATALOG_UPDATE_DRAFT,
    /**
     * Activates a pipeline template version.
     */
    PIPELINE_CATALOG_ACTIVATE,
    /**
     * Deprecates a pipeline template version.
     */
    PIPELINE_CATALOG_DEPRECATE,
    /**
     * Disables a pipeline template version.
     */
    PIPELINE_CATALOG_DISABLE,
    /**
     * Deletes a draft pipeline template version.
     */
    PIPELINE_CATALOG_DELETE_DRAFT,
    /**
     * Validates a pipeline template descriptor.
     */
    PIPELINE_CATALOG_VALIDATE,
    /**
     * Binds a materialized pipeline template snapshot to an index.
     */
    PIPELINE_INDEX_BIND,
    /**
     * Simulates a template or draft descriptor over bounded caller input.
     */
    PIPELINE_TEMPLATE_SIMULATE,
    /**
     * Changes component simulation policy.
     */
    PIPELINE_COMPONENT_SIMULATION_POLICY
}
