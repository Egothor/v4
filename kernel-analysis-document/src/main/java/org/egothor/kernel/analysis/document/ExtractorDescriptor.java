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

package org.egothor.kernel.analysis.document;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable descriptor for one extractor implementation and option set.
 *
 * <p>The descriptor fingerprint is provenance and diagnostics evidence. It is not analyzer
 * identity by default and must not be used as a term-hash compatibility key without a later
 * architecture decision.</p>
 *
 * @param extractorKind stable extractor kind
 * @param extractorVersion extractor implementation version
 * @param dependencyFingerprint safe dependency and implementation fingerprint
 * @param optionFingerprint deterministic fingerprint for behavior-affecting options
 * @param supportedFormats closed set of supported source formats
 * @param safetyCapabilities bounded safe capability names
 */
public record ExtractorDescriptor(
        String extractorKind,
        String extractorVersion,
        String dependencyFingerprint,
        String optionFingerprint,
        Set<DocumentSourceFormat> supportedFormats,
        List<String> safetyCapabilities) {

    /**
     * Creates an extractor descriptor.
     *
     * @param extractorKind stable extractor kind
     * @param extractorVersion extractor implementation version
     * @param dependencyFingerprint safe dependency fingerprint
     * @param optionFingerprint deterministic option fingerprint
     * @param supportedFormats supported source formats
     * @param safetyCapabilities bounded safe capability names
     * @throws NullPointerException if a required argument or retained element is {@code null}
     * @throws IllegalArgumentException if a text value is blank or unsafe, or no format is supported
     */
    public ExtractorDescriptor {
        extractorKind = DocumentText.requireStableText(extractorKind, "extractorKind");
        extractorVersion = DocumentText.requireStableText(extractorVersion, "extractorVersion");
        dependencyFingerprint = DocumentText.requireStableText(dependencyFingerprint, "dependencyFingerprint");
        optionFingerprint = DocumentText.requireStableText(optionFingerprint, "optionFingerprint");
        final Set<DocumentSourceFormat> copiedFormats = EnumSet.copyOf(
                Objects.requireNonNull(supportedFormats, "supportedFormats"));
        if (copiedFormats.isEmpty() || copiedFormats.contains(DocumentSourceFormat.UNKNOWN)) {
            throw new IllegalArgumentException("supportedFormats must contain at least one concrete format.");
        }
        final List<String> sourceCapabilities = Objects.requireNonNull(safetyCapabilities, "safetyCapabilities");
        final ArrayList<String> copiedCapabilities = new ArrayList<>(sourceCapabilities.size());
        for (String capability : sourceCapabilities) {
            copiedCapabilities.add(DocumentText.requireStableText(capability, "safetyCapability"));
        }
        supportedFormats = Set.copyOf(copiedFormats);
        safetyCapabilities = List.copyOf(copiedCapabilities);
    }

    /**
     * Returns a deterministic descriptor fingerprint.
     *
     * @return SHA-256 descriptor fingerprint
     */
    public String descriptorFingerprint() {
        final StringBuilder builder = new StringBuilder(256);
        builder.append(this.extractorKind)
                .append('\n')
                .append(this.extractorVersion)
                .append('\n')
                .append(this.dependencyFingerprint)
                .append('\n')
                .append(this.optionFingerprint)
                .append('\n');
        for (DocumentSourceFormat format : DocumentSourceFormat.values()) {
            if (this.supportedFormats.contains(format)) {
                builder.append(format.name()).append('\n');
            }
        }
        for (String capability : this.safetyCapabilities) {
            builder.append(capability).append('\n');
        }
        return DocumentText.sha256(builder.toString());
    }
}
