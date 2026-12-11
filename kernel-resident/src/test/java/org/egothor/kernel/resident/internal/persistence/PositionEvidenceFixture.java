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
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.function.BiConsumer;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionMode;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPositionOverflowPolicy;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentExecutionPositionAccess;

/** Exercises the same positional corpus in RAM and through both G5 readers. */
public final class PositionEvidenceFixture {
    private PositionEvidenceFixture() {
    }

    /** Supplies one scoped access at a time over adjacent alpha/beta postings in field one. */
    public static void visit(final Path directory, final int count,
            final BiConsumer<String, ResidentExecutionPositionAccess> consumer) throws IOException {
        final DocumentInput[] docs = new DocumentInput[count];
        Arrays.setAll(docs, i -> ResidentPersistentG5PrimaryPositionReferenceTest.document("doc-" + i,
                i % 2 == 0 ? "alpha beta" : "alpha alpha alpha beta"));
        final ResidentEncodedPostingIndex ram = ResidentPersistentG5PrimaryPositionReferenceTest.positionalIndex(docs);
        try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0, ram, null)) {
            consumer.accept("RAM", access);
        }
        final ResidentPersistentResourceBounds bounds = ResidentPersistentResourceBounds.defaults();
        final ResidentG5PositionProfile profile = ResidentG5PositionProfile.of(Set.of(ResidentG5PositionMode.POSITION_MIXED),
                10_000, 2, 64, 256, ResidentPositionOverflowPolicy.FAIL_ON_EXCESS_POSITIONS);
        final ResidentPersistentBarrelWriter.StagedPersistentEncodedBarrel staged =
                ResidentPersistentBarrelWriter.stageAndReadReference(directory, 7L, 3L, ram,
                        ResidentManifestPublicationPolicy.DEFAULT_ROBUST, bounds, ResidentG5DocIdCodecProfile.defaults(),
                        ResidentSkipDirectoryProfile.disabled(), profile, ResidentPersistentPublicationFaultHook.NO_OP);
        try {
            final ResidentPersistentPositionRecordReaderFactory factory = new ResidentPersistentPositionRecordReaderFactory(
                    ResidentPersistentPositionsArtifact.read(staged.stagedPositionsFile(), staged.fileReference(), bounds), bounds);
            for (final boolean compact : new boolean[] {false, true}) {
                final ResidentEncodedPostingIndex index = compact ? ResidentPersistentBarrelReader.readCompact(
                        staged.stagedFile(), staged.fileReference(), bounds).postingIndex()
                        : ResidentPersistentBarrelReader.read(staged.stagedFile(), bounds).postingIndex();
                if (!compact) {
                    final int[] markers = index.externalPositionRecordOffsetsCopy();
                    org.junit.jupiter.api.Assertions.assertTrue(Arrays.stream(markers).anyMatch(m -> m < -1));
                    org.junit.jupiter.api.Assertions.assertTrue(Arrays.stream(markers).anyMatch(m -> m >= 0));
                }
                try (ResidentExecutionPositionAccess access = new ResidentExecutionPositionAccess(0, index, factory)) {
                    consumer.accept(compact ? "compact" : "eager", access);
                }
            }
        } finally {
            staged.discard();
        }
    }
}
