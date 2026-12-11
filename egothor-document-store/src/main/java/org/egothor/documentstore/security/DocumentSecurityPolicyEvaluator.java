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

import java.util.List;

/**
 * Stateless shared Bell-LaPadula and Biba policy evaluator.
 *
 * <p>The evaluator implements only product-layer security semantics over immutable inputs. It does
 * not authenticate callers, authorize document-server routes, inspect Kappa persistent storage,
 * interpret caller metadata, or persist decisions. Later operation-authorization code maps concrete
 * verbs to these semantic checks.</p>
 */
public final class DocumentSecurityPolicyEvaluator {

    private DocumentSecurityPolicyEvaluator() {
        throw new AssertionError("No instances of DocumentSecurityPolicyEvaluator are allowed.");
    }

    /**
     * Evaluates disclosure/read semantics across enabled confidentiality and integrity axes.
     *
     * @param subject effective subject/session security context
     * @param object durable object-label evidence
     * @param confidentialityPolicy Bell-LaPadula policy selection
     * @param integrityPolicy Biba policy selection
     * @return deterministic policy decision
     */
    public static DocumentSecurityPolicyDecision evaluateRead(
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object,
            final BellLaPadulaPolicy confidentialityPolicy,
            final BibaPolicy integrityPolicy) {
        if (subject == null || object == null || confidentialityPolicy == null || integrityPolicy == null) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.MALFORMED_CONTEXT);
        }
        final DocumentSecurityPolicyDecision confidentiality =
                evaluateBellLaPadulaRead(subject, object, confidentialityPolicy);
        if (!confidentiality.allowed()) {
            return confidentiality;
        }
        return evaluateBibaRead(subject, object, integrityPolicy);
    }

    /**
     * Evaluates mutation/write semantics across enabled confidentiality and integrity axes.
     *
     * @param subject effective subject/session security context
     * @param object durable object-label evidence
     * @param sourceClassificationRank source-material classification rank for no-write-down checks
     * @param confidentialityPolicy Bell-LaPadula policy selection
     * @param integrityPolicy Biba policy selection
     * @return deterministic policy decision
     */
    public static DocumentSecurityPolicyDecision evaluateWrite(
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object,
            final Integer sourceClassificationRank,
            final BellLaPadulaPolicy confidentialityPolicy,
            final BibaPolicy integrityPolicy) {
        if (subject == null || object == null || confidentialityPolicy == null || integrityPolicy == null) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.MALFORMED_CONTEXT);
        }
        final DocumentSecurityPolicyDecision confidentiality =
                evaluateBellLaPadulaWrite(subject, object, sourceClassificationRank, confidentialityPolicy);
        if (!confidentiality.allowed()) {
            return confidentiality;
        }
        return evaluateBibaWrite(subject, object, integrityPolicy);
    }

    /**
     * Evaluates Bell-LaPadula read semantics only.
     *
     * @param subject effective subject/session security context
     * @param object durable object-label evidence
     * @param policy Bell-LaPadula policy selection
     * @return deterministic policy decision
     */
    public static DocumentSecurityPolicyDecision evaluateBellLaPadulaRead(
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object,
            final BellLaPadulaPolicy policy) {
        if (subject == null || object == null || policy == null) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.MALFORMED_CONTEXT);
        }
        if (!policy.enabled()) {
            return DocumentSecurityPolicyDecision.allow();
        }
        if (!subject.clearanceLevel().resolved() || !object.classificationLevel().resolved()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_READ_DENIED);
        }
        if (policy.compartmentRule() == DocumentSecurityCompartmentRule.REQUIRE_ALL
                && !subject.activeCompartments().containsAll(object.requiredCompartments())) {
            return DocumentSecurityPolicyDecision.deny(
                    DocumentSecurityPolicyReason.BELL_LAPADULA_COMPARTMENT_DENIED);
        }
        if (policy.readRule() == BellLaPadulaReadRule.READ_DISABLED) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_READ_DENIED);
        }
        if (policy.readRule() == BellLaPadulaReadRule.NO_READ_UP
                && !subject.clearanceLevel().dominates(object.classificationLevel())) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_READ_DENIED);
        }
        if (policy.readRule() == BellLaPadulaReadRule.SAME_LEVEL_READ
                && !subject.clearanceLevel().sameRank(object.classificationLevel())) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_READ_DENIED);
        }
        return DocumentSecurityPolicyDecision.allow();
    }

    /**
     * Evaluates Bell-LaPadula write semantics only.
     *
     * @param subject effective subject/session security context
     * @param object durable object-label evidence
     * @param sourceClassificationRank source-material classification rank for no-write-down checks
     * @param policy Bell-LaPadula policy selection
     * @return deterministic policy decision
     */
    public static DocumentSecurityPolicyDecision evaluateBellLaPadulaWrite(
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object,
            final Integer sourceClassificationRank,
            final BellLaPadulaPolicy policy) {
        if (subject == null || object == null || policy == null) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.MALFORMED_CONTEXT);
        }
        if (!policy.enabled()) {
            return DocumentSecurityPolicyDecision.allow();
        }
        if (!subject.clearanceLevel().resolved() || !object.classificationLevel().resolved()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED);
        }
        if (policy.compartmentRule() == DocumentSecurityCompartmentRule.REQUIRE_ALL
                && !subject.activeCompartments().containsAll(object.requiredCompartments())) {
            return DocumentSecurityPolicyDecision.deny(
                    DocumentSecurityPolicyReason.BELL_LAPADULA_COMPARTMENT_DENIED);
        }
        if (policy.writeRule() == BellLaPadulaWriteRule.WRITE_DISABLED) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED);
        }
        if (policy.writeRule() == BellLaPadulaWriteRule.TRUSTED_WRITE_ONLY && !subject.trustedWriteContext()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED);
        }
        if (policy.writeRule() == BellLaPadulaWriteRule.SAME_LEVEL_WRITE
                && !subject.clearanceLevel().sameRank(object.classificationLevel())) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED);
        }
        if (policy.writeRule() == BellLaPadulaWriteRule.NO_WRITE_DOWN) {
            if (sourceClassificationRank == null || sourceClassificationRank < 0) {
                return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED);
            }
            if (sourceClassificationRank > object.classificationLevel().rank()) {
                return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BELL_LAPADULA_WRITE_DENIED);
            }
        }
        return DocumentSecurityPolicyDecision.allow();
    }

    /**
     * Evaluates Biba read semantics only.
     *
     * @param subject effective subject/session security context
     * @param object durable object-label evidence
     * @param policy Biba policy selection
     * @return deterministic policy decision
     */
    public static DocumentSecurityPolicyDecision evaluateBibaRead(
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object,
            final BibaPolicy policy) {
        if (subject == null || object == null || policy == null) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.MALFORMED_CONTEXT);
        }
        if (!policy.enabled()) {
            return DocumentSecurityPolicyDecision.allow();
        }
        if (!subject.integrityLevel().resolved() || !object.integrityLevel().resolved()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_READ_DENIED);
        }
        if (policy.readRule() == BibaReadRule.READ_UNRESTRICTED) {
            return DocumentSecurityPolicyDecision.allow();
        }
        if (policy.readRule() == BibaReadRule.NO_READ_DOWN
                && subject.integrityLevel().rank() > object.integrityLevel().rank()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_READ_DENIED);
        }
        if (policy.readRule() == BibaReadRule.SAME_LEVEL_READ
                && !subject.integrityLevel().sameRank(object.integrityLevel())) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_READ_DENIED);
        }
        return DocumentSecurityPolicyDecision.allow();
    }

    /**
     * Evaluates Biba write semantics only.
     *
     * @param subject effective subject/session security context
     * @param object durable object-label evidence
     * @param policy Biba policy selection
     * @return deterministic policy decision
     */
    public static DocumentSecurityPolicyDecision evaluateBibaWrite(
            final DocumentSecuritySubjectContext subject,
            final DocumentSecurityObjectLabel object,
            final BibaPolicy policy) {
        if (subject == null || object == null || policy == null) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.MALFORMED_CONTEXT);
        }
        if (!policy.enabled()) {
            return DocumentSecurityPolicyDecision.allow();
        }
        if (!subject.integrityLevel().resolved() || !object.integrityLevel().resolved()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_WRITE_DENIED);
        }
        if (policy.writeRule() == BibaWriteRule.WRITE_DISABLED) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_WRITE_DENIED);
        }
        if (policy.writeRule() == BibaWriteRule.TRUSTED_WRITE_ONLY && !subject.trustedWriteContext()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_WRITE_DENIED);
        }
        if (policy.writeRule() == BibaWriteRule.SAME_LEVEL_WRITE
                && !subject.integrityLevel().sameRank(object.integrityLevel())) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_WRITE_DENIED);
        }
        if (policy.writeRule() == BibaWriteRule.NO_WRITE_UP
                && subject.integrityLevel().rank() < object.integrityLevel().rank()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_WRITE_DENIED);
        }
        if (policy.trustedIngestRequired() && !subject.trustedIngestContext()) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_WRITE_DENIED);
        }
        if (!policy.allowedIngestProfiles().isEmpty()
                && !containsAny(subject.ingestTrustProfiles(), policy.allowedIngestProfiles())) {
            return DocumentSecurityPolicyDecision.deny(DocumentSecurityPolicyReason.BIBA_WRITE_DENIED);
        }
        return DocumentSecurityPolicyDecision.allow();
    }

    private static boolean containsAny(final List<String> values, final List<String> requiredValues) {
        for (final String value : values) {
            if (requiredValues.contains(value)) {
                return true;
            }
        }
        return false;
    }
}
