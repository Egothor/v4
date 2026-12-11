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

package org.egothor.server.configuration;

import java.util.Locale;
import java.util.Objects;

/**
 * Access-control posture selected for the EGOTHOR server shell.
 *
 * <p>The T3 module does not implement authentication or authorization. The access-control mode is
 * a validated configuration value that prepares later Theta milestones to distinguish development
 * shells from deployments that require real access-control integration.</p>
 */
public enum EgothorAccessControlMode {

    /**
     * Development-only posture with no production security claim.
     */
    DEVELOPMENT_INSECURE,

    /**
     * Posture requiring a later authentication and authorization implementation.
     */
    REQUIRED;

    /**
     * Parses an access-control mode from configuration text.
     *
     * @param value mode text; must not be {@code null} or blank
     * @return parsed mode
     * @throws IllegalArgumentException if the text is blank or not a supported mode
     */
    public static EgothorAccessControlMode parse(final String value) {
        Objects.requireNonNull(value, "value");
        final String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("access.mode must not be blank.");
        }
        try {
            return EgothorAccessControlMode.valueOf(normalized);
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "access.mode must be DEVELOPMENT_INSECURE or REQUIRED, but was '" + value + "'.",
                    exception);
        }
    }
}
