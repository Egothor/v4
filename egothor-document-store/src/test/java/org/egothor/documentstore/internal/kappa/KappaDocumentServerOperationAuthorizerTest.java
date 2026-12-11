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

package org.egothor.documentstore.internal.kappa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.egothor.documentstore.security.BellLaPadulaPolicy;
import org.egothor.documentstore.security.BellLaPadulaReadRule;
import org.egothor.documentstore.security.BellLaPadulaWriteRule;
import org.egothor.documentstore.security.BibaPolicy;
import org.egothor.documentstore.security.BibaReadRule;
import org.egothor.documentstore.security.BibaWriteRule;
import org.egothor.documentstore.security.DocumentSecurityCompartmentRule;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the K11d document-server operation authorization foundation.
 */
final class KappaDocumentServerOperationAuthorizerTest {

    private static final DocumentStoreDomainId DOMAIN_ID = new DocumentStoreDomainId("kds-authz");
    private static final StoredItemId ITEM = new StoredItemId("itm-authz");
    private static final StoredItemVersionId VERSION = new StoredItemVersionId("ivn-authz-v1");
    private static final StoredFileEntryId FILE = new StoredFileEntryId("fle-authz");
    private static final StoredFileVersionId FILE_VERSION = new StoredFileVersionId("fvn-authz-v1");
    private static final StoredFileEntryId OTHER_FILE = new StoredFileEntryId("fle-authz-other");
    private static final StoredFileVersionId OTHER_FILE_VERSION = new StoredFileVersionId("fvn-authz-v2");

    @Test
    void readCurrentAllowsDominatingSubjectBeforeDisclosure() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 4, List.of("finance"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                false,
                false);

