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

import java.util.Objects;

/**
 * Safe bounded provenance summary for one extraction result.
 *
 * <p>Provenance is suitable for authorized diagnostics and later audit summaries. It never includes
 * raw source content, raw bytes, local paths, parser stack traces, parser implementation objects,
 * credentials, tokens, external resource contents, or unbounded embedded metadata.</p>
 *
 * @param extractorKind extractor kind
 * @param extractorVersion extractor implementation version
 * @param extractorDescriptorFingerprint deterministic extractor descriptor fingerprint
 * @param sourceFormat detected source format
 * @param policyId extraction policy identifier
 * @param sourceContentFingerprint safe source-content fingerprint
 * @param extractedFieldCount extracted field/value count
 * @param diagnosticCount retained diagnostic count
 * @param truncated whether extraction output was truncated
 * @param partial whether extraction output is partial
 */
public record ExtractionProvenance(
        String extractorKind,
        String extractorVersion,
        String extractorDescriptorFingerprint,
        DocumentSourceFormat sourceFormat,
        String policyId,
        String sourceContentFingerprint,
        int extractedFieldCount,
        int diagnosticCount,
        boolean truncated,
        boolean partial) {

    /**
     * Creates a provenance record.
     *
     * @param extractorKind extractor kind
     * @param extractorVersion extractor implementation version
     * @param extractorDescriptorFingerprint deterministic extractor fingerprint
     * @param sourceFormat detected source format
     * @param policyId extraction policy identifier
     * @param sourceContentFingerprint source-content fingerprint
     * @param extractedFieldCount extracted field count
     * @param diagnosticCount retained diagnostic count
     * @param truncated truncation flag
     * @param partial partial-output flag
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if a text value is blank or unsafe, or a count is negative
     */
    public ExtractionProvenance {
        extractorKind = DocumentText.requireStableText(extractorKind, "extractorKind");
        extractorVersion = DocumentText.requireStableText(extractorVersion, "extractorVersion");
        extractorDescriptorFingerprint =
                DocumentText.requireStableText(extractorDescriptorFingerprint, "extractorDescriptorFingerprint");
        sourceFormat = Objects.requireNonNull(sourceFormat, "sourceFormat");
        policyId = DocumentText.requireStableText(policyId, "policyId");
        sourceContentFingerprint = DocumentText.requireStableText(sourceContentFingerprint, "sourceContentFingerprint");
        requireNonNegative(extractedFieldCount, "extractedFieldCount");
        requireNonNegative(diagnosticCount, "diagnosticCount");
    }

    private static void requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative.");
        }
    }
}
