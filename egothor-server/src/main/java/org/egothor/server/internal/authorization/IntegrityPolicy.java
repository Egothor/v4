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

package org.egothor.server.internal.authorization;

import java.util.List;
import java.util.Objects;

/**
 * Index-level Biba integrity policy.
 *
 * @param enabled whether this policy participates in authorization
 * @param readRule read rule
 * @param writeRule write rule
 * @param integrityLabel index integrity label
 * @param integrityRank index integrity rank
 * @param trustedIngestRequired whether write-like operations require trusted ingest context
 * @param allowedIngestProfiles allowed trusted ingest profile identifiers
 */
public record IntegrityPolicy(
        boolean enabled,
        IntegrityReadRule readRule,
        IntegrityWriteRule writeRule,
        String integrityLabel,
        int integrityRank,
        boolean trustedIngestRequired,
        List<String> allowedIngestProfiles) {

    /**
     * Creates a validated Biba integrity policy.
     */
    public IntegrityPolicy {
        readRule = Objects.requireNonNull(readRule, "readRule");
        writeRule = Objects.requireNonNull(writeRule, "writeRule");
        integrityLabel = AuthorizationValidation.validateReference(integrityLabel, "integrityLabel");
        integrityRank = AuthorizationValidation.validateNonNegativeInt(integrityRank, "integrityRank");
        allowedIngestProfiles = AuthorizationValidation.validateSortedReferences(
                allowedIngestProfiles,
                "allowedIngestProfiles",
                true);
    }

    /**
     * Returns a disabled integrity policy.
     *
     * @return disabled integrity policy
     */
    public static IntegrityPolicy disabled() {
        return new IntegrityPolicy(
                false,
                IntegrityReadRule.READ_UNRESTRICTED,
                IntegrityWriteRule.NO_WRITE_UP,
                AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID,
                0,
                false,
                List.of());
    }
}
