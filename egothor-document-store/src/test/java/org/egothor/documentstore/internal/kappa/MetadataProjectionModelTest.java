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

package org.egothor.documentstore.internal.kappa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the internal K5 metadata, provenance, and projection model.
 */
final class MetadataProjectionModelTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-finance");
    private static final StoredItemId ITEM_ID = new StoredItemId("itm-contract");
    private static final StoredItemVersionId ITEM_VERSION_ID = new StoredItemVersionId("ivn-0001");
    private static final StoredFileEntryId MAIN_FILE_ID = new StoredFileEntryId("fle-main");
    private static final StoredFileVersionId MAIN_FILE_VERSION_ID = new StoredFileVersionId("fvn-main-0001");
    private static final StoredFileEntryId ATTACHMENT_FILE_ID = new StoredFileEntryId("fle-attachment");
    private static final StoredFileVersionId ATTACHMENT_FILE_VERSION_ID =
            new StoredFileVersionId("fvn-attachment-0001");

    @Test
    void itemMetadataAndFileMetadataRemainDistinctForCompoundItems() {
        final MetadataEntry itemTitle = metadata(
                MetadataScope.ITEM_VERSION,
                ProvenanceEvidenceKind.USER_METADATA,
                "display.title",
                "Contract packet");
        final MetadataEntry fileName = metadata(
                MetadataScope.FILE_VERSION,
                ProvenanceEvidenceKind.ORIGINAL_FILENAME,
                "display.filename",
                "contract.pdf");
        final FileMetadataEnvelope mainFile = fileEnvelope(MAIN_FILE_ID, MAIN_FILE_VERSION_ID, fileName);
        final FileMetadataEnvelope attachment =
                fileEnvelope(ATTACHMENT_FILE_ID, ATTACHMENT_FILE_VERSION_ID, metadata(
                        MetadataScope.FILE_VERSION,
                        ProvenanceEvidenceKind.DECLARED_MEDIA_TYPE,
                        "media.declared",
                        "application/pdf"));
        final MetadataEnvelope envelope = new MetadataEnvelope(
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                List.of(itemTitle),
                itemProvenance(),
                List.of(mainFile, attachment));

        assertEquals(MetadataScope.ITEM_VERSION, envelope.itemMetadata().getFirst().scope());
        assertEquals(MetadataScope.FILE_VERSION, envelope.files().getFirst().metadata().getFirst().scope());
        assertEquals(2, envelope.files().size());
        assertThrows(IllegalArgumentException.class, () -> new MetadataEnvelope(
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                List.of(fileName),
                itemProvenance(),
                List.of(mainFile)));
        assertThrows(IllegalArgumentException.class, () -> new FileMetadataEnvelope(
                MAIN_FILE_ID,
                MAIN_FILE_VERSION_ID,
                List.of(itemTitle),
                fileProvenance(MAIN_FILE_ID, MAIN_FILE_VERSION_ID),
                List.of()));
    }

    @Test
    void metadataAndProvenanceRejectOversizedBoundedPayloads() {
        assertThrows(IllegalArgumentException.class, () -> metadata(
                MetadataScope.ITEM_VERSION,
                ProvenanceEvidenceKind.USER_METADATA,
                "x".repeat(SafeText.MAX_METADATA_KEY_BYTES + 1),
                "safe"));
        assertThrows(IllegalArgumentException.class, () -> metadata(
                MetadataScope.ITEM_VERSION,
                ProvenanceEvidenceKind.USER_METADATA,
                "display.title",
                "x".repeat(SafeText.MAX_METADATA_VALUE_BYTES + 1)));
        assertThrows(IllegalArgumentException.class, () -> new SourceProvenance(
                ProvenanceScope.ITEM_VERSION,
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                null,
                null,
                fingerprint("source"),
                fingerprint("payload"),
                AcquisitionMethod.DIRECT_UPLOAD,
                "x".repeat(SafeText.MAX_PROVENANCE_VALUE_BYTES + 1),
                "application/pdf",
                "application/pdf",
                fingerprint("uri"),
                "example.com/path",
                "req-1",
                "corr-1"));
    }

    @Test
    void rawSourceValuesRequireExplicitClosedDisclosureMode() {
        assertThrows(IllegalArgumentException.class, () -> new MetadataEntry(
                MetadataScope.FILE_VERSION,
                ProvenanceEvidenceKind.SOURCE_URI_FINGERPRINT,
                DisclosureClassification.SAFE_DISPLAY,
                "source.url",
                "https://example.invalid/raw/path"));

        final MetadataEntry explicitlyAllowed = new MetadataEntry(
                MetadataScope.FILE_VERSION,
                ProvenanceEvidenceKind.SOURCE_URI_FINGERPRINT,
                DisclosureClassification.EXPLICIT_RAW_VALUE,
                "source.url",
                "https://example.invalid/raw/path");

        assertTrue(explicitlyAllowed.disclosure().allowsRawValue());
        assertFalse(explicitlyAllowed.isAuthorizationTruth());
        assertFalse(explicitlyAllowed.isSecurityLabelTruth());
    }

    @Test
    void filenamesUrlsMimeTypesAndUserMetadataAreNotSecurityTruth() {
        for (final ProvenanceEvidenceKind kind : List.of(
                ProvenanceEvidenceKind.ORIGINAL_FILENAME,
                ProvenanceEvidenceKind.SOURCE_URI_FINGERPRINT,
                ProvenanceEvidenceKind.DECLARED_MEDIA_TYPE,
                ProvenanceEvidenceKind.DETECTED_MEDIA_TYPE,
                ProvenanceEvidenceKind.USER_METADATA)) {
            assertFalse(kind.isAuthorizationTruth());
            assertFalse(kind.isRoutingTruth());
            assertFalse(kind.isSecurityLabelTruth());
            assertFalse(kind.isKernelLocator());
        }
    }

    @Test
    void projectionSuccessDescriptorBindsVersionAndCompatibilityFingerprints() {
        final ProjectionCompatibilityEvidence compatibility = compatibility("source", "payload", "extractor");
        final ProjectionDescriptor descriptor = descriptor(
                ProjectionStatus.SUCCEEDED,
                compatibility,
                128L,
                1,
                0);

        assertTrue(descriptor.isCompatibleWith(compatibility));
        assertFalse(descriptor.isCompatibleWith(compatibility("source", "payload", "other-extractor")));
        assertTrue(descriptor.preservesOriginalPayloadValidity());
        assertEquals(MAIN_FILE_ID, descriptor.fileEntryId());
        assertEquals(MAIN_FILE_VERSION_ID, descriptor.fileVersionId());
        assertEquals(ITEM_VERSION_ID, descriptor.itemVersionId());
    }

    @Test
    void projectionDisabledUnsupportedAndFailedStatusesPreserveOriginalValidity() {
        for (final ProjectionStatus status : List.of(
                ProjectionStatus.DISABLED,
                ProjectionStatus.UNSUPPORTED_FORMAT,
                ProjectionStatus.FAILED_RESOURCE_LIMIT,
                ProjectionStatus.FAILED_MALFORMED_INPUT,
                ProjectionStatus.FAILED_POLICY_REJECTED,
                ProjectionStatus.FAILED_INTERNAL,
                ProjectionStatus.STALE_INCOMPATIBLE)) {
            final ProjectionDescriptor descriptor = descriptor(status, compatibility("source", "payload", "x"), 0L, 0, 1);
            assertTrue(descriptor.preservesOriginalPayloadValidity());
            assertFalse(descriptor.status().exposesProjectionContent());
        }
        assertThrows(IllegalArgumentException.class, () -> descriptor(
                ProjectionStatus.UNSUPPORTED_FORMAT,
                compatibility("source", "payload", "x"),
                1L,
                1,
                0));
    }

    @Test
    void projectionDiagnosticsAreBoundedClosedCodeAndRejectUnsafeText() {
        final ProjectionDiagnostic diagnostic = new ProjectionDiagnostic(
                ProjectionDiagnosticCode.OUTPUT_TRUNCATED,
                DisclosureClassification.REDACTED_SUMMARY,
                "Output was truncated to the configured limit.");

        assertEquals(ProjectionDiagnosticCode.OUTPUT_TRUNCATED, diagnostic.code());
        assertThrows(IllegalArgumentException.class, () -> new ProjectionDiagnostic(
                ProjectionDiagnosticCode.EXTRACTOR_FAILURE,
                DisclosureClassification.REDACTED_SUMMARY,
                "Parser exception: /home/user/source-segment-g00000000000000000001-s00000000000000000001.kpsg"));
        assertThrows(IllegalArgumentException.class, () -> new ProjectionDiagnostic(
                ProjectionDiagnosticCode.EXTRACTOR_FAILURE,
                DisclosureClassification.REDACTED_SUMMARY,
                "Failure mentions barrelId/localDocId and token=secret"));
        assertThrows(IllegalArgumentException.class, () -> new ProjectionDiagnostic(
                ProjectionDiagnosticCode.EXTRACTOR_FAILURE,
                DisclosureClassification.EXPLICIT_RAW_VALUE,
                "raw parser detail"));
        assertThrows(IllegalArgumentException.class, () -> new ProjectionDiagnostic(
                ProjectionDiagnosticCode.EXTRACTOR_FAILURE,
                DisclosureClassification.REDACTED_SUMMARY,
                "x".repeat(SafeText.MAX_DIAGNOSTIC_BYTES + 1)));
    }

    @Test
    void metadataOnlyModelDoesNotRequireRawPayloadReads() {
        final ProjectionDescriptor projection = descriptor(
                ProjectionStatus.SUCCEEDED,
                compatibility("source", "payload", "extractor"),
                32L,
                1,
                0);
        final ProjectionRecord record = new ProjectionRecord(
                projection,
                List.of(new ProjectionField(
                        "body",
                        ProjectionFieldKind.TEXT,
                        DisclosureClassification.SAFE_DISPLAY,
                        "bounded text")),
                List.of());
        final FileMetadataEnvelope file = new FileMetadataEnvelope(
                MAIN_FILE_ID,
                MAIN_FILE_VERSION_ID,
                List.of(metadata(
                        MetadataScope.FILE_VERSION,
                        ProvenanceEvidenceKind.DETECTED_MEDIA_TYPE,
                        "media.detected",
                        "application/pdf")),
                fileProvenance(MAIN_FILE_ID, MAIN_FILE_VERSION_ID),
                List.of(projection));
        final MetadataEnvelope envelope = new MetadataEnvelope(
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                List.of(metadata(
                        MetadataScope.ITEM_VERSION,
                        ProvenanceEvidenceKind.SERVER_GENERATED,
                        "summary.state",
                        "metadata-only")),
                itemProvenance(),
                List.of(file));

        assertFalse(record.requiresRawPayloadRead());
        assertFalse(file.requiresRawPayloadRead());
        assertFalse(file.provenance().requiresRawPayloadRead());
        assertFalse(envelope.requiresRawPayloadRead());
    }

    @Test
    void projectionRecordEnforcesDescriptorCountsAndBounds() {
        final ProjectionDescriptor descriptor = descriptor(
                ProjectionStatus.SUCCEEDED_WITH_DIAGNOSTICS,
                compatibility("source", "payload", "extractor"),
                16L,
                1,
                1);

        assertThrows(IllegalArgumentException.class, () -> new ProjectionRecord(descriptor, List.of(), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ProjectionRecord(
                descriptor,
                List.of(new ProjectionField(
                        "body",
                        ProjectionFieldKind.TEXT,
                        DisclosureClassification.SAFE_DISPLAY,
                        "text")),
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> descriptor(
                ProjectionStatus.SUCCEEDED,
                compatibility("source", "payload", "extractor"),
                ProjectionDescriptor.MAX_PROJECTION_BYTES + 1L,
                1,
                0));
    }

    private static MetadataEntry metadata(
            final MetadataScope scope,
            final ProvenanceEvidenceKind evidenceKind,
            final String key,
            final String value) {
        return new MetadataEntry(
                scope,
                evidenceKind,
                DisclosureClassification.SAFE_DISPLAY,
                key,
                value);
    }

    private static FileMetadataEnvelope fileEnvelope(
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId,
            final MetadataEntry metadata) {
        return new FileMetadataEnvelope(
                fileEntryId,
                fileVersionId,
                List.of(metadata),
                fileProvenance(fileEntryId, fileVersionId),
                List.of());
    }

    private static SourceProvenance itemProvenance() {
        return new SourceProvenance(
                ProvenanceScope.ITEM_VERSION,
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                null,
                null,
                fingerprint("source"),
                fingerprint("payload"),
                AcquisitionMethod.DIRECT_UPLOAD,
                "subject-alpha",
                "application/octet-stream",
                "application/pdf",
                fingerprint("uri"),
                "example.invalid/redacted",
                "req-1",
                "corr-1");
    }

    private static SourceProvenance fileProvenance(
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId) {
        return new SourceProvenance(
                ProvenanceScope.FILE_VERSION,
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                fileEntryId,
                fileVersionId,
                fingerprint("source-" + fileEntryId.value()),
                fingerprint("payload-" + fileVersionId.value()),
                AcquisitionMethod.DIRECT_UPLOAD,
                "subject-alpha",
                "application/octet-stream",
                "application/pdf",
                fingerprint("uri-" + fileEntryId.value()),
                "example.invalid/redacted",
                "req-1",
                "corr-1");
    }

    private static ProjectionDescriptor descriptor(
            final ProjectionStatus status,
            final ProjectionCompatibilityEvidence compatibility,
            final long byteCount,
            final int fieldCount,
            final int diagnosticCount) {
        return new ProjectionDescriptor(
                new KappaProjectionId("prj-main-text"),
                ProjectionKind.EXTRACTED_TEXT,
                status,
                DOMAIN_ID,
                ITEM_ID,
                ITEM_VERSION_ID,
                MAIN_FILE_ID,
                MAIN_FILE_VERSION_ID,
                "baseline-extractor",
                "v1",
                compatibility,
                byteCount,
                fieldCount,
                diagnosticCount,
                status == ProjectionStatus.SUCCEEDED_WITH_DIAGNOSTICS,
                status == ProjectionStatus.SUCCEEDED_WITH_DIAGNOSTICS);
    }

    private static ProjectionCompatibilityEvidence compatibility(
            final String source,
            final String payload,
            final String extractor) {
        return new ProjectionCompatibilityEvidence(
                fingerprint(source),
                fingerprint(payload),
                fingerprint(extractor),
                "extract-policy",
                fingerprint("projection-policy"),
                "limit-standard",
                fingerprint("kappa-profile"));
    }

    private static KappaSha256Fingerprint fingerprint(final String value) {
        return KappaSha256Fingerprint.digestUtf8(value);
    }
}
