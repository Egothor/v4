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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Explicit T9 component registry with no ServiceLoader, reflection, or classpath scanning.
 */
final class PipelineComponentRegistry {

    private final Map<String, PipelineComponentDescriptor> descriptorsById;

    PipelineComponentRegistry(final List<PipelineComponentDescriptor> descriptors) {
        Objects.requireNonNull(descriptors, "descriptors");
        final HashMap<String, PipelineComponentDescriptor> byId = new HashMap<>(descriptors.size() * 2 + 1);
        for (final PipelineComponentDescriptor descriptor : descriptors) {
            final PipelineComponentDescriptor previous = byId.put(descriptor.componentId(), descriptor);
            if (previous != null) {
                throw new PipelineRegistryFormatException("Duplicate pipeline component id is not allowed.");
            }
        }
        this.descriptorsById = Map.copyOf(byId);
    }

    static PipelineComponentRegistry defaults() {
        return new PipelineComponentRegistry(List.of(
                new PipelineComponentDescriptor(
                        "plain-text",
                        PipelineComponentKind.TOKENIZER,
                        "1",
                        List.of(),
                        descriptorFingerprint("component:tokenizer:plain-text:1")),
                new PipelineComponentDescriptor(
                        "lowercase",
                        PipelineComponentKind.TOKEN_FILTER,
                        "1",
                        List.of(),
                        descriptorFingerprint("component:filter:lowercase:1"))));
    }

    List<PipelineComponentDescriptor> descriptors() {
        final ArrayList<PipelineComponentDescriptor> descriptors = new ArrayList<>(descriptorsById.values());
        descriptors.sort(Comparator.comparing(PipelineComponentDescriptor::componentId));
        return List.copyOf(descriptors);
    }

    void validateDescriptor(final PipelineDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        requireKind(descriptor.tokenizerComponentId(), PipelineComponentKind.TOKENIZER);
        for (final String componentId : descriptor.charFilterComponentIds()) {
            requireKind(componentId, PipelineComponentKind.CHAR_FILTER);
        }
        for (final String componentId : descriptor.tokenFilterComponentIds()) {
            requireKind(componentId, PipelineComponentKind.TOKEN_FILTER);
        }
        for (final String componentId : descriptor.normalizerComponentIds()) {
            requireKind(componentId, PipelineComponentKind.NORMALIZER);
        }
        validateOptions(descriptor);
        descriptor.fingerprint();
        descriptor.analyzerProfileDescriptor().validateForGammaG1();
    }

    PipelineComponentDescriptor descriptor(final String componentId) {
        final PipelineComponentDescriptor descriptor = descriptorsById.get(componentId);
        if (descriptor == null) {
            throw new PipelineRegistryFormatException("Unknown pipeline component id.");
        }
        return descriptor;
    }

    private void requireKind(final String componentId, final PipelineComponentKind expectedKind) {
        final PipelineComponentDescriptor descriptor = descriptor(componentId);
        if (descriptor.kind() != expectedKind) {
            throw new PipelineRegistryFormatException("Pipeline component kind does not match descriptor field.");
        }
    }

    private void validateOptions(final PipelineDescriptor descriptor) {
        for (final String key : descriptor.componentOptions().keySet()) {
            final int dot = key.indexOf('.');
            final String componentId = key.substring(0, dot);
            final String optionId = key.substring(dot + 1);
            final PipelineComponentDescriptor component = descriptor(componentId);
            if (!descriptorUsesComponent(descriptor, componentId)
                    || !component.allowedOptionIds().contains(optionId)) {
                throw new PipelineRegistryFormatException("Pipeline descriptor contains an unsupported option.");
            }
        }
    }

    private static boolean descriptorUsesComponent(final PipelineDescriptor descriptor, final String componentId) {
        return descriptor.tokenizerComponentId().equals(componentId)
                || descriptor.charFilterComponentIds().contains(componentId)
                || descriptor.tokenFilterComponentIds().contains(componentId)
                || descriptor.normalizerComponentIds().contains(componentId);
    }

    private static PipelineDescriptorFingerprint descriptorFingerprint(final String text) {
        return PipelineDescriptorFingerprint.ofCanonical(text);
    }
}
