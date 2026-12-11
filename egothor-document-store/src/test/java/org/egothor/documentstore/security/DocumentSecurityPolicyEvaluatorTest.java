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

package org.egothor.documentstore.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the shared Bell-LaPadula and Biba document security policy boundary.
 */
final class DocumentSecurityPolicyEvaluatorTest {

    @Test
    void bellLaPadulaReadSemanticsUseClearanceAndCompartmentDominance() {
        final BellLaPadulaPolicy policy = blp(
                BellLaPadulaReadRule.NO_READ_UP,
                BellLaPadulaWriteRule.NO_WRITE_DOWN,
                DocumentSecurityCompartmentRule.REQUIRE_ALL);
        final DocumentSecurityObjectLabel secretFinance = object(3, List.of("finance"), 2);

        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaRead(
                subject(4, List.of("finance", "regulated"), 2, false, false, List.of()),
                secretFinance,
                policy));
        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_READ_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaRead(
                        subject(2, List.of("finance", "regulated"), 2, false, false, List.of()),
                        secretFinance,
                        policy));
        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_COMPARTMENT_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaRead(
                        subject(4, List.of("regulated"), 2, false, false, List.of()),
                        secretFinance,
                        policy));
        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaRead(
                subject(3, List.of(), 2, false, false, List.of()),
                secretFinance,
                blp(
                        BellLaPadulaReadRule.NO_READ_UP,
                        BellLaPadulaWriteRule.NO_WRITE_DOWN,
                        DocumentSecurityCompartmentRule.IGNORE)));
    }

    @Test
    void bellLaPadulaWriteSemanticsSupportSameLevelNoWriteDownAndTrustedWriteVariants() {
        final DocumentSecuritySubjectContext subject = subject(3, List.of("finance"), 2, false, false, List.of());
        final DocumentSecurityObjectLabel confidential = object(3, List.of("finance"), 2);
        final DocumentSecurityObjectLabel secret = object(4, List.of("finance"), 2);

        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                subject,
                confidential,
                3,
                blp(BellLaPadulaReadRule.NO_READ_UP, BellLaPadulaWriteRule.SAME_LEVEL_WRITE,
                        DocumentSecurityCompartmentRule.REQUIRE_ALL)));
        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                        subject,
                        secret,
                        4,
                        blp(BellLaPadulaReadRule.NO_READ_UP, BellLaPadulaWriteRule.SAME_LEVEL_WRITE,
                                DocumentSecurityCompartmentRule.REQUIRE_ALL)));
        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                subject,
                secret,
                3,
                blp(BellLaPadulaReadRule.NO_READ_UP, BellLaPadulaWriteRule.NO_WRITE_DOWN,
                        DocumentSecurityCompartmentRule.REQUIRE_ALL)));
        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                        subject,
                        confidential,
                        4,
                        blp(BellLaPadulaReadRule.NO_READ_UP, BellLaPadulaWriteRule.NO_WRITE_DOWN,
                                DocumentSecurityCompartmentRule.REQUIRE_ALL)));
        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                        subject,
                        confidential,
                        null,
                        blp(BellLaPadulaReadRule.NO_READ_UP, BellLaPadulaWriteRule.NO_WRITE_DOWN,
                                DocumentSecurityCompartmentRule.REQUIRE_ALL)));
        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                        subject,
                        confidential,
                        3,
                        blp(BellLaPadulaReadRule.NO_READ_UP, BellLaPadulaWriteRule.TRUSTED_WRITE_ONLY,
                                DocumentSecurityCompartmentRule.REQUIRE_ALL)));
        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateBellLaPadulaWrite(
                subject(3, List.of("finance"), 2, true, false, List.of()),
                confidential,
                3,
                blp(BellLaPadulaReadRule.NO_READ_UP, BellLaPadulaWriteRule.TRUSTED_WRITE_ONLY,
                        DocumentSecurityCompartmentRule.REQUIRE_ALL)));
    }

    @Test
    void bibaIntegritySemanticsSupportReadAndWritePolicyVariants() {
        final DocumentSecurityObjectLabel reviewed = object(2, List.of(), 2);

        assertDenied(
                DocumentSecurityPolicyReason.BIBA_READ_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBibaRead(
                        subject(3, List.of(), 3, false, false, List.of()),
                        reviewed,
                        biba(BibaReadRule.NO_READ_DOWN, BibaWriteRule.NO_WRITE_UP, false, List.of())));
        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateBibaRead(
                subject(3, List.of(), 1, false, false, List.of()),
                reviewed,
                biba(BibaReadRule.NO_READ_DOWN, BibaWriteRule.NO_WRITE_UP, false, List.of())));
        assertDenied(
                DocumentSecurityPolicyReason.BIBA_READ_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBibaRead(
                        subject(3, List.of(), 1, false, false, List.of()),
                        reviewed,
                        biba(BibaReadRule.SAME_LEVEL_READ, BibaWriteRule.NO_WRITE_UP, false, List.of())));
        assertDenied(
                DocumentSecurityPolicyReason.BIBA_WRITE_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBibaWrite(
                        subject(3, List.of(), 1, true, true, List.of("trusted-ingest")),
                        reviewed,
                        biba(BibaReadRule.READ_UNRESTRICTED, BibaWriteRule.NO_WRITE_UP, true,
                                List.of("trusted-ingest"))));
        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateBibaWrite(
                subject(3, List.of(), 2, true, true, List.of("trusted-ingest")),
                reviewed,
                biba(BibaReadRule.READ_UNRESTRICTED, BibaWriteRule.SAME_LEVEL_WRITE, true,
                        List.of("trusted-ingest"))));
        assertDenied(
                DocumentSecurityPolicyReason.BIBA_WRITE_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBibaWrite(
                        subject(3, List.of(), 2, true, true, List.of("untrusted")),
                        reviewed,
                        biba(BibaReadRule.READ_UNRESTRICTED, BibaWriteRule.SAME_LEVEL_WRITE, true,
                                List.of("trusted-ingest"))));
    }

    @Test
    void combinedEvaluationDeniesWhenAnyRequiredAxisFails() {
        final BellLaPadulaPolicy blp = blp(
                BellLaPadulaReadRule.NO_READ_UP,
                BellLaPadulaWriteRule.NO_WRITE_DOWN,
                DocumentSecurityCompartmentRule.REQUIRE_ALL);
        final BibaPolicy biba = biba(BibaReadRule.NO_READ_DOWN, BibaWriteRule.NO_WRITE_UP, false, List.of());

        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_READ_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateRead(
                        subject(1, List.of("finance"), 1, false, false, List.of()),
                        object(3, List.of("finance"), 1),
                        blp,
                        biba));
        assertDenied(
                DocumentSecurityPolicyReason.BIBA_READ_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateRead(
                        subject(3, List.of("finance"), 3, false, false, List.of()),
                        object(2, List.of("finance"), 1),
                        blp,
                        biba));
        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateRead(
                subject(3, List.of("finance"), 1, false, false, List.of()),
                object(2, List.of("finance"), 2),
                blp,
                biba));
    }

    @Test
    void unresolvedLevelsAndMalformedInputsFailClosed() {
        final BellLaPadulaPolicy blp = blp(
                BellLaPadulaReadRule.NO_READ_UP,
                BellLaPadulaWriteRule.NO_WRITE_DOWN,
                DocumentSecurityCompartmentRule.REQUIRE_ALL);
        final BibaPolicy biba = biba(BibaReadRule.NO_READ_DOWN, BibaWriteRule.NO_WRITE_UP, false, List.of());
        final DocumentSecuritySubjectContext unresolvedSubject = new DocumentSecuritySubjectContext(
                DocumentSecurityLevel.unresolved("SECRET"),
                new DocumentSecurityCompartmentSet(List.of("finance")),
                DocumentSecurityLevel.resolved("REVIEWED", 2),
                false,
                false,
                List.of());

        assertDenied(
                DocumentSecurityPolicyReason.BELL_LAPADULA_READ_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateRead(unresolvedSubject, object(2, List.of("finance"), 2),
                        blp, biba));
        assertDenied(
                DocumentSecurityPolicyReason.MALFORMED_CONTEXT,
                DocumentSecurityPolicyEvaluator.evaluateRead(null, object(2, List.of("finance"), 2), blp, biba));
        assertDenied(
                DocumentSecurityPolicyReason.BIBA_READ_DENIED,
                DocumentSecurityPolicyEvaluator.evaluateBibaRead(
                        new DocumentSecuritySubjectContext(
                                DocumentSecurityLevel.resolved("PUBLIC", 1),
                                DocumentSecurityCompartmentSet.empty(),
                                DocumentSecurityLevel.unresolved("REVIEWED"),
                                false,
                                false,
                                List.of()),
                        object(1, List.of(), 2),
                        biba));
        assertThrows(IllegalArgumentException.class, () -> DocumentSecurityLevel.resolved("BAD\nLEVEL", 1));
        assertThrows(IllegalArgumentException.class, () -> DocumentSecurityLevel.resolved("PUBLIC", -1));
        assertThrows(IllegalArgumentException.class, () -> new DocumentSecurityCompartmentSet(
                List.of("finance", "finance")));
    }

    @Test
    void disabledPolicyAxesAllowOrdinaryPathWithoutResolvingRegulatedLevels() {
        final DocumentSecuritySubjectContext subject = new DocumentSecuritySubjectContext(
                DocumentSecurityLevel.unresolved("SECRET"),
                DocumentSecurityCompartmentSet.empty(),
                DocumentSecurityLevel.unresolved("REVIEWED"),
                false,
                false,
                List.of());
        final DocumentSecurityObjectLabel object = new DocumentSecurityObjectLabel(
                DocumentSecurityLevel.unresolved("SECRET"),
                DocumentSecurityCompartmentSet.empty(),
                DocumentSecurityLevel.unresolved("REVIEWED"));

        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateRead(
                subject,
                object,
                BellLaPadulaPolicy.disabled(),
                BibaPolicy.disabled()));
        assertAllowed(DocumentSecurityPolicyEvaluator.evaluateWrite(
                subject,
                object,
                null,
                BellLaPadulaPolicy.disabled(),
                BibaPolicy.disabled()));
    }

    private static BellLaPadulaPolicy blp(
            final BellLaPadulaReadRule readRule,
            final BellLaPadulaWriteRule writeRule,
            final DocumentSecurityCompartmentRule compartmentRule) {
        return new BellLaPadulaPolicy(true, readRule, writeRule, compartmentRule);
    }

    private static BibaPolicy biba(
            final BibaReadRule readRule,
            final BibaWriteRule writeRule,
            final boolean trustedIngestRequired,
            final List<String> allowedIngestProfiles) {
        return new BibaPolicy(true, readRule, writeRule, trustedIngestRequired, allowedIngestProfiles);
    }

    private static DocumentSecuritySubjectContext subject(
            final int clearanceRank,
            final List<String> compartments,
            final int integrityRank,
            final boolean trustedWrite,
            final boolean trustedIngest,
            final List<String> ingestTrustProfiles) {
        return new DocumentSecuritySubjectContext(
                DocumentSecurityLevel.resolved("classification-" + clearanceRank, clearanceRank),
                new DocumentSecurityCompartmentSet(compartments),
                DocumentSecurityLevel.resolved("integrity-" + integrityRank, integrityRank),
                trustedWrite,
                trustedIngest,
                ingestTrustProfiles);
    }

    private static DocumentSecurityObjectLabel object(
            final int classificationRank,
            final List<String> compartments,
            final int integrityRank) {
        return new DocumentSecurityObjectLabel(
                DocumentSecurityLevel.resolved("classification-" + classificationRank, classificationRank),
                new DocumentSecurityCompartmentSet(compartments),
                DocumentSecurityLevel.resolved("integrity-" + integrityRank, integrityRank));
    }

    private static void assertAllowed(final DocumentSecurityPolicyDecision decision) {
        assertTrue(decision.allowed());
        assertEquals(DocumentSecurityPolicyReason.ALLOWED, decision.reason());
    }

    private static void assertDenied(
            final DocumentSecurityPolicyReason expectedReason,
            final DocumentSecurityPolicyDecision decision) {
        assertEquals(DocumentSecurityPolicyOutcome.DENY, decision.outcome());
        assertEquals(expectedReason, decision.reason());
    }
}
