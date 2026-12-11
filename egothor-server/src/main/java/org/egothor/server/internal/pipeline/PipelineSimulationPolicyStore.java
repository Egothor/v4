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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

final class PipelineSimulationPolicyStore {

    private static final String POLICY_DIRECTORY = "pipelines";
    private static final String POLICY_FILE = "component-simulation-policy.txt";

    private final Path policyDirectory;
    private final Path policyFile;

    PipelineSimulationPolicyStore(final Path serverRoot) {
        final Path normalizedRoot = Objects.requireNonNull(serverRoot, "serverRoot").toAbsolutePath().normalize();
        this.policyDirectory = normalizedRoot.resolve(POLICY_DIRECTORY).normalize();
        this.policyFile = policyDirectory.resolve(POLICY_FILE).normalize();
    }

    Map<String, PipelineAdministrationService.SimulationPolicy> load() {
        if (!Files.isRegularFile(policyFile)) {
            return Map.of();
        }
        final String content;
        try {
            content = Files.readString(policyFile, StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to read pipeline simulation policy file.", exception);
        }
        final LinkedHashMap<String, PipelineAdministrationService.SimulationPolicy> result = new LinkedHashMap<>();
        final String[] lines = content.split("\\n", -1);
        for (final String currentLine : lines) {
            final String line = currentLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            final int equals = line.indexOf('=');
            if (equals <= 0 || equals == line.length() - 1) {
                throw new PipelineRegistryFormatException("Pipeline simulation policy file is invalid.");
            }
            final String componentId = PipelineValidation.validateComponentId(line.substring(0, equals), "componentId");
            final PipelineAdministrationService.SimulationPolicy policy =
                    PipelineAdministrationService.SimulationPolicy.valueOf(line.substring(equals + 1));
            if (result.put(componentId, policy) != null) {
                throw new PipelineRegistryFormatException("Duplicate simulation policy component id is not allowed.");
            }
        }
        return Map.copyOf(result);
    }

    void store(final Map<String, PipelineAdministrationService.SimulationPolicy> policies) {
        Objects.requireNonNull(policies, "policies");
        final TreeMap<String, PipelineAdministrationService.SimulationPolicy> sorted = new TreeMap<>();
        for (final Map.Entry<String, PipelineAdministrationService.SimulationPolicy> entry : policies.entrySet()) {
            final String componentId = PipelineValidation.validateComponentId(entry.getKey(), "componentId");
            final PipelineAdministrationService.SimulationPolicy policy =
                    Objects.requireNonNull(entry.getValue(), "policy");
            if (policy == PipelineAdministrationService.SimulationPolicy.PROHIBITED) {
                sorted.put(componentId, policy);
            }
        }
        final StringBuilder builder = new StringBuilder(sorted.size() * 32);
        for (final Map.Entry<String, PipelineAdministrationService.SimulationPolicy> entry : sorted.entrySet()) {
            builder.append(entry.getKey()).append('=').append(entry.getValue().name()).append('\n');
        }
        writeExact(builder.toString());
    }

    private void writeExact(final String content) {
        try {
            Files.createDirectories(policyDirectory);
            final Path tempFile = policyDirectory.resolve("component-simulation-policy-" + UUID.randomUUID() + ".tmp");
            Files.writeString(tempFile, content, StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, policyFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (final AtomicMoveNotSupportedException exception) {
                Files.deleteIfExists(tempFile);
                throw new UncheckedIOException("Atomic pipeline simulation policy replacement is not supported.", exception);
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to write pipeline simulation policy file.", exception);
        }
    }
}
