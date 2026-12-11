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

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable configuration for trusted reverse-proxy mTLS identity propagation.
 *
 * <p>This configuration does not enable application-level TLS or mTLS termination. EGOTHOR T17
 * accepts only bounded certificate identity evidence from a configured trusted reverse proxy. The
 * reverse proxy remains responsible for TLS termination, client certificate validation, revocation
 * policy, certificate reload, and handshake diagnostics.</p>
 *
 * <p>Instances are immutable and thread-safe. Source boundaries are exact IP literals, CIDR ranges,
 * or the literal {@code loopback}. Host names are intentionally not accepted because their
 * resolution can vary over time and would weaken startup validation.</p>
 *
 * @param enabled whether trusted proxy identity propagation is enabled
 * @param trustedSourceBoundaries trusted source boundaries for direct peer addresses
 * @param externalProviderId T6 external-evidence provider id used for certificate evidence
 */
public record EgothorTrustedProxyConfiguration(
        boolean enabled,
        List<String> trustedSourceBoundaries,
        String externalProviderId) {

    /**
     * Canonical verified header emitted by the trusted reverse proxy.
     */
    public static final String HEADER_CERT_VERIFIED = "X-Egothor-Client-Cert-Verified";

    /**
     * Canonical SHA-256 certificate fingerprint header emitted by the trusted reverse proxy.
     */
    public static final String HEADER_CERT_FINGERPRINT_SHA256 = "X-Egothor-Client-Cert-Fingerprint-Sha256";

    /**
     * Optional bounded certificate subject header emitted by the trusted reverse proxy.
     */
    public static final String HEADER_CERT_SUBJECT = "X-Egothor-Client-Cert-Subject";

    /**
     * Optional bounded certificate issuer header emitted by the trusted reverse proxy.
     */
    public static final String HEADER_CERT_ISSUER = "X-Egothor-Client-Cert-Issuer";

    /**
     * Optional bounded certificate serial header emitted by the trusted reverse proxy.
     */
    public static final String HEADER_CERT_SERIAL = "X-Egothor-Client-Cert-Serial";

    /**
     * Canonical verified header emitted by the trusted reverse proxy for normalized external
     * identity evidence.
     */
    public static final String HEADER_EXTERNAL_EVIDENCE_VERIFIED = "X-Egothor-External-Evidence-Verified";

    /**
     * Provider id for normalized external identity evidence emitted by the trusted reverse proxy.
     */
    public static final String HEADER_EXTERNAL_PROVIDER_ID = "X-Egothor-External-Provider-Id";

    /**
     * Stable external subject identifier emitted by the trusted reverse proxy.
     */
    public static final String HEADER_EXTERNAL_SUBJECT_ID = "X-Egothor-External-Subject-Id";

    /**
     * Optional normalized issuer value emitted by the trusted reverse proxy.
     */
    public static final String HEADER_EXTERNAL_ISSUER = "X-Egothor-External-Issuer";

    /**
     * Optional normalized audience value emitted by the trusted reverse proxy.
     */
    public static final String HEADER_EXTERNAL_AUDIENCE = "X-Egothor-External-Audience";

    /**
     * Optional SHA-256 digest of normalized supporting claims emitted by the trusted reverse proxy.
     */
    public static final String HEADER_EXTERNAL_CLAIMS_DIGEST = "X-Egothor-External-Claims-Sha256";

    /**
     * Required value for {@link #HEADER_CERT_VERIFIED}.
     */
    public static final String VERIFIED_SUCCESS = "SUCCESS";

    /**
     * Default T6 provider id for trusted proxy mTLS certificate evidence.
     */
    public static final String DEFAULT_EXTERNAL_PROVIDER_ID = "trusted-proxy-mtls";

    private static final int IPV4_BYTES = 4;
    private static final int IPV6_BYTES = 16;
    private static final int BITS_PER_BYTE = 8;
    private static final int MIN_IPV4_CIDR_PREFIX = 24;
    private static final int MIN_IPV6_CIDR_PREFIX = 64;

    /**
     * Creates an immutable trusted-proxy configuration.
     *
     * @param enabled whether trusted proxy mode is enabled
     * @param trustedSourceBoundaries trusted proxy direct source boundaries
     * @param externalProviderId T6 external provider id
     * @throws IllegalArgumentException if enabled configuration is incomplete or invalid
     */
    public EgothorTrustedProxyConfiguration {
        Objects.requireNonNull(trustedSourceBoundaries, "trustedSourceBoundaries");
        final ArrayList<String> boundaries = new ArrayList<>(trustedSourceBoundaries.size());
        for (final String boundary : trustedSourceBoundaries) {
            boundaries.add(validateBoundary(boundary));
        }
        if (enabled && boundaries.isEmpty()) {
            throw new IllegalArgumentException("trustedProxy.trustedSources is required when trusted proxy mode is enabled.");
        }
        trustedSourceBoundaries = List.copyOf(boundaries);
        externalProviderId = validateProviderId(
                externalProviderId == null || externalProviderId.isBlank()
                        ? DEFAULT_EXTERNAL_PROVIDER_ID
                        : externalProviderId.trim());
    }

    /**
     * Returns disabled trusted-proxy mode.
     *
     * @return disabled trusted-proxy configuration
     */
    public static EgothorTrustedProxyConfiguration disabled() {
        return new EgothorTrustedProxyConfiguration(false, List.of(), DEFAULT_EXTERNAL_PROVIDER_ID);
    }

    /**
     * Reports whether the supplied direct peer address is in a configured trusted source boundary.
     *
     * @param address direct peer address from the HTTP substrate
     * @return {@code true} when the address is trusted
     */
    public boolean trusts(final InetAddress address) {
        Objects.requireNonNull(address, "address");
        for (final String boundary : trustedSourceBoundaries) {
            if (matches(boundary, address)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns a safe summary that omits source addresses.
     *
     * @return safe trusted-proxy summary
     */
    public String safeSummary() {
        return "trustedProxyEnabled=" + enabled
                + ", trustedProxySourceCount=" + trustedSourceBoundaries.size()
                + ", trustedProxyProviderId=" + externalProviderId;
    }

    private static String validateBoundary(final String boundary) {
        if (boundary == null || boundary.isBlank()) {
            throw new IllegalArgumentException("trustedProxy.trustedSources contains a blank value.");
        }
        final String text = boundary.trim();
        if ("loopback".equals(text)) {
            return text;
        }
        final int slash = text.indexOf('/');
        if (slash >= 0) {
            if (text.indexOf('/', slash + 1) >= 0 || slash == 0 || slash == text.length() - 1) {
                throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid CIDR boundary.");
            }
            final byte[] address = parseAddress(text.substring(0, slash));
            final int prefix = parseCidrPrefix(text.substring(slash + 1));
            final int bits = address.length * BITS_PER_BYTE;
            if (prefix > bits) {
                throw new IllegalArgumentException("trustedProxy.trustedSources contains an out-of-range CIDR prefix.");
            }
            if (prefix < minimumCidrPrefix(address.length)) {
                throw new IllegalArgumentException("trustedProxy.trustedSources contains an overly broad CIDR boundary.");
            }
            return text;
        }
        parseAddress(text);
        return text;
    }

    private static boolean matches(final String boundary, final InetAddress address) {
        if ("loopback".equals(boundary)) {
            return address.isLoopbackAddress();
        }
        final int slash = boundary.indexOf('/');
        if (slash < 0) {
            final byte[] expected = parseAddress(boundary);
            final byte[] actual = address.getAddress();
            return equalBytes(expected, actual);
        }
        final byte[] expected = parseAddress(boundary.substring(0, slash));
        final byte[] actual = address.getAddress();
        if (expected.length != actual.length) {
            return false;
        }
        final int prefix = Integer.parseInt(boundary.substring(slash + 1));
        return prefixMatches(expected, actual, prefix);
    }

    private static boolean prefixMatches(final byte[] expected, final byte[] actual, final int prefixBits) {
        int remaining = prefixBits;
        for (int index = 0; index < expected.length && remaining > 0; index++) {
            final int bits = Math.min(remaining, 8);
            final int mask = 0xFF << (8 - bits);
            if (((expected[index] & 0xFF) & mask) != ((actual[index] & 0xFF) & mask)) {
                return false;
            }
            remaining -= bits;
        }
        return true;
    }

    private static boolean equalBytes(final byte[] left, final byte[] right) {
        if (left.length != right.length) {
            return false;
        }
        for (int index = 0; index < left.length; index++) {
            if (left[index] != right[index]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] parseAddress(final String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IP literal.");
        }
        final String text = value.trim();
        if (text.indexOf('%') >= 0 || text.indexOf('/') >= 0) {
            throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IP literal.");
        }
        if (text.indexOf(':') < 0) {
            return parseIpv4Literal(text);
        }
        try {
            final InetAddress address = InetAddress.ofLiteral(text);
            final byte[] bytes = address.getAddress();
            if (bytes.length != IPV6_BYTES) {
                throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IPv6 literal.");
            }
            return bytes;
        } catch (final IllegalArgumentException exception) {
            throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IP literal.", exception);
        }
    }

    private static byte[] parseIpv4Literal(final String value) {
        final byte[] bytes = new byte[IPV4_BYTES];
        int octet = 0;
        int octetValue = 0;
        int digitCount = 0;
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character == '.') {
                if (digitCount == 0 || octet >= IPV4_BYTES - 1) {
                    throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IPv4 literal.");
                }
                bytes[octet] = (byte) octetValue;
                octet++;
                octetValue = 0;
                digitCount = 0;
            } else if (character >= '0' && character <= '9') {
                octetValue = octetValue * 10 + character - '0';
                digitCount++;
                if (octetValue > 255 || digitCount > 3) {
                    throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IPv4 literal.");
                }
            } else {
                throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IPv4 literal.");
            }
        }
        if (octet != IPV4_BYTES - 1 || digitCount == 0) {
            throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid IPv4 literal.");
        }
        bytes[octet] = (byte) octetValue;
        return bytes;
    }

    private static int parseCidrPrefix(final String value) {
        int prefix = 0;
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("trustedProxy.trustedSources contains an invalid CIDR prefix.");
            }
            prefix = prefix * 10 + character - '0';
            if (prefix > IPV6_BYTES * BITS_PER_BYTE) {
                throw new IllegalArgumentException("trustedProxy.trustedSources contains an out-of-range CIDR prefix.");
            }
        }
        return prefix;
    }

    private static int minimumCidrPrefix(final int addressBytes) {
        if (addressBytes == IPV4_BYTES) {
            return MIN_IPV4_CIDR_PREFIX;
        }
        if (addressBytes == IPV6_BYTES) {
            return MIN_IPV6_CIDR_PREFIX;
        }
        throw new IllegalArgumentException("trustedProxy.trustedSources contains an unsupported IP literal.");
    }

    private static String validateProviderId(final String value) {
        if (value.length() < 3 || value.length() > 64) {
            throw new IllegalArgumentException("trustedProxy.externalProviderId must contain 3..64 characters.");
        }
        final char first = value.charAt(0);
        if (first < 'a' || first > 'z') {
            throw new IllegalArgumentException("trustedProxy.externalProviderId must start with a lowercase letter.");
        }
        for (int index = 1; index < value.length(); index++) {
            final char character = value.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new IllegalArgumentException(
                        "trustedProxy.externalProviderId may contain only lowercase letters, digits, and hyphen.");
            }
        }
        return value;
    }
}
