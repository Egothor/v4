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

/**
 * Baseline DOCX extractor using bounded JDK ZIP and StAX processing.
 *
 * <p>The extractor projects static text from {@code word/document.xml}. It rejects encrypted OOXML
 * packages, macro-enabled packages, embedded OLE/ActiveX content, and external relationships before
 * returning text. It does not use Office automation, fetch external resources, execute macros, or
 * expose package internals in diagnostics.</p>
 */
public final class DocxDocumentFormatExtractor implements DocumentFormatExtractor {

    static final DocxDocumentFormatExtractor INSTANCE = new DocxDocumentFormatExtractor();

    private static final String[] ACTIVE_PREFIXES = {
            "word/embeddings/",
            "word/activeX/",
            "customXml/"
    };

    private static final String[] ACTIVE_SUFFIXES = {
            "vbaProject.bin",
            ".bin"
    };
    private static final String[] SELECTED_ENTRIES = {
            "[Content_Types].xml",
            "word/document.xml"
    };

    private static final ExtractorDescriptor DESCRIPTOR = new ExtractorDescriptor(
            "baseline-jdk-docx",
            "1",
            "jdk-zip-stax-java-25",
            DocumentText.sha256("docx:document-xml:reject-macros-ole-external:bounded-text:v1"),
            EnumSet.of(DocumentSourceFormat.DOCX),
            List.of("bounded-input", "reject-encrypted", "reject-active-content", "no-network-fetch"));

    /**
     * Creates a DOCX extractor.
     */
    public DocxDocumentFormatExtractor() {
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
            if (DocumentSourceClassifier.hasOle2Magic(bytes) && Ole2Support.hasEncryptionInfo(bytes)) {
                return ExtractionResultSupport.rejected(
                        request,
                        DESCRIPTOR,
                        DocumentSourceFormat.DOCX,
                        ExtractionStatus.REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED,
                        ExtractionDiagnosticCode.ENCRYPTED_OR_PASSWORD_PROTECTED);
            }
            actualFormat = DocumentSourceClassifier.detectFormat(bytes, request.resourceLimits());
            ExtractionResultSupport.validateDeclaredFormat(DocumentSourceFormat.DOCX, actualFormat, request.sourceDescriptor());
            final List<ZipEntryBytes> entries = ZipSupport.readSelectedEntries(
                    bytes,
                    request.resourceLimits(),
                    deadline,
                    SELECTED_ENTRIES,
                    true,
                    ACTIVE_PREFIXES,
                    ACTIVE_SUFFIXES);
            if (!ZipSupport.hasEntry(entries, "[Content_Types].xml")) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_MALFORMED_INPUT,
                        ExtractionDiagnosticCode.MALFORMED_INPUT);
            }
            XmlTextSupport.rejectExternalRelationships(entries);
            final byte[] documentXml = ZipSupport.findRequired(entries, "word/document.xml");
            final ExtractedTextAccumulator accumulator = XmlTextSupport.extractDocxDocumentText(
                    documentXml,
                    request.resourceLimits(),
                    deadline);
            return ExtractionResultSupport.success(
                    request,
                    DESCRIPTOR,
                    actualFormat,
                    accumulator.values(),
                    accumulator.truncated());
        } catch (ExtractionRejectedException exception) {
            return ExtractionResultSupport.rejected(request, DESCRIPTOR, actualFormat, exception);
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
}
