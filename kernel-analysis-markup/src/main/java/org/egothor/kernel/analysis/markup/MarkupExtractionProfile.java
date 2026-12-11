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

package org.egothor.kernel.analysis.markup;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Immutable behavior profile for baseline markup extraction.
 *
 * <p>The profile is not an analyzer identity by itself and must not be used as a term-hash
 * preimage. It provides deterministic identity evidence for future analyzer descriptor integration.
 * Any extraction option that changes emitted bytes, field/value boundaries, zones, or positions
 * must be represented here or in a future descriptor before parser behavior is used for indexing.</p>
 *
 * @param extractorKind stable extractor kind
 * @param extractorVersion stable extractor behavior version
 * @param resourceLimits resource limits
 * @param malformedInputPolicy malformed-input policy
 * @param emitSourceOffsets whether source offsets are emitted when available
 * @param emitZones whether source zones are emitted when available
 * @param options additional stable behavior-affecting options, bounded to a small fixed count
 */
public record MarkupExtractionProfile(
        String extractorKind,
        String extractorVersion,
        MarkupResourceLimits resourceLimits,
        MarkupMalformedInputPolicy malformedInputPolicy,
        boolean emitSourceOffsets,
        boolean emitZones,
        Map<String, String> options) {

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final int MAX_OPTION_COUNT = 64;

    /**
     * Creates an extraction profile.
     *
     * @param extractorKind stable extractor kind
     * @param extractorVersion stable extractor behavior version
     * @param resourceLimits resource limits
     * @param malformedInputPolicy malformed-input policy
     * @param emitSourceOffsets whether source offsets are emitted when available
     * @param emitZones whether source zones are emitted when available
     * @param options additional stable behavior-affecting options
     * @throws NullPointerException if a required value is {@code null}
     * @throws IllegalArgumentException if text values or option keys/values are unsafe, or too many
     *         behavior-affecting options are supplied
     */
    public MarkupExtractionProfile {
        extractorKind = MarkupText.requireStableText(extractorKind, "extractorKind");
        extractorVersion = MarkupText.requireStableText(extractorVersion, "extractorVersion");
        resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
        malformedInputPolicy = Objects.requireNonNull(malformedInputPolicy, "malformedInputPolicy");
        options = copyOptions(options);
    }

    /**
     * Creates a strict profile using default resource limits and no additional options.
     *
     * @param extractorKind stable extractor kind
     * @param extractorVersion stable extractor behavior version
     * @return strict extraction profile
     */
    public static MarkupExtractionProfile strictDefaults(
            final String extractorKind,
            final String extractorVersion) {
        return new MarkupExtractionProfile(
                extractorKind,
                extractorVersion,
                MarkupResourceLimits.defaults(),
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                false,
                true,
                Map.of());
    }

    /**
     * Computes deterministic identity evidence for this extraction profile.
     *
     * <p>The returned value is a SHA-256 fingerprint over stable profile fields and sorted option
     * keys. It is intended for descriptor integration and diagnostics. It is not a replacement for
     * the target index analyzer identity used by term hashing.</p>
     *
     * @return lowercase {@code sha256:<hex>} profile fingerprint
     */
    public String identityFingerprint() {
        final MessageDigest digest = newSha256();
        update(digest, this.extractorKind);
        update(digest, this.extractorVersion);
        update(digest, Long.toString(this.resourceLimits.maxInputBytes()));
        update(digest, Integer.toString(this.resourceLimits.maxExtractedChars()));
        update(digest, Integer.toString(this.resourceLimits.maxFieldValueCount()));
        update(digest, Integer.toString(this.resourceLimits.maxFieldValueChars()));
        update(digest, Integer.toString(this.resourceLimits.maxNestingDepth()));
        update(digest, Integer.toString(this.resourceLimits.maxZoneCount()));
        update(digest, Integer.toString(this.resourceLimits.maxDiagnostics()));
        update(digest, Integer.toString(this.resourceLimits.maxMalformedRecoveryEvents()));
        update(digest, Integer.toString(this.resourceLimits.maxEntityExpansionChars()));
        update(digest, this.malformedInputPolicy.name());
        update(digest, Boolean.toString(this.emitSourceOffsets));
        update(digest, Boolean.toString(this.emitZones));
        for (Map.Entry<String, String> entry : new TreeMap<>(this.options).entrySet()) {
            update(digest, entry.getKey());
            update(digest, entry.getValue());
        }
        return "sha256:" + toHex(digest.digest());
    }

    private static Map<String, String> copyOptions(final Map<String, String> options) {
        final Map<String, String> source = Objects.requireNonNull(options, "options");
        if (source.size() > MAX_OPTION_COUNT) {
            throw new IllegalArgumentException("options must contain at most " + MAX_OPTION_COUNT + " entries.");
        }
        final TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : source.entrySet()) {
            final String key = MarkupText.requireStableText(entry.getKey(), "option key");
            final String value = MarkupText.requireStableText(entry.getValue(), "option value");
            sorted.put(key, value);
        }
        return Map.copyOf(sorted);
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private static void update(final MessageDigest digest, final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update((byte) (bytes.length >>> 24));
        digest.update((byte) (bytes.length >>> 16));
        digest.update((byte) (bytes.length >>> 8));
        digest.update((byte) bytes.length);
        digest.update(bytes);
    }

    private static String toHex(final byte[] bytes) {
        final char[] output = new char[bytes.length * 2];
        for (int index = 0; index < bytes.length; index++) {
            final int value = bytes[index] & 0xff;
            output[index * 2] = HEX[value >>> 4];
            output[index * 2 + 1] = HEX[value & 0x0f];
        }
        return new String(output);
    }
}
