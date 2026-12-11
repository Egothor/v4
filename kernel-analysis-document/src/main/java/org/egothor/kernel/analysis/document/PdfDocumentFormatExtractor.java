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

import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.common.PDDestinationOrAction;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentCatalog;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.interactive.action.PDAction;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Baseline PDF extractor backed by Apache PDFBox.
 *
 * <p>The extractor loads bounded source bytes in-process, rejects encrypted documents and active
 * PDF actions/JavaScript before text projection, disables external resource fetching by design, and
 * maps parser failures to closed extraction results without exposing parser stack traces or parser
 * object types.</p>
 */
public final class PdfDocumentFormatExtractor implements DocumentFormatExtractor {

    static final PdfDocumentFormatExtractor INSTANCE = new PdfDocumentFormatExtractor();

    private static final ExtractorDescriptor DESCRIPTOR = new ExtractorDescriptor(
            "baseline-pdfbox-pdf",
            "1",
            "apache-pdfbox-3.0.5-apache-2.0",
            DocumentText.sha256("pdf:reject-encrypted-active-actions:bounded-text:v1"),
            EnumSet.of(DocumentSourceFormat.PDF),
            List.of("bounded-input", "reject-encrypted", "reject-active-content", "no-network-fetch"));

    /**
     * Creates a PDF extractor.
     */
    public PdfDocumentFormatExtractor() {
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
            ExtractionResultSupport.validateDeclaredFormat(DocumentSourceFormat.PDF, actualFormat, request.sourceDescriptor());
            try (PDDocument document = Loader.loadPDF(new RandomAccessReadBuffer(bytes))) {
                ExtractionResultSupport.checkProgress(request, deadline);
                if (document.isEncrypted()) {
                    return ExtractionResultSupport.rejected(
                            request,
                            DESCRIPTOR,
                            actualFormat,
                            ExtractionStatus.REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED,
                            ExtractionDiagnosticCode.ENCRYPTED_OR_PASSWORD_PROTECTED);
                }
                rejectActiveContent(document);
                final PDFTextStripper stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                final ExtractedTextAccumulator accumulator = new ExtractedTextAccumulator(request.resourceLimits());
                try (BoundedTextWriter writer = new BoundedTextWriter(accumulator, deadline)) {
                    stripper.writeText(document, writer);
                }
                return ExtractionResultSupport.success(
                        request,
                        DESCRIPTOR,
                        actualFormat,
                        accumulator.values(),
                        accumulator.truncated());
            }
        } catch (ExtractionRejectedException exception) {
            return ExtractionResultSupport.rejected(request, DESCRIPTOR, actualFormat, exception);
        } catch (InvalidPasswordException exception) {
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

    private static void rejectActiveContent(final PDDocument document) throws IOException {
        final PDDocumentCatalog catalog = document.getDocumentCatalog();
        final PDDestinationOrAction openAction = catalog.getOpenAction();
        if (openAction instanceof PDAction) {
            rejectActive();
        }
        if (catalog.getCOSObject().containsKey(COSName.AA)) {
            rejectActive();
        }
        final PDDocumentNameDictionary names = catalog.getNames();
        if (names != null && (names.getJavaScript() != null || names.getEmbeddedFiles() != null)) {
            rejectActive();
        }
        for (PDPage page : document.getPages()) {
            for (PDAnnotation annotation : page.getAnnotations()) {
                if (annotation.getCOSObject().containsKey(COSName.A)
                        || annotation.getCOSObject().containsKey(COSName.AA)) {
                    rejectActive();
                }
            }
        }
    }

    private static void rejectActive() {
        throw new ExtractionRejectedException(
                ExtractionStatus.REJECTED_ACTIVE_CONTENT,
                ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
    }
}
