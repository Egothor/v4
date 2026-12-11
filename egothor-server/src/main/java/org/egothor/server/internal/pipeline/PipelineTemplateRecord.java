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
 * Persistent global pipeline template record.
 *
 * @param pipelineId stable machine id
 * @param displayName bounded display name
 * @param description optional bounded description
 * @param versions immutable sorted versions
 */
record PipelineTemplateRecord(
        String pipelineId,
        String displayName,
        String description,
        List<PipelineTemplateVersion> versions) {

    PipelineTemplateRecord {
        pipelineId = PipelineValidation.validatePipelineId(pipelineId);
        displayName = PipelineValidation.validateDisplayName(displayName, "displayName");
        description = PipelineValidation.validateDescription(description, "description");
        Objects.requireNonNull(versions, "versions");
        if (versions.isEmpty()) {
            throw new PipelineRegistryFormatException("Pipeline template must contain at least one version.");
        }
        if (versions.size() > PipelineValidation.MAX_VERSION_COUNT_PER_TEMPLATE) {
            throw new PipelineRegistryFormatException("Pipeline template contains too many versions.");
        }
        final ArrayList<PipelineTemplateVersion> copy = new ArrayList<>(versions);
        copy.sort(Comparator.comparingInt(PipelineTemplateVersion::version));
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).version() == copy.get(index).version()) {
                throw new PipelineRegistryFormatException("Duplicate pipeline template version is not allowed.");
            }
        }
        versions = List.copyOf(copy);
    }

    PipelineTemplateVersion version(final int version) {
        for (final PipelineTemplateVersion templateVersion : versions) {
            if (templateVersion.version() == version) {
                return templateVersion;
            }
        }
        throw new PipelineRegistryFormatException("Pipeline template version is missing.");
    }

    PipelineTemplateVersion latestVersion() {
        return versions.get(versions.size() - 1);
    }

    PipelineTemplateRecord withVersion(final PipelineTemplateVersion version) {
        final ArrayList<PipelineTemplateVersion> next = new ArrayList<>(versions.size() + 1);
        boolean replaced = false;
        for (final PipelineTemplateVersion existing : versions) {
            if (existing.version() == version.version()) {
                next.add(version);
                replaced = true;
            } else {
                next.add(existing);
            }
        }
        if (!replaced) {
            next.add(version);
        }
        return new PipelineTemplateRecord(pipelineId, displayName, description, next);
    }

    PipelineTemplateRecord withoutDraft(final int version) {
        final ArrayList<PipelineTemplateVersion> next = new ArrayList<>(versions.size());
        boolean removed = false;
        for (final PipelineTemplateVersion existing : versions) {
            if (existing.version() == version) {
                if (existing.state() != PipelineTemplateState.DRAFT) {
                    throw new PipelineRegistryFormatException("Only DRAFT pipeline versions can be deleted.");
                }
                removed = true;
            } else {
                next.add(existing);
            }
        }
        if (!removed) {
            throw new PipelineRegistryFormatException("Pipeline draft version is missing.");
        }
        if (next.isEmpty()) {
            throw new PipelineRegistryFormatException("Deleting the last template version is not allowed.");
        }
        return new PipelineTemplateRecord(pipelineId, displayName, description, next);
    }

    boolean isSingleDraft(final int version) {
        return versions.size() == 1
                && versions.get(0).version() == version
                && versions.get(0).state() == PipelineTemplateState.DRAFT;
    }

    @Override
    public String toString() {
        return "PipelineTemplateRecord[pipelineId=" + pipelineId
                + ",versionCount=" + versions.size() + "]";
    }
}