        assertAllowed(decision);
    }

    @Test
    void readCurrentDeniesNoReadUpClassificationMismatch() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 2, List.of("finance"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_READ_DENIED, decision);
    }

    @Test
    void readCurrentDeniesMissingRequiredCompartment() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 4, List.of("records"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_COMPARTMENT_DENIED, decision);
    }

    @Test
    void readHistoricalUsesHistoricalVersionAndFileLabels() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.READ_HISTORICAL,
                context(KappaDocumentPermission.DOCUMENT_READ_HISTORICAL, 3, List.of("finance"), 2),
                target(
                        labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.CONFIDENTIAL,
                                IntegrityLevel.STANDARD, List.of("finance")),
                        labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, ClassificationLevel.TOP_SECRET,
                                IntegrityLevel.STANDARD, List.of("finance")),
                        labelEntry(KappaStoredSecurityLabelScope.FILE_VERSION, ClassificationLevel.CONFIDENTIAL,
                                IntegrityLevel.STANDARD, List.of("finance"))),
                regulated(3, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_READ_DENIED, decision);
    }

    @Test
    void listVersionsDeniesBeforeVersionDisclosureWhenVersionLabelIsMissing() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.LIST_VERSIONS,
                context(KappaDocumentPermission.DOCUMENT_LIST_VERSIONS, 4, List.of("finance"), 2),
                KappaDocumentServerAuthorizationTarget.item(
                        labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.CONFIDENTIAL,
                                IntegrityLevel.STANDARD, List.of("finance"))),
                regulated(3, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.MISSING_STORED_LABEL, decision);
    }

    @Test
    void disclosureLikeOperationsUseReadSemantics() {
        final KappaDocumentServerOperationKind[] operations = {
                KappaDocumentServerOperationKind.READ_SAFE_METADATA,
                KappaDocumentServerOperationKind.READ_PROJECTION,
                KappaDocumentServerOperationKind.SNIPPET,
                KappaDocumentServerOperationKind.RESULT_MATERIALIZATION
        };

        for (final KappaDocumentServerOperationKind operation : operations) {
            final KappaDocumentServerAuthorizationDecision decision = authorize(
                    operation,
                    context(operation.requiredPermission(), 1, List.of("finance"), 2),
                    targetFor(operation, ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                    regulated(3, false, false),
                    false,
                    false);

            assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_READ_DENIED, decision);
        }
    }

    @Test
    void storeNewObjectAllowsWhenPermissionContextAndLabelsPass() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.STORE_NEW_OBJECT,
                context(KappaDocumentPermission.DOCUMENT_STORE, 3, List.of("finance"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                true,
                true);

        assertAllowed(decision);
    }

    @Test
    void createVersionRequiresItemVersionAndFileLabels() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.CREATE_VERSION,
                context(KappaDocumentPermission.DOCUMENT_STORE, 3, List.of("finance"), 2),
                KappaDocumentServerAuthorizationTarget.itemVersion(
                        labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET,
                                IntegrityLevel.STANDARD, List.of("finance")),
                        labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, ClassificationLevel.SECRET,
                                IntegrityLevel.STANDARD, List.of("finance"))),
                regulated(3, false, false),
                true,
                true);

        assertDenied(KappaDocumentServerAuthorizationReason.MISSING_STORED_LABEL, decision);
    }

    @Test
    void replaceDeniesSelectedBellLaPadulaWriteMismatch() {
        final KappaDocumentServerAuthorizationPolicy policy = new KappaDocumentServerAuthorizationPolicy(
                true,
                new BellLaPadulaPolicy(
                        true,
                        BellLaPadulaReadRule.NO_READ_UP,
                        BellLaPadulaWriteRule.NO_WRITE_DOWN,
                        DocumentSecurityCompartmentRule.REQUIRE_ALL),
                biba(),
                Integer.valueOf(ClassificationLevel.SECRET.code()),
                false,
                false);
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.REPLACE,
                context(KappaDocumentPermission.DOCUMENT_STORE, 3, List.of("finance"), 2),
                target(ClassificationLevel.CONFIDENTIAL, IntegrityLevel.STANDARD, List.of("finance")),
                policy,
                true,
                true);

        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_WRITE_DENIED, decision);
    }

    @Test
    void replaceDeniesBibaIntegrityMismatch() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.REPLACE,
                context(KappaDocumentPermission.DOCUMENT_STORE, 3, List.of("finance"), 1),
                target(ClassificationLevel.SECRET, IntegrityLevel.HIGH, List.of("finance")),
                regulated(3, false, false),
                true,
                true);

        assertDenied(KappaDocumentServerAuthorizationReason.BIBA_WRITE_DENIED, decision);
    }

    @Test
    void governanceOperationsFailClosedUnlessExplicitlyAllowed() {
        final KappaDocumentServerAuthorizationDecision relabelDecision = authorize(
                KappaDocumentServerOperationKind.RELABEL,
                context(KappaDocumentPermission.DOCUMENT_RECLASSIFY, 3, List.of("finance"), 2),
                KappaDocumentServerAuthorizationTarget.item(
                        labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET,
                                IntegrityLevel.STANDARD, List.of("finance"))),
                regulated(3, false, false),
                true,
                true);
        final KappaDocumentServerAuthorizationDecision purgeDecision = authorize(
                KappaDocumentServerOperationKind.PURGE_DELETE,
                context(KappaDocumentPermission.DOCUMENT_PURGE, 3, List.of("finance"), 2),
                KappaDocumentServerAuthorizationTarget.item(
                        labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET,
                                IntegrityLevel.STANDARD, List.of("finance"))),
                regulated(3, false, false),
                true,
                true);

        assertDenied(KappaDocumentServerAuthorizationReason.GOVERNANCE_OPERATION_DENIED, relabelDecision);
        assertDenied(KappaDocumentServerAuthorizationReason.GOVERNANCE_OPERATION_DENIED, purgeDecision);
    }

    @Test
    void governanceOperationsUseStoredLabelsWhenExplicitlyAllowed() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.RELABEL,
                context(KappaDocumentPermission.DOCUMENT_RECLASSIFY, 3, List.of("finance"), 2),
                KappaDocumentServerAuthorizationTarget.item(
                        labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET,
                                IntegrityLevel.STANDARD, List.of("finance"))),
                regulated(3, true, false),
                true,
                true);

        assertAllowed(decision);
    }

    @Test
    void indexFromSourceDeniesSourceDisclosureBeforeIndexingPath() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.INDEX_FROM_SOURCE,
                context(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE, 2, List.of("finance"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                true,
                true);

        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_READ_DENIED, decision);
    }

    @Test
    void indexFromSourceDoesNotBypassStoredLabelsWithPermissionOnly() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.INDEX_FROM_SOURCE,
                context(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE, 4, List.of("records"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                true,
                true);

        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_COMPARTMENT_DENIED, decision);
    }

    @Test
    void indexFromSourceCanRequireSelectedMutationSemantics() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.INDEX_FROM_SOURCE,
                context(KappaDocumentPermission.DOCUMENT_INDEX_FROM_SOURCE, 3, List.of("finance"), 1),
                target(ClassificationLevel.SECRET, IntegrityLevel.HIGH, List.of("finance")),
                regulated(3, false, true),
                true,
                true);

        assertDenied(KappaDocumentServerAuthorizationReason.BIBA_WRITE_DENIED, decision);
    }

    @Test
    void operationPermissionAndStoredLabelChecksAreSeparate() {
        final KappaDocumentServerAuthorizationDecision missingPermission = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_STORE, 4, List.of("finance"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                false,
                false);
        final KappaDocumentServerAuthorizationDecision failingLabels = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 2, List.of("finance"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                false,
                false);
        final KappaDocumentServerAuthorizationDecision passing = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 4, List.of("finance"), 2),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.INSUFFICIENT_OPERATION_PERMISSION, missingPermission);
        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_READ_DENIED, failingLabels);
        assertAllowed(passing);
    }

    @Test
    void rejectedAuthorityEvidenceFailsClosed() {
        assertRejectedAuthority(KappaDocumentServerAuthorizationReason.MALFORMED_AUTHORITY_EVIDENCE);
        assertRejectedAuthority(KappaDocumentServerAuthorizationReason.EXPIRED_AUTHORITY_EVIDENCE);
        assertRejectedAuthority(KappaDocumentServerAuthorizationReason.INCOMPATIBLE_AUTHORITY_EVIDENCE);

        assertDenied(
                KappaDocumentServerAuthorizationReason.MISSING_AUTHORITY_EVIDENCE,
                KappaDocumentServerOperationAuthorizer.authorize(null));
    }

    @Test
    void missingAndMalformedStoredLabelsFailClosedWhenRequired() {
        final KappaDocumentServerSecurityContext context = context(
                KappaDocumentPermission.DOCUMENT_READ_CURRENT,
                4,
                List.of("finance"),
                2);
        final KappaDocumentServerAuthorizationDecision missing = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context,
                KappaDocumentServerAuthorizationTarget.empty(),
                regulated(3, false, false),
                false,
                false);
        final KappaDocumentServerAuthorizationDecision malformed = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context,
                KappaDocumentServerAuthorizationTarget.malformed(),
                regulated(3, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.MISSING_STORED_LABEL, missing);
        assertDenied(KappaDocumentServerAuthorizationReason.MALFORMED_STORED_LABEL, malformed);
    }

    @Test
    void ordinaryProfileDisabledAxesAllowLowOverheadPathWithoutStoredLabels() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 0, List.of(), 0),
                KappaDocumentServerAuthorizationTarget.empty(),
                KappaDocumentServerAuthorizationPolicy.ordinary(),
                false,
                false);

        assertAllowed(decision);
    }

    @Test
    void inconsistentPolicyConstructionCannotDisableStoredLabelsForRegulatedAxes() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new KappaDocumentServerAuthorizationPolicy(
                        false,
                        blp(),
                        BibaPolicy.disabled(),
                        null,
                        false,
                        false));
        assertThrows(
                IllegalArgumentException.class,
                () -> new KappaDocumentServerAuthorizationPolicy(
                        false,
                        BellLaPadulaPolicy.disabled(),
                        biba(),
                        null,
                        false,
                        false));
        assertThrows(
                IllegalArgumentException.class,
                () -> new KappaDocumentServerAuthorizationPolicy(
                        false,
                        BellLaPadulaPolicy.disabled(),
                        BibaPolicy.disabled(),
                        Integer.valueOf(ClassificationLevel.SECRET.code()),
                        false,
                        false));
        assertThrows(
                IllegalArgumentException.class,
                () -> new KappaDocumentServerAuthorizationPolicy(
                        false,
                        BellLaPadulaPolicy.disabled(),
                        BibaPolicy.disabled(),
                        null,
                        true,
                        false));
        assertThrows(
                IllegalArgumentException.class,
                () -> new KappaDocumentServerAuthorizationPolicy(
                        false,
                        BellLaPadulaPolicy.disabled(),
                        BibaPolicy.disabled(),
                        null,
                        false,
                        true));
    }

    @Test
    void validRegulatedPolicyStillRequiresStoredLabelsBeforePermissionOnlyAllow() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 4, List.of("finance"), 2),
                KappaDocumentServerAuthorizationTarget.empty(),
                regulated(3, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.MISSING_STORED_LABEL, decision);
    }

    @Test
    void authorizationTargetRejectsMismatchedDomainEvidence() {
        final DocumentStoreDomainId otherDomainId = new DocumentStoreDomainId("kds-authz-other");
        final KappaStoredSecurityLabelEntry itemLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET, IntegrityLevel.STANDARD,
                        List.of("finance"));
        final KappaStoredSecurityLabelEntry versionLabel = labelEntry(
                KappaStoredSecurityLabelScope.ITEM_VERSION,
                otherDomainId,
                ITEM,
                VERSION,
                null,
                null,
                ClassificationLevel.SECRET,
                IntegrityLevel.STANDARD,
                List.of("finance"));

        assertThrows(
                IllegalArgumentException.class,
                () -> KappaDocumentServerAuthorizationTarget.itemVersion(itemLabel, versionLabel));
    }

    @Test
    void authorizationTargetRejectsMismatchedItemEvidence() {
        final StoredItemId otherItemId = new StoredItemId("itm-authz-other");
        final KappaStoredSecurityLabelEntry itemLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET, IntegrityLevel.STANDARD,
                        List.of("finance"));
        final KappaStoredSecurityLabelEntry versionLabel = labelEntry(
                KappaStoredSecurityLabelScope.ITEM_VERSION,
                DOMAIN_ID,
                otherItemId,
                VERSION,
                null,
                null,
                ClassificationLevel.SECRET,
                IntegrityLevel.STANDARD,
                List.of("finance"));

        assertThrows(
                IllegalArgumentException.class,
                () -> KappaDocumentServerAuthorizationTarget.itemVersion(itemLabel, versionLabel));
    }

    @Test
    void authorizationTargetRejectsMismatchedItemVersionEvidence() {
        final StoredItemVersionId otherVersionId = new StoredItemVersionId("ivn-authz-v2");
        final KappaStoredSecurityLabelEntry itemLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET, IntegrityLevel.STANDARD,
                        List.of("finance"));
        final KappaStoredSecurityLabelEntry versionLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, ClassificationLevel.SECRET,
                        IntegrityLevel.STANDARD, List.of("finance"));
        final KappaStoredSecurityLabelEntry fileLabel = labelEntry(
                KappaStoredSecurityLabelScope.FILE_VERSION,
                DOMAIN_ID,
                ITEM,
                otherVersionId,
                FILE,
                FILE_VERSION,
                ClassificationLevel.SECRET,
                IntegrityLevel.STANDARD,
                List.of("finance"));

        assertThrows(
                IllegalArgumentException.class,
                () -> KappaDocumentServerAuthorizationTarget.itemVersionFile(
                        fileBinding(FILE, FILE_VERSION),
                        itemLabel,
                        versionLabel,
                        fileLabel));
    }

    @Test
    void lowerFileVersionLabelFromAnotherObjectCannotAuthorizeHigherTarget() {
        final StoredItemVersionId otherVersionId = new StoredItemVersionId("ivn-authz-v3");
        final KappaStoredSecurityLabelEntry itemLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.TOP_SECRET, IntegrityLevel.STANDARD,
                        List.of("finance"));
        final KappaStoredSecurityLabelEntry versionLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, ClassificationLevel.TOP_SECRET,
                        IntegrityLevel.STANDARD, List.of("finance"));
        final KappaStoredSecurityLabelEntry fileLabel = labelEntry(
                KappaStoredSecurityLabelScope.FILE_VERSION,
                DOMAIN_ID,
                ITEM,
                otherVersionId,
                FILE,
                FILE_VERSION,
                ClassificationLevel.CONFIDENTIAL,
                IntegrityLevel.STANDARD,
                List.of("finance"));

        assertThrows(
                IllegalArgumentException.class,
                () -> KappaDocumentServerAuthorizationTarget.itemVersionFile(
                        fileBinding(FILE, FILE_VERSION),
                        itemLabel,
                        versionLabel,
                        fileLabel));
    }

    @Test
    void authorizationTargetRejectsMismatchedFileEntryEvidence() {
        final KappaStoredSecurityLabelEntry itemLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.TOP_SECRET, IntegrityLevel.STANDARD,
                        List.of("finance"));
        final KappaStoredSecurityLabelEntry versionLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, ClassificationLevel.TOP_SECRET,
                        IntegrityLevel.STANDARD, List.of("finance"));
        final KappaStoredSecurityLabelEntry lowerOtherFileLabel = labelEntry(
                KappaStoredSecurityLabelScope.FILE_VERSION,
                DOMAIN_ID,
                ITEM,
                VERSION,
                OTHER_FILE,
                FILE_VERSION,
                ClassificationLevel.CONFIDENTIAL,
                IntegrityLevel.STANDARD,
                List.of("finance"));

        assertThrows(
                IllegalArgumentException.class,
                () -> KappaDocumentServerAuthorizationTarget.itemVersionFile(
                        fileBinding(FILE, FILE_VERSION),
                        itemLabel,
                        versionLabel,
                        lowerOtherFileLabel));
    }

    @Test
    void authorizationTargetRejectsMismatchedFileVersionEvidence() {
        final KappaStoredSecurityLabelEntry itemLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.TOP_SECRET, IntegrityLevel.STANDARD,
                        List.of("finance"));
        final KappaStoredSecurityLabelEntry versionLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, ClassificationLevel.TOP_SECRET,
                        IntegrityLevel.STANDARD, List.of("finance"));
        final KappaStoredSecurityLabelEntry lowerOtherFileVersionLabel = labelEntry(
                KappaStoredSecurityLabelScope.FILE_VERSION,
                DOMAIN_ID,
                ITEM,
                VERSION,
                FILE,
                OTHER_FILE_VERSION,
                ClassificationLevel.CONFIDENTIAL,
                IntegrityLevel.STANDARD,
                List.of("finance"));

        assertThrows(
                IllegalArgumentException.class,
                () -> KappaDocumentServerAuthorizationTarget.itemVersionFile(
                        fileBinding(FILE, FILE_VERSION),
                        itemLabel,
                        versionLabel,
                        lowerOtherFileVersionLabel));
    }

    @Test
    void fileVersionTargetRejectsMissingExpectedFileBindingEvidence() {
        final KappaStoredSecurityLabelEntry itemLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, ClassificationLevel.SECRET, IntegrityLevel.STANDARD,
                        List.of("finance"));
        final KappaStoredSecurityLabelEntry versionLabel =
                labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, ClassificationLevel.SECRET,
                        IntegrityLevel.STANDARD, List.of("finance"));
        final KappaStoredSecurityLabelEntry fileLabel =
                labelEntry(KappaStoredSecurityLabelScope.FILE_VERSION, ClassificationLevel.SECRET,
                        IntegrityLevel.STANDARD, List.of("finance"));

        assertThrows(
                IllegalArgumentException.class,
                () -> new KappaDocumentServerAuthorizationTarget(
                        KappaDocumentServerAuthorizationTarget.Binding.itemVersion(DOMAIN_ID, ITEM, VERSION),
                        itemLabel,
                        versionLabel,
                        fileLabel,
                        false));
    }

    @Test
    void tokenClaimsDoNotOverwriteDurableStoredLabels() {
        final KappaDocumentServerAuthorizationDecision decision = authorize(
                KappaDocumentServerOperationKind.READ_CURRENT,
                context(KappaDocumentPermission.DOCUMENT_READ_CURRENT, 4, List.of("finance"), 2),
                target(ClassificationLevel.TOP_SECRET, IntegrityLevel.STANDARD, List.of("legal")),
                regulated(4, false, false),
                false,
                false);

        assertDenied(KappaDocumentServerAuthorizationReason.BELL_LAPADULA_COMPARTMENT_DENIED, decision);
    }

    private static KappaDocumentServerAuthorizationDecision authorize(
            final KappaDocumentServerOperationKind operationKind,
            final KappaDocumentServerSecurityContext context,
            final KappaDocumentServerAuthorizationTarget target,
            final KappaDocumentServerAuthorizationPolicy policy,
            final boolean trustedWriteContext,
            final boolean trustedIngestContext) {
        return KappaDocumentServerOperationAuthorizer.authorize(KappaDocumentServerAuthorizationRequest.of(
                operationKind,
                context,
                target,
                policy,
                trustedWriteContext,
                trustedIngestContext,
                List.of("trusted-ingest")));
    }

    private static void assertRejectedAuthority(final KappaDocumentServerAuthorizationReason reason) {
        final KappaDocumentServerAuthorizationRequest request = new KappaDocumentServerAuthorizationRequest(
                KappaDocumentServerOperationKind.READ_CURRENT,
                KappaDocumentServerAuthorityEvidence.rejected(reason),
                target(ClassificationLevel.SECRET, IntegrityLevel.STANDARD, List.of("finance")),
                regulated(3, false, false),
                false,
                false,
                List.of());

        assertDenied(reason, KappaDocumentServerOperationAuthorizer.authorize(request));
    }

    private static KappaDocumentServerAuthorizationPolicy regulated(
            final int sourceClassificationRank,
            final boolean governanceAllowed,
            final boolean indexMutationRequired) {
        return KappaDocumentServerAuthorizationPolicy.regulated(
                blp(),
                biba(),
                Integer.valueOf(sourceClassificationRank),
                governanceAllowed,
                indexMutationRequired);
    }

    private static BellLaPadulaPolicy blp() {
        return new BellLaPadulaPolicy(
                true,
                BellLaPadulaReadRule.NO_READ_UP,
                BellLaPadulaWriteRule.SAME_LEVEL_WRITE,
                DocumentSecurityCompartmentRule.REQUIRE_ALL);
    }

    private static BibaPolicy biba() {
        return new BibaPolicy(
                true,
                BibaReadRule.READ_UNRESTRICTED,
                BibaWriteRule.SAME_LEVEL_WRITE,
                true,
                List.of("trusted-ingest"));
    }

    private static KappaDocumentServerSecurityContext context(
            final KappaDocumentPermission permission,
            final int clearanceRank,
            final List<String> compartments,
            final int integrityRank) {
        return new KappaDocumentServerSecurityContext(
                "subject",
                "security-domain",
                Set.of(permission),
                List.of("operator"),
                List.of("group"),
                "CLEARANCE-" + clearanceRank,
                clearanceRank,
                compartments,
                "INTEGRITY-" + integrityRank,
                integrityRank,
                "mfa",
                "aal2",
                KappaSha256Fingerprint.digestUtf8("auth-policy").toString(),
                "request",
                "correlation");
    }

    private static KappaDocumentServerAuthorizationTarget target(
            final ClassificationLevel classificationLevel,
            final IntegrityLevel integrityLevel,
            final List<String> compartments) {
        return target(
                labelEntry(KappaStoredSecurityLabelScope.ITEM, classificationLevel, integrityLevel, compartments),
                labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, classificationLevel, integrityLevel,
                        compartments),
                labelEntry(KappaStoredSecurityLabelScope.FILE_VERSION, classificationLevel, integrityLevel,
                        compartments));
    }

    private static KappaDocumentServerAuthorizationTarget targetFor(
            final KappaDocumentServerOperationKind operationKind,
            final ClassificationLevel classificationLevel,
            final IntegrityLevel integrityLevel,
            final List<String> compartments) {
        final KappaStoredSecurityLabelEntry item =
                labelEntry(KappaStoredSecurityLabelScope.ITEM, classificationLevel, integrityLevel, compartments);
        if (operationKind == KappaDocumentServerOperationKind.READ_SAFE_METADATA) {
            return KappaDocumentServerAuthorizationTarget.item(item);
        }
        return KappaDocumentServerAuthorizationTarget.itemVersionFile(
                fileBinding(FILE, FILE_VERSION),
                item,
                labelEntry(KappaStoredSecurityLabelScope.ITEM_VERSION, classificationLevel, integrityLevel,
                        compartments),
                labelEntry(KappaStoredSecurityLabelScope.FILE_VERSION, classificationLevel, integrityLevel,
                        compartments));
    }

    private static KappaDocumentServerAuthorizationTarget target(
            final KappaStoredSecurityLabelEntry itemLabel,
            final KappaStoredSecurityLabelEntry itemVersionLabel,
            final KappaStoredSecurityLabelEntry fileVersionLabel) {
        return KappaDocumentServerAuthorizationTarget.itemVersionFile(
                fileBinding(FILE, FILE_VERSION),
                itemLabel,
                itemVersionLabel,
                fileVersionLabel);
    }

    private static KappaDocumentServerAuthorizationTarget.Binding fileBinding(
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId) {
        return KappaDocumentServerAuthorizationTarget.Binding.fileVersion(
                DOMAIN_ID,
                ITEM,
                VERSION,
                fileEntryId,
                fileVersionId);
    }

    private static KappaStoredSecurityLabelEntry labelEntry(
            final KappaStoredSecurityLabelScope scope,
            final ClassificationLevel classificationLevel,
            final IntegrityLevel integrityLevel,
            final List<String> compartments) {
        return labelEntry(
                scope,
                DOMAIN_ID,
                ITEM,
                scope == KappaStoredSecurityLabelScope.ITEM ? null : VERSION,
                scope == KappaStoredSecurityLabelScope.FILE_VERSION ? FILE : null,
                scope == KappaStoredSecurityLabelScope.FILE_VERSION ? FILE_VERSION : null,
                classificationLevel,
                integrityLevel,
                compartments);
    }

    private static KappaStoredSecurityLabelEntry labelEntry(
            final KappaStoredSecurityLabelScope scope,
            final DocumentStoreDomainId domainId,
            final StoredItemId itemId,
            final StoredItemVersionId itemVersionId,
            final StoredFileEntryId fileEntryId,
            final StoredFileVersionId fileVersionId,
            final ClassificationLevel classificationLevel,
            final IntegrityLevel integrityLevel,
            final List<String> compartments) {
        return new KappaStoredSecurityLabelEntry(
                domainId,
                scope,
                itemId,
                itemVersionId,
                fileEntryId,
                fileVersionId,
                label(domainId, classificationLevel, integrityLevel, compartments));
    }

    private static SecurityDomainLabel label(
            final DocumentStoreDomainId domainId,
            final ClassificationLevel classificationLevel,
            final IntegrityLevel integrityLevel,
            final List<String> compartments) {
        return new SecurityDomainLabel(
                domainId,
                "domain-authz",
                classificationLevel,
                new CompartmentSet(compartments),
                integrityLevel,
                new ConflictDomain("client-authz"),
                new KeyRealmReference("realm-authz", "erase-authz"),
                new CompartmentSet(List.of("need-to-know")),
                "security-regulated",
                "retention-full",
                "authority-regulated",
                7L,
                KappaSha256Fingerprint.digestUtf8("label-policy-authz"));
    }

    private static void assertAllowed(final KappaDocumentServerAuthorizationDecision decision) {
        assertTrue(decision.allowed());
        assertEquals(KappaDocumentServerAuthorizationReason.ALLOWED, decision.reason());
    }

    private static void assertDenied(
            final KappaDocumentServerAuthorizationReason reason,
            final KappaDocumentServerAuthorizationDecision decision) {
        assertFalse(decision.allowed());
        assertEquals(reason, decision.reason());
    }
}
