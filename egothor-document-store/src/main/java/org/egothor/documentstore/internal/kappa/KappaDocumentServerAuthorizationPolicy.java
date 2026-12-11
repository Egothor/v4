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

import java.util.Objects;
import org.egothor.documentstore.security.BellLaPadulaPolicy;
import org.egothor.documentstore.security.BibaPolicy;

/**
 * Selected internal policy context for one K11d operation authorization check.
 *
 * @param requireStoredLabels whether durable stored labels are mandatory for target evaluation
 * @param bellLaPadulaPolicy selected confidentiality policy semantics
 * @param bibaPolicy selected integrity policy semantics
 * @param sourceClassificationRank source-material classification rank for selected write policies
 * @param governanceOperationsAllowed whether governance-sensitive operation kinds may proceed
 * @param indexFromSourceMutationCheckRequired whether index-from-source also performs mutation checks
 */
record KappaDocumentServerAuthorizationPolicy(
        boolean requireStoredLabels,
        BellLaPadulaPolicy bellLaPadulaPolicy,
        BibaPolicy bibaPolicy,
        Integer sourceClassificationRank,
        boolean governanceOperationsAllowed,
        boolean indexFromSourceMutationCheckRequired) {

    KappaDocumentServerAuthorizationPolicy {
        bellLaPadulaPolicy = Objects.requireNonNull(bellLaPadulaPolicy, "bellLaPadulaPolicy");
        bibaPolicy = Objects.requireNonNull(bibaPolicy, "bibaPolicy");
        if (sourceClassificationRank != null && sourceClassificationRank < 0) {
            throw new IllegalArgumentException("sourceClassificationRank must be non-negative when supplied.");
        }
        if (!requireStoredLabels && hasRegulatedRequirement(
                bellLaPadulaPolicy,
                bibaPolicy,
                sourceClassificationRank,
                governanceOperationsAllowed,
                indexFromSourceMutationCheckRequired)) {
            throw new IllegalArgumentException(
                    "Stored labels must be required when regulated policy axes or operation extras are enabled.");
        }
    }

    static KappaDocumentServerAuthorizationPolicy ordinary() {
        return new KappaDocumentServerAuthorizationPolicy(
                false,
                BellLaPadulaPolicy.disabled(),
                BibaPolicy.disabled(),
                null,
                false,
                false);
    }

    static KappaDocumentServerAuthorizationPolicy regulated(
            final BellLaPadulaPolicy bellLaPadulaPolicy,
            final BibaPolicy bibaPolicy,
            final Integer sourceClassificationRank,
            final boolean governanceOperationsAllowed,
            final boolean indexFromSourceMutationCheckRequired) {
        return new KappaDocumentServerAuthorizationPolicy(
                true,
                bellLaPadulaPolicy,
                bibaPolicy,
                sourceClassificationRank,
                governanceOperationsAllowed,
                indexFromSourceMutationCheckRequired);
    }

    private static boolean hasRegulatedRequirement(
            final BellLaPadulaPolicy bellLaPadulaPolicy,
            final BibaPolicy bibaPolicy,
            final Integer sourceClassificationRank,
            final boolean governanceOperationsAllowed,
            final boolean indexFromSourceMutationCheckRequired) {
        return bellLaPadulaPolicy.enabled()
                || bibaPolicy.enabled()
                || sourceClassificationRank != null
                || governanceOperationsAllowed
                || indexFromSourceMutationCheckRequired;
    }
}
