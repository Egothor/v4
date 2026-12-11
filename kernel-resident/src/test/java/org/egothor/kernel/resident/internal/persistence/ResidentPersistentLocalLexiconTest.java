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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.egothor.kernel.api.analysis.AnalyzerId;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.CRC32C;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.posting.PostingCursor;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.BarrelAddStatus;
import org.egothor.kernel.ingest.CanonicalTermEvidenceMode;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.FieldProjectionPlan;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.ingest.ResidentBarrelAssembler;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentLocalLexiconTest {

    private static final String TITLE_FIELD = "title";
    private static final String BODY_FIELD = "body";
    private static final int TITLE_FIELD_ID = 1;
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final long BARREL_ID = 7L;
    private static final long BARREL_GENERATION = 2L;

    @TempDir
    private Path tempDir;
    private int writeSequence;

    @Test
    void writesReadsAndCursorsLazyLocalLexicon() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");

        final ResidentPersistentLocalLexiconWriter.PublicationResult publication =
                ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentLocalLexicon.ReadResult read =
                ResidentPersistentLocalLexicon.readIfPresent(
                        this.tempDir,
                        owner.fileReference(),
                        ResidentPersistentResourceBounds.defaults());

        assertTrue(publication.published());
        assertTrue(publication.available());
        assertTrue(read.available());
        assertEquals(2, read.descriptor().termCount());
        assertCursorTerm(read.descriptor(), "alpha", 10L, 10L, 1);
        assertCursorTerm(read.descriptor(), "beta", 10L, 20L, 1);
    }

    @Test
    void cachedLazyLocalLexiconSourceRejectsSameLengthChecksumCorruption() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final ResidentPersistentLocalLexiconWriter.PublicationResult publication =
                ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentLocalLexicon.ReadResult read =
                ResidentPersistentLocalLexicon.readIfPresent(
                        this.tempDir,
                        owner.fileReference(),
                        ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentLocalLexiconSource source =
                ResidentPersistentLocalLexiconSource.lazy(read.descriptor());
        final byte[] corrupt = Files.readAllBytes(publication.path());
        corrupt[arenaOffset(corrupt)] ^= 0x01;
        Files.write(publication.path(), corrupt);

        assertThrows(CorruptBarrelException.class, source::openCursor);
    }

    @Test
    void cachedLazyLocalLexiconSourceRejectsSameLengthFooterCorruption() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final ResidentPersistentLocalLexiconWriter.PublicationResult publication =
                ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentLocalLexicon.ReadResult read =
                ResidentPersistentLocalLexicon.readIfPresent(
                        this.tempDir,
                        owner.fileReference(),
                        ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentLocalLexiconSource source =
                ResidentPersistentLocalLexiconSource.lazy(read.descriptor());
        final byte[] corrupt = Files.readAllBytes(publication.path());
        putInt(corrupt, corrupt.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES, 0x1234_5678);
        Files.write(publication.path(), corrupt);

        assertThrows(CorruptBarrelException.class, source::openCursor);
    }

    @Test
    void rejectsPhysicalFieldTermKeyCollisionAcrossAnalyzerIds() throws IOException {
        final Path arena = this.tempDir.resolve("collision-arena.bin");
        Files.write(arena, "alphabeta".getBytes(StandardCharsets.UTF_8));
        final AnalyzerId otherAnalyzer = new AnalyzerId(0L, 0L, 0L, 4L);

        try (FileChannel channel = FileChannel.open(arena, StandardOpenOption.READ)) {
            assertThrows(CorruptBarrelException.class,
                    () -> ResidentPersistentTermHashCollisionValidator.rejectSameScopeHashWithDifferentBytes(
                            channel,
                            0L,
                            new int[] { BODY_FIELD_ID, BODY_FIELD_ID },
                            new AnalyzerId[] { ANALYZER_ID, otherAnalyzer },
                            new long[] { 10L, 10L },
                            new long[] { 20L, 20L },
                            new int[] { 0, 5 },
                            new int[] { 5, 4 },
                            "collision"));
        }
    }

    @Test
    void missingLazyLocalLexiconIsUnavailableWithoutFailingOwnerReopen() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");

        final ResidentPersistentLocalLexicon.ReadResult read =
                ResidentPersistentLocalLexicon.readIfPresent(
                        this.tempDir,
                        owner.fileReference(),
                        ResidentPersistentResourceBounds.defaults());

        assertFalse(read.present());
        assertFalse(read.available());
        assertEquals("missing", read.reason());
        assertEquals(2, owner.canonicalTermEvidence().entryCount());
    }

    @Test
    void rejectsMalformedLazyLocalLexiconHeaderFooterAndOwnerBinding() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final byte[] valid = writeAndReadBytes(owner);

        assertUnavailable(owner, mutated(valid, 0, 0x1234_5678, false));
        assertUnavailable(owner, mutated(valid, 4, ResidentPersistentLocalLexicon.VERSION + 1, false));
        assertUnavailable(owner, mutated(valid, 8, 0x4245_3030, false));
        assertUnavailable(owner, Arrays.copyOf(valid, valid.length - 1));

        final byte[] badChecksum = Arrays.copyOf(valid, valid.length);
        badChecksum[ResidentPersistentLocalLexicon.HEADER_BYTES + 1] ^= 0x01;
        assertUnavailable(owner, badChecksum);

        assertUnavailable(owner, mutatedLong(valid, 24, BARREL_ID + 1L, true));
        final long staleFileLength = owner.fileReference().fileLength() + 1L;
        final ResidentPersistentBarrelFileReference staleOwner = new ResidentPersistentBarrelFileReference(
                owner.fileReference().fileName(),
                owner.fileReference().barrelId(),
                owner.fileReference().barrelGeneration(),
                owner.fileReference().maxDoc(),
                staleFileLength,
                owner.fileReference().checksumCrc32c(),
                ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID,
                ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
        assertThrows(CorruptBarrelException.class, () -> ResidentPersistentLocalLexicon.read(
                writeBytes(valid, owner),
                staleOwner,
                ResidentPersistentResourceBounds.defaults()));
    }

    @Test
    void rejectsLazyLocalLexiconBoundsOrderingAndReservedFailures() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final byte[] valid = writeAndReadBytes(owner);

        assertUnavailable(owner, mutated(valid, localLexiconEntryOffset(valid, 0) + 24L, 1, true));
        assertUnavailable(owner, mutated(valid, localLexiconEntryOffset(valid, 0) + 28L, 4096, true));
        assertUnavailable(owner, mutated(valid, 72, 4096, true));
        assertUnavailable(owner, mutated(valid, 120, 0, true));
        assertUnavailable(owner, mutated(valid, localLexiconEntryOffset(valid, 0) + 4L, 1, true));

        final byte[] unsorted = Arrays.copyOf(valid, valid.length);
        unsorted[arenaOffset(valid)] = (byte) 'z';
        refreshLocalLexiconChecksum(unsorted);
        assertUnavailable(owner, unsorted);

        final ResidentPersistentEncodedBarrel duplicateOwner = persistentEvidenceBarrel("alpha gamma");
        final byte[] duplicate = writeAndReadBytes(duplicateOwner);
        final int duplicateArena = arenaOffset(duplicate);
        final byte[] alpha = "alpha".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(alpha, 0, duplicate, duplicateArena + alpha.length, alpha.length);
        putLong(duplicate, localLexiconEntryOffset(duplicate, 1) + 8L, 10L);
        putLong(duplicate, localLexiconEntryOffset(duplicate, 1) + 16L, 10L);
        refreshLocalLexiconChecksum(duplicate);
        assertUnavailable(duplicateOwner, duplicate);

        assertUnavailable(owner, mutated(valid, localLexiconEntryOffset(valid, 0) + 36L, 1, true));

        final ResidentPersistentResourceBounds tightBounds = new ResidentPersistentResourceBounds(
                1_000,
                1,
                1_000,
                1_000,
                1024L * 1024L,
                1024L * 1024L,
                1024L * 1024L,
                1024L,
                1024L * 1024L,
                1024L * 1024L,
                64);
        final Path file = writeBytes(valid, owner);
        assertThrows(CorruptBarrelException.class,
                () -> ResidentPersistentLocalLexicon.read(file, owner.fileReference(), tightBounds));
    }

    @Test
    void rejectsNonAdjacentLazyLocalLexiconTermsWithSameScopeAndHash() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha bravo gamma");
        final byte[] bytes = writeAndReadBytes(owner);
        copyLocalLexiconHash(bytes, 0, 2);
        refreshLocalLexiconChecksum(bytes);
        writeBytes(bytes, owner);

        final ResidentPersistentLocalLexicon.ReadResult result =
                ResidentPersistentLocalLexicon.readIfPresent(
                        this.tempDir,
                        owner.fileReference(),
                        ResidentPersistentResourceBounds.defaults());

        assertTrue(result.present());
        assertFalse(result.available());
        assertTrue(result.cause() instanceof CorruptBarrelException);
    }

    @Test
    void rejectsNonAdjacentMandatoryLocalLexiconTermsWithSameScopeAndHash() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha bravo gamma");
        final ResidentPersistentLocalLexiconFileReference reference =
                ResidentPersistentLocalLexiconWriter.writeMandatory(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final Path canonical = this.tempDir.resolve(reference.fileName());
        final byte[] bytes = Files.readAllBytes(canonical);
        copyLocalLexiconHash(bytes, 0, 2);
        refreshLocalLexiconChecksum(bytes);
        Files.write(canonical, bytes);

        assertThrows(
                CorruptBarrelException.class,
                () -> ResidentPersistentLocalLexicon.readMandatoryTemporary(
                        canonical,
                        owner.fileReference(),
                        ResidentPersistentResourceBounds.defaults()));
    }

    @Test
    void replaceFreePublicationDoesNotReplaceExistingValidCanonicalSidecar() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final ResidentPersistentLocalLexiconWriter.PublicationResult first =
                ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final byte[] firstBytes = Files.readAllBytes(first.path());

        final ResidentPersistentLocalLexiconWriter.PublicationResult second =
                ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertTrue(first.published());
        assertFalse(second.published());
        assertTrue(second.available());
        assertArrayEquals(firstBytes, Files.readAllBytes(first.path()));
    }

    @Test
    void replaceFreePublicationDoesNotReplaceExistingCorruptCanonicalSidecar() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final Path canonical = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(
                owner.barrelId(),
                owner.barrelGeneration()));
        final byte[] corrupt = "not-a-local-lexicon".getBytes(StandardCharsets.UTF_8);
        Files.write(canonical, corrupt);

        final ResidentPersistentLocalLexiconWriter.PublicationResult result =
                ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertFalse(result.published());
        assertFalse(result.available());
        assertArrayEquals(corrupt, Files.readAllBytes(canonical));
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void concurrentBuildersPublishOnlyOneCanonicalLazyLocalLexicon() throws Exception {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final CountDownLatch start = new CountDownLatch(1);
        final Callable<ResidentPersistentLocalLexiconWriter.PublicationResult> task = () -> {
            start.await();
            return ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                    this.tempDir,
                    owner,
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                    ResidentPersistentResourceBounds.defaults());
        };
        final ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            final Future<ResidentPersistentLocalLexiconWriter.PublicationResult> first = executor.submit(task);
            final Future<ResidentPersistentLocalLexiconWriter.PublicationResult> second = executor.submit(task);
            start.countDown();

            final ResidentPersistentLocalLexiconWriter.PublicationResult firstResult = first.get();
            final ResidentPersistentLocalLexiconWriter.PublicationResult secondResult = second.get();
            final int publishedCount = (firstResult.published() ? 1 : 0) + (secondResult.published() ? 1 : 0);

            assertEquals(1, publishedCount);
            assertTrue(firstResult.available());
            assertTrue(secondResult.available());
            assertTrue(Files.exists(firstResult.path()));
            assertEquals(firstResult.path(), secondResult.path());
            assertFalse(Files.exists(firstResult.path().resolveSibling(firstResult.path().getFileName() + ".claim.tmp")));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void materializerBuildsMissingLazyLocalLexiconFromAuthoritativeEvidence() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");

        final ResidentPersistentLazyLocalLexiconResult result =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.BUILT_AND_PUBLISHED,
                result.status());
        assertTrue(result.available());
        assertCursorTerm(result.descriptor(), "alpha", 10L, 10L, 1);
        assertCursorTerm(result.descriptor(), "beta", 10L, 20L, 1);
    }

    @Test
    void materializerReusesValidLazyLocalLexiconWithoutRewritingIt() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final ResidentPersistentLazyLocalLexiconResult first =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final byte[] firstBytes = Files.readAllBytes(first.path());

        final ResidentPersistentLazyLocalLexiconResult second =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.EXISTING_REUSED,
                second.status());
        assertArrayEquals(firstBytes, Files.readAllBytes(first.path()));
    }

    @Test
    void materializerDoesNotChangeExactLookupBeforeOrAfterLazyBuild() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final FieldTermKey alpha = key("alpha");
        final int before = decodeFirstLocalDocId(owner, alpha);

        final ResidentPersistentLazyLocalLexiconResult result =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final int after = decodeFirstLocalDocId(owner, alpha);

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.BUILT_AND_PUBLISHED,
                result.status());
        assertEquals(0, before);
        assertEquals(before, after);
    }

    @Test
    void materializerDoesNotPublishManifestGeneration() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrelAtRoot("alpha beta");
        ResidentPersistentManifestPublication.publish(
                this.tempDir,
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                BARREL_ID + 1L,
                List.of(new ResidentPersistentPublicationEntry(
                        owner.barrelId(),
                        owner.barrelGeneration(),
                        this.tempDir.resolve(owner.fileReference().fileName()),
                        ResidentPersistentLiveDocs.allLive(owner.postingIndex().maxDoc()),
                        false)),
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                ResidentPersistentResourceBounds.defaults());
        final long before = ResidentPersistentCurrentPointerReader.read(this.tempDir).manifestGeneration();

        final ResidentPersistentLazyLocalLexiconResult result =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final long after = ResidentPersistentCurrentPointerReader.read(this.tempDir).manifestGeneration();

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.BUILT_AND_PUBLISHED,
                result.status());
        assertEquals(before, after);
    }

    @Test
    void materializerRebuildsWrongOwnerStaleAndCorruptLazyLocalLexicons() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final byte[] valid = writeAndReadBytes(owner);
        final Path canonical = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(
                owner.barrelId(),
                owner.barrelGeneration()));

        Files.write(canonical, mutatedLong(valid, 24, owner.barrelId() + 1L, true));
        assertRebuiltAfterDiscard(owner, canonical);

        final byte[] rebuilt = Files.readAllBytes(canonical);
        Files.write(canonical, mutatedLong(rebuilt, 40, owner.fileReference().fileLength() + 1L, true));
        assertRebuiltAfterDiscard(owner, canonical);

        final byte[] corrupt = Files.readAllBytes(canonical);
        corrupt[ResidentPersistentLocalLexicon.HEADER_BYTES] ^= 0x01;
        Files.write(canonical, corrupt);
        assertRebuiltAfterDiscard(owner, canonical);
    }

    @Test
    void materializerRejectsSemanticallyIncompleteLazyLocalLexiconAndRebuilds() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final byte[] valid = writeAndReadBytes(owner);
        final Path canonical = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(
                owner.barrelId(),
                owner.barrelGeneration()));
        final long postingCountOffset = localLexiconEntryOffset(valid, 0) + 32L;
        putInt(valid, postingCountOffset, 2);
        refreshLocalLexiconChecksum(valid);
        Files.write(canonical, valid);

        final ResidentPersistentLazyLocalLexiconResult result =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.BUILT_AND_PUBLISHED,
                result.status());
        assertTrue(Files.exists(result.discardedPath()));
        assertEquals(2, result.descriptor().termCount());
    }

    @Test
    void materializerDoesNotCreateFakeLexiconWithoutAuthoritativeEvidence() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentNoEvidenceBarrel("alpha beta");
        final Path canonical = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(
                owner.barrelId(),
                owner.barrelGeneration()));

        final ResidentPersistentLazyLocalLexiconResult missing =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE,
                missing.status());
        assertFalse(Files.exists(canonical));

        Files.write(canonical, "not-a-local-lexicon".getBytes(StandardCharsets.UTF_8));
        final ResidentPersistentLazyLocalLexiconResult corrupt =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE,
                corrupt.status());
        assertArrayEquals("not-a-local-lexicon".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(canonical));
    }

    @Test
    void materializerDoesNotModifyManifestReferencedMandatoryLocalLexicon() throws IOException {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final ResidentPersistentLocalLexiconFileReference reference =
                ResidentPersistentLocalLexiconWriter.writeMandatory(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final Path canonical = this.tempDir.resolve(reference.fileName());
        final byte[] before = Files.readAllBytes(canonical);

        final ResidentPersistentLazyLocalLexiconResult detected =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        final ResidentPersistentLazyLocalLexiconResult result =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        true,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED,
                detected.status());
        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED,
                result.status());
        assertArrayEquals(before, Files.readAllBytes(canonical));
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void materializerConcurrentBuildersPublishOneCanonicalLocalLexicon() throws Exception {
        final ResidentPersistentEncodedBarrel owner = persistentEvidenceBarrel("alpha beta");
        final CountDownLatch start = new CountDownLatch(1);
        final Callable<ResidentPersistentLazyLocalLexiconResult> task = () -> {
            start.await();
            return ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                    this.tempDir,
                    owner,
                    false,
                    ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                    ResidentPersistentResourceBounds.defaults());
        };
        final ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            final Future<ResidentPersistentLazyLocalLexiconResult> first = executor.submit(task);
            final Future<ResidentPersistentLazyLocalLexiconResult> second = executor.submit(task);
            start.countDown();

            final ResidentPersistentLazyLocalLexiconResult firstResult = first.get();
            final ResidentPersistentLazyLocalLexiconResult secondResult = second.get();
            final int builtCount = (firstResult.status()
                    == ResidentPersistentLazyLocalLexiconResult.Status.BUILT_AND_PUBLISHED ? 1 : 0)
                    + (secondResult.status()
                    == ResidentPersistentLazyLocalLexiconResult.Status.BUILT_AND_PUBLISHED ? 1 : 0);

            assertEquals(1, builtCount);
            assertTrue(firstResult.available());
            assertTrue(secondResult.available());
            final boolean reusedConcurrentWinner =
                    firstResult.status() == ResidentPersistentLazyLocalLexiconResult.Status.CONCURRENT_WINNER_REUSED
                            || secondResult.status()
                            == ResidentPersistentLazyLocalLexiconResult.Status.CONCURRENT_WINNER_REUSED;
            final boolean reusedExisting =
                    firstResult.status() == ResidentPersistentLazyLocalLexiconResult.Status.EXISTING_REUSED
                            || secondResult.status() == ResidentPersistentLazyLocalLexiconResult.Status.EXISTING_REUSED;
            assertTrue(reusedConcurrentWinner || reusedExisting);
            if (reusedConcurrentWinner) {
                assertTrue(localLexiconTemporaryFileCount() >= 1);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private void assertCursorTerm(
            final ResidentPersistentLocalLexicon.Descriptor descriptor,
            final String term,
            final long expectedHigh,
            final long expectedLow,
            final int expectedPostingCount) throws IOException {
        final byte[] bytes = term.getBytes(StandardCharsets.UTF_8);
        try (ResidentLocalLexiconCursor cursor = ResidentPersistentLocalLexiconCursor.open(descriptor)) {
            assertTrue(cursor.seekCeiling(BODY_FIELD_ID, ANALYZER_ID, bytes, 0, bytes.length));
            assertEquals(BODY_FIELD_ID, cursor.currentFieldId());
            assertEquals(ANALYZER_ID, cursor.currentAnalyzerId());
            assertEquals(expectedHigh, cursor.currentTermHashHigh());
            assertEquals(expectedLow, cursor.currentTermHashLow());
            assertEquals(expectedPostingCount, cursor.currentPostingCount());
            final byte[] actual = new byte[cursor.currentTermByteLength()];
            assertEquals(actual.length, cursor.copyCurrentTermBytes(actual, 0));
            assertArrayEquals(bytes, actual);
        }
    }

    private void assertUnavailable(final ResidentPersistentEncodedBarrel owner, final byte[] bytes) throws IOException {
        writeBytes(bytes, owner);
        final ResidentPersistentLocalLexicon.ReadResult result = ResidentPersistentLocalLexicon.readIfPresent(
                this.tempDir,
                owner.fileReference(),
                ResidentPersistentResourceBounds.defaults());
        assertTrue(result.present());
        assertFalse(result.available());
    }

    private void assertRebuiltAfterDiscard(
            final ResidentPersistentEncodedBarrel owner,
            final Path canonical) throws IOException {
        final ResidentPersistentLazyLocalLexiconResult result =
                ResidentPersistentLazyLocalLexiconMaterializer.ensure(
                        this.tempDir,
                        owner,
                        false,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());

        assertEquals(
                ResidentPersistentLazyLocalLexiconResult.Status.BUILT_AND_PUBLISHED,
                result.status());
        assertTrue(Files.exists(canonical));
        assertTrue(Files.exists(result.discardedPath()));
        assertCursorTerm(result.descriptor(), "alpha", 10L, 10L, 1);
        assertCursorTerm(result.descriptor(), "beta", 10L, 20L, 1);
    }

    private byte[] writeAndReadBytes(final ResidentPersistentEncodedBarrel owner) throws IOException {
        final ResidentPersistentLocalLexiconWriter.PublicationResult result =
                ResidentPersistentLocalLexiconWriter.writeIfAbsent(
                        this.tempDir,
                        owner,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                        ResidentPersistentResourceBounds.defaults());
        return Files.readAllBytes(result.path());
    }

    private Path writeBytes(final byte[] bytes, final ResidentPersistentEncodedBarrel owner) throws IOException {
        final Path file = this.tempDir.resolve(ResidentPersistentFormat.localLexiconFileName(
                owner.barrelId(),
                owner.barrelGeneration()));
        Files.write(file, bytes);
        return file;
    }

    private ResidentPersistentEncodedBarrel persistentEvidenceBarrel(final String body) throws IOException {
        return persistentEvidenceBarrelInDirectory(this.tempDir.resolve("barrel-write-" + this.writeSequence), body);
    }

    private ResidentPersistentEncodedBarrel persistentEvidenceBarrelAtRoot(final String body) throws IOException {
        return persistentEvidenceBarrelInDirectory(this.tempDir, body);
    }

    private ResidentPersistentEncodedBarrel persistentEvidenceBarrelInDirectory(
            final Path directory,
            final String body) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                evidenceBarrel(new FixedTermHashFunction(), document("doc-0", "", body)),
                256);
        this.writeSequence++;
        final Path file = ResidentPersistentBarrelWriter.write(directory, BARREL_ID, BARREL_GENERATION, index);
        return ResidentPersistentBarrelReader.read(file);
    }

    private ResidentPersistentEncodedBarrel persistentNoEvidenceBarrel(final String body) throws IOException {
        final ResidentEncodedPostingIndex index = ResidentEncodedPostingIndex.build(
                noEvidenceBarrel(new FixedTermHashFunction(), document("doc-0", "", body)),
                256);
        final Path directory = this.tempDir.resolve("barrel-write-" + this.writeSequence);
        this.writeSequence++;
        final Path file = ResidentPersistentBarrelWriter.write(directory, BARREL_ID, BARREL_GENERATION, index);
        return ResidentPersistentBarrelReader.read(file);
    }

    private int localLexiconTemporaryFileCount() throws IOException {
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path path : stream) {
                final String fileName = path.getFileName().toString();
                if (fileName.startsWith(ResidentPersistentFormat.localLexiconFileName(BARREL_ID, BARREL_GENERATION))
                        && fileName.endsWith(".tmp")) {
                    count++;
                }
            }
        }
        return count;
    }

    private static FieldTermKey key(final String term) {
        final TermHash hash = new FixedTermHashFunction().hash(
                ANALYZER_ID,
                term.getBytes(StandardCharsets.UTF_8),
                0,
                term.length());
        return FieldTermKey.of(BODY_FIELD_ID, hash);
    }

    private static int decodeFirstLocalDocId(
            final ResidentPersistentEncodedBarrel owner,
            final FieldTermKey key) {
        final int[] localDocIds = new int[1];
        final int[] frequencies = new int[1];
        final PostingCursor cursor = owner.postingIndex().cursor(key);
        assertEquals(1, cursor.decodeNext(localDocIds, frequencies));
        return localDocIds[0];
    }

    private static byte[] mutated(
            final byte[] original,
            final long offset,
            final int value,
            final boolean refreshChecksum) {
        final byte[] copy = Arrays.copyOf(original, original.length);
        putInt(copy, offset, value);
        if (refreshChecksum) {
            refreshLocalLexiconChecksum(copy);
        }
        return copy;
    }

    private static byte[] mutatedLong(
            final byte[] original,
            final long offset,
            final long value,
            final boolean refreshChecksum) {
        final byte[] copy = Arrays.copyOf(original, original.length);
        putLong(copy, offset, value);
        if (refreshChecksum) {
            refreshLocalLexiconChecksum(copy);
        }
        return copy;
    }

    private static int arenaOffset(final byte[] bytes) {
        return Math.toIntExact(getLong(bytes, 88));
    }

    private static long localLexiconEntryOffset(final byte[] bytes, final int entryIndex) {
        return getLong(bytes, 80)
                + (long) entryIndex * ResidentPersistentLocalLexicon.ENTRY_BYTES;
    }

    private static void copyLocalLexiconHash(
            final byte[] bytes,
            final int sourceEntryIndex,
            final int targetEntryIndex) {
        final long sourceEntry = localLexiconEntryOffset(bytes, sourceEntryIndex);
        final long targetEntry = localLexiconEntryOffset(bytes, targetEntryIndex);
        putLong(bytes, targetEntry + 8L, getLong(bytes, sourceEntry + 8L));
        putLong(bytes, targetEntry + 16L, getLong(bytes, sourceEntry + 16L));
    }

    private static void refreshLocalLexiconChecksum(final byte[] bytes) {
        final int footerOffset = bytes.length - ResidentPersistentFormat.FOOTER_LENGTH_BYTES;
        final CRC32C checksum = new CRC32C();
        checksum.update(bytes, 0, footerOffset);
        putLong(bytes, footerOffset + 24L, checksum.getValue());
    }

    private static long getLong(final byte[] bytes, final long offset) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong((int) offset);
    }

    private static void putInt(final byte[] bytes, final long offset, final int value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt((int) offset, value);
    }

    private static void putLong(final byte[] bytes, final long offset, final long value) {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong((int) offset, value);
    }

    private static ResidentBarrel evidenceBarrel(final TermHashFunction hash, final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new EvidenceProjectionPlan(),
                hash,
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static ResidentBarrel noEvidenceBarrel(final TermHashFunction hash, final DocumentInput... documents) {
        final ResidentBarrelAssembler assembler = new ResidentBarrelAssembler(new ResidentBarrelConfig(64, 512, 128));
        final DocumentIngestCompiler compiler = DocumentIngestCompiler.create(
                new StaticFieldProjectionPlan(List.of(
                        new FieldProjection(
                                TITLE_FIELD,
                                TITLE_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE),
                        new FieldProjection(
                                BODY_FIELD,
                                BODY_FIELD_ID,
                                ANALYZER_ID,
                                0,
                                AcceptAllTokenAdmissionPolicy.INSTANCE,
                                IdentityVariantProducer.INSTANCE))),
                hash,
                IngestProfile.defaultProfile());
        for (final DocumentInput document : documents) {
            assertEquals(BarrelAddStatus.ADDED, assembler.tryAdd(compiler.compile(document)).status());
        }
        return assembler.seal();
    }

    private static DocumentInput document(final String id, final String title, final String body) {
        return DocumentInput.withDocumentMetadata(id, List.of(
                new DocumentField(TITLE_FIELD, title.getBytes(StandardCharsets.UTF_8)),
                new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static final class EvidenceProjectionPlan implements FieldProjectionPlan {

        private final StaticFieldProjectionPlan delegate = new StaticFieldProjectionPlan(List.of(
                new FieldProjection(
                        TITLE_FIELD,
                        TITLE_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection(
                        BODY_FIELD,
                        BODY_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));

        @Override
        public int routeCount(final String sourceFieldName) {
            return this.delegate.routeCount(sourceFieldName);
        }

        @Override
        public FieldProjection route(final String sourceFieldName, final int routeOrdinal) {
            return this.delegate.route(sourceFieldName, routeOrdinal);
        }

        @Override
        public CanonicalTermEvidenceMode canonicalTermEvidenceMode(final int targetFieldId, final AnalyzerId analyzerId) {
            return CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE;
        }
    }

    private static final class FixedTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            if (!analyzerId.equals(ANALYZER_ID)) {
                throw new IllegalArgumentException("Unexpected analyzer id: " + analyzerId);
            }
            final String term = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            return new TermHash(high(term), low(term));
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            final TermHash hash = hash(analyzerId, normalizedTermBytes, offset, length);
            destination[0] = hash.high();
            destination[1] = hash.low();
        }

        private static long high(final String term) {
            return switch (term) {
                case "alpha", "beta" -> 10L;
                case "bravo" -> 12L;
                case "gamma" -> 11L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }

        private static long low(final String term) {
            return switch (term) {
                case "alpha" -> 10L;
                case "beta" -> 20L;
                case "gamma" -> 30L;
                case "bravo" -> 40L;
                default -> throw new IllegalArgumentException("Unexpected test term.");
            };
        }
    }
}
