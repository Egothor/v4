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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentB9PersistentProfileFixtureTest {

    @TempDir
    private Path tempDir;

    @Test
    void mediumPersistentProfileMetadataDeclaresSelectedB9jShape() {
        final ResidentB9WorkloadProfiles.WorkloadProfile profile =
                ResidentB9WorkloadProfiles.profile(ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT);

        assertEquals(4096, profile.documentCount());
        assertEquals(32, profile.activeBarrelCountTarget());
        assertEquals(128, profile.docsPerBarrel());
        assertEquals(profile.documentCount(), profile.activeBarrelCountTarget() * profile.docsPerBarrel());
        assertTrue(profile.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.FIELD_TERM_LOOKUP));
        assertTrue(profile.storageArtifactFamilies()
                .contains(ResidentB9WorkloadProfiles.StorageArtifactFamily.SKIP_DIRECTORY));
    }

    @Test
    void mediumPersistentFixtureBuildsThirtyTwoReopenableBarrels() throws IOException {
        final ResidentB9WorkloadProfiles.ProfileId profileId = ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT;
        final ResidentB9WorkloadProfiles.WorkloadProfile profile = ResidentB9WorkloadProfiles.profile(profileId);

        ResidentB9PersistentProfileFixture.preparePersistentRoot(this.tempDir, profileId, 16);

        try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(
                this.tempDir,
                ResidentB9PersistentProfileFixture.options(profile, 16))) {
            ResidentB9PersistentProfileFixture.requireManifestShape(kernel.activeManifest(), profile);
            ResidentB9PersistentProfileFixture.requireSidecarShape(this.tempDir, kernel.activeManifest(), profile);
            final SearchRequest request = ResidentB9PersistentProfileFixture.exactCommonRequest(10);
            final SearchResult result = kernel.search(request);
            assertEquals(profile.documentCount(), result.totalHits());
            assertTrue(result.hits().size() <= 10);
        }
    }

    @Test
    void fixturePublicationRejectsNonEmptyRoot() throws IOException {
        Files.createFile(this.tempDir.resolve("scratch.tmp"));

        assertThrows(IllegalArgumentException.class, () -> ResidentB9PersistentProfileFixture.preparePersistentRoot(
                this.tempDir,
                ResidentB9WorkloadProfiles.ProfileId.MEDIUM_PERSISTENT,
                16));
    }
}
