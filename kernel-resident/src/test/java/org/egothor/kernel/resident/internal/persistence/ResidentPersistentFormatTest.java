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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

final class ResidentPersistentFormatTest {

    @Test
    void generatesCanonicalResidentFileNames() {
        assertEquals("barrel-7-3.gdbb", ResidentPersistentFormat.barrelFileName(7L, 3L));
        assertEquals("live-11-7.gdbld", ResidentPersistentFormat.liveDocsFileName(11L, 7L));
        assertEquals("manifest-11.gdbm", ResidentPersistentFormat.manifestFileName(11L));
        assertEquals("local-lexicon-7-3.gdblx", ResidentPersistentFormat.localLexiconFileName(7L, 3L));
        assertEquals("positions-7-3.gdbpos", ResidentPersistentFormat.positionsFileName(7L, 3L));

        final ResidentPersistentBarrelFileName barrelFileName =
                ResidentPersistentFormat.parseBarrelFileName("barrel-7-3.gdbb");
        final ResidentPersistentLiveDocsFileName liveDocsFileName =
                ResidentPersistentFormat.parseLiveDocsFileName("live-11-7.gdbld");
        final ResidentPersistentManifestFileName manifestFileName =
                ResidentPersistentFormat.parseManifestFileName("manifest-11.gdbm");
        final ResidentPersistentLocalLexiconFileName localLexiconFileName =
                ResidentPersistentFormat.parseLocalLexiconFileName("local-lexicon-7-3.gdblx");
        final ResidentPersistentPositionsFileName positionsFileName =
                ResidentPersistentFormat.parsePositionsFileName("positions-7-3.gdbpos");

        assertEquals(7L, barrelFileName.barrelId());
        assertEquals(3L, barrelFileName.barrelGeneration());
        assertEquals(11L, liveDocsFileName.manifestGeneration());
        assertEquals(7L, liveDocsFileName.barrelId());
        assertEquals(11L, manifestFileName.manifestGeneration());
        assertEquals(7L, localLexiconFileName.barrelId());
        assertEquals(3L, localLexiconFileName.barrelGeneration());
        assertEquals(7L, positionsFileName.barrelId());
        assertEquals(3L, positionsFileName.barrelGeneration());
    }

