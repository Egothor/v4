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

package org.egothor.server.internal.index;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IndexAuthorizationService;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineDescriptorFingerprint;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotOrigin;

/** Creates a closed physical index with a test-specific field schema before HTTP startup. */
public final class HiddenSchemaTestFixture {

    private HiddenSchemaTestFixture() {
    }

    /**
     * Creates an index whose sole searchable field is different in each differential fixture.
     *
     * @param root server root
     * @param session authorized index creator
     * @param clock deterministic clock
     * @param fieldName unique hidden text field name
     */
    public static void create(
            final Path root,
            final SubjectSession session,
            final Clock clock,
            final String fieldName) {
        final PipelineDescriptor pipeline = PipelineDescriptor.create(
                "Hidden plain text", "plain-text", List.of(), List.of("lowercase"), List.of(),
                "und", "LOWERCASE", "NONE", "", "", "", Map.of());
        final PipelineDescriptorFingerprint fingerprint = pipeline.fingerprint();
        final PipelineSnapshotDescriptor snapshot = new PipelineSnapshotDescriptor(
                pipeline, fingerprint,
                new PipelineSnapshotOrigin("plain-text-default", 1, fingerprint, fingerprint,
                        Instant.parse("2026-06-07T00:00:00Z"), false));
        final CatalogSecurityDescriptor security = new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("PUBLIC", 1, List.of()),
                new CatalogIntegrityDescriptor("REVIEWED", 1, false, List.of()),
                new CatalogConflictDescriptor("none", "none"),
                new IndexAuthorizationDescriptor(List.of(), ExistenceHidingMode.REVEAL_DENIAL,
                        AcceptedAuthenticationPolicy.unrestricted(), ConfidentialityPolicy.disabled(),
                        IntegrityPolicy.disabled(), ConflictPolicy.disabled()));
        final IndexCreateDescriptor descriptor = new IndexCreateDescriptor(
                "idx-secret", "Hidden physical", session.subjectId(), security,
                IndexProductProfile.STANDARD, IndexRetentionProfile.STANDARD,
                IndexDynamizationProfile.STANDARD,
                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH,
                        IndexCapability.DELETE_BY_KEY),
                List.of(snapshot),
                List.of(
                        new IndexFieldDescriptor("body", 0, IndexFieldType.TEXT,
                                true, false, false, false, "pipe-1",
                                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH)),
                        new IndexFieldDescriptor(fieldName, 1, IndexFieldType.TEXT,
                                true, false, false, false, "pipe-1",
                                EnumSet.of(IndexCapability.EXACT_SEARCH, IndexCapability.FULL_TEXT_SEARCH))),
                IndexAuditPolicy.lifecycleOnly(), false, true);
        try (IndexLifecycleService lifecycle = new IndexLifecycleService(
                root, new IndexAuthorizationService(), event -> { }, clock)) {
            lifecycle.createIndex(descriptor, session);
        }
    }
}
