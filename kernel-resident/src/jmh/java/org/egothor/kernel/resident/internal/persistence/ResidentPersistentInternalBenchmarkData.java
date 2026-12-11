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

package org.egothor.kernel.resident.internal.persistence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddResult;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.DroppedTokenPolicy;
import org.egothor.kernel.ingest.FieldLengthPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * JMH fixture utilities for internal persistence path benchmarks.
 *
 * <p>Data builders in this class emit deterministic barrel, manifest, and live-doc fixtures suitable
 * for measuring publication/reopen and on-disk persistence behavior.</p>
 */
final class ResidentPersistentInternalBenchmarkData {

    static final String LIVE_ALL = "ALL_LIVE";
    static final String LIVE_SPARSE = "SPARSE_DELETED";
    static final String LIVE_PACK7_SPARSE = "PACK7_SPARSE_DELETED";
    static final String LIVE_HALF = "HALF_DELETED";
    static final ResidentManifestPublicationPolicy POLICY = ResidentManifestPublicationPolicy.DEFAULT_ROBUST;
    static final ResidentPersistentResourceBounds BOUNDS = ResidentPersistentResourceBounds.unboundedInternal();

    private static final String FIELD_NAME = "body";
    private static final int FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = analyzerId("resident-persistent-internal-benchmark");

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentPersistentInternalBenchmarkData() {
    }

    private static AnalyzerId analyzerId(final String name) {
        return new AnalyzerProfileDescriptor(
                name,
                FormatTokenizerDescriptor.plainText("gamma-g1", Map.of("fixture", name)),
                List.of(),
                AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS).analyzerId();
    }

    static Path createRoot(final String label) throws IOException {
        return Files.createTempDirectory("gdbs-m4-jmh-b-" + label + "-");
    }

