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

import java.util.List;
import org.egothor.kernel.api.diagnostics.DiagnosticMessage;
import org.egothor.kernel.api.identity.DocumentKeyCollisionPolicy;
import org.egothor.kernel.api.identity.DocumentKeyUniquenessPolicy;
import org.egothor.kernel.api.identity.DocumentMutationFallbackReason;
import org.egothor.kernel.api.identity.DocumentMutationResolverDiagnostics;
import org.egothor.kernel.api.identity.DocumentMutationResolverStrategy;
import org.junit.jupiter.api.Test;

final class ResidentDiagnosticsSnapshotTest {

    @Test
    void diagnosticsSnapshotDefensivelyCopiesListComponents() {
        final ResidentDiagnosticsSnapshot.BarrelDiagnostics barrel = barrel();
        final DiagnosticMessage message = new DiagnosticMessage("resident.test", "Resident test diagnostics.");
        final ResidentDiagnosticsSnapshot snapshot = new ResidentDiagnosticsSnapshot(
                manifest(),
                List.of(barrel),
                query(),
                storage(),
                dynamization(),
                resolver(),
                List.of(message));

        assertThrows(UnsupportedOperationException.class, () -> snapshot.barrels().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.query().unsupportedQueryRoots().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.messages().clear());
        assertEquals(barrel, snapshot.barrels().getFirst());
        assertEquals(message, snapshot.messages().getFirst());
    }

    @Test
    void diagnosticsSnapshotRejectsInvalidManifestAndBarrelCounts() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.ManifestDiagnostics(
                1L,
                2L,
                1,
                3,
                1,
                1,
                0,
                false,
                "volatile"));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.BarrelDiagnostics(
                0L,
                1L,
                2,
                1,
                1,
                1,
                1,
                1,
                64,
                12,
                12,
                52,
                0,
                1.5D));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.BarrelDiagnostics(
                0L,
                1L,
                3,
                1,
                1,
                1,
                1,
                1,
                64,
                12,
                12,
                52,
                0,
                0.25D));
    }

    @Test
    void diagnosticsSnapshotRejectsInvalidQueryAndStoragePolicies() {
        final String topKOrdering = "barrelId/localDocId";
        final String storageNote = "unsupported/deferred for alpha";
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.QueryDiagnostics(
                "ExactTermQuery",
                List.of(" "),
                true,
                true,
                false,
                true,
                32,
                topKOrdering));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.QueryDiagnostics(
                "ExactTermQuery",
                List.of("PrefixQuery"),
                true,
                true,
                false,
                true,
                0,
                topKOrdering));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.StorageDiagnostics(
                "compact-resident-logical-page",
                "compact",
                true,
                storageNote,
                false,
                "CRC32C",
                "Pack7 boundaries",
                -1,
                1,
                1,
                1,
                1,
                0));
    }

    @Test
    void positionalEvidenceDiagnosticsValidateDurableLossyState() {
        final ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics none =
                ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics.none();

        assertFalse(none.hasLossyPositionEvidence());
        assertEquals(ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic.NONE, none.overflowDiagnostic());
        assertEquals(0L, none.truncatedPostingCount());
        assertEquals(0L, none.truncatedPositionCount());
        assertEquals(
                ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.NONE,
                none.mixedPositionStorageMode());

        final ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics lossy =
                new ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics(
                        true,
                        ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic.TRUNCATE_WITH_DIAGNOSTIC,
                        2L,
                        7L,
                        ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.POSITION_MIXED_OPTIMIZED);

        assertTrue(lossy.hasLossyPositionEvidence());
        assertEquals(2L, lossy.truncatedPostingCount());
        assertEquals(7L, lossy.truncatedPositionCount());
        assertEquals(
                ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.POSITION_MIXED_OPTIMIZED,
                lossy.mixedPositionStorageMode());
    }

    @Test
    void positionalEvidenceDiagnosticsRejectInconsistentLossyState() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics(
                true,
                ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic.NONE,
                1L,
                1L,
                ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.NONE));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics(
                false,
                ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic.TRUNCATE_WITH_DIAGNOSTIC,
                0L,
                0L,
                ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.NONE));
        assertThrows(IllegalArgumentException.class, () -> new ResidentDiagnosticsSnapshot.PositionalEvidenceDiagnostics(
                false,
                ResidentDiagnosticsSnapshot.PositionOverflowDiagnostic.NONE,
                1L,
                0L,
                ResidentDiagnosticsSnapshot.MixedPositionStorageDiagnostic.NONE));
    }

    @Test
    void diagnosticsSnapshotRejectsNullListElements() {
        assertThrows(NullPointerException.class, () -> new ResidentDiagnosticsSnapshot(
                manifest(),
                listWithNullBarrel(),
                query(),
                storage(),
                dynamization(),
                resolver(),
                List.of(new DiagnosticMessage("resident.test", "Resident test diagnostics."))));
    }

    private static ResidentDiagnosticsSnapshot.ManifestDiagnostics manifest() {
        return new ResidentDiagnosticsSnapshot.ManifestDiagnostics(
                1L,
                2L,
                1,
                2,
                1,
                1,
                0,
                false,
                "volatile");
    }

    private static ResidentDiagnosticsSnapshot.BarrelDiagnostics barrel() {
        return new ResidentDiagnosticsSnapshot.BarrelDiagnostics(
                0L,
                1L,
                2,
                1,
                1,
                2,
                2,
                1,
                64,
                24,
                24,
                40,
                0,
                0.375D);
    }

    private static ResidentDiagnosticsSnapshot.QueryDiagnostics query() {
        return new ResidentDiagnosticsSnapshot.QueryDiagnostics(
                "ExactTermQuery",
                List.of("PrefixQuery", "WildcardQuery", "TermRangeQuery"),
                true,
                true,
                false,
                true,
                32,
                "barrelId/localDocId");
    }

    private static ResidentDiagnosticsSnapshot.StorageDiagnostics storage() {
        return new ResidentDiagnosticsSnapshot.StorageDiagnostics(
                "compact-resident-logical-page",
                "compact resident logical pages",
                true,
                "unsupported/deferred for alpha",
                false,
                "CRC32C",
                "Pack7 values and posting records have explicit boundaries",
                1,
                2,
                24,
                24,
                40,
                0);
    }

    private static ResidentDiagnosticsSnapshot.DynamizationDiagnostics dynamization() {
        return new ResidentDiagnosticsSnapshot.DynamizationDiagnostics(
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                false,
                "resident-internal minimal dynamization is available");
    }

    private static DocumentMutationResolverDiagnostics resolver() {
        return new DocumentMutationResolverDiagnostics(
                DocumentMutationResolverStrategy.NONE,
                List.of(),
                DocumentMutationResolverStrategy.NONE,
                0,
                0,
                0,
                0,
                0,
                DocumentKeyCollisionPolicy.FAST_HASH_ONLY,
                DocumentKeyUniquenessPolicy.ALLOW_DUPLICATES,
                DocumentMutationFallbackReason.NONE,
                "none");
    }

    private static List<ResidentDiagnosticsSnapshot.BarrelDiagnostics> listWithNullBarrel() {
        final java.util.ArrayList<ResidentDiagnosticsSnapshot.BarrelDiagnostics> barrels =
                new java.util.ArrayList<>();
        barrels.add(null);
        return barrels;
    }
}
