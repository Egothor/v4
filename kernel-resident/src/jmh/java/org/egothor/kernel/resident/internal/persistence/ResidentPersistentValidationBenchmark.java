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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Attribution benchmarks for persistent validation, checksum, and reopen costs.
 *
 * <p>The methods intentionally separate checksum-only work from metadata validation and full
 * referenced-file validation. Results are warm page-cache smoke evidence unless an external
 * cold-cache protocol is supplied.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class ResidentPersistentValidationBenchmark {

    private static final int DESCRIPTOR_TERM_BYTES = 8;
    private static final int DESCRIPTOR_FIELD_ID = 2;

    /** Measures `.gdbb` header/footer/checksum/layout validation and heap reconstruction. */
    @Benchmark
    public ResidentPersistentEncodedBarrel validateEncodedBarrel(final BarrelValidationState state)
            throws IOException {
        return ResidentPersistentBarrelReader.read(
                state.barrelFile,
                state.barrelReference,
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Measures all-live `.gdbld` validation. */
    @Benchmark
    public ResidentPersistentLiveDocsFile validateLiveDocsAllLive(final LiveDocsValidationState state)
            throws IOException {
        return ResidentPersistentLiveDocsReader.read(
                state.allLiveFile,
                state.allLiveReference,
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Measures bitset `.gdbld` validation, including payload cardinality checks. */
    @Benchmark
    public ResidentPersistentLiveDocsFile validateLiveDocsBitset(final LiveDocsValidationState state)
            throws IOException {
        return ResidentPersistentLiveDocsReader.read(
                state.bitsetFile,
                state.bitsetReference,
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Measures Pack7 deleted-list `.gdbld` validation, including payload decode and bounds checks. */
    @Benchmark
    public ResidentPersistentLiveDocsFile validateLiveDocsPack7DeletedList(final LiveDocsValidationState state)
            throws IOException {
        return ResidentPersistentLiveDocsReader.read(
                state.pack7File,
                state.pack7Reference,
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Attributes reopen materialization cost for all-live liveDocs. */
    @Benchmark
    public ResidentPersistentLiveDocs materializeAllLiveLiveDocs(final LiveDocsValidationState state)
            throws IOException {
        return ResidentPersistentLiveDocsReader.read(
                state.allLiveFile,
                state.allLiveReference,
                ResidentPersistentInternalBenchmarkData.BOUNDS).liveDocs();
    }

    /** Attributes Pack7 deleted-list decode and materialization cost during reopen. */
    @Benchmark
    public ResidentPersistentLiveDocs materializePack7DeletedListLiveDocs(final LiveDocsValidationState state)
            throws IOException {
        return ResidentPersistentLiveDocsReader.read(
                state.pack7File,
                state.pack7Reference,
                ResidentPersistentInternalBenchmarkData.BOUNDS).liveDocs();
    }

    /** Attributes live-bitset payload materialization cost during reopen. */
    @Benchmark
    public ResidentPersistentLiveDocs materializeBitsetLiveDocs(final LiveDocsValidationState state)
            throws IOException {
        return ResidentPersistentLiveDocsReader.read(
                state.bitsetFile,
                state.bitsetReference,
                ResidentPersistentInternalBenchmarkData.BOUNDS).liveDocs();
    }

    /** Measures manifest-only validation for one active barrel without reopening referenced files. */
    @Benchmark
    public ResidentPersistentManifestFile validateManifestWithSingleBarrel(final SingleManifestValidationState state)
            throws IOException {
        return ResidentPersistentManifestReader.readManifestOnly(
                state.manifestPath,
                state.root.root(),
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Measures manifest-only validation across active-barrel entry counts. */
    @Benchmark
    public ResidentPersistentManifestFile validateManifestWithManyBarrels(final ManyManifestValidationState state)
            throws IOException {
        return ResidentPersistentManifestReader.readManifestOnly(
                state.manifestPath,
                state.root.root(),
                ResidentPersistentInternalBenchmarkData.BOUNDS);
    }

    /** Measures `CURRENT` validation and manifest target-reference decoding, not manifest validation. */
    @Benchmark
    public ResidentPersistentCurrentPointer validateCurrentPointer(final CurrentValidationState state)
            throws IOException {
        return ResidentPersistentCurrentPointerReader.read(state.root.root());
    }

    /** Measures CRC32C over a payload sized like a benchmark barrel file. */
    @Benchmark
    public long crc32cOverBarrelSizedPayload(final BarrelChecksumState state) {
        return ResidentPersistentIo.crc32c(state.barrelSizedPayload);
    }

    /** Measures CRC32C over a generated manifest payload with the selected entry count. */
    @Benchmark
    public long crc32cOverManifestSizedPayload(final ManifestChecksumState state) {
        return ResidentPersistentIo.crc32c(state.manifestSizedPayload);
    }

    /** Measures reopened `.gdbb` descriptor construction with analyzer ordinal/table metadata. */
    @Benchmark
    public AnalyzerId constructCanonicalEvidenceAnalyzerOrdinalDescriptor(final AnalyzerDescriptorState state) {
        final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor descriptor =
                state.canonicalDescriptor();
        return descriptor.analyzerIdAt(state.probeIndex);
    }

    /** Measures reopened `.gdblx` descriptor construction with analyzer ordinal/table metadata. */
    @Benchmark
    public AnalyzerId constructLocalLexiconAnalyzerOrdinalDescriptor(final AnalyzerDescriptorState state) {
        final ResidentPersistentLocalLexicon.Descriptor descriptor = state.localLexiconDescriptor();
        return descriptor.analyzerIdAt(state.probeIndex);
    }

    /** Measures reopened `.gdbb` cursor open and lower-bound seek with analyzer ordinal metadata. */
    @Benchmark
    public boolean openAndSeekCanonicalEvidenceAnalyzerOrdinalCursor(final AnalyzerDescriptorState state)
            throws IOException {
        try (ResidentLocalLexiconCursor cursor = ResidentPersistentCanonicalTermEvidenceCursor.open(
                state.canonicalBarrel())) {
            return cursor.seekCeiling(DESCRIPTOR_FIELD_ID, state.firstAnalyzerId(), state.emptyPrefix, 0, 0);
        }
    }

    /** Measures reopened `.gdbb` cursor open, lower-bound seek, and same-analyzer traversal. */
    @Benchmark
    public int iterateCanonicalEvidenceAnalyzerOrdinalCursor(final AnalyzerDescriptorState state)
            throws IOException {
        try (ResidentLocalLexiconCursor cursor = ResidentPersistentCanonicalTermEvidenceCursor.open(
                state.canonicalBarrel())) {
            return state.iterateCursor(cursor);
        }
    }

    /** Measures reopened `.gdblx` cursor open and lower-bound seek with analyzer ordinal metadata. */
    @Benchmark
    public boolean openAndSeekLocalLexiconAnalyzerOrdinalCursor(final AnalyzerDescriptorState state)
            throws IOException {
        try (ResidentLocalLexiconCursor cursor = ResidentPersistentLocalLexiconCursor.open(
                state.localLexiconDescriptor())) {
            return cursor.seekCeiling(DESCRIPTOR_FIELD_ID, state.firstAnalyzerId(), state.emptyPrefix, 0, 0);
        }
    }

    /** Measures reopened `.gdblx` cursor open, lower-bound seek, and same-analyzer traversal. */
    @Benchmark
    public int iterateLocalLexiconAnalyzerOrdinalCursor(final AnalyzerDescriptorState state) throws IOException {
        try (ResidentLocalLexiconCursor cursor = ResidentPersistentLocalLexiconCursor.open(
                state.localLexiconDescriptor())) {
            return state.iterateCursor(cursor);
        }
    }

    /** Trial state for encoded barrel validation. */
    @State(Scope.Thread)
    public static class BarrelValidationState {

        /** Encoded benchmark barrel size class. */
        @Param({"SMALL", "MEDIUM"})
        public String sizeClass;

        private ResidentPersistentInternalBenchmarkData.PersistentRoot root;
        Path barrelFile;
        ResidentPersistentBarrelFileReference barrelReference;

        /** Prepares a persistent root containing the selected encoded barrel size. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            final int termCount = "MEDIUM".equals(this.sizeClass) ? 64 : 16;
            final int maxDoc = "MEDIUM".equals(this.sizeClass) ? 64 : 16;
            this.root = ResidentPersistentInternalBenchmarkData.persistentRoot(
                    "validate-barrel",
                    1,
                    termCount,
                    maxDoc,
                    ResidentPersistentInternalBenchmarkData.LIVE_ALL);
            final ResidentPersistentManifestEntry entry =
                    this.root.manifestFile().manifest().entries().getFirst();
            this.barrelReference = entry.barrelFileReference();
            this.barrelFile = this.root.root().resolve(this.barrelReference.fileName());
        }

        /** Removes prepared files after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.root != null) {
                this.root.close();
            }
        }
    }

    /** Trial state for descriptor-only analyzer ordinal/table allocation attribution. */
    @State(Scope.Thread)
    public static class AnalyzerDescriptorState {

        /** Number of term or evidence entries represented by the reopened descriptor. */
        @Param({"1024", "16384"})
        public int entryCount;

        /** Number of distinct analyzer identities referenced by the descriptor entries. */
        @Param({"1", "4", "32"})
        public int analyzerCount;

        private Path root;
        private Path canonicalFile;
        private Path localLexiconFile;
        private int[] fieldIds;
        private AnalyzerId[] analyzerTable;
        private int[] analyzerOrdinals;
        private long[] hashHighs;
        private long[] hashLows;
        private int[] byteOffsets;
        private int[] byteLengths;
        private int[] postingCounts;
        private byte[] canonicalFileBytes;
        private byte[] localLexiconFileBytes;
        private long canonicalChecksumCrc32c;
        private long localLexiconChecksumCrc32c;
        private ResidentEncodedPostingIndex postingIndex;
        private ResidentPersistentBarrelFileReference barrelFileReference;
        byte[] emptyPrefix;
        int probeIndex;

        /** Prepares deterministic descriptor columns outside measured descriptor construction. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            if (this.analyzerCount > this.entryCount) {
                throw new IllegalArgumentException("analyzerCount must not exceed entryCount.");
            }
            this.root = ResidentPersistentInternalBenchmarkData.createRoot("z1-analyzer-descriptor");
            this.canonicalFile = this.root.resolve("synthetic.gdbb");
            this.localLexiconFile = this.root.resolve("synthetic.gdblx");
            this.fieldIds = new int[this.entryCount];
            this.analyzerTable = new AnalyzerId[this.analyzerCount];
            this.analyzerOrdinals = new int[this.entryCount];
            this.hashHighs = new long[this.entryCount];
            this.hashLows = new long[this.entryCount];
            this.byteOffsets = new int[this.entryCount];
            this.byteLengths = new int[this.entryCount];
            this.postingCounts = new int[this.entryCount];
            final int entriesPerAnalyzer = this.entryCount / this.analyzerCount;
            for (int index = 0; index < this.analyzerTable.length; index++) {
                this.analyzerTable[index] = new AnalyzerId(0L, 0L, 0L, index + 1L);
            }
            for (int index = 0; index < this.entryCount; index++) {
                final int analyzerOrdinal = index / entriesPerAnalyzer;
                final int termOrdinal = index - analyzerOrdinal * entriesPerAnalyzer;
                this.fieldIds[index] = DESCRIPTOR_FIELD_ID;
                this.analyzerOrdinals[index] = analyzerOrdinal;
                this.hashHighs[index] = analyzerOrdinal;
                this.hashLows[index] = termOrdinal;
                this.byteOffsets[index] = Math.multiplyExact(index, DESCRIPTOR_TERM_BYTES);
                this.byteLengths[index] = DESCRIPTOR_TERM_BYTES;
                this.postingCounts[index] = 1;
            }
            this.canonicalFileBytes = termArenaBytes(this.entryCount);
            this.canonicalChecksumCrc32c = ResidentPersistentIo.crc32c(this.canonicalFileBytes);
            this.localLexiconFileBytes = localLexiconFile(this.canonicalFileBytes);
            this.localLexiconChecksumCrc32c = ResidentPersistentIo.crc32c(this.canonicalFileBytes);
            Files.write(this.canonicalFile, this.canonicalFileBytes);
            Files.write(this.localLexiconFile, this.localLexiconFileBytes);
            this.postingIndex = ResidentPersistentInternalBenchmarkData.encodedIndex(1, 1, 1);
            this.barrelFileReference = new ResidentPersistentBarrelFileReference(
                    this.canonicalFile.getFileName().toString(),
                    0L,
                    0L,
                    this.postingIndex.maxDoc(),
                    this.canonicalFileBytes.length,
                    this.canonicalChecksumCrc32c,
                    ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                    ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
            this.emptyPrefix = new byte[0];
            this.probeIndex = this.entryCount - 1;
        }

        /** Removes temporary descriptor benchmark roots after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            ResidentPersistentInternalBenchmarkData.deleteRecursively(this.root);
        }

        ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor canonicalDescriptor() {
            return new ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor(
                    this.canonicalFile,
                    0L,
                    0L,
                    this.canonicalFileBytes.length,
                    this.canonicalChecksumCrc32c,
                    0L,
                    this.canonicalFileBytes.length,
                    this.entryCount,
                    0L,
                    this.canonicalFileBytes.length,
                    DESCRIPTOR_TERM_BYTES,
                    this.fieldIds,
                    this.analyzerTable,
                    this.analyzerOrdinals,
                    this.hashHighs,
                    this.hashLows,
                    this.byteOffsets,
                    this.byteLengths);
        }

        ResidentPersistentLocalLexicon.Descriptor localLexiconDescriptor() {
            return new ResidentPersistentLocalLexicon.Descriptor(
                    this.localLexiconFile,
                    0L,
                    0L,
                    this.canonicalFileBytes.length,
                    this.canonicalChecksumCrc32c,
                    this.localLexiconFileBytes.length,
                    this.localLexiconChecksumCrc32c,
                    this.entryCount,
                    0L,
                    0L,
                    this.canonicalFileBytes.length,
                    this.fieldIds,
                    this.analyzerTable,
                    this.analyzerOrdinals,
                    this.hashHighs,
                    this.hashLows,
                    this.byteOffsets,
                    this.byteLengths,
                    this.postingCounts);
        }

        ResidentPersistentEncodedBarrel canonicalBarrel() {
            return new ResidentPersistentEncodedBarrel(
                    0L,
                    0L,
                    this.postingIndex,
                    this.barrelFileReference,
                    canonicalDescriptor());
        }

        AnalyzerId firstAnalyzerId() {
            return this.analyzerTable[0];
        }

        int iterateCursor(final ResidentLocalLexiconCursor cursor) throws IOException {
            int count = 0;
            if (cursor.seekCeiling(DESCRIPTOR_FIELD_ID, firstAnalyzerId(), this.emptyPrefix, 0, 0)) {
                count++;
                while (cursor.next()) {
                    count++;
                }
            }
            return count;
        }

        private static byte[] termArenaBytes(final int entryCount) {
            final byte[] bytes = new byte[Math.multiplyExact(entryCount, DESCRIPTOR_TERM_BYTES)];
            for (int index = 0; index < entryCount; index++) {
                writeTermBytes(bytes, index);
            }
            return bytes;
        }

        private static byte[] localLexiconFile(final byte[] body) {
            final int footerOffset = body.length;
            final byte[] file = new byte[Math.addExact(footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES)];
            System.arraycopy(body, 0, file, 0, body.length);
            final long checksum = ResidentPersistentIo.crc32c(body);
            final ByteBuffer footer = ByteBuffer.wrap(file, footerOffset, ResidentPersistentFormat.FOOTER_LENGTH_BYTES)
                    .order(ByteOrder.LITTLE_ENDIAN);
            footer.putInt(ResidentPersistentLocalLexicon.FOOTER_MAGIC);
            footer.putInt(ResidentPersistentChecksumKind.CRC32C.code());
            footer.putLong(0L);
            footer.putLong(footerOffset);
            footer.putLong(checksum);
            return file;
        }

        private static void writeTermBytes(final byte[] bytes, final int entryIndex) {
            int value = entryIndex;
            for (int shift = DESCRIPTOR_TERM_BYTES - 1; shift >= 0; shift--) {
                bytes[entryIndex * DESCRIPTOR_TERM_BYTES + shift] = (byte) ('a' + value % 26);
                value /= 26;
            }
        }
    }

    /** Trial state for liveDocs validation variants. */
    @State(Scope.Thread)
    public static class LiveDocsValidationState {

        /** Maximum local document count represented by the benchmark liveDocs files. */
        @Param({"64", "4096"})
        public int maxDoc;

        private Path root;
        Path allLiveFile;
        ResidentPersistentLiveDocsFileReference allLiveReference;
        Path pack7File;
        ResidentPersistentLiveDocsFileReference pack7Reference;
        Path bitsetFile;
        ResidentPersistentLiveDocsFileReference bitsetReference;

        /** Writes all-live and bitset liveDocs files once per parameter set. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.createRoot("validate-livedocs");
            boolean completed = false;
            try {
                this.allLiveFile = ResidentPersistentLiveDocsWriter.write(
                        this.root,
                        0L,
                        0L,
                        ResidentPersistentLiveDocs.allLive(this.maxDoc),
                        ResidentPersistentInternalBenchmarkData.POLICY);
                this.allLiveReference = ResidentPersistentLiveDocsReader.read(this.allLiveFile).fileReference();
                this.pack7File = ResidentPersistentLiveDocsWriter.write(
                        this.root,
                        0L,
                        1L,
                        ResidentPersistentInternalBenchmarkData.liveDocs(
                                this.maxDoc,
                                ResidentPersistentInternalBenchmarkData.LIVE_PACK7_SPARSE),
                        ResidentPersistentInternalBenchmarkData.POLICY);
                this.pack7Reference = ResidentPersistentLiveDocsReader.read(this.pack7File).fileReference();
                this.bitsetFile = ResidentPersistentLiveDocsWriter.write(
                        this.root,
                        0L,
                        2L,
                        ResidentPersistentInternalBenchmarkData.liveDocs(
                                this.maxDoc,
                                ResidentPersistentInternalBenchmarkData.LIVE_HALF),
                        ResidentPersistentInternalBenchmarkData.POLICY);
                this.bitsetReference = ResidentPersistentLiveDocsReader.read(this.bitsetFile).fileReference();
                completed = true;
            } finally {
                if (!completed) {
                    ResidentPersistentInternalBenchmarkData.deleteRecursively(this.root);
                }
            }
        }

        /** Removes prepared files after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            ResidentPersistentInternalBenchmarkData.deleteRecursively(this.root);
        }
    }

    /** Trial state for one-entry manifest validation. */
    @State(Scope.Thread)
    public static class SingleManifestValidationState {

        ResidentPersistentInternalBenchmarkData.PersistentRoot root;
        Path manifestPath;

        /** Prepares a persistent root with one active barrel. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.persistentRoot(
                    "validate-manifest-single",
                    1,
                    16,
                    16,
                    ResidentPersistentInternalBenchmarkData.LIVE_ALL);
            this.manifestPath = this.root.manifestPath();
        }

        /** Removes prepared files after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.root != null) {
                this.root.close();
            }
        }
    }

    /** Trial state for active-barrel scaling in manifest validation. */
    @State(Scope.Thread)
    public static class ManyManifestValidationState {

        /** Number of manifest entries to validate. */
        @Param({"1", "16", "64"})
        public int activeBarrelCount;

        ResidentPersistentInternalBenchmarkData.PersistentRoot root;
        Path manifestPath;

        /** Prepares a persistent root with the selected active-barrel count. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.persistentRoot(
                    "validate-manifest-many",
                    this.activeBarrelCount,
                    8,
                    8,
                    ResidentPersistentInternalBenchmarkData.LIVE_ALL);
            this.manifestPath = this.root.manifestPath();
        }

        /** Removes prepared files after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.root != null) {
                this.root.close();
            }
        }
    }

    /** Trial state for `CURRENT` validation. */
    @State(Scope.Thread)
    public static class CurrentValidationState {

        ResidentPersistentInternalBenchmarkData.PersistentRoot root;

        /** Prepares a persistent root with a valid `CURRENT` pointer. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.root = ResidentPersistentInternalBenchmarkData.persistentRoot(
                    "validate-current",
                    1,
                    16,
                    16,
                    ResidentPersistentInternalBenchmarkData.LIVE_ALL);
        }

        /** Removes prepared files after the trial. */
        @TearDown(Level.Trial)
        public void tearDown() throws IOException {
            if (this.root != null) {
                this.root.close();
            }
        }
    }

    /** Trial state for synthetic barrel-sized checksum-only attribution. */
    @State(Scope.Thread)
    public static class BarrelChecksumState {

        /** Synthetic payload byte count used for checksum-only attribution. */
        @Param({"4096", "65536"})
        public int payloadBytes;

        byte[] barrelSizedPayload;

        /** Prepares a deterministic byte array outside measured checksum time. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            this.barrelSizedPayload = ResidentPersistentInternalBenchmarkData.deterministicBytes(this.payloadBytes);
        }
    }

    /** Trial state for generated manifest checksum-only attribution. */
    @State(Scope.Thread)
    public static class ManifestChecksumState {

        /** Number of active manifest entries used to size the generated manifest payload. */
        @Param({"1", "16", "64"})
        public int activeBarrelCount;

        byte[] manifestSizedPayload;

        /** Prepares a generated manifest byte array outside measured checksum time. */
        @Setup(Level.Trial)
        public void setup() throws IOException {
            try (ResidentPersistentInternalBenchmarkData.PersistentRoot root =
                    ResidentPersistentInternalBenchmarkData.persistentRoot(
                            "checksum-manifest",
                            this.activeBarrelCount,
                            8,
                            8,
                            ResidentPersistentInternalBenchmarkData.LIVE_ALL)) {
                this.manifestSizedPayload = Files.readAllBytes(root.manifestPath());
            }
        }
    }
}
