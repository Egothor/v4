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

package org.egothor.docs.kernel;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.indexing.UpdateDocument;
import org.egothor.kernel.api.manifest.ReaderSnapshot;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentPersistentFsckResult;
import org.egothor.kernel.resident.ResidentPersistentOpenOptions;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Demonstrates one persistent resident-kernel lifecycle using exported public APIs.
 *
 * <p>The caller owns the new index root and must keep the same semantic profile on reopen. This
 * example uses intentionally small fixture capacities and a simple identity projection; it is a
 * functional teaching sample, not a production sizing or performance profile.</p>
 */
public final class ResidentLifecycleExample {

    private static final int BODY_FIELD_ID = 2;
    private static final String BODY_FIELD_NAME = "body";
    private static final Fnv1aTermHashFunction HASH_FUNCTION = new Fnv1aTermHashFunction();
    private static final AnalyzerProfileDescriptor ANALYZER = new AnalyzerProfileDescriptor(
            "docs-resident-lifecycle-v1",
            FormatTokenizerDescriptor.plainText("identity-config-v1", Map.of()),
            List.of(),
            AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
            AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);

    private ResidentLifecycleExample() {
    }

    /**
     * Creates a new index, applies an update and a delete, and verifies the reopened generation.
     *
     * @param args exactly one path naming an index root that does not yet exist
     * @throws IOException if the filesystem or persistent index operation fails
     */
    public static void main(final String[] args) throws IOException {
        if (args.length != 1) {
            throw new IllegalArgumentException("Expected one new index-root path.");
        }
        final Path root = Path.of(args[0]);
        try {
            Files.createDirectory(root);
        } catch (FileAlreadyExistsException exception) {
            throw new IllegalArgumentException("The index root already exists; choose a new path.", exception);
        }
        final ResidentPersistentOpenOptions options = openOptions();

        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(root, options)) {
            final IndexingResult seed = kernel.applyMutations(List.of(
                    new AddDocument(document("doc-cedar", "cedar bright")),
                    new AddDocument(document("doc-oak", "oak steady"))));
            require(seed.addedDocuments() == 2L && seed.deletedDocuments() == 0L,
                    "Unexpected initial mutation counts.");
            requireHits(kernel, "cedar", 1);
            System.out.println("seed: generation=" + kernel.commit()
                    + " added=" + seed.addedDocuments());

            try (ReaderSnapshot pinned = kernel.acquireReaderSnapshot()) {
                final long pinnedGeneration = pinned.manifestSnapshot().generation().value();
                final IndexingResult update = kernel.applyMutations(List.of(new UpdateDocument(
                        exactQuery("cedar"), document("doc-cedar", "maple bright"))));
                require(update.addedDocuments() == 1L && update.deletedDocuments() == 1L,
                        "Unexpected replacement counts.");
                require(pinned.manifestSnapshot().generation().value() == pinnedGeneration,
                        "Pinned snapshot changed generation.");
                requireHits(kernel, "cedar", 0);
                requireHits(kernel, "maple", 1);
                System.out.println("update: pinned=" + pinnedGeneration
                        + " active=" + kernel.commit()
                        + " added=" + update.addedDocuments()
                        + " deleted=" + update.deletedDocuments());
            }

            final long deleted = kernel.deleteByQuery(exactQuery("maple"));
            require(deleted == 1L, "Expected one live document to be deleted.");
            final long afterDelete = kernel.commit();
            final long repeatedDelete = kernel.deleteByQuery(exactQuery("maple"));
            require(repeatedDelete == 0L && kernel.commit() == afterDelete,
                    "A repeated no-op delete unexpectedly published a generation.");
            System.out.println("delete: generation=" + afterDelete
                    + " deleted=" + deleted + " repeated=" + repeatedDelete);
        }

        try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(root, options)) {
            requireHits(reopened, "cedar", 0);
            requireHits(reopened, "maple", 0);
            requireHits(reopened, "oak", 1);
            System.out.println("reopen: generation=" + reopened.commit() + " oak-hits=1");
        }

        final ResidentPersistentFsckResult check = ResidentTankerKernel.fsckPersistent(root, 16);
        require(check.errorCount() == 0L, "The selected generation failed validation.");
        System.out.println("fsck: status=" + check.status()
                + " errors=" + check.errorCount()
                + " warnings=" + check.warningCount());
    }

    private static ResidentPersistentOpenOptions openOptions() {
        final AnalyzerId analyzerId = ANALYZER.analyzerId();
        final StaticFieldProjectionPlan projection = new StaticFieldProjectionPlan(List.of(
                new FieldProjection(BODY_FIELD_NAME, BODY_FIELD_ID, analyzerId, 0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE)));
        final SchemaSnapshot schema = new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(new FieldId(BODY_FIELD_ID), BODY_FIELD_NAME, analyzerId,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                        FieldStatisticsProfile.measuredInt32FieldLength())),
                List.of(new FieldGroup("_text", List.of(new FieldId(BODY_FIELD_ID)))),
                List.of(ANALYZER));
        final IngestProfile ingest = IngestProfile.defaultProfile();
        final ResidentBarrelConfig capacity = new ResidentBarrelConfig(16, 1024, 64);
        return ResidentPersistentOpenOptions.derivedDefaults(
                projection, HASH_FUNCTION, ingest, capacity, schema,
                "fnv1a-default", 0, "fnv1a-default", "docs-body-identity-v1");
    }

    private static DocumentInput document(final String externalId, final String body) {
        return DocumentInput.withDocumentMetadata(
                externalId,
                List.of(new DocumentField(BODY_FIELD_NAME, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8("source=docs-lifecycle-example"));
    }

    private static ExactTermQuery exactQuery(final String term) {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        final TermHash hash = HASH_FUNCTION.hash(ANALYZER.analyzerId(), bytes, 0, bytes.length);
        return new ExactTermQuery(FieldTermKey.of(BODY_FIELD_ID, hash));
    }

    private static void requireHits(
            final ResidentTankerKernel kernel,
            final String term,
            final int expectedHits) {
        final SearchResult result = kernel.search(new SearchRequest(exactQuery(term), 10));
        require(result.hits().size() == expectedHits, "Unexpected hit count for fixture term.");
    }

    private static void require(final boolean condition, final String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