    @Test
    void rejectsInvalidIdsAndGenerations() {
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.barrelFileName(-1L, 0L));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.barrelFileName(0L, -1L));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.liveDocsFileName(-1L, 0L));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.manifestFileName(-1L));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.localLexiconFileName(-1L, 0L));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.positionsFileName(-1L, 0L));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parseBarrelFileName(
                "barrel-01-3.gdbb"));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parseLocalLexiconFileName(
                "local-lexicon-01-3.gdblx"));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parsePositionsFileName(
                "positions-01-3.gdbpos"));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parsePositionsFileName(
                "positions-1-3.gdbpos.tmp"));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parseManifestFileName(
                "manifest-9223372036854775808.gdbm"));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentBarrelFileName(
                1L,
                2L,
                "barrel-9-9.gdbb"));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentLiveDocsFileName(
                3L,
                1L,
                "live-9-1.gdbld"));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestFileName(
                3L,
                "manifest-9.gdbm"));
    }

    @Test
    void rejectsAbsoluteTraversalEmptyAndWrongExtensionManifestNames() {
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestRelativeFileName(
                Path.of("/tmp/barrel-1-0.gdbb"), ResidentPersistentFormat.BARREL_EXTENSION));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestRelativeFileName(
                Path.of("../barrel-1-0.gdbb"), ResidentPersistentFormat.BARREL_EXTENSION));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestRelativeFileName(
                Path.of("barrels/barrel-1-0.gdbb"), ResidentPersistentFormat.BARREL_EXTENSION));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parseBarrelFileName(""));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parseBarrelFileName(
                "barrel-1-0.txt"));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.parseManifestFileName(
                "manifest-1.gdbm.tmp"));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateCurrentManifestTarget(
                "barrels/manifest-1.gdbm"));
    }

    @Test
    void validatesVersionAndByteOrder() {
        ResidentPersistentFormat.validateVersion(ResidentPersistentFormat.MAJOR_VERSION, 0);
        ResidentPersistentFormat.validateVersion(ResidentPersistentFormat.MAJOR_VERSION,
                ResidentPersistentFormat.MINOR_VERSION);
        ResidentPersistentFormat.validateManifestVersion(
                ResidentPersistentFormat.MAJOR_VERSION,
                ResidentPersistentFormat.MANIFEST_MAX_MINOR_VERSION);

        assertEquals(ByteOrder.LITTLE_ENDIAN,
                ResidentPersistentFormat.validateByteOrderMarker(ResidentPersistentFormat.LITTLE_ENDIAN_MARKER));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateVersion(1, 0));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateVersion(0, -1));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateVersion(
                ResidentPersistentFormat.MAJOR_VERSION,
                ResidentPersistentFormat.MINOR_VERSION + 1));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestVersion(
                ResidentPersistentFormat.MAJOR_VERSION,
                ResidentPersistentFormat.MANIFEST_MAX_MINOR_VERSION + 1));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateByteOrderMarker(
                0x42453030));
    }

    @Test
    void validatesPersistentLayoutModesAndCrc32cChecksumOnly() {
        assertEquals(ResidentPersistentLayoutMode.COMPACT,
                ResidentPersistentFormat.validateLayoutMode(ResidentPersistentLayoutMode.COMPACT.code()));
        assertEquals(ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE,
                ResidentPersistentFormat.validateLayoutMode(ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE.code()));
        assertEquals(ResidentPersistentChecksumKind.CRC32C,
                ResidentPersistentFormat.validateChecksumKind(ResidentPersistentChecksumKind.CRC32C.code()));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateLayoutMode(3));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateChecksumKind(0));
    }

    @Test
    void rejectsOverlappingOverflowingOutOfRangeAndDuplicateRegions() {
        final List<ResidentPersistentRegion> regions = List.of(
                new ResidentPersistentRegion(ResidentPersistentRegionKind.HEADER, 0L, 32L),
                new ResidentPersistentRegion(ResidentPersistentRegionKind.REGION_TABLE, 32L, 16L),
                new ResidentPersistentRegion(ResidentPersistentRegionKind.FOOTER, 96L, 32L));

        final List<ResidentPersistentRegion> validated = ResidentPersistentFormat.validateRegionTable(128L, regions);

        assertEquals(3, validated.size());
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateRegionTable(128L, List.of(
                new ResidentPersistentRegion(ResidentPersistentRegionKind.HEADER, 0L, 64L),
                new ResidentPersistentRegion(ResidentPersistentRegionKind.REGION_TABLE, 63L, 16L))));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateRegionTable(128L, List.of(
                new ResidentPersistentRegion(ResidentPersistentRegionKind.HEADER, 0L, 64L),
                new ResidentPersistentRegion(ResidentPersistentRegionKind.FOOTER, 120L, 16L))));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateRegionTable(Long.MAX_VALUE,
                List.of(new ResidentPersistentRegion(ResidentPersistentRegionKind.HEADER, Long.MAX_VALUE, 1L))));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateRegionTable(128L, List.of(
                new ResidentPersistentRegion(ResidentPersistentRegionKind.HEADER, 0L, 8L),
                new ResidentPersistentRegion(ResidentPersistentRegionKind.HEADER, 8L, 8L))));
    }

    @Test
    void validatesManifestActiveBarrelEntrySortingAndIdentity() {
        final List<ResidentPersistentManifestEntry> entries = List.of(
                manifestEntry(1L, 0L, 3L),
                manifestEntry(3L, 0L, 3L),
                manifestEntry(5L, 1L, 3L));

        ResidentPersistentFormat.validateManifestEntries(3L, 6L, entries);

        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestEntries(3L, 6L,
                List.of(manifestEntry(2L, 0L, 3L), manifestEntry(2L, 1L, 3L))));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestEntries(3L, 6L,
                List.of(manifestEntry(4L, 0L, 3L), manifestEntry(2L, 0L, 3L))));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestEntries(3L, 5L,
                List.of(manifestEntry(5L, 0L, 3L))));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validateManifestEntries(2L, 6L,
                List.of(manifestEntry(1L, 0L, 3L))));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestEntry(
                1L,
                0L,
                10,
                5,
                4,
                "barrel-1-0.gdbb",
                "live-3-1.gdbld",
                128L,
                0L,
                64L,
                0L));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestEntry(
                1L,
                0L,
                10,
                10,
                0,
                "barrel-2-0.gdbb",
                "live-3-1.gdbld",
                128L,
                0L,
                64L,
                0L));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestEntry(
                1L,
                0L,
                10,
                10,
                0,
                "barrel-1-0.gdbb",
                "live-3-1.gdbld",
                128L,
                -1L,
                64L,
                0L));
        assertThrows(IllegalArgumentException.class, () -> new ResidentPersistentManifestEntry(
                1L,
                0L,
                10,
                10,
                0,
                "barrel-1-0.gdbb",
                "live-3-1.gdbld",
                128L,
                0L,
                64L,
                0x1_0000_0000L));
    }

    @Test
    void validatesPageTargetAgainstM3bMinimumRecordConstraint() {
        assertEquals(ResidentPersistentFormat.MINIMUM_PAGE_TARGET_BYTES,
                ResidentPersistentFormat.validatePageTargetBytes(ResidentPersistentFormat.MINIMUM_PAGE_TARGET_BYTES));
        assertEquals(4096, ResidentPersistentFormat.validatePageTargetBytes(4096));
        assertThrows(IllegalArgumentException.class, () -> ResidentPersistentFormat.validatePageTargetBytes(
                ResidentPersistentFormat.MINIMUM_PAGE_TARGET_BYTES - 1));
    }

    @Test
    void moduleInfoDoesNotExportInternalPersistence() throws IOException {
        final String moduleInfo = Files.readString(moduleInfoPath(), StandardCharsets.UTF_8);

        assertTrue(moduleInfo.contains("exports org.egothor.kernel.resident;"));
        assertFalse(moduleInfo.contains("exports org.egothor.kernel.resident.internal.persistence"));
    }

    @Test
    void exposesExpectedM4aFormatConstants() {
        assertEquals(".gdbb", ResidentPersistentFormat.BARREL_EXTENSION);
        assertEquals(".gdbld", ResidentPersistentFormat.LIVE_DOCS_EXTENSION);
        assertEquals(".gdbdk", ResidentPersistentFormat.DOCUMENT_KEY_INDEX_EXTENSION);
        assertEquals(".gdblx", ResidentPersistentFormat.LOCAL_LEXICON_EXTENSION);
        assertEquals(".gdbpos", ResidentPersistentFormat.POSITIONS_EXTENSION);
        assertEquals(".gdbm", ResidentPersistentFormat.MANIFEST_EXTENSION);
        assertEquals("CURRENT", ResidentPersistentFormat.CURRENT_FILE_NAME);
        assertEquals(0x47444242, ResidentPersistentFormat.BARREL_MAGIC);
        assertEquals(0x47444C44, ResidentPersistentFormat.LIVE_DOCS_MAGIC);
        assertEquals(0x47444D4D, ResidentPersistentFormat.MANIFEST_MAGIC);
        assertEquals(0x47444350, ResidentPersistentFormat.CURRENT_MAGIC);
        assertEquals(0x4744444B, ResidentPersistentFormat.DOCUMENT_KEY_INDEX_MAGIC);
        assertEquals(0x47444C58, ResidentPersistentFormat.LOCAL_LEXICON_MAGIC);
        assertEquals(0x47445053, ResidentPersistentFormat.POSITIONS_MAGIC);
        assertEquals(0, ResidentPersistentFormat.MAJOR_VERSION);
        assertEquals(5, ResidentPersistentFormat.MINOR_VERSION);
        assertEquals(4, ResidentPersistentFormat.G5_ADAPTIVE_DOC_ID_CODECS_MINOR_VERSION);
        assertEquals(5, ResidentPersistentFormat.G5_POSITION_MIXED_MINOR_VERSION);
        assertEquals(0x4C453030, ResidentPersistentFormat.LITTLE_ENDIAN_MARKER);
        assertEquals("fixed-width-primitive-metadata-v0", ResidentPersistentFormat.FIXED_WIDTH_METADATA_POLICY);
        assertEquals(1, ResidentPersistentFormat.PACK7_V0_CODEC_FORMAT_ID);
        assertEquals(1, ResidentPersistentFormat.COMPACT_LOGICAL_PAGE_LAYOUT_FORMAT_ID);
        assertEquals(2, ResidentPersistentFormat.G5_PRIMARY_PAGE_LANE_LAYOUT_FORMAT_ID);
        assertEquals(1, ResidentPersistentFormat.G5_DOCID_DELTA_PACK7_CODEC_ID);
        assertEquals(2, ResidentPersistentFormat.G5_DOCID_BITMAP_CODEC_ID);
        assertEquals(3, ResidentPersistentFormat.G5_DOCID_CONTIGUOUS_ALL_CODEC_ID);
        assertEquals(1, ResidentPersistentFormat.G5_OCCURRENCE_COUNT_PACK7_VALUE_CODEC_ID);
        assertEquals(0, ResidentPersistentFormat.G5_POSITION_NONE_MODE_ID);
        assertEquals(1, ResidentPersistentFormat.G5_POSITIONS_ARTIFACT_FORMAT_ID);
        assertEquals(1, ResidentPersistentFormat.G5_AUTHORITATIVE_POSITIONS_LAYOUT_ID);
        assertEquals(1, ResidentPersistentFormat.G5_POSITIONS_VERSION);
    }

    private static ResidentPersistentManifestEntry manifestEntry(
            final long barrelId,
            final long barrelGeneration,
            final long manifestGeneration) {
        return new ResidentPersistentManifestEntry(
                barrelId,
                barrelGeneration,
                10,
                9,
                1,
                ResidentPersistentFormat.barrelFileName(barrelId, barrelGeneration),
                ResidentPersistentFormat.liveDocsFileName(manifestGeneration, barrelId),
                128L,
                0L,
                64L,
                0L);
    }

    private static Path moduleInfoPath() {
        final Path projectRelativePath = Path.of("src/main/java/module-info.java");
        if (Files.exists(projectRelativePath)) {
            return projectRelativePath;
        }
        return Path.of("kernel-resident/src/main/java/module-info.java");
    }
}
