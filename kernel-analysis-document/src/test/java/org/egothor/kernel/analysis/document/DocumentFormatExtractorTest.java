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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.junit.jupiter.api.Test;

final class DocumentFormatExtractorTest {

    private static final ExtractionResourceLimits LIMITS = new ExtractionResourceLimits(
            1_048_576L,
            4_096,
            4,
            4_096,
            512,
            8,
            32,
            0,
            64,
            16.0d,
            0L,
            0L);

    @Test
    void extractsPdfTextAndRejectsEncryptedActiveAndMalformedPdf() {
        final ExtractionResult success = BaselineDocumentExtractors.pdf().extract(request(
                DocumentSourceFormat.PDF,
                DocumentFixtureFactory.pdf("PDF baseline text")));
        final ExtractionResult encrypted = BaselineDocumentExtractors.pdf().extract(request(
                DocumentSourceFormat.PDF,
                DocumentFixtureFactory.encryptedPdf("secret text")));
        final ExtractionResult active = BaselineDocumentExtractors.pdf().extract(request(
                DocumentSourceFormat.PDF,
                DocumentFixtureFactory.activePdf("active text")));
        final ExtractionResult malformed = BaselineDocumentExtractors.pdf().extract(request(
                DocumentSourceFormat.PDF,
                "%PDF-1.7\nbroken".getBytes(StandardCharsets.UTF_8)));

        assertEquals(ExtractionStatus.EXTRACTED, success.status());
        assertTrue(text(success).contains("PDF baseline text"));
        assertEquals(ExtractionStatus.REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED, encrypted.status());
        assertEquals(ExtractionStatus.REJECTED_ACTIVE_CONTENT, active.status());
        assertEquals(ExtractionStatus.REJECTED_MALFORMED_INPUT, malformed.status());
        assertSafeDiagnostics(malformed);
    }

    @Test
    void extractsLegacyDocTextAndRejectsEncryptedActiveAndMalformedDoc() {
        final ExtractionResult success = BaselineDocumentExtractors.doc().extract(request(
                DocumentSourceFormat.DOC,
                DocumentFixtureFactory.doc()));
        final ExtractionResult encrypted = BaselineDocumentExtractors.doc().extract(request(
                DocumentSourceFormat.DOC,
                oleWithEntry("EncryptionInfo")));
        final ExtractionResult active = BaselineDocumentExtractors.doc().extract(request(
                DocumentSourceFormat.DOC,
                oleWithEntry("_VBA_PROJECT_CUR")));
        final ExtractionResult malformed = BaselineDocumentExtractors.doc().extract(request(
                DocumentSourceFormat.DOC,
                oleWithEntry("NotWordDocument")));

        assertEquals(ExtractionStatus.EXTRACTED, success.status());
        assertTrue(text(success).contains("Legacy DOC baseline fixture text"));
        assertEquals(ExtractionStatus.REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED, encrypted.status());
        assertEquals(ExtractionStatus.REJECTED_ACTIVE_CONTENT, active.status());
        assertEquals(ExtractionStatus.REJECTED_MALFORMED_INPUT, malformed.status());
        assertSafeDiagnostics(malformed);
    }

