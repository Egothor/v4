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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

final class DocumentExtractionContractsTest {

    private static final ExtractionResourceLimits SMALL_LIMITS = new ExtractionResourceLimits(
            8_192L,
            64,
            2,
            64,
            256,
            2,
            8,
            0,
            16,
            8.0d,
            0L,
            0L);

    @Test
    void resourceLimitsValidateAndProvideDefaults() {
        final ExtractionResourceLimits defaults = ExtractionResourceLimits.defaults();

        assertTrue(defaults.maxInputBytes() > 0L);
        assertTrue(defaults.maxExtractedCharacters() > 0);
        assertTrue(defaults.maxDiagnostics() > 0);
        assertEquals(0L, defaults.maxTemporaryBytes());

        assertThrows(IllegalArgumentException.class, () -> new ExtractionResourceLimits(
                0L, 1, 1, 1, 1, 1, 1, 0, 1, 1.0d, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ExtractionResourceLimits(
                1L, 1, 1, 1, 1, 1, 1, 0, 1, 0.9d, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ExtractionResourceLimits(
                1L, 1, 1, 1, 1, 1, 1, -1, 1, 1.0d, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ExtractionResourceLimits(
                1L, 1, 1, 1, 1, 1, 1, 1, 1, 1.0d, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ExtractionResourceLimits(
                1L, 1, 1, 1, 1, 1, 1, 0, 1, 1.0d, 1L, 0L));
    }

    @Test
    void resultContractsDefensivelyCopyListsAndBoundDiagnostics() {
        final List<ExtractedFieldValue> values = new ArrayList<>();
        values.add(new ExtractedFieldValue("body", ExtractedValueKind.TEXT, "alpha", false));
        final List<ExtractionDiagnostic> diagnostics = new ArrayList<>();
        diagnostics.add(ExtractionDiagnostic.of(ExtractionDiagnosticCode.OUTPUT_TRUNCATED,
                ExtractionDiagnosticSeverity.WARNING));
        diagnostics.add(ExtractionDiagnostic.of(ExtractionDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                ExtractionDiagnosticSeverity.ERROR));
        diagnostics.add(ExtractionDiagnostic.of(ExtractionDiagnosticCode.PARSER_FAILURE,
                ExtractionDiagnosticSeverity.ERROR));
        final ExtractorDescriptor descriptor = descriptor(DocumentSourceFormat.PDF);
        final ExtractionDiagnostics bounded = ExtractionDiagnostics.bounded(diagnostics, SMALL_LIMITS);
        final ExtractionResult result = ExtractionResult.bounded(
                ExtractionStatus.PARTIAL_WITH_DIAGNOSTICS,
                values,
                provenance(descriptor, bounded.size()),
                bounded,
                SMALL_LIMITS,
                true,
                true);

        values.add(new ExtractedFieldValue("body2", ExtractedValueKind.TEXT, "beta", false));
        diagnostics.clear();

        assertEquals(1, result.values().size());
        assertEquals(2, result.diagnostics().size());
        assertEquals(1, result.diagnostics().discardedDiagnosticCount());
        assertThrows(UnsupportedOperationException.class,
                () -> result.values().add(new ExtractedFieldValue("x", ExtractedValueKind.TEXT, "x", false)));
        assertThrows(UnsupportedOperationException.class,
                () -> result.diagnostics().all().add(ExtractionDiagnostic.of(
                        ExtractionDiagnosticCode.PARSER_FAILURE,
                        ExtractionDiagnosticSeverity.ERROR)));
    }

    @Test
    void descriptorsAndFingerprintsAreDeterministicAndOptionSensitive() {
        final ExtractorDescriptor left = descriptor(DocumentSourceFormat.PDF);
        final ExtractorDescriptor right = descriptor(DocumentSourceFormat.PDF);
        final ExtractorDescriptor changed = new ExtractorDescriptor(
                "test-extractor",
                "1",
                "test-dependency",
                "different-option-fingerprint",
                EnumSet.of(DocumentSourceFormat.PDF),
                List.of("bounded-input"));

        assertEquals(left.descriptorFingerprint(), right.descriptorFingerprint());
        assertNotEquals(left.descriptorFingerprint(), changed.descriptorFingerprint());
        assertTrue(left.descriptorFingerprint().startsWith("sha256:"));
    }

    @Test
    void sourceDescriptorAndRequestValidateSafeIdentityAndLengths() {
        final byte[] bytes = "abc".getBytes(StandardCharsets.UTF_8);
        final DocumentByteSource source = DocumentByteSource.copyOf(bytes);
        bytes[0] = 'z';

        final DocumentSourceDescriptor descriptor = descriptor(DocumentSourceFormat.PDF, source.byteLength());
        final ExtractionRequest request = new ExtractionRequest(
                descriptor,
                source,
                SMALL_LIMITS,
                ExtractionCancellation.none());

        assertEquals(3L, request.byteSource().byteLength());
        assertThrows(IllegalArgumentException.class, () -> new DocumentSourceDescriptor(
                DocumentSourceKind.SUPPLIED_BYTES,
                DocumentSourceFormat.PDF,
                "/tmp/raw-path",
                1L,
                "policy"));
        assertThrows(IllegalArgumentException.class, () -> new ExtractionRequest(
                descriptor(DocumentSourceFormat.PDF, 2L),
                source,
                SMALL_LIMITS,
                ExtractionCancellation.none()));
    }

    @Test
    void classifierDetectsBaselineFormats() {
        final ExtractionResourceLimits classifierLimits = ExtractionResourceLimits.defaults();
        assertEquals(DocumentSourceFormat.PDF, DocumentSourceClassifier.detectFormat(
                DocumentByteSource.copyOf(DocumentFixtureFactory.pdf("PDF fixture")),
                classifierLimits));
        assertEquals(DocumentSourceFormat.DOC, DocumentSourceClassifier.detectFormat(
                DocumentByteSource.copyOf(DocumentFixtureFactory.doc()),
                classifierLimits));
        assertEquals(DocumentSourceFormat.DOCX, DocumentSourceClassifier.detectFormat(
                DocumentByteSource.copyOf(DocumentFixtureFactory.docx("DOCX fixture")),
                classifierLimits));
        assertEquals(DocumentSourceFormat.ODT, DocumentSourceClassifier.detectFormat(
                DocumentByteSource.copyOf(DocumentFixtureFactory.odt("ODT fixture")),
                classifierLimits));
    }

    @Test
    void unsupportedAndMismatchAreRejectedSafely() {
        final ExtractionResult unsupported = BaselineDocumentExtractors.pdf().extract(request(
                DocumentSourceFormat.PDF,
                "not a pdf".getBytes(StandardCharsets.UTF_8),
                SMALL_LIMITS,
                ExtractionCancellation.none()));
        final ExtractionResult mismatch = BaselineDocumentExtractors.pdf().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.pdf("PDF fixture"),
                SMALL_LIMITS,
                ExtractionCancellation.none()));

        assertEquals(ExtractionStatus.REJECTED_UNSUPPORTED_FORMAT, unsupported.status());
        assertEquals(ExtractionStatus.REJECTED_UNSUPPORTED_FORMAT, mismatch.status());
        assertTrue(mismatch.diagnostics().all().get(0).message().contains("format"));
    }

    @Test
    void cancellationFailsClosedBeforeParsing() {
        final ExtractionResult result = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.docx("DOCX fixture"),
                SMALL_LIMITS,
                () -> true));

        assertEquals(ExtractionStatus.REJECTED_CANCELLED, result.status());
        assertEquals(ExtractionDiagnosticCode.CANCELLED, result.diagnostics().all().get(0).code());
        assertTrue(result.values().isEmpty());
    }

