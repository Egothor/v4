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

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable browser-session policy for local username/password/TOTP login.
 *
 * <p>The configuration controls only opaque browser-session cookies issued by the server after a
 * successful local MFA login. It does not configure API-key authentication, trusted reverse-proxy
 * evidence, external identity protocols, or frontend storage. Instances are immutable and
 * thread-safe.</p>
 *
 * @param enabled whether local browser-session login is enabled
 * @param sessionLifetime cookie and server-side session lifetime
 * @param maxSessions maximum number of in-memory browser sessions retained by this single-node
 *        server process
 * @param sameSite cookie {@code SameSite} value
 * @param secureCookies whether issued cookies carry the {@code Secure} attribute
 */
public record EgothorBrowserSessionConfiguration(
        boolean enabled,
        Duration sessionLifetime,
        int maxSessions,
        String sameSite,
        boolean secureCookies) {

    /**
     * Default browser-session lifetime.
     */
    public static final Duration DEFAULT_SESSION_LIFETIME = Duration.ofDays(3);

    /**
     * Minimum accepted browser-session lifetime.
     */
    public static final Duration MIN_SESSION_LIFETIME = Duration.ofMinutes(15);

    /**
     * Maximum accepted browser-session lifetime.
     */
    public static final Duration MAX_SESSION_LIFETIME = Duration.ofDays(14);

    /**
     * Default maximum in-memory browser-session count.
     */
    public static final int DEFAULT_MAX_SESSIONS = 4096;

    private static final int MIN_MAX_SESSIONS = 16;
    private static final int MAX_MAX_SESSIONS = 262_144;

    /**
     * Creates a validated browser-session configuration.
     */
    public EgothorBrowserSessionConfiguration {
        sessionLifetime = Objects.requireNonNull(sessionLifetime, "sessionLifetime");
        if (sessionLifetime.compareTo(MIN_SESSION_LIFETIME) < 0
                || sessionLifetime.compareTo(MAX_SESSION_LIFETIME) > 0) {
            throw new IllegalArgumentException("browserSession.lifetimeSeconds must be between 900 and 1209600.");
        }
        if (maxSessions < MIN_MAX_SESSIONS || maxSessions > MAX_MAX_SESSIONS) {
            throw new IllegalArgumentException("browserSession.maxSessions must be between 16 and 262144.");
        }
        sameSite = validateSameSite(sameSite);
    }

    /**
     * Returns the default policy for the supplied runtime mode.
     *
     * @param runtimeMode server runtime mode
     * @return default browser-session policy
     */
    public static EgothorBrowserSessionConfiguration defaults(final EgothorServerRuntimeMode runtimeMode) {
        final boolean secure = Objects.requireNonNull(runtimeMode, "runtimeMode") == EgothorServerRuntimeMode.PRODUCTION;
        return new EgothorBrowserSessionConfiguration(
                true,
                DEFAULT_SESSION_LIFETIME,
                DEFAULT_MAX_SESSIONS,
                "Lax",
                secure);
    }

    /**
     * Returns a safe operational summary that excludes cookie values and credential material.
     *
     * @return safe operational summary
     */
    public String safeSummary() {
        return "browserSession.enabled=" + enabled
                + ", browserSession.lifetimeSeconds=" + sessionLifetime.toSeconds()
                + ", browserSession.maxSessions=" + maxSessions
                + ", browserSession.sameSite=" + sameSite
                + ", browserSession.secureCookies=" + secureCookies;
    }

    private static String validateSameSite(final String value) {
        final String text = Objects.requireNonNull(value, "sameSite").trim();
        if (text.isBlank()) {
            throw new IllegalArgumentException("browserSession.sameSite must not be blank.");
        }
        final String normalized = text.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "lax" -> "Lax";
            case "strict" -> "Strict";
            default -> throw new IllegalArgumentException("browserSession.sameSite must be Lax or Strict.");
        };
    }
}
