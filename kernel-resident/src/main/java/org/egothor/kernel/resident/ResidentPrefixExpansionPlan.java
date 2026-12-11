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

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Internal immutable B8d1 prefix expansion planning result.
 *
 * @param status planning status
 * @param fieldId planned field identifier
 * @param analyzerId planned analyzer identifier, or {@code null} when schema resolution failed
 * @param normalizedPrefix analyzer-normalized prefix bytes
 * @param involvedBarrelCount active barrels inspected or required for planning
 * @param usableLexiconBarrelCount barrels with a usable local lexicon source
 * @param residentHeapLexiconBarrelCount barrels planned through heap canonical evidence
 * @param mandatoryLexiconBarrelCount barrels planned through mandatory {@code .gdblx}
 * @param lazyLexiconBarrelCount barrels planned through lazy owner-bound {@code .gdblx}
 * @param missingLexiconBarrelCount barrels missing a required local lexicon source
 * @param corruptLexiconBarrelCount barrels with corrupt or malformed local lexicon evidence
 * @param unsupportedLexiconBarrelCount barrels with a source state outside B8d1 planning scope
 * @param matchedTermCount local prefix term appearances counted across usable barrels
 * @param hardLimitExceeded whether the conservative B8d1 hard planning guard was exceeded
 * @param lazyExistingReusedCount lazy materializer existing-reuse outcomes
 * @param lazyBuiltAndPublishedCount lazy materializer build outcomes
 * @param lazyConcurrentWinnerReusedCount lazy materializer concurrent-winner outcomes
 * @param lazyCachedReusedCount per-barrel cached lazy source reuse outcomes
 * @param failureReason safe internal failure reason
 */
record ResidentPrefixExpansionPlan(
        ResidentPrefixExpansionStatus status,
        int fieldId,
        AnalyzerId analyzerId,
        byte[] normalizedPrefix,
        int involvedBarrelCount,
        int usableLexiconBarrelCount,
        int residentHeapLexiconBarrelCount,
        int mandatoryLexiconBarrelCount,
        int lazyLexiconBarrelCount,
        int missingLexiconBarrelCount,
        int corruptLexiconBarrelCount,
        int unsupportedLexiconBarrelCount,
        long matchedTermCount,
        boolean hardLimitExceeded,
        int lazyExistingReusedCount,
        int lazyBuiltAndPublishedCount,
        int lazyConcurrentWinnerReusedCount,
        int lazyCachedReusedCount,
        String failureReason) {

    ResidentPrefixExpansionPlan {
        status = Objects.requireNonNull(status, "status");
        Objects.requireNonNull(normalizedPrefix, "normalizedPrefix");
        if (fieldId < -1) {
            throw new IllegalArgumentException("fieldId must be -1 or non-negative: " + fieldId);
        }
        validateNonNegative("involvedBarrelCount", involvedBarrelCount);
        validateNonNegative("usableLexiconBarrelCount", usableLexiconBarrelCount);
        validateNonNegative("residentHeapLexiconBarrelCount", residentHeapLexiconBarrelCount);
        validateNonNegative("mandatoryLexiconBarrelCount", mandatoryLexiconBarrelCount);
        validateNonNegative("lazyLexiconBarrelCount", lazyLexiconBarrelCount);
        validateNonNegative("missingLexiconBarrelCount", missingLexiconBarrelCount);
        validateNonNegative("corruptLexiconBarrelCount", corruptLexiconBarrelCount);
        validateNonNegative("unsupportedLexiconBarrelCount", unsupportedLexiconBarrelCount);
        validateNonNegative("lazyExistingReusedCount", lazyExistingReusedCount);
        validateNonNegative("lazyBuiltAndPublishedCount", lazyBuiltAndPublishedCount);
        validateNonNegative("lazyConcurrentWinnerReusedCount", lazyConcurrentWinnerReusedCount);
        validateNonNegative("lazyCachedReusedCount", lazyCachedReusedCount);
        if (matchedTermCount < 0L) {
            throw new IllegalArgumentException("matchedTermCount must be non-negative: " + matchedTermCount);
        }
        normalizedPrefix = Arrays.copyOf(normalizedPrefix, normalizedPrefix.length);
        if (failureReason == null) {
            failureReason = "";
        }
    }

    @Override
    public byte[] normalizedPrefix() {
        return Arrays.copyOf(this.normalizedPrefix, this.normalizedPrefix.length);
    }

    private static void validateNonNegative(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }
}