    @Test
    void extractsDocxTextAndRejectsEncryptedActiveExternalAndMalformedDocx() {
        final ExtractionResult success = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.docx("DOCX baseline text")));
        final ExtractionResult encrypted = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                oleWithEntry("EncryptionInfo")));
        final ExtractionResult active = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.activeDocx()));
        final ExtractionResult external = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.externalDocx()));
        final ExtractionResult malformed = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.malformedDocx()));

        assertEquals(ExtractionStatus.EXTRACTED, success.status());
        assertTrue(text(success).contains("DOCX baseline text"));
        assertEquals(ExtractionStatus.REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED, encrypted.status());
        assertEquals(ExtractionStatus.REJECTED_ACTIVE_CONTENT, active.status());
        assertEquals(ExtractionStatus.REJECTED_SECURITY_RISK, external.status());
        assertEquals(ExtractionStatus.REJECTED_MALFORMED_INPUT, malformed.status());
        assertSafeDiagnostics(external);
    }

    @Test
    void docxRejectsSuspiciousExpansionInUnusedEntries() {
        final ExtractionResourceLimits limits = new ExtractionResourceLimits(
                65_536L,
                4_096,
                4,
                4_096,
                512,
                8,
                32,
                0,
                64,
                2.0d,
                0L,
                0L);
        final byte[] source = DocumentFixtureFactory.docxWithUnusedCompressedText("DOCX visible text", 32_768);

        final ExtractionResult result = BaselineDocumentExtractors.docx().extract(DocumentExtractionContractsTest.request(
                DocumentSourceFormat.DOCX,
                source,
                limits,
                ExtractionCancellation.none()));

        assertEquals(ExtractionStatus.REJECTED_RESOURCE_LIMIT, result.status());
        assertTrue(result.values().isEmpty());
        assertEquals(DocumentSourceFormat.UNKNOWN, DocumentSourceClassifier.detectFormat(
                DocumentByteSource.copyOf(source),
                limits));
    }

    @Test
    void odtRejectsSuspiciousExpansionInUnusedEntries() {
        final ExtractionResourceLimits limits = new ExtractionResourceLimits(
                65_536L,
                4_096,
                4,
                4_096,
                512,
                8,
                32,
                0,
                64,
                2.0d,
                0L,
                0L);
        final byte[] source = DocumentFixtureFactory.odtWithUnusedCompressedText("ODT visible text", 32_768);

        final ExtractionResult result = BaselineDocumentExtractors.odt().extract(DocumentExtractionContractsTest.request(
                DocumentSourceFormat.ODT,
                source,
                limits,
                ExtractionCancellation.none()));

        assertEquals(ExtractionStatus.REJECTED_RESOURCE_LIMIT, result.status());
        assertTrue(result.values().isEmpty());
        assertEquals(DocumentSourceFormat.UNKNOWN, DocumentSourceClassifier.detectFormat(
                DocumentByteSource.copyOf(source),
                limits));
    }

    @Test
    void extractsOdtTextAndRejectsActiveExternalAndMalformedOdt() {
        final ExtractionResult success = BaselineDocumentExtractors.odt().extract(request(
                DocumentSourceFormat.ODT,
                DocumentFixtureFactory.odt("ODT baseline text")));
        final ExtractionResult active = BaselineDocumentExtractors.odt().extract(request(
                DocumentSourceFormat.ODT,
                DocumentFixtureFactory.activeOdt()));
        final ExtractionResult external = BaselineDocumentExtractors.odt().extract(request(
                DocumentSourceFormat.ODT,
                DocumentFixtureFactory.externalOdt()));
        final ExtractionResult malformed = BaselineDocumentExtractors.odt().extract(request(
                DocumentSourceFormat.ODT,
                DocumentFixtureFactory.malformedOdt()));

        assertEquals(ExtractionStatus.EXTRACTED, success.status());
        assertTrue(text(success).contains("ODT baseline text"));
        assertEquals(ExtractionStatus.REJECTED_ACTIVE_CONTENT, active.status());
        assertEquals(ExtractionStatus.REJECTED_SECURITY_RISK, external.status());
        assertEquals(ExtractionStatus.REJECTED_MALFORMED_INPUT, malformed.status());
        assertSafeDiagnostics(external);
    }

    @Test
    void repeatedExtractionIsStableAndProvenanceIsDeterministic() {
        final ExtractionRequest request = request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.docx("Stable repeated extraction text"));

        final ExtractionResult first = BaselineDocumentExtractors.docx().extract(request);
        final ExtractionResult second = BaselineDocumentExtractors.docx().extract(request);

        assertEquals(first.status(), second.status());
        assertEquals(text(first), text(second));
        assertEquals(first.provenance().extractorDescriptorFingerprint(),
                second.provenance().extractorDescriptorFingerprint());
        assertEquals(first.provenance().sourceContentFingerprint(), second.provenance().sourceContentFingerprint());
    }

    @Test
    void descriptorListsAllBaselineExtractorsWithoutServerDependency() {
        assertEquals(4, BaselineDocumentExtractors.all().size());
        assertTrue(BaselineDocumentExtractors.pdf().descriptor().supportedFormats().contains(DocumentSourceFormat.PDF));
        assertTrue(BaselineDocumentExtractors.doc().descriptor().supportedFormats().contains(DocumentSourceFormat.DOC));
        assertTrue(BaselineDocumentExtractors.docx().descriptor().supportedFormats().contains(DocumentSourceFormat.DOCX));
        assertTrue(BaselineDocumentExtractors.odt().descriptor().supportedFormats().contains(DocumentSourceFormat.ODT));
    }

    @Test
    void pdfOutputLimitUsesBoundedWriterAndDocFailsClosedWhenOutputCannotBeBounded() {
        final ExtractionResourceLimits limits = new ExtractionResourceLimits(
                1_048_576L,
                10,
                4,
                10,
                512,
                8,
                32,
                0,
                64,
                16.0d,
                0L,
                0L);

        final ExtractionResult pdf = BaselineDocumentExtractors.pdf().extract(DocumentExtractionContractsTest.request(
                DocumentSourceFormat.PDF,
                DocumentFixtureFactory.pdf("This PDF text is longer than the configured output limit"),
                limits,
                ExtractionCancellation.none()));
        final ExtractionResult doc = BaselineDocumentExtractors.doc().extract(DocumentExtractionContractsTest.request(
                DocumentSourceFormat.DOC,
                DocumentFixtureFactory.doc(),
                limits,
                ExtractionCancellation.none()));

        assertEquals(ExtractionStatus.PARTIAL_WITH_DIAGNOSTICS, pdf.status());
        assertTrue(pdf.truncated());
        assertTrue(text(pdf).length() <= 10);
        assertEquals(ExtractionStatus.REJECTED_RESOURCE_LIMIT, doc.status());
        assertTrue(doc.values().isEmpty());
    }

    private static ExtractionRequest request(
            final DocumentSourceFormat format,
            final byte[] bytes) {
        return DocumentExtractionContractsTest.request(
                format,
                bytes,
                LIMITS,
                ExtractionCancellation.none());
    }

    private static String text(final ExtractionResult result) {
        if (result.values().isEmpty()) {
            return "";
        }
        return result.values().get(0).text();
    }

    private static void assertSafeDiagnostics(final ExtractionResult result) {
        final String joined = result.diagnostics().all().toString();
        assertFalse(joined.contains("secret text"));
        assertFalse(joined.contains("example.invalid"));
        assertFalse(joined.contains("/tmp"));
        assertFalse(joined.contains("java."));
        assertFalse(joined.contains("org.apache"));
    }

    private static byte[] oleWithEntry(final String entryName) {
        try (POIFSFileSystem fileSystem = new POIFSFileSystem();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            fileSystem.getRoot().createDocument(
                    entryName,
                    new ByteArrayInputStream("fixture".getBytes(StandardCharsets.UTF_8)));
            fileSystem.writeFilesystem(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new AssertionError("Unable to create OLE fixture.", exception);
        }
    }
}