    static ResidentEncodedPostingIndex encodedIndex(
            final int termCount,
            final int maxDoc,
            final int repeatCount) {
        final int normalizedTermCount = requirePositive("termCount", termCount);
        final int normalizedMaxDoc = requirePositive("maxDoc", maxDoc);
        final int normalizedRepeatCount = requirePositive("repeatCount", repeatCount);
        final int tokensPerDocument = Math.multiplyExact(normalizedTermCount, normalizedRepeatCount);
        final long occurrenceCount = Math.multiplyExact((long) tokensPerDocument, (long) normalizedMaxDoc);
        if (occurrenceCount > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Benchmark occurrence count is too large: " + occurrenceCount);
        }
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(
                normalizedMaxDoc,
                occurrenceCount,
                Math.max(16, normalizedTermCount + 8)));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                projectionPlan(),
                new Fnv1aTermHashFunction(),
                ingestProfile(tokensPerDocument));
        for (int documentId = 0; documentId < normalizedMaxDoc; documentId++) {
            final BarrelAddResult result = assembler.tryAdd(compiler.compile(document(
                    documentId,
                    documentText(normalizedTermCount, normalizedRepeatCount))));
            if (result.status() != BarrelAddStatus.ADDED) {
                throw new IllegalStateException("Benchmark resident barrel capacity rejected generated document.");
            }
        }
        final ResidentBarrel barrel = assembler.seal();
        return ResidentEncodedPostingIndex.build(barrel);
    }

    static ResidentPersistentLiveDocs liveDocs(final int maxDoc, final String density) {
        final int normalizedMaxDoc = requirePositive("maxDoc", maxDoc);
        if (LIVE_ALL.equals(density)) {
            return ResidentPersistentLiveDocs.allLive(normalizedMaxDoc);
        }
        if (LIVE_PACK7_SPARSE.equals(density)) {
            return ResidentPersistentLiveDocs.deletedDocIdList(normalizedMaxDoc, deletedDocIds(normalizedMaxDoc, 8));
        }
        final int stride;
        if (LIVE_SPARSE.equals(density)) {
            stride = 8;
        } else if (LIVE_HALF.equals(density)) {
            stride = 2;
        } else {
            throw new IllegalArgumentException("Unsupported liveDocs density: " + density);
        }
        final long[] words = new long[ResidentPersistentLiveDocs.wordCount(normalizedMaxDoc)];
        for (int index = 0; index < words.length; index++) {
            words[index] = -1L;
        }
        words[words.length - 1] &= ResidentPersistentLiveDocs.tailMask(normalizedMaxDoc);
        for (int localDocId = 0; localDocId < normalizedMaxDoc; localDocId += stride) {
            words[localDocId >>> 6] &= ~(1L << (localDocId & 63));
        }
        return ResidentPersistentLiveDocs.bitSet(normalizedMaxDoc, words);
    }

    static int[] deletedDocIds(final int maxDoc, final int stride) {
        final int normalizedMaxDoc = requirePositive("maxDoc", maxDoc);
        final int normalizedStride = requirePositive("stride", stride);
        final int deletedCount = (normalizedMaxDoc + normalizedStride - 1) / normalizedStride;
        final int[] deletedDocIds = new int[deletedCount];
        int index = 0;
        for (int localDocId = 0; localDocId < normalizedMaxDoc; localDocId += normalizedStride) {
            deletedDocIds[index] = localDocId;
            index++;
        }
        return deletedDocIds;
    }

    static PersistentRoot persistentRoot(
            final String label,
            final int activeBarrelCount,
            final int termCount,
            final int maxDoc,
            final String liveDocsDensity) throws IOException {
        final Path root = createRoot(label);
        boolean completed = false;
        try {
            final PreparedEntries preparedEntries = prepareReferencedFiles(
                    root,
                    activeBarrelCount,
                    termCount,
                    maxDoc,
                    liveDocsDensity,
                    0L);
            final ResidentPersistentManifest manifest = new ResidentPersistentManifest(
                    0L,
                    ResidentPersistentManifest.NO_BASE_GENERATION,
                    activeBarrelCount,
                    preparedEntries.entries(),
                    compatibility());
            final Path manifestPath = ResidentPersistentManifestWriter.write(root, manifest, POLICY);
            final ResidentPersistentManifestFile manifestFile =
                    ResidentPersistentManifestReader.read(manifestPath, root, BOUNDS);
            final ResidentPersistentCurrentPointer pointer = new ResidentPersistentCurrentPointer(
                    0L,
                    manifestPath.getFileName().toString(),
                    manifestFile.fileLength(),
                    manifestFile.fileChecksumCrc32c());
            ResidentPersistentCurrentPointerWriter.write(root, pointer, POLICY);
            completed = true;
            return new PersistentRoot(root, manifestPath, manifestFile, preparedEntries);
        } finally {
            if (!completed) {
                deleteRecursively(root);
            }
        }
    }

    static PreparedEntries prepareReferencedFiles(
            final Path root,
            final int activeBarrelCount,
            final int termCount,
            final int maxDoc,
            final String liveDocsDensity,
            final long manifestGeneration) throws IOException {
        final int normalizedActiveBarrelCount = requirePositive("activeBarrelCount", activeBarrelCount);
        final ArrayList<ResidentPersistentManifestEntry> entries =
                new ArrayList<>(normalizedActiveBarrelCount);
        final ArrayList<Path> barrelFiles = new ArrayList<>(normalizedActiveBarrelCount);
        final ArrayList<Path> liveDocsFiles = new ArrayList<>(normalizedActiveBarrelCount);
        final ResidentEncodedPostingIndex postingIndex = encodedIndex(termCount, maxDoc, 1);
        final ResidentPersistentLiveDocs liveDocs = liveDocs(maxDoc, liveDocsDensity);
        for (int index = 0; index < normalizedActiveBarrelCount; index++) {
            final long barrelId = index;
            final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelWriter.writeAndRead(
                    root,
                    barrelId,
                    barrelId,
                    postingIndex,
                    POLICY,
                    BOUNDS);
            final Path liveDocsPath = ResidentPersistentLiveDocsWriter.write(
                    root,
                    manifestGeneration,
                    barrelId,
                    liveDocs,
                    POLICY);
            final ResidentPersistentLiveDocsFile liveDocsFile =
                    ResidentPersistentLiveDocsReader.read(liveDocsPath, BOUNDS);
            final ResidentPersistentBarrelFileReference barrelReference = barrel.fileReference();
            final ResidentPersistentLiveDocsFileReference liveDocsReference = liveDocsFile.fileReference();
            entries.add(new ResidentPersistentManifestEntry(
                    barrelReference.barrelId(),
                    barrelReference.barrelGeneration(),
                    barrelReference.maxDoc(),
                    liveDocs.liveCount(),
                    liveDocs.deletedCount(),
                    barrelReference.fileName(),
                    liveDocsReference.fileName(),
                    barrelReference.fileLength(),
                    barrelReference.checksumCrc32c(),
                    liveDocsReference.fileLength(),
                    liveDocsReference.checksumCrc32c()));
            barrelFiles.add(root.resolve(barrelReference.fileName()));
            liveDocsFiles.add(liveDocsPath);
        }
        return new PreparedEntries(List.copyOf(entries), List.copyOf(barrelFiles), List.copyOf(liveDocsFiles));
    }

    static ResidentPersistentManifestCompatibility compatibility() {
        return ResidentPersistentManifestCompatibility.fromPublic(ResidentPersistentCompatibilityMetadata.of(
                "jmh-schema-v1",
                "identity-analyzer-v1",
                "fnv1a-default",
                1,
                "default-config",
                "static-body-field-v1",
                "jmh-ingest-v1",
                "one-doc-barrel-v1"));
    }

    static byte[] deterministicBytes(final int bytes) {
        final int normalizedBytes = requirePositive("bytes", bytes);
        final byte[] payload = new byte[normalizedBytes];
        int value = 0x5a;
        for (int index = 0; index < payload.length; index++) {
            value = (value * 33) ^ index;
            payload[index] = (byte) value;
        }
        return payload;
    }

    static void deleteRecursively(final Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        final List<Path> paths;
        try (Stream<Path> stream = Files.walk(root)) {
            paths = stream.sorted(Comparator.reverseOrder()).toList();
        }
        for (final Path path : paths) {
            Files.deleteIfExists(path);
        }
    }

    private static int requirePositive(final String name, final int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }

    private static DocumentInput document(final int documentId, final String text) {
        return DocumentInput.withDocumentMetadata(
                "m4-jmh-b-doc-" + documentId,
                List.of(new DocumentField(FIELD_NAME, text.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8("m4-jmh-b-doc-" + documentId));
    }

    private static String documentText(final int termCount, final int repeatCount) {
        final StringBuilder builder = new StringBuilder(termCount * repeatCount * 12);
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            for (int repeat = 0; repeat < repeatCount; repeat++) {
                if (!builder.isEmpty()) {
                    builder.append(' ');
                }
                builder.append("m4persist").append(termIndex);
            }
        }
        return builder.toString();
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

    private static IngestProfile ingestProfile(final int tokensPerDocument) {
        return new IngestProfile(
                Math.max(16, tokensPerDocument),
                Math.max(1024, tokensPerDocument * 4),
                8,
                1023,
                DroppedTokenPolicy.REMOVE_POSITION,
                FieldLengthPolicy.ACCEPTED_POSITIONS_ONLY);
    }

    /**
     * Aggregates all persistent benchmark artifacts for cleanup and reuse in JMH setup/teardown.
     *
     * <p>This record is scoped to a single benchmark run root and retains immutable references to the
     * manifest path, parsed manifest file, and prepared fixture entries.</p>
     *
     * @param root temporary benchmark root directory
     * @param manifestPath manifest file path under {@code root}
     * @param manifestFile parsed manifest wrapper
     * @param preparedEntries generated barrel and live-doc fixtures
     */
    record PersistentRoot(
            Path root,
            Path manifestPath,
            ResidentPersistentManifestFile manifestFile,
            PreparedEntries preparedEntries) implements AutoCloseable {

        @Override
        public void close() throws IOException {
            deleteRecursively(this.root);
        }
    }

    /**
     * Snapshot of deterministic persistence entries and their backing fixture files.
     *
     * <p>All collections are defensively copied to preserve immutability and protect benchmark
     * fixture reuse across concurrent runs.</p>
     *
     * @param entries persistent manifest entries
     * @param barrelFiles barrel payload file paths
     * @param liveDocsFiles live-doc file paths
     */
    record PreparedEntries(
            List<ResidentPersistentManifestEntry> entries,
            List<Path> barrelFiles,
            List<Path> liveDocsFiles) {

        PreparedEntries {
            entries = List.copyOf(entries);
            barrelFiles = List.copyOf(barrelFiles);
            liveDocsFiles = List.copyOf(liveDocsFiles);
        }
    }
}