    @Test
    void deadlineFailsClosedAtCooperativeCheckpoint() {
        final ExtractionResourceLimits limits = new ExtractionResourceLimits(
                8_192L, 64, 2, 64, 256, 2, 8, 0, 16, 8.0d, 0L, 1L);

        final ExtractionResult result = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.docx("DOCX fixture"),
                limits,
                ExtractionCancellation.none()));

        assertEquals(ExtractionStatus.REJECTED_RESOURCE_LIMIT, result.status());
        assertEquals(ExtractionDiagnosticCode.DEADLINE_EXPIRED, result.diagnostics().all().get(0).code());
        assertTrue(result.values().isEmpty());
    }

    @Test
    void maximumInputBytesRejectsBeforeParsing() {
        final ExtractionResourceLimits limits = new ExtractionResourceLimits(
                8L, 64, 2, 64, 256, 2, 8, 0, 16, 8.0d, 0L, 0L);

        final ExtractionResult result = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.docx("DOCX fixture"),
                limits,
                ExtractionCancellation.none()));

        assertEquals(ExtractionStatus.REJECTED_RESOURCE_LIMIT, result.status());
        assertTrue(result.values().isEmpty());
    }

    @Test
    void outputLimitsProduceExplicitPartialResult() {
        final ExtractionResourceLimits limits = new ExtractionResourceLimits(
                8_192L, 10, 2, 10, 256, 4, 8, 0, 16, 8.0d, 0L, 0L);

        final ExtractionResult result = BaselineDocumentExtractors.docx().extract(request(
                DocumentSourceFormat.DOCX,
                DocumentFixtureFactory.docx("This DOCX text is longer than the configured output limit."),
                limits,
                ExtractionCancellation.none()));

        assertEquals(ExtractionStatus.PARTIAL_WITH_DIAGNOSTICS, result.status());
        assertTrue(result.partial());
        assertTrue(result.truncated());
        assertTrue(result.values().get(0).text().length() <= 10);
        assertEquals(ExtractionDiagnosticCode.OUTPUT_TRUNCATED, result.diagnostics().all().get(0).code());
    }

    private static ExtractorDescriptor descriptor(final DocumentSourceFormat format) {
        return new ExtractorDescriptor(
                "test-extractor",
                "1",
                "test-dependency",
                "test-option-fingerprint",
                EnumSet.of(format),
                List.of("bounded-input"));
    }

    private static ExtractionProvenance provenance(
            final ExtractorDescriptor descriptor,
            final int diagnostics) {
        return new ExtractionProvenance(
                descriptor.extractorKind(),
                descriptor.extractorVersion(),
                descriptor.descriptorFingerprint(),
                DocumentSourceFormat.PDF,
                "policy",
                "sha256:fixture",
                1,
                diagnostics,
                false,
                diagnostics > 0);
    }

    static ExtractionRequest request(
            final DocumentSourceFormat format,
            final byte[] bytes,
            final ExtractionResourceLimits limits,
            final ExtractionCancellation cancellation) {
        final DocumentByteSource source = DocumentByteSource.copyOf(bytes);
        return new ExtractionRequest(
                descriptor(format, source.byteLength()),
                source,
                limits,
                cancellation);
    }

    private static DocumentSourceDescriptor descriptor(
            final DocumentSourceFormat format,
            final long length) {
        return new DocumentSourceDescriptor(
                DocumentSourceKind.TEST_FIXTURE,
                format,
                "fixture",
                length,
                "policy");
    }
}
