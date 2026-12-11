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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Immutable persistent T9 global pipeline registry snapshot.
 *
 * @param registryId stable registry id
 * @param sequence monotonic registry sequence
 * @param templates sorted template records
 */
record PipelineRegistrySnapshot(
        String registryId,
        long sequence,
        List<PipelineTemplateRecord> templates) {

    static final String FORMAT = "egothor-pipeline-registry";
    static final int VERSION = 1;

    PipelineRegistrySnapshot {
        registryId = PipelineValidation.validateRegistryId(registryId);
        sequence = PipelineValidation.validateNonNegativeLong(sequence, "sequence");
        Objects.requireNonNull(templates, "templates");
        if (templates.size() > PipelineValidation.MAX_TEMPLATE_COUNT) {
            throw new PipelineRegistryFormatException("Pipeline registry contains too many templates.");
        }
        final ArrayList<PipelineTemplateRecord> copy = new ArrayList<>(templates);
        copy.sort(Comparator.comparing(PipelineTemplateRecord::pipelineId));
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).pipelineId().equals(copy.get(index).pipelineId())) {
                throw new PipelineRegistryFormatException("Duplicate pipelineId values are not allowed.");
            }
        }
        templates = List.copyOf(copy);
    }

    static PipelineRegistrySnapshot empty() {
        return new PipelineRegistrySnapshot(PipelineValidation.newRegistryId(), 0L, List.of());
    }

    PipelineRegistrySnapshot withNextSequence() {
        return new PipelineRegistrySnapshot(registryId, Math.addExact(sequence, 1L), templates);
    }

    PipelineTemplateRecord template(final String pipelineId) {
        final String validated = PipelineValidation.validatePipelineId(pipelineId);
        for (final PipelineTemplateRecord template : templates) {
            if (template.pipelineId().equals(validated)) {
                return template;
            }
        }
        throw new PipelineRegistryFormatException("Pipeline template is missing.");
    }

    PipelineRegistrySnapshot withTemplate(final PipelineTemplateRecord template) {
        final ArrayList<PipelineTemplateRecord> next = new ArrayList<>(templates.size() + 1);
        boolean replaced = false;
        for (final PipelineTemplateRecord existing : templates) {
            if (existing.pipelineId().equals(template.pipelineId())) {
                next.add(template);
                replaced = true;
            } else {
                next.add(existing);
            }
        }
        if (!replaced) {
            next.add(template);
        }
        return new PipelineRegistrySnapshot(registryId, sequence, next);
    }

    PipelineRegistrySnapshot withoutTemplate(final String pipelineId) {
        final String validated = PipelineValidation.validatePipelineId(pipelineId);
        final ArrayList<PipelineTemplateRecord> next = new ArrayList<>(templates.size());
        boolean removed = false;
        for (final PipelineTemplateRecord existing : templates) {
            if (existing.pipelineId().equals(validated)) {
                removed = true;
            } else {
                next.add(existing);
            }
        }
        if (!removed) {
            throw new PipelineRegistryFormatException("Pipeline template is missing.");
        }
        return new PipelineRegistrySnapshot(registryId, sequence, next);
    }

    @Override
    public String toString() {
        return "PipelineRegistrySnapshot[registryId=" + registryId
                + ",sequence=" + sequence
                + ",templateCount=" + templates.size() + "]";
    }
}
