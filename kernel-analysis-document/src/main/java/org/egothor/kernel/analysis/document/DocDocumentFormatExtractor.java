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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.Range;

/**
 * Baseline legacy DOC extractor backed by Apache POI HWPF.
 *
 * <p>The extractor accepts only bounded Compound File Binary Word documents, rejects encrypted
 * inputs and common macro/OLE active-content containers before text projection, and maps parser
 * failures to safe closed results.</p>
 */
public final class DocDocumentFormatExtractor implements DocumentFormatExtractor {

    static final DocDocumentFormatExtractor INSTANCE = new DocDocumentFormatExtractor();

    private static final ExtractorDescriptor DESCRIPTOR = new ExtractorDescriptor(
            "baseline-poi-hwpf-doc",
            "1",
            "apache-poi-scratchpad-5.4.1-apache-2.0",
            DocumentText.sha256("doc:reject-encrypted-macros-ole:bounded-text:v1"),
            EnumSet.of(DocumentSourceFormat.DOC),
            List.of("bounded-input", "reject-encrypted", "reject-active-content", "no-network-fetch"));

    /**
     * Creates a legacy DOC extractor.
     */
    public DocDocumentFormatExtractor() {
    }

    @Override
    public ExtractorDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public ExtractionResult extract(final ExtractionRequest request) {
        java.util.Objects.requireNonNull(request, "request");
        DocumentSourceFormat actualFormat = DocumentSourceFormat.UNKNOWN;
        try {
            final ExtractionDeadline deadline = ExtractionDeadline.from(request.resourceLimits());
            ExtractionResultSupport.checkProgress(request, deadline);
            final byte[] bytes = request.byteSource().copyBytes(request.resourceLimits());
            ExtractionResultSupport.checkProgress(request, deadline);
            actualFormat = DocumentSourceClassifier.detectFormat(bytes, request.resourceLimits());
            ExtractionResultSupport.validateDeclaredFormat(DocumentSourceFormat.DOC, actualFormat, request.sourceDescriptor());
            Ole2Support.rejectEncryptedOrActiveContent(bytes);
            try (HWPFDocument document = new HWPFDocument(new ByteArrayInputStream(bytes))) {
                ExtractionResultSupport.checkProgress(request, deadline);
                if (document.characterLength() > outputCharacterLimit(request.resourceLimits())) {
                    throw new ExtractionRejectedException(
                            ExtractionStatus.REJECTED_RESOURCE_LIMIT,
                            ExtractionDiagnosticCode.RESOURCE_LIMIT_EXCEEDED);
                }
                final ExtractedTextAccumulator accumulator = new ExtractedTextAccumulator(request.resourceLimits());
                appendRangeText(document.getRange(), accumulator, deadline);
                return ExtractionResultSupport.success(
                        request,
                        DESCRIPTOR,
                        actualFormat,
                        accumulator.values(),
                        accumulator.truncated());
            }
        } catch (ExtractionRejectedException exception) {
            return ExtractionResultSupport.rejected(request, DESCRIPTOR, actualFormat, exception);
        } catch (EncryptedDocumentException exception) {
            return ExtractionResultSupport.rejected(
                    request,
                    DESCRIPTOR,
                    actualFormat,
                    ExtractionStatus.REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED,
                    ExtractionDiagnosticCode.ENCRYPTED_OR_PASSWORD_PROTECTED);
        } catch (IOException exception) {
            return ExtractionResultSupport.parserFailure(
                    request,
                    DESCRIPTOR,
                    actualFormat,
                    ExtractionStatus.REJECTED_MALFORMED_INPUT,
                    ExtractionDiagnosticCode.MALFORMED_INPUT);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return ExtractionResultSupport.parserFailure(
                    request,
                    DESCRIPTOR,
                    actualFormat,
                    ExtractionStatus.EXTRACTION_INTERNAL_FAILURE,
                    ExtractionDiagnosticCode.PARSER_FAILURE);
        }
    }

    private static int outputCharacterLimit(final ExtractionResourceLimits limits) {
        return Math.min(limits.maxExtractedCharacters(), limits.maxFieldValueCharacters());
    }

    private static void appendRangeText(
            final Range range,
            final ExtractedTextAccumulator accumulator,
            final ExtractionDeadline deadline) {
        final int paragraphCount = range.numParagraphs();
        for (int index = 0; index < paragraphCount; index++) {
            deadline.check();
            accumulator.appendText(range.getParagraph(index).text());
            accumulator.appendBoundary();
        }
    }
}
