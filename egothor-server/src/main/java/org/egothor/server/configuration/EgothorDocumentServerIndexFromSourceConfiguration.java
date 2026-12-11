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

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

/**
 * Backend document-server index-from-source route configuration.
 *
 * <p>The configuration is immutable and thread-safe. It identifies only a deployment-configured
 * document-server HTTP endpoint and bounded client limits. It intentionally carries no
 * document-server storage root, audit path, catalog path, source-store domain path, or Kappa
 * runtime ownership because source-key storage and source disclosure belong to the separate
 * {@code egothor-document-server} process.</p>
 *
 * @param enabled whether the backend index-from-source route is enabled
 * @param baseUri configured {@code egothor-document-server} base URI
 * @param connectTimeout maximum TCP/connect establishment duration
 * @param requestTimeout maximum per-request duration
 * @param maxRequestBytes maximum JSON request body bytes sent to document server
 * @param maxResponseBytes maximum JSON response body bytes accepted from document server
 */
public record EgothorDocumentServerIndexFromSourceConfiguration(
        boolean enabled,
        URI baseUri,
        Duration connectTimeout,
        Duration requestTimeout,
        int maxRequestBytes,
        int maxResponseBytes) {

    private static final URI DISABLED_URI = URI.create("http://127.0.0.1/");

    /**
     * Creates a validated remote document-server route configuration.
     *
     * @throws IllegalArgumentException if enabled configuration lacks a safe endpoint or bounds
     */
    public EgothorDocumentServerIndexFromSourceConfiguration {
        if (enabled) {
            baseUri = requireBaseUri(baseUri);
            connectTimeout = requireDuration(connectTimeout, "connectTimeout", Duration.ofSeconds(30L));
            requestTimeout = requireDuration(requestTimeout, "requestTimeout", Duration.ofSeconds(60L));
            maxRequestBytes = requirePositive(maxRequestBytes, "maxRequestBytes", 256 * 1024);
            maxResponseBytes = requirePositive(maxResponseBytes, "maxResponseBytes", 2 * 1024 * 1024);
        } else {
            baseUri = DISABLED_URI;
            connectTimeout = Duration.ofMillis(1L);
            requestTimeout = Duration.ofMillis(1L);
            maxRequestBytes = 1;
            maxResponseBytes = 1;
        }
    }

    /**
     * Returns a disabled route configuration.
     *
     * @return disabled configuration
     */
    public static EgothorDocumentServerIndexFromSourceConfiguration disabled() {
        return new EgothorDocumentServerIndexFromSourceConfiguration(
                false,
                null,
                null,
                null,
                0,
                0);
    }

    /**
     * Returns a diagnostic summary that omits the concrete endpoint.
     *
     * @return safe configuration summary
     */
    public String safeSummary() {
        return "documentServerIndexFromSourceEnabled=" + enabled
                + ", documentServerIndexFromSourceEndpointConfigured=" + enabled;
    }

    private static URI requireBaseUri(final URI value) {
        final URI uri = Objects.requireNonNull(value, "baseUri").normalize();
        final String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("document-server endpoint scheme is unsupported.");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("document-server endpoint host is required.");
        }
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("document-server endpoint must not contain user info, query, or fragment.");
        }
        return uri;
    }

    private static Duration requireDuration(final Duration value, final String name, final Duration maximum) {
        final Duration duration = Objects.requireNonNull(value, name);
        if (duration.isZero() || duration.isNegative() || duration.compareTo(maximum) > 0) {
            throw new IllegalArgumentException(name + " is outside the supported bound.");
        }
        return duration;
    }

    private static int requirePositive(final int value, final String name, final int maximum) {
        if (value < 1 || value > maximum) {
            throw new IllegalArgumentException(name + " is outside the supported bound.");
        }
        return value;
    }
}
