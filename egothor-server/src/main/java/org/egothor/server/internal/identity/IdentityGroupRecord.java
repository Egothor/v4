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

package org.egothor.server.internal.identity;

import java.util.Map;

/**
 * Local group record. Membership is stored on subjects rather than on groups.
 *
 * @param groupId stable group identifier
 * @param enabled whether the group may authorize enabled subjects
 * @param displayName redacted human display name
 * @param description optional redacted description
 * @param extensionAttributes safe non-critical extension attributes
 */
public record IdentityGroupRecord(
        String groupId,
        boolean enabled,
        String displayName,
        String description,
        Map<String, String> extensionAttributes) {

    /**
     * Creates a validated local group record.
     */
    public IdentityGroupRecord {
        groupId = IdentityValidation.validateMachineId(groupId, "groupId");
        displayName = IdentityValidation.validateDisplayName(displayName, "displayName");
        description = IdentityValidation.validateOptionalText(description, "description", 512);
        extensionAttributes = IdentityValidation.validateExtensionAttributes(extensionAttributes);
    }

    IdentityGroupRecord withEnabled(final boolean nextEnabled) {
        return new IdentityGroupRecord(groupId, nextEnabled, displayName, description, extensionAttributes);
    }

    @Override
    public String toString() {
        return "IdentityGroupRecord[groupId=" + groupId
                + ",enabled=" + enabled
                + ",displayName=<redacted>"
                + ",extensionAttributeCount=" + extensionAttributes.size() + "]";
    }
}
