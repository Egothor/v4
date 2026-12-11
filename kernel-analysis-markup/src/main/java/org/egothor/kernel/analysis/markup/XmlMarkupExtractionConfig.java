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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable configuration for the JDK StAX XML baseline extractor.
 *
 * <p>The configuration defines root-anchored subtree mappings from XML element paths to document
 * field values. It supports plain element segments, {@code *}, {@code **}, and the escaping rules
 * implemented by {@link XmlPathPattern}. The extractor emits one document-level value per target
 * field. Attribute extraction, per-matching-element values, XPath, DOM node sets, schema
 * validation, namespace URI matching, DTD extraction, and generated HTML parsing are outside E2e
 * scope.</p>
 *
 * <p>All options that can affect emitted bytes, field/value boundaries, zones, or position-relevant
 * text are analyzer-identity relevant when XML extraction is integrated with indexing. The
 * {@link #identityFingerprint()} method is deterministic descriptor evidence only; it is not an
 * {@code AnalyzerId} and must not replace the target index analyzer identity used for term
 * hashing.</p>
 *
 * <p>Instances are immutable and thread-safe. They do not own parser instances or mutable
 * workspaces.</p>
 *
 * @param mappings ordered XML path-to-field mappings
 * @param namespacePolicy namespace matching policy
 * @param textNodePolicy XML text node policy
 * @param whitespacePolicy XML text aggregation whitespace policy
 * @param unmatchedTextPolicy unmatched text policy
 * @param resourceLimits extraction resource limits
 * @param maxMappingCount maximum accepted mapping count
 * @param maxMatchesPerTextChunk maximum mapping matches accepted for one parser text event
 */
public record XmlMarkupExtractionConfig(
        List<XmlMarkupFieldMapping> mappings,
        XmlNamespacePolicy namespacePolicy,
        XmlTextNodePolicy textNodePolicy,
        XmlWhitespacePolicy whitespacePolicy,
        XmlUnmatchedTextPolicy unmatchedTextPolicy,
        MarkupResourceLimits resourceLimits,
        int maxMappingCount,
        int maxMatchesPerTextChunk) {

    /**
     * Stable extractor kind used in generated {@link MarkupExtractionProfile} values.
     */
    public static final String EXTRACTOR_KIND = "xml-stax-baseline";

    /**
     * Stable E2e extractor behavior version.
     */
    public static final String EXTRACTOR_VERSION = "1";

    private static final int DEFAULT_MAX_MAPPING_COUNT = 128;
    private static final int DEFAULT_MAX_MATCHES_PER_TEXT_CHUNK = 128;
    private static final int HARD_MAX_MAPPING_COUNT = 1_024;
    private static final int HARD_MAX_MATCHES_PER_TEXT_CHUNK = 4_096;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /**
     * Creates an XML extraction configuration.
     *
     * @param mappings ordered XML path-to-field mappings
     * @param namespacePolicy namespace matching policy
     * @param textNodePolicy XML text node policy
     * @param whitespacePolicy XML text aggregation whitespace policy
     * @param unmatchedTextPolicy unmatched text policy
     * @param resourceLimits extraction resource limits
     * @param maxMappingCount maximum accepted mapping count
     * @param maxMatchesPerTextChunk maximum mapping matches accepted for one text event
     * @throws NullPointerException if a required argument or mapping element is {@code null}
     * @throws IllegalArgumentException if mapping counts or policy combinations are unsupported
     */
    public XmlMarkupExtractionConfig {
        final List<XmlMarkupFieldMapping> sourceMappings = Objects.requireNonNull(mappings, "mappings");
        namespacePolicy = Objects.requireNonNull(namespacePolicy, "namespacePolicy");
        textNodePolicy = Objects.requireNonNull(textNodePolicy, "textNodePolicy");
        whitespacePolicy = Objects.requireNonNull(whitespacePolicy, "whitespacePolicy");
        unmatchedTextPolicy = Objects.requireNonNull(unmatchedTextPolicy, "unmatchedTextPolicy");
        resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
        requireRange(maxMappingCount, "maxMappingCount", 1, HARD_MAX_MAPPING_COUNT);
        requireRange(maxMatchesPerTextChunk, "maxMatchesPerTextChunk", 1, HARD_MAX_MATCHES_PER_TEXT_CHUNK);
        if (sourceMappings.isEmpty()) {
            throw new IllegalArgumentException("XML extraction requires at least one field mapping.");
        }
        if (sourceMappings.size() > maxMappingCount) {
            throw new IllegalArgumentException("XML field mapping count exceeds maxMappingCount.");
        }
        if (namespacePolicy != XmlNamespacePolicy.IGNORE_NAMESPACES) {
            throw new IllegalArgumentException("Only IGNORE_NAMESPACES is supported in E2e.");
        }
        if (textNodePolicy != XmlTextNodePolicy.TEXT_AND_CDATA) {
            throw new IllegalArgumentException("Only TEXT_AND_CDATA is supported in E2e.");
        }
        if (whitespacePolicy != XmlWhitespacePolicy.BOUNDARY_SAFE) {
            throw new IllegalArgumentException("Only BOUNDARY_SAFE whitespace handling is supported in E2e.");
        }
        if (unmatchedTextPolicy != XmlUnmatchedTextPolicy.DROP_UNMATCHED) {
            throw new IllegalArgumentException("Only DROP_UNMATCHED unmatched text handling is supported in E2e.");
        }
        final ArrayList<XmlMarkupFieldMapping> copiedMappings = new ArrayList<>(sourceMappings.size());
        final HashSet<String> targetFields = new HashSet<>();
        for (XmlMarkupFieldMapping mapping : sourceMappings) {
            final XmlMarkupFieldMapping checkedMapping = Objects.requireNonNull(mapping, "mappings element");
            copiedMappings.add(checkedMapping);
            targetFields.add(checkedMapping.targetFieldName());
        }
        if (targetFields.size() > resourceLimits.maxFieldValueCount()) {
            throw new IllegalArgumentException("XML target field count exceeds maxFieldValueCount.");
        }
        mappings = List.copyOf(copiedMappings);
    }

    /**
     * Creates a strict default XML extraction configuration.
     *
     * @param mappings ordered XML path-to-field mappings
     * @return XML extraction configuration with default limits and E2e policies
     */
    public static XmlMarkupExtractionConfig defaults(final List<XmlMarkupFieldMapping> mappings) {
        return new XmlMarkupExtractionConfig(
                mappings,
                XmlNamespacePolicy.IGNORE_NAMESPACES,
                XmlTextNodePolicy.TEXT_AND_CDATA,
                XmlWhitespacePolicy.BOUNDARY_SAFE,
                XmlUnmatchedTextPolicy.DROP_UNMATCHED,
                MarkupResourceLimits.defaults(),
                DEFAULT_MAX_MAPPING_COUNT,
                DEFAULT_MAX_MATCHES_PER_TEXT_CHUNK);
    }

    /**
     * Creates the matching markup extraction profile for this XML configuration.
     *
     * @return immutable markup extraction profile
     */
    public MarkupExtractionProfile toMarkupExtractionProfile() {
        return new MarkupExtractionProfile(
                EXTRACTOR_KIND,
                EXTRACTOR_VERSION,
                this.resourceLimits,
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                false,
                true,
                Map.of(
                        "xml.config.fingerprint", identityFingerprint(),
                        "xml.namespacePolicy", this.namespacePolicy.name(),
                        "xml.textNodePolicy", this.textNodePolicy.name(),
                        "xml.whitespacePolicy", this.whitespacePolicy.name(),
                        "xml.unmatchedTextPolicy", this.unmatchedTextPolicy.name()));
    }

    /**
     * Computes deterministic identity evidence for this XML extraction configuration.
     *
     * @return lowercase {@code sha256:<hex>} configuration fingerprint
     */
    public String identityFingerprint() {
        final MessageDigest digest = newSha256();
        update(digest, EXTRACTOR_KIND);
        update(digest, EXTRACTOR_VERSION);
        update(digest, Long.toString(this.resourceLimits.maxInputBytes()));
        update(digest, Integer.toString(this.resourceLimits.maxExtractedChars()));
        update(digest, Integer.toString(this.resourceLimits.maxFieldValueCount()));
        update(digest, Integer.toString(this.resourceLimits.maxFieldValueChars()));
        update(digest, Integer.toString(this.resourceLimits.maxNestingDepth()));
        update(digest, Integer.toString(this.resourceLimits.maxZoneCount()));
        update(digest, Integer.toString(this.resourceLimits.maxDiagnostics()));
        update(digest, Integer.toString(this.resourceLimits.maxMalformedRecoveryEvents()));
        update(digest, Integer.toString(this.resourceLimits.maxEntityExpansionChars()));
        update(digest, this.namespacePolicy.name());
        update(digest, this.textNodePolicy.name());
        update(digest, this.whitespacePolicy.name());
        update(digest, this.unmatchedTextPolicy.name());
        update(digest, Integer.toString(this.maxMappingCount));
        update(digest, Integer.toString(this.maxMatchesPerTextChunk));
        for (XmlMarkupFieldMapping mapping : this.mappings) {
            update(digest, mapping.pathPattern().canonical());
            update(digest, mapping.targetFieldName());
        }
        return "sha256:" + toHex(digest.digest());
    }

    private static void requireRange(
            final int value,
            final String name,
            final int minInclusive,
            final int maxInclusive) {
        if (value < minInclusive || value > maxInclusive) {
            throw new IllegalArgumentException(name + " must be in range "
                    + minInclusive + ".." + maxInclusive + ": " + value);
        }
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
