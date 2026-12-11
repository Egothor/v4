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

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Deterministic built-in pipeline templates backed by public kernel analyzer descriptors.
 */
final class PipelineBuiltIns {

    private PipelineBuiltIns() {
        throw new AssertionError("No instances of PipelineBuiltIns are allowed.");
    }

    static List<PipelineTemplateRecord> templates(final Instant createdAt) {
        return List.of(
                new PipelineTemplateRecord(
                        "plain-text-default",
                        "Plain text default",
                        "Plain text tokenizer with lowercase normalization for ordinary text search.",
                        List.of(PipelineTemplateVersion.draft(
                                1,
                                plainTextDefault(),
                                createdAt).withState(PipelineTemplateState.ACTIVE, createdAt))),
                new PipelineTemplateRecord(
                        "lowercase-text",
                        "Lowercase text",
                        "Plain text tokenizer followed by lowercase normalization.",
                        List.of(PipelineTemplateVersion.draft(
                                1,
                                lowercaseText(),
                                createdAt).withState(PipelineTemplateState.ACTIVE, createdAt))));
    }

    static PipelineDescriptor plainTextDefault() {
        return PipelineDescriptor.create(
                "plain-text-default",
                "plain-text",
                List.of(),
                List.of("lowercase"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of());
    }

    static PipelineDescriptor lowercaseText() {
        return PipelineDescriptor.create(
                "lowercase-text",
                "plain-text",
                List.of(),
                List.of("lowercase"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of());
    }
}
