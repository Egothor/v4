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
import java.util.List;
import java.util.Objects;

final class ExtractionResultSupport {

    private ExtractionResultSupport() {
    }

    static void checkCancellation(final ExtractionRequest request) {
        checkProgress(request, ExtractionDeadline.from(request.resourceLimits()));
    }

    static void checkProgress(
            final ExtractionRequest request,
            final ExtractionDeadline deadline) {
        if (request.cancellation().isCancellationRequested()) {
            throw new ExtractionRejectedException(ExtractionStatus.REJECTED_CANCELLED, ExtractionDiagnosticCode.CANCELLED);
        }
        deadline.check();
    }

    static void validateDeclaredFormat(
            final DocumentSourceFormat expectedFormat,
            final DocumentSourceFormat actualFormat,
            final DocumentSourceDescriptor descriptor) {
        if (descriptor.declaredFormat() != expectedFormat) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_UNSUPPORTED_FORMAT,
                    ExtractionDiagnosticCode.UNSUPPORTED_FORMAT);
        }
        if (actualFormat != expectedFormat) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_UNSUPPORTED_FORMAT,
                    ExtractionDiagnosticCode.DECLARED_ACTUAL_FORMAT_MISMATCH);
        }
    }

    static ExtractionResult success(
            final ExtractionRequest request,
            final ExtractorDescriptor descriptor,
            final DocumentSourceFormat actualFormat,
            final List<ExtractedFieldValue> values,
            final boolean truncated,
            final ExtractionDiagnostic... diagnostics) {
        final List<ExtractionDiagnostic> diagnosticList = new ArrayList<>();
        for (ExtractionDiagnostic diagnostic : diagnostics) {
            diagnosticList.add(Objects.requireNonNull(diagnostic, "diagnostic"));
        }
        if (truncated) {
            diagnosticList.add(ExtractionDiagnostic.of(
                    ExtractionDiagnosticCode.OUTPUT_TRUNCATED,
                    ExtractionDiagnosticSeverity.WARNING));
        }
        final ExtractionDiagnostics boundedDiagnostics = ExtractionDiagnostics.bounded(
                diagnosticList,
                request.resourceLimits());
        final boolean partial = truncated || !boundedDiagnostics.isEmpty();
        final ExtractionStatus status = partial ? ExtractionStatus.PARTIAL_WITH_DIAGNOSTICS : ExtractionStatus.EXTRACTED;
        return result(request, descriptor, actualFormat, status, values, boundedDiagnostics, truncated, partial);
    }

    static ExtractionResult rejected(
            final ExtractionRequest request,
            final ExtractorDescriptor descriptor,
            final DocumentSourceFormat actualFormat,
            final ExtractionStatus status,
            final ExtractionDiagnosticCode code) {
        final ExtractionDiagnostics diagnostics = ExtractionDiagnostics.bounded(
                List.of(ExtractionDiagnostic.of(code, ExtractionDiagnosticSeverity.ERROR)),
                request.resourceLimits());
        return result(request, descriptor, actualFormat, status, List.of(), diagnostics, false, false);
    }

    static ExtractionResult rejected(
            final ExtractionRequest request,
            final ExtractorDescriptor descriptor,
            final DocumentSourceFormat actualFormat,
            final ExtractionRejectedException exception) {
        return rejected(request, descriptor, actualFormat, exception.status(), exception.diagnosticCode());
    }

    static ExtractionResult parserFailure(
            final ExtractionRequest request,
            final ExtractorDescriptor descriptor,
            final DocumentSourceFormat actualFormat,
            final ExtractionStatus status,
            final ExtractionDiagnosticCode code) {
        return rejected(request, descriptor, actualFormat, status, code);
    }

    private static ExtractionResult result(
            final ExtractionRequest request,
            final ExtractorDescriptor descriptor,
            final DocumentSourceFormat actualFormat,
            final ExtractionStatus status,
            final List<ExtractedFieldValue> values,
            final ExtractionDiagnostics diagnostics,
            final boolean truncated,
            final boolean partial) {
        final ExtractionProvenance provenance = new ExtractionProvenance(
                descriptor.extractorKind(),
                descriptor.extractorVersion(),
                descriptor.descriptorFingerprint(),
                actualFormat,
                request.sourceDescriptor().policyId(),
                safeContentFingerprint(request),
                values.size(),
                diagnostics.size(),
                truncated,
                partial);
        return ExtractionResult.bounded(
                status,
                values,
                provenance,
                diagnostics,
                request.resourceLimits(),
                truncated,
                partial);
    }

    private static String safeContentFingerprint(final ExtractionRequest request) {
        try {
            return DocumentText.sha256(request.byteSource().copyBytes(request.resourceLimits()));
        } catch (ExtractionRejectedException exception) {
            return "sha256:unavailable-by-limit";
        }
    }
}
