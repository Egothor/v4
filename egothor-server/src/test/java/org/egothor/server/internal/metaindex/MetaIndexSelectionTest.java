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

package org.egothor.server.internal.metaindex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.egothor.server.internal.authorization.AcceptedAuthenticationPolicy;
import org.egothor.server.internal.authorization.AuthorizationLevelRecord;
import org.egothor.server.internal.authorization.AuthorizationLevelRegistry;
import org.egothor.server.internal.authorization.CompartmentRule;
import org.egothor.server.internal.authorization.ConfidentialityPolicy;
import org.egothor.server.internal.authorization.ConfidentialityReadRule;
import org.egothor.server.internal.authorization.ConfidentialityWriteRule;
import org.egothor.server.internal.authorization.ConflictPolicy;
import org.egothor.server.internal.authorization.ExistenceHidingMode;
import org.egothor.server.internal.authorization.IndexAuthorizationDescriptor;
import org.egothor.server.internal.authorization.IntegrityPolicy;
import org.egothor.server.internal.authorization.IntegrityReadRule;
import org.egothor.server.internal.authorization.IntegrityWriteRule;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.catalog.CatalogConfidentialityDescriptor;
import org.egothor.server.internal.catalog.CatalogConflictDescriptor;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.catalog.CatalogIntegrityDescriptor;
import org.egothor.server.internal.catalog.CatalogMetaIndexMember;
import org.egothor.server.internal.catalog.CatalogMetaIndexRecord;
import org.egothor.server.internal.catalog.CatalogSecurityDescriptor;
import org.egothor.server.internal.catalog.IndexCatalogRegistry;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MetaIndexSelectionTest {

    private static final String SUBJECT_ID = "sub-11111111-1111-1111-1111-111111111111";
    private static final String OTHER_ID = "sub-22222222-2222-2222-2222-222222222222";
    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");

    @TempDir
    private Path directory;

    @Test
    void selectsIntersectionOfGroupAndEffectiveSearchRights() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord a = registry.upsert(MetaIndexSelectionServiceTest.physical("idx-a", SUBJECT_ID));
        final CatalogIndexRecord b = registry.upsert(MetaIndexSelectionServiceTest.physical("idx-b", SUBJECT_ID));
        final CatalogIndexRecord c = registry.upsert(MetaIndexSelectionServiceTest.physical("idx-c", OTHER_ID));
        registry.createMetaIndex(group("meta-g", a, b, c));
        final MetaIndexSelectionService selection = MetaIndexSelectionServiceTest.service(registry);
        final MetaIndexSelectionService.Plan plan = selection.select(
                "meta-g", MetaIndexSelectionServiceTest.context(false));
        assertEquals(List.of("idx-a", "idx-b"), plan.members().stream()
                .map(member -> member.physical().indexId()).toList());
        assertEquals(1, selection.discover(MetaIndexSelectionServiceTest.context(false)).size());
        assertNull(selection.select("meta-unknown", MetaIndexSelectionServiceTest.context(false)));
    }

    @Test
    void appliesIndependentIndexRegistriesAndSessionCompartments() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord higher = registry.upsert(withConfidentiality(
                "idx-higher", 1, 2, List.of()));
        final CatalogIndexRecord lower = registry.upsert(withConfidentiality(
                "idx-lower", 2, 1, List.of()));
        final CatalogIndexRecord compartment = registry.upsert(withConfidentiality(
                "idx-fin", 2, 1, List.of("FIN")));
        registry.createMetaIndex(group("meta-levels", higher, lower, compartment));
        final MetaIndexSelectionService.Plan plan = MetaIndexSelectionServiceTest.service(registry).select(
                "meta-levels", MetaIndexSelectionServiceTest.context(false));
        assertEquals(List.of("idx-lower"), plan.members().stream()
                .map(member -> member.physical().indexId()).toList());
    }

    @Test
    void selectionAppliesSameLevelDisabledPoliciesAuthenticationAndMetadataIndependently() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord equal = registry.upsert(policyPhysical(
                "idx-equal", 1, ConfidentialityReadRule.SAME_LEVEL_READ, true,
                AcceptedAuthenticationPolicy.unrestricted(), IntegrityPolicy.disabled()));
        final CatalogIndexRecord higher = registry.upsert(policyPhysical(
                "idx-higher", 2, ConfidentialityReadRule.SAME_LEVEL_READ, true,
                AcceptedAuthenticationPolicy.unrestricted(), IntegrityPolicy.disabled()));
        final CatalogIndexRecord disabledBlp = registry.upsert(policyPhysical(
                "idx-blp-off", 2, ConfidentialityReadRule.READ_DISABLED, false,
                AcceptedAuthenticationPolicy.unrestricted(), IntegrityPolicy.disabled()));
        final AcceptedAuthenticationPolicy browserOnly = new AcceptedAuthenticationPolicy(
                List.of(), List.of(), List.of(AuthenticationMethod.LOCAL_PASSWORD_MFA), List.of(),
                0, false, false, false, false, false);
        final CatalogIndexRecord methodDenied = registry.upsert(policyPhysical(
                "idx-method", 1, ConfidentialityReadRule.SAME_LEVEL_READ, true,
                browserOnly, IntegrityPolicy.disabled()));
        final CatalogIndexRecord bibaDenied = registry.upsert(policyPhysical(
                "idx-biba", 1, ConfidentialityReadRule.SAME_LEVEL_READ, true,
                AcceptedAuthenticationPolicy.unrestricted(),
                new IntegrityPolicy(true, IntegrityReadRule.SAME_LEVEL_READ,
                        IntegrityWriteRule.NO_WRITE_UP, "HIGH", 2, false, List.of())));
        final CatalogIndexRecord bibaDisabled = registry.upsert(policyPhysical(
                "idx-biba-off", 1, ConfidentialityReadRule.SAME_LEVEL_READ, true,
                AcceptedAuthenticationPolicy.unrestricted(),
                new IntegrityPolicy(false, IntegrityReadRule.SAME_LEVEL_READ,
                        IntegrityWriteRule.NO_WRITE_UP, "HIGH", 2, false, List.of())));
        registry.createMetaIndex(group("meta-policy", equal, higher, disabledBlp,
                methodDenied, bibaDenied, bibaDisabled));
        final MetaIndexSelectionService selection = MetaIndexSelectionServiceTest.service(registry);
        final MetaIndexSelectionService.Context current = MetaIndexSelectionServiceTest.context(false);
        assertEquals(List.of("idx-biba-off", "idx-blp-off", "idx-equal"),
                selection.select("meta-policy", current).members().stream()
                        .map(member -> member.physical().indexId()).toList());
        assertEquals(List.of("meta-policy"), selection.discover(current).stream()
                .map(MetaIndexSelectionService.SearchTarget::id).toList());
        final MetaIndexSelectionService.Context revoked = new MetaIndexSelectionService.Context(
                current.session(), current.identitySnapshot(), current.authenticationContext(),
                null, NOW.plusSeconds(60));
        assertNull(selection.select("meta-policy", revoked));
        assertEquals(List.of(), selection.discover(revoked));
    }

    @Test
    void resolvesConflictsBeforeFanOut() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord a = registry.upsert(MetaIndexSelectionServiceTest.physical("idx-a", SUBJECT_ID));
        final CatalogIndexRecord x = registry.upsert(MetaIndexSelectionServiceTest.protectedPhysical(
                "idx-x", "alpha"));
        final CatalogIndexRecord y = registry.upsert(MetaIndexSelectionServiceTest.protectedPhysical(
                "idx-y", "beta"));
        registry.createMetaIndex(group("meta-wall", a, x, y));
        final SearchBrowserBinding browser = new SearchBrowserBinding(
                "browser-a", SUBJECT_ID, NOW.plusSeconds(60));
        final MetaIndexSelectionService.Context context = MetaIndexSelectionServiceTest.context(false, browser);
        final MetaIndexSelectionService selection = MetaIndexSelectionServiceTest.service(registry);
        assertEquals(List.of("idx-a"), selection.select("meta-wall", context).members().stream()
                .map(member -> member.physical().indexId()).toList());
        assertEquals(1, selection.discover(context).size());
    }

    @Test
    void hiddenAndNonmemberIndexesReceiveNoDataPlaneCalls() {
        final IndexCatalogRegistry registry = new IndexCatalogRegistry(directory);
        final CatalogIndexRecord a = registry.upsert(MetaIndexSelectionServiceTest.physical("idx-a", SUBJECT_ID));
        final CatalogIndexRecord hidden = registry.upsert(MetaIndexSelectionServiceTest.physical(
                "idx-hidden", OTHER_ID));
        registry.upsert(MetaIndexSelectionServiceTest.physical("idx-nonmember", SUBJECT_ID));
        registry.createMetaIndex(group("meta-g", a, hidden));
        final MetaIndexSelectionService.Plan plan = MetaIndexSelectionServiceTest.service(registry).select(
                "meta-g", MetaIndexSelectionServiceTest.context(false));
        assertEquals(List.of("idx-a"), plan.members().stream()
                .map(member -> member.physical().indexId()).toList());
        assertFalse(Files.exists(directory.resolve("indexes/idx-hidden")));
        assertFalse(Files.exists(directory.resolve("indexes/idx-nonmember")));
        assertFalse(Files.exists(directory.resolve("indexes/meta-g")));
    }

    private static CatalogMetaIndexRecord group(final String id, final CatalogIndexRecord... physical) {
        final ArrayList<CatalogMetaIndexMember> members = new ArrayList<>(physical.length);
        for (final CatalogIndexRecord index : physical) {
            members.add(new CatalogMetaIndexMember(index.indexId(), index.incarnationId(), BigDecimal.ONE));
        }
        return new CatalogMetaIndexRecord(id, "inc-proposed", SUBJECT_ID, "Group", "", 0L, 1, members);
    }

    private static CatalogIndexRecord withConfidentiality(
            final String id,
            final int publicRank,
            final int indexRank,
            final List<String> compartments) {
        final CatalogIndexRecord base = MetaIndexSelectionServiceTest.physical(id, SUBJECT_ID);
        final AuthorizationLevelRegistry levels = new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord("ANONYMOUS", 0, true),
                new AuthorizationLevelRecord("PUBLIC", publicRank, true),
                new AuthorizationLevelRecord("SECRET", indexRank, true)));
        final ConfidentialityPolicy policy = new ConfidentialityPolicy(
                true, ConfidentialityReadRule.NO_READ_UP, ConfidentialityWriteRule.NO_WRITE_DOWN,
                CompartmentRule.REQUIRE_ALL, "SECRET", indexRank, compartments);
        final IndexAuthorizationDescriptor authorization = new IndexAuthorizationDescriptor(
                List.of(), ExistenceHidingMode.REVEAL_DENIAL,
                AcceptedAuthenticationPolicy.unrestricted(), levels,
                AuthorizationLevelRegistry.defaultIntegrity(), policy,
                IntegrityPolicy.disabled(), ConflictPolicy.disabled());
        final CatalogSecurityDescriptor security = new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("SECRET", indexRank, compartments),
                new CatalogIntegrityDescriptor("ORDINARY", 0, false, List.of()),
                new CatalogConflictDescriptor("none", "none"), authorization);
        return new CatalogIndexRecord(base.indexId(), base.displayName(), base.relativeStoragePath(),
                base.ownerSubjectId(), base.state(), base.offlineReason(), base.configFingerprint(), security,
                base.termHashDerivation(), base.profileRefs(), base.pipelineRefs());
    }

    private static CatalogIndexRecord policyPhysical(
            final String id,
            final int classificationRank,
            final ConfidentialityReadRule readRule,
            final boolean blpEnabled,
            final AcceptedAuthenticationPolicy accepted,
            final IntegrityPolicy integrity) {
        final CatalogIndexRecord base = MetaIndexSelectionServiceTest.physical(id, SUBJECT_ID);
        final AuthorizationLevelRegistry confidentiality = new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord("ANONYMOUS", 0, true),
                new AuthorizationLevelRecord("PUBLIC", 1, true),
                new AuthorizationLevelRecord("SECRET", classificationRank, true)));
        final AuthorizationLevelRegistry integrityLevels = new AuthorizationLevelRegistry(List.of(
                new AuthorizationLevelRecord("ANONYMOUS", 0, true),
                new AuthorizationLevelRecord("ORDINARY", 1, true),
                new AuthorizationLevelRecord("HIGH", 2, true)));
        final ConfidentialityPolicy blp = new ConfidentialityPolicy(
                blpEnabled, readRule, ConfidentialityWriteRule.NO_WRITE_DOWN,
                CompartmentRule.REQUIRE_ALL, "SECRET", classificationRank, List.of());
        final IndexAuthorizationDescriptor authorization = new IndexAuthorizationDescriptor(
                List.of(), ExistenceHidingMode.REVEAL_DENIAL, accepted,
                confidentiality, integrityLevels, blp, integrity, ConflictPolicy.disabled());
        final CatalogSecurityDescriptor security = new CatalogSecurityDescriptor(
                new CatalogConfidentialityDescriptor("SECRET", classificationRank, List.of()),
                new CatalogIntegrityDescriptor(integrity.integrityLabel(), integrity.integrityRank(),
                        false, List.of()), new CatalogConflictDescriptor("none", "none"), authorization);
        return new CatalogIndexRecord(base.indexId(), base.displayName(), base.relativeStoragePath(),
                base.ownerSubjectId(), base.state(), base.offlineReason(), base.configFingerprint(), security,
                base.termHashDerivation(), base.profileRefs(), base.pipelineRefs());
    }
}
