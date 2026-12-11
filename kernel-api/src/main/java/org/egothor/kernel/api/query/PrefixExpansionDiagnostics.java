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

package org.egothor.kernel.api.query;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Immutable public diagnostics for one prefix expansion clause.
 *
 * <p>The record contains aggregate counts and optional accepted-term diagnostics only. It does not
 * expose stored fields, raw document text, credentials, secrets, absolute local paths, or unstable
 * resident implementation objects. Normalized prefix bytes and accepted term bytes are defensively
 * copied. Instances are immutable, thread-safe, own no I/O resources, and may be retained after the
 * associated search result or exception has been processed.</p>
 *
 * <p>{@link #incompleteRecall()} is significant: when it is {@code true}, the result was produced
 * under an explicit degraded execution policy and one or more active barrels were omitted from
 * prefix expansion. This state is distinct from bounded-strategy pruning, which intentionally
 * limits accepted terms but still expands across the usable barrel set.</p>
 *
 * <p>Accepted-term disclosure is controlled by {@link #disclosureStatus()}. When the status is
 * {@link PrefixAcceptedTermDisclosureStatus#EXPOSED}, {@link #acceptedTerms()} must contain exactly
 * {@link #acceptedTermCount()} entries. For every other disclosure status, {@link #acceptedTerms()}
 * is empty so diagnostics can report counts without exposing vocabulary bytes. Accepted-term counts
 * and exposed accepted terms describe the terms actually retained for execution from usable
 * participating barrels. They are not a complete vocabulary listing when a bounded expansion
 * strategy prunes candidates or when explicit degraded execution omits barrels.</p>
 *
 * <p>Construction copies the prefix array and the accepted-term list. The construction cost is
 * {@code O(p + t)}, where {@code p} is the normalized prefix byte length and {@code t} is the
 * number of accepted term diagnostics supplied. The accessor for {@link #normalizedPrefix()} also
 * returns a defensive copy.</p>
 *
 * @param clauseKind public clause kind; must not be {@code null}
 * @param fieldId requested numeric field id, or {@code -1} when unavailable
 * @param normalizedPrefix analyzer-normalized prefix bytes; may be empty for failures before a
 *        prefix can be derived; must not be {@code null}
 * @param strategy expansion strategy; must not be {@code null}
 * @param requestedExpansionLimit requested caller limit, or {@code 0} when not supplied
 * @param acceptedTermCount accepted globally unique term count
 * @param prunedTermCount known pruned term count or lower bound, depending on strategy
 * @param totalMatchedTermCount total matched globally unique term count when available
 * @param totalMatchedTermCountAvailable whether {@code totalMatchedTermCount} is exact
 * @param pruningOccurred whether the strategy pruned candidate terms
 * @param hardLimitReached whether a hard expanded-term limit was reached
 * @param involvedBarrelCount active barrels involved in expansion
 * @param usableLexiconBarrelCount barrels with usable lexicon evidence
 * @param missingLexiconBarrelCount barrels with missing lexicon evidence
 * @param corruptLexiconBarrelCount barrels with corrupt lexicon evidence
 * @param ignoredDegradedBarrelCount barrels omitted by explicit degraded execution
 * @param lazyExistingReusedCount lazy lexicon existing-reuse outcomes
 * @param lazyBuiltAndPublishedCount lazy lexicon build outcomes
 * @param lazyConcurrentWinnerReusedCount lazy lexicon concurrent-winner outcomes
 * @param lazyCachedReusedCount descriptor-cached lazy lexicon reuse outcomes
 * @param incompleteRecall whether result recall is incomplete because barrels were omitted
 * @param disclosureStatus accepted-term disclosure status; must not be {@code null}
 * @param acceptedTerms accepted terms when exposed; otherwise empty; must not be {@code null} and
 *        must not contain {@code null}
 * @param failureReason safe public failure reason; must not be {@code null}
 */
public record PrefixExpansionDiagnostics(
        PrefixExpansionClauseKind clauseKind,
        int fieldId,
        byte[] normalizedPrefix,
        PrefixExpansionStrategy strategy,
        int requestedExpansionLimit,
        int acceptedTermCount,
        long prunedTermCount,
        long totalMatchedTermCount,
        boolean totalMatchedTermCountAvailable,
        boolean pruningOccurred,
        boolean hardLimitReached,
        int involvedBarrelCount,
        int usableLexiconBarrelCount,
        int missingLexiconBarrelCount,
        int corruptLexiconBarrelCount,
        int ignoredDegradedBarrelCount,
        int lazyExistingReusedCount,
        int lazyBuiltAndPublishedCount,
        int lazyConcurrentWinnerReusedCount,
        int lazyCachedReusedCount,
        boolean incompleteRecall,
        PrefixAcceptedTermDisclosureStatus disclosureStatus,
        List<PrefixExpandedTerm> acceptedTerms,
        PrefixExpansionFailureReason failureReason) {

    /**
     * Creates validated immutable prefix expansion diagnostics.
     *
     * <p>All count fields must be non-negative. The {@code fieldId} value may be {@code -1} only
     * when no numeric field id can be reported safely, such as an early validation failure. If
     * {@code disclosureStatus} is {@link PrefixAcceptedTermDisclosureStatus#EXPOSED}, the accepted
     * term list size must match {@code acceptedTermCount}; otherwise the accepted term list must be
     * empty.</p>
     *
     * @param clauseKind public clause kind; must not be {@code null}
     * @param fieldId requested numeric field id, or {@code -1} when unavailable
     * @param normalizedPrefix analyzer-normalized prefix bytes owned by the caller; must not be
     *        {@code null}
     * @param strategy expansion strategy; must not be {@code null}
     * @param requestedExpansionLimit requested caller limit, or {@code 0} when not supplied
     * @param acceptedTermCount accepted globally unique term count
     * @param prunedTermCount known pruned term count or lower bound, depending on strategy
     * @param totalMatchedTermCount total matched globally unique term count when available
     * @param totalMatchedTermCountAvailable whether {@code totalMatchedTermCount} is exact
     * @param pruningOccurred whether the strategy pruned candidate terms
     * @param hardLimitReached whether a hard expanded-term limit was reached
     * @param involvedBarrelCount active barrels involved in expansion
     * @param usableLexiconBarrelCount barrels with usable lexicon evidence
     * @param missingLexiconBarrelCount barrels with missing lexicon evidence
     * @param corruptLexiconBarrelCount barrels with corrupt lexicon evidence
     * @param ignoredDegradedBarrelCount barrels omitted by explicit degraded execution
     * @param lazyExistingReusedCount lazy lexicon existing-reuse outcomes
     * @param lazyBuiltAndPublishedCount lazy lexicon build outcomes
     * @param lazyConcurrentWinnerReusedCount lazy lexicon concurrent-winner outcomes
     * @param lazyCachedReusedCount descriptor-cached lazy lexicon reuse outcomes
     * @param incompleteRecall whether result recall is incomplete because barrels were omitted
     * @param disclosureStatus accepted-term disclosure status; must not be {@code null}
     * @param acceptedTerms accepted terms when exposed; otherwise empty; must not be {@code null}
     *        and must not contain {@code null}
     * @param failureReason safe public failure reason; must not be {@code null}
     * @throws NullPointerException if any required reference is {@code null}
     * @throws IllegalArgumentException if a numeric field violates its documented range or if
     *         accepted-term disclosure invariants are inconsistent
     */
    public PrefixExpansionDiagnostics {
        clauseKind = Objects.requireNonNull(clauseKind, "clauseKind");
        Objects.requireNonNull(normalizedPrefix, "normalizedPrefix");
        strategy = Objects.requireNonNull(strategy, "strategy");
        disclosureStatus = Objects.requireNonNull(disclosureStatus, "disclosureStatus");
        acceptedTerms = copyAcceptedTerms(acceptedTerms);
        failureReason = Objects.requireNonNull(failureReason, "failureReason");
        if (fieldId < -1) {
            throw new IllegalArgumentException("fieldId must be -1 or non-negative: " + fieldId);
        }
        requireNonNegative("requestedExpansionLimit", requestedExpansionLimit);
        requireNonNegative("acceptedTermCount", acceptedTermCount);
        requireNonNegative("prunedTermCount", prunedTermCount);
        requireNonNegative("totalMatchedTermCount", totalMatchedTermCount);
        requireNonNegative("involvedBarrelCount", involvedBarrelCount);
        requireNonNegative("usableLexiconBarrelCount", usableLexiconBarrelCount);
        requireNonNegative("missingLexiconBarrelCount", missingLexiconBarrelCount);
        requireNonNegative("corruptLexiconBarrelCount", corruptLexiconBarrelCount);
        requireNonNegative("ignoredDegradedBarrelCount", ignoredDegradedBarrelCount);
        requireNonNegative("lazyExistingReusedCount", lazyExistingReusedCount);
        requireNonNegative("lazyBuiltAndPublishedCount", lazyBuiltAndPublishedCount);
        requireNonNegative("lazyConcurrentWinnerReusedCount", lazyConcurrentWinnerReusedCount);
        requireNonNegative("lazyCachedReusedCount", lazyCachedReusedCount);
        if (disclosureStatus == PrefixAcceptedTermDisclosureStatus.EXPOSED
                && acceptedTerms.size() != acceptedTermCount) {
            throw new IllegalArgumentException("acceptedTerms size must match acceptedTermCount when exposed.");
        }
        if (disclosureStatus != PrefixAcceptedTermDisclosureStatus.EXPOSED && !acceptedTerms.isEmpty()) {
            throw new IllegalArgumentException("acceptedTerms must be empty unless disclosure status is EXPOSED.");
        }
        normalizedPrefix = Arrays.copyOf(normalizedPrefix, normalizedPrefix.length);
    }

    /**
     * Returns a defensive copy of the normalized prefix bytes.
     *
     * <p>The returned array is owned by the caller and may be mutated without affecting this
     * diagnostics object.</p>
     *
     * @return normalized prefix bytes owned by the caller
     */
    @Override
    public byte[] normalizedPrefix() {
        return Arrays.copyOf(this.normalizedPrefix, this.normalizedPrefix.length);
    }

    private static List<PrefixExpandedTerm> copyAcceptedTerms(final List<PrefixExpandedTerm> terms) {
        Objects.requireNonNull(terms, "acceptedTerms");
        for (int index = 0; index < terms.size(); index++) {
            Objects.requireNonNull(terms.get(index), "acceptedTerms[" + index + "]");
        }
        return List.copyOf(terms);
    }

    private static void requireNonNegative(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }

    private static void requireNonNegative(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}
