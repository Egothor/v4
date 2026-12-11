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

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable configuration for the bounded HTML baseline extractor.
 *
 * <p>The extractor is a search-oriented baseline, not a browser-grade HTML5 parser. It recognizes
 * selected structural tags, visible text, title, headings, links, image alternative text, metadata,
 * tables, code/preformatted text, and bounded entity references. It never executes JavaScript,
 * interprets CSS, fetches external resources, builds a DOM, implements form semantics, or claims
 * rendering equivalence.</p>
 *
 * <p>The configuration is immutable and thread-safe. Extraction choices in this configuration are
 * analyzer-identity relevant when HTML extraction is integrated into analyzer descriptors later:
 * extractor version, zone mapping, metadata policy, entity policy, charset policy, malformed-input
 * policy, whitespace behavior, and resource-limit-affecting options must be represented in the
 * eventual analyzer descriptor. This class does not compute {@code AnalyzerId} and does not change
 * term hashing.</p>
 *
 * @param resourceLimits common markup resource limits
 * @param malformedInputPolicy malformed-input policy
 * @param zoneMappings zone-to-field mappings
 * @param includeMetaDescription whether meta description is emitted
 * @param includeMetaKeywords whether meta keywords are emitted
 * @param charsetConflictPolicy byte-input conflict policy
 * @param defaultCharsetName fallback charset name
 * @param maxTagNameChars maximum tag-name characters
 * @param maxTagChars maximum complete tag characters
 * @param maxAttributesPerTag maximum attributes per tag
 * @param maxAttributeNameChars maximum attribute-name characters
 * @param maxAttributeValueChars maximum attribute-value characters
 * @param maxEntityNameChars maximum entity/reference body characters
 * @param maxOpenElementDepth maximum open element depth
 * @param maxSkippedRawTextChars maximum skipped script/style/template characters
 * @param maxCharsetRestarts maximum charset restarts
 * @param maxMetadataChars maximum characters emitted from one metadata field
 */
