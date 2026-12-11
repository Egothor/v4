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

package org.egothor.kernel.resident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.KernelException;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashCompatibilityDescriptor;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentTermHashCompatibilityTest {

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(1L, 2L, 3L, 4L);
    private static final String PROJECTION_FINGERPRINT = "projection-body-v1";

    @TempDir
    private Path tempDir;

    @Test
    void typedBuiltInDescriptorMapsToExistingCompatibilityMetadata() {
        final TermHashCompatibilityDescriptor descriptor = Fnv1aTermHashFunction.compatibilityDescriptor();
        final ResidentPersistentCompatibilityMetadata metadata = ResidentPersistentCompatibilityMetadata.derive(
                schema(),
                descriptor,
                PROJECTION_FINGERPRINT,
                IngestProfile.defaultProfile(),
                barrelConfig());

        assertEquals(descriptor.functionId(), metadata.termHashFunctionId());
        assertEquals(descriptor.functionVersion(), metadata.termHashFunctionVersion());
        assertEquals(descriptor.compatibilityFingerprint(), metadata.termHashFunctionConfigFingerprint());
        assertFalse(metadata.termHashFunctionConfigFingerprint().contains("fnv1a-default"));
    }

    @Test
    void typedDerivedOpenOptionsUseExistingCompatibilityMetadata() {
        final TermHashCompatibilityDescriptor descriptor = Fnv1aTermHashFunction.compatibilityDescriptor();
        final ResidentPersistentOpenOptions options = ResidentPersistentOpenOptions.derivedDefaults(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                schema(),
                descriptor,
                PROJECTION_FINGERPRINT);

        assertEquals(descriptor.functionId(), options.compatibilityMetadata().termHashFunctionId());
        assertEquals(descriptor.functionVersion(), options.compatibilityMetadata().termHashFunctionVersion());
        assertEquals(
                descriptor.compatibilityFingerprint(),
                options.compatibilityMetadata().termHashFunctionConfigFingerprint());
    }

    @Test
    void missingExternalContextFingerprintIsRejectedBeforePersistentOpen() {
        assertThrows(IllegalArgumentException.class,
                () -> TermHashCompatibilityDescriptor.external("external-term-hash", 1, "config-a", ""));
    }

    @Test
    void persistentOpenAcceptsMatchingExternalCompatibilityFingerprint() throws IOException, KernelException {
        final TermHashCompatibilityDescriptor descriptor =
                TermHashCompatibilityDescriptor.external("external-term-hash", 1, "config-a", "context-a");
        final ResidentPersistentOpenOptions options = options(descriptor);

        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options)) {
            kernel.applyMutations(List.of(new AddDocument(document("doc-alpha", "alpha"))));
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(this.tempDir, options(descriptor))) {
            assertEquals(1L, reopened.search(request("alpha")).totalHits());
        }
    }

    @Test
    void persistentOpenFailsClosedWhenExternalContextFingerprintChanges() throws IOException, KernelException {
        final TermHashCompatibilityDescriptor first =
                TermHashCompatibilityDescriptor.external("external-term-hash", 1, "config-a", "context-a");
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options(first))) {
            kernel.applyMutations(List.of(new AddDocument(document("doc-alpha", "alpha"))));
        }

        final TermHashCompatibilityDescriptor changed =
                TermHashCompatibilityDescriptor.external("external-term-hash", 1, "config-a", "context-b");
        final ResidentPersistentOpenException exception = assertThrows(
                ResidentPersistentOpenException.class,
                () -> ResidentTankerKernel.openPersistent(this.tempDir, options(changed)));

        assertEquals(ResidentPersistentOpenException.Phase.VALIDATE_COMPATIBILITY, exception.phase());
        assertEquals(ResidentPersistentOpenException.Reason.COMPATIBILITY_MISMATCH, exception.reason());
    }

    @Test
    void persistentOpenFailsClosedWhenConfigFingerprintChanges() throws IOException, KernelException {
        final TermHashCompatibilityDescriptor first =
                TermHashCompatibilityDescriptor.external("external-term-hash", 1, "config-a", "context-a");
        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(this.tempDir, options(first))) {
            kernel.applyMutations(List.of(new AddDocument(document("doc-alpha", "alpha"))));
        }

        final TermHashCompatibilityDescriptor changed =
                TermHashCompatibilityDescriptor.external("external-term-hash", 1, "config-b", "context-a");
        final ResidentPersistentOpenException exception = assertThrows(
                ResidentPersistentOpenException.class,
                () -> ResidentTankerKernel.openPersistent(this.tempDir, options(changed)));

        assertEquals(ResidentPersistentOpenException.Phase.VALIDATE_COMPATIBILITY, exception.phase());
        assertEquals(ResidentPersistentOpenException.Reason.COMPATIBILITY_MISMATCH, exception.reason());
    }

    @Test
    void residentFeatureSetReportsProductAgnosticPublicCapabilities() {
        final ResidentFeatureSet featureSet = ResidentTankerKernel.featureSet();

        assertTrue(featureSet.emptyPersistentOpenSupported());
        assertTrue(featureSet.deleteByDocumentKeySupported());
        assertTrue(featureSet.deleteByQuerySupported());
        assertTrue(featureSet.prefixQuerySupported());
        assertTrue(featureSet.canonicalTermEvidenceModeSupported());
        assertFalse(featureSet.publicPersistentLexiconApiAvailable());
        assertFalse(featureSet.publicDynamizationControlApiAvailable());
        assertEquals(featureSet, ResidentFeatureSet.current());
    }

    private static ResidentPersistentOpenOptions options(final TermHashCompatibilityDescriptor descriptor) {
        return ResidentPersistentOpenOptions.derivedDefaults(
                projectionPlan(),
                hash(),
                IngestProfile.defaultProfile(),
                barrelConfig(),
                schema(),
                descriptor,
                PROJECTION_FINGERPRINT);
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(new FieldProjection(
                FIELD_NAME,
                FIELD_ID,
                ANALYZER_ID,
                0,
                AcceptAllTokenAdmissionPolicy.INSTANCE,
                IdentityVariantProducer.INSTANCE)));
    }

    private static Fnv1aTermHashFunction hash() {
        return new Fnv1aTermHashFunction();
    }

    private static ResidentBarrelConfig barrelConfig() {
        return new ResidentBarrelConfig(16, 128, 64);
    }

    private static SchemaSnapshot schema() {
        return new SchemaSnapshot(0L, List.of(), List.of(), List.of());
    }

    private static DocumentInput document(final String documentKey, final String value) {
        return DocumentInput.withDocumentMetadata(
                documentKey,
                List.of(new DocumentField(FIELD_NAME, value.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.binary(new byte[] {1}));
    }

    private static SearchRequest request(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        final TermHash termHash = hash().hash(ANALYZER_ID, bytes, 0, bytes.length);
        return new SearchRequest(new ExactTermQuery(FieldTermKey.of(FIELD_ID, termHash)), 10);
    }
}
