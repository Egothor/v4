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
 * Index-level Bell-LaPadula policy.
 *
 * @param enabled whether this policy participates in authorization
 * @param readRule read rule
 * @param writeRule write rule
 * @param compartmentRule compartment rule
 * @param classificationLabel index classification label
 * @param classificationRank index classification rank
 * @param compartments required index compartments
 */
public record ConfidentialityPolicy(
        boolean enabled,
        ConfidentialityReadRule readRule,
        ConfidentialityWriteRule writeRule,
        CompartmentRule compartmentRule,
        String classificationLabel,
        int classificationRank,
        List<String> compartments) {

    /**
     * Creates a validated Bell-LaPadula policy.
     */
    public ConfidentialityPolicy {
        readRule = Objects.requireNonNull(readRule, "readRule");
        writeRule = Objects.requireNonNull(writeRule, "writeRule");
        compartmentRule = Objects.requireNonNull(compartmentRule, "compartmentRule");
        classificationLabel = AuthorizationValidation.validateReference(classificationLabel, "classificationLabel");
        classificationRank = AuthorizationValidation.validateNonNegativeInt(
                classificationRank,
                "classificationRank");
        compartments = AuthorizationValidation.validateSortedReferences(compartments, "compartments", true);
    }

    /**
     * Returns a disabled confidentiality policy.
     *
     * @return disabled confidentiality policy
     */
    public static ConfidentialityPolicy disabled() {
        return new ConfidentialityPolicy(
                false,
                ConfidentialityReadRule.NO_READ_UP,
                ConfidentialityWriteRule.NO_WRITE_DOWN,
                CompartmentRule.REQUIRE_ALL,
                AuthorizationLevelRegistry.ANONYMOUS_LEVEL_ID,
                0,
                List.of());
    }
}