public record HtmlMarkupExtractionConfig(
        MarkupResourceLimits resourceLimits,
        MarkupMalformedInputPolicy malformedInputPolicy,
        List<HtmlZoneFieldMapping> zoneMappings,
        boolean includeMetaDescription,
        boolean includeMetaKeywords,
        HtmlCharsetConflictPolicy charsetConflictPolicy,
        String defaultCharsetName,
        int maxTagNameChars,
        int maxTagChars,
        int maxAttributesPerTag,
        int maxAttributeNameChars,
        int maxAttributeValueChars,
        int maxEntityNameChars,
        int maxOpenElementDepth,
        int maxSkippedRawTextChars,
        int maxCharsetRestarts,
        int maxMetadataChars) {

    private static final int HTML_EXTRACTOR_VERSION = 2;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /**
     * Creates an HTML extraction configuration.
     *
     * @param resourceLimits common markup limits
     * @param malformedInputPolicy malformed-input policy
     * @param zoneMappings zone mappings
     * @param includeMetaDescription whether meta description is emitted
     * @param includeMetaKeywords whether meta keywords are emitted
     * @param charsetConflictPolicy charset conflict policy
     * @param defaultCharsetName fallback charset name
     * @param maxTagNameChars maximum tag-name characters
     * @param maxTagChars maximum tag characters
     * @param maxAttributesPerTag maximum attributes per tag
     * @param maxAttributeNameChars maximum attribute-name characters
     * @param maxAttributeValueChars maximum attribute-value characters
     * @param maxEntityNameChars maximum entity/reference body characters
     * @param maxOpenElementDepth maximum open element depth
     * @param maxSkippedRawTextChars maximum skipped raw-text section characters
     * @param maxCharsetRestarts maximum charset restarts
     * @param maxMetadataChars maximum metadata characters
     * @throws NullPointerException if a reference argument or mapping is {@code null}
     * @throws IllegalArgumentException if a positive limit is not positive, restart limit is
     *         negative, or the fallback charset name is unsafe
     */
    public HtmlMarkupExtractionConfig {
        resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
        malformedInputPolicy = Objects.requireNonNull(malformedInputPolicy, "malformedInputPolicy");
        zoneMappings = copyMappings(zoneMappings);
        charsetConflictPolicy = Objects.requireNonNull(charsetConflictPolicy, "charsetConflictPolicy");
        defaultCharsetName = MarkupText.requireStableText(defaultCharsetName, "defaultCharsetName");
        validateCharsetName(defaultCharsetName);
        requirePositive(maxTagNameChars, "maxTagNameChars");
        requirePositive(maxTagChars, "maxTagChars");
        requirePositive(maxAttributesPerTag, "maxAttributesPerTag");
        requirePositive(maxAttributeNameChars, "maxAttributeNameChars");
        requirePositive(maxAttributeValueChars, "maxAttributeValueChars");
        requirePositive(maxEntityNameChars, "maxEntityNameChars");
        requirePositive(maxOpenElementDepth, "maxOpenElementDepth");
        requirePositive(maxSkippedRawTextChars, "maxSkippedRawTextChars");
        requireNonNegative(maxCharsetRestarts, "maxCharsetRestarts");
        requirePositive(maxMetadataChars, "maxMetadataChars");
    }

    /**
     * Returns conservative defaults for search-oriented HTML extraction.
     *
     * @return default HTML extraction configuration
     */
    public static HtmlMarkupExtractionConfig defaults() {
        return new HtmlMarkupExtractionConfig(
                MarkupResourceLimits.defaults(),
                MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                HtmlZoneFieldMapping.defaults(),
                true,
                true,
                HtmlCharsetConflictPolicy.PREFER_DECLARED_CHARSET,
                "UTF-8",
                64,
                4_096,
                128,
                64,
                4_096,
                64,
                128,
                262_144,
                3,
                4_096);
    }

    /**
     * Returns a strict fail-closed configuration with otherwise default limits and mappings.
     *
     * @return strict HTML extraction configuration
     */
    public static HtmlMarkupExtractionConfig strictDefaults() {
        final HtmlMarkupExtractionConfig defaults = defaults();
        return new HtmlMarkupExtractionConfig(
                defaults.resourceLimits,
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                defaults.zoneMappings,
                defaults.includeMetaDescription,
                defaults.includeMetaKeywords,
                defaults.charsetConflictPolicy,
                defaults.defaultCharsetName,
                defaults.maxTagNameChars,
                defaults.maxTagChars,
                defaults.maxAttributesPerTag,
                defaults.maxAttributeNameChars,
                defaults.maxAttributeValueChars,
                defaults.maxEntityNameChars,
                defaults.maxOpenElementDepth,
                defaults.maxSkippedRawTextChars,
                defaults.maxCharsetRestarts,
                defaults.maxMetadataChars);
    }

    /**
     * Creates deterministic profile evidence for future analyzer descriptor integration.
     *
     * @return markup extraction profile for this HTML configuration
     */
    public MarkupExtractionProfile profile() {
        return new MarkupExtractionProfile(
                "html",
                Integer.toString(HTML_EXTRACTOR_VERSION),
                this.resourceLimits,
                this.malformedInputPolicy,
                false,
                true,
                Map.ofEntries(
                        Map.entry("charsetConflictPolicy", this.charsetConflictPolicy.name()),
                        Map.entry("defaultCharsetName", this.defaultCharsetName),
                        Map.entry("zoneMappingsFingerprint", zoneMappingsFingerprint(this.zoneMappings)),
                        Map.entry("includeMetaDescription", Boolean.toString(this.includeMetaDescription)),
                        Map.entry("includeMetaKeywords", Boolean.toString(this.includeMetaKeywords)),
                        Map.entry("maxTagNameChars", Integer.toString(this.maxTagNameChars)),
                        Map.entry("maxTagChars", Integer.toString(this.maxTagChars)),
                        Map.entry("maxAttributesPerTag", Integer.toString(this.maxAttributesPerTag)),
                        Map.entry("maxAttributeNameChars", Integer.toString(this.maxAttributeNameChars)),
                        Map.entry("maxAttributeValueChars", Integer.toString(this.maxAttributeValueChars)),
                        Map.entry("maxEntityNameChars", Integer.toString(this.maxEntityNameChars)),
                        Map.entry("maxOpenElementDepth", Integer.toString(this.maxOpenElementDepth)),
                        Map.entry("maxSkippedRawTextChars", Integer.toString(this.maxSkippedRawTextChars)),
                        Map.entry("maxCharsetRestarts", Integer.toString(this.maxCharsetRestarts)),
                        Map.entry("maxMetadataChars", Integer.toString(this.maxMetadataChars))));
    }

    private static List<HtmlZoneFieldMapping> copyMappings(final List<HtmlZoneFieldMapping> mappings) {
        final List<HtmlZoneFieldMapping> source = Objects.requireNonNull(mappings, "zoneMappings");
        if (source.isEmpty()) {
            throw new IllegalArgumentException("zoneMappings must not be empty.");
        }
        final ArrayList<HtmlZoneFieldMapping> copied = new ArrayList<>(source.size());
        for (HtmlZoneFieldMapping mapping : source) {
            copied.add(Objects.requireNonNull(mapping, "zone mapping"));
        }
        return List.copyOf(copied);
    }

    private static void requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }

    private static void requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
    }

    private static void validateCharsetName(final String charsetName) {
        try {
            Charset.forName(charsetName);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("defaultCharsetName is not supported by the JDK: " + charsetName, exception);
        }
    }

    private static String zoneMappingsFingerprint(final List<HtmlZoneFieldMapping> mappings) {
        final MessageDigest digest = newSha256();
        for (HtmlZoneFieldMapping mapping : mappings) {
            update(digest, mapping.zoneKind().name());
            for (String fieldName : mapping.fieldNames()) {
                update(digest, fieldName);
            }
        }
        return "sha256:" + toHex(digest.digest());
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
