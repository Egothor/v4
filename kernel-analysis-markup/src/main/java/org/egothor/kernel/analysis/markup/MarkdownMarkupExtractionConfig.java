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
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable configuration for the dependency-free Markdown baseline extractor.
 *
 * <p>The configuration describes a bounded, search-oriented Markdown extraction profile for project
 * documentation. It is not a CommonMark parser configuration and does not claim MkDocs Material,
 * browser-grade HTML, Markdown-to-HTML rendering, or extension compatibility. The extractor
 * supports the documented baseline constructs used by the repository corpus: ATX headings,
 * paragraphs, unordered and ordered lists, nested-list flattening, blockquotes, fenced code blocks,
 * Mermaid fences as code text, inline code spans, inline links, Markdown image alternative text,
 * simple emphasis and strong markers, pipe tables, horizontal rules as structure, and simple safe
 * HTML {@code img} alternative text.</p>
 *
 * <p>All options that can affect emitted bytes, field/value boundaries, zones, or position-relevant
 * text are analyzer-identity relevant when Markdown extraction is integrated with indexing. The
 * {@link #identityFingerprint()} method is deterministic descriptor evidence only; it is not an
 * {@code AnalyzerId} and must not replace the target index analyzer identity used for term
 * hashing.</p>
 *
 * <p>Instances are immutable and thread-safe. They do not own parser instances, mutable workspaces,
 * caches, files, or external resources.</p>
 *
 * @param allTextFieldName target field receiving all searchable visible text
 * @param headingFieldName target field receiving heading text
 * @param codeFieldName target field receiving fenced and inline code text
 * @param tableFieldName target field receiving table cell text
 * @param linkTextFieldName target field receiving link label text
 * @param imageAltFieldName target field receiving image alternative text
 * @param emitAllText whether all searchable visible text is emitted
 * @param emitHeadingField whether heading text is emitted to {@code headingFieldName}
 * @param emitCodeField whether code text is emitted to {@code codeFieldName}
 * @param emitTableField whether table text is emitted to {@code tableFieldName}
 * @param emitLinkTextField whether link text is emitted to {@code linkTextFieldName}
 * @param emitImageAltField whether image alternative text is emitted to {@code imageAltFieldName}
 * @param resourceLimits extraction resource limits
 * @param malformedInputPolicy malformed-input policy
 * @param maxLineChars maximum characters in one source line
 * @param maxTableColumns maximum pipe table columns
 * @param maxFenceInfoChars maximum characters in a fence info string
 * @param maxLinkLabelChars maximum characters in a link or image label
 * @param maxLinkTargetChars maximum characters in a link or image target
 * @param maxHtmlTagChars maximum characters scanned for a simple HTML tag
 */
public record MarkdownMarkupExtractionConfig(
        String allTextFieldName,
        String headingFieldName,
        String codeFieldName,
        String tableFieldName,
        String linkTextFieldName,
        String imageAltFieldName,
        boolean emitAllText,
        boolean emitHeadingField,
        boolean emitCodeField,
        boolean emitTableField,
        boolean emitLinkTextField,
        boolean emitImageAltField,
        MarkupResourceLimits resourceLimits,
        MarkupMalformedInputPolicy malformedInputPolicy,
        int maxLineChars,
        int maxTableColumns,
        int maxFenceInfoChars,
        int maxLinkLabelChars,
        int maxLinkTargetChars,
        int maxHtmlTagChars) {

    /**
     * Stable extractor kind used in generated {@link MarkupExtractionProfile} values.
     */
    public static final String EXTRACTOR_KIND = "markdown-baseline";

    /**
     * Stable E2f extractor behavior version.
     */
    public static final String EXTRACTOR_VERSION = "1";

    private static final String DEFAULT_ALL_TEXT_FIELD = "all_text";
    private static final String DEFAULT_HEADING_FIELD = "heading";
    private static final String DEFAULT_CODE_FIELD = "code";
    private static final String DEFAULT_TABLE_FIELD = "table";
    private static final String DEFAULT_LINK_TEXT_FIELD = "link_text";
    private static final String DEFAULT_IMAGE_ALT_FIELD = "image_alt";
    private static final int DEFAULT_MAX_LINE_CHARS = 16_384;
    private static final int DEFAULT_MAX_TABLE_COLUMNS = 128;
    private static final int DEFAULT_MAX_FENCE_INFO_CHARS = 128;
    private static final int DEFAULT_MAX_LINK_LABEL_CHARS = 1_024;
    private static final int DEFAULT_MAX_LINK_TARGET_CHARS = 2_048;
    private static final int DEFAULT_MAX_HTML_TAG_CHARS = 2_048;
    private static final int HARD_MAX_LINE_CHARS = 1_048_576;
    private static final int HARD_MAX_TABLE_COLUMNS = 4_096;
    private static final int HARD_MAX_FENCE_INFO_CHARS = 4_096;
    private static final int HARD_MAX_LINK_LABEL_CHARS = 65_536;
    private static final int HARD_MAX_LINK_TARGET_CHARS = 65_536;
    private static final int HARD_MAX_HTML_TAG_CHARS = 65_536;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /**
     * Creates a Markdown extraction configuration.
     *
     * @param allTextFieldName target field receiving all searchable visible text
     * @param headingFieldName target field receiving heading text
     * @param codeFieldName target field receiving code text
     * @param tableFieldName target field receiving table text
     * @param linkTextFieldName target field receiving link label text
     * @param imageAltFieldName target field receiving image alternative text
     * @param emitAllText whether all visible text is emitted
     * @param emitHeadingField whether heading text is emitted separately
     * @param emitCodeField whether code text is emitted separately
     * @param emitTableField whether table text is emitted separately
     * @param emitLinkTextField whether link labels are emitted separately
     * @param emitImageAltField whether image alternative text is emitted separately
     * @param resourceLimits extraction resource limits
     * @param malformedInputPolicy malformed-input policy
     * @param maxLineChars maximum characters in one source line
     * @param maxTableColumns maximum pipe table columns
     * @param maxFenceInfoChars maximum fence info characters
     * @param maxLinkLabelChars maximum link or image label characters
     * @param maxLinkTargetChars maximum link or image target characters
     * @param maxHtmlTagChars maximum scanned HTML tag characters
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if field names, policy, or resource bounds are invalid
     */
    public MarkdownMarkupExtractionConfig {
        allTextFieldName = MarkupText.requireStableText(allTextFieldName, "allTextFieldName");
        headingFieldName = MarkupText.requireStableText(headingFieldName, "headingFieldName");
        codeFieldName = MarkupText.requireStableText(codeFieldName, "codeFieldName");
        tableFieldName = MarkupText.requireStableText(tableFieldName, "tableFieldName");
        linkTextFieldName = MarkupText.requireStableText(linkTextFieldName, "linkTextFieldName");
        imageAltFieldName = MarkupText.requireStableText(imageAltFieldName, "imageAltFieldName");
        resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
        malformedInputPolicy = Objects.requireNonNull(malformedInputPolicy, "malformedInputPolicy");
        requireRange(maxLineChars, "maxLineChars", 1, HARD_MAX_LINE_CHARS);
        requireRange(maxTableColumns, "maxTableColumns", 1, HARD_MAX_TABLE_COLUMNS);
        requireRange(maxFenceInfoChars, "maxFenceInfoChars", 1, HARD_MAX_FENCE_INFO_CHARS);
        requireRange(maxLinkLabelChars, "maxLinkLabelChars", 1, HARD_MAX_LINK_LABEL_CHARS);
        requireRange(maxLinkTargetChars, "maxLinkTargetChars", 1, HARD_MAX_LINK_TARGET_CHARS);
        requireRange(maxHtmlTagChars, "maxHtmlTagChars", 1, HARD_MAX_HTML_TAG_CHARS);
        if (!emitAllText && !emitHeadingField && !emitCodeField && !emitTableField
                && !emitLinkTextField && !emitImageAltField) {
            throw new IllegalArgumentException("Markdown extraction must emit at least one target field.");
        }
        final HashSet<String> enabledFieldNames = new HashSet<>();
        addEnabled(enabledFieldNames, allTextFieldName, emitAllText);
        addEnabled(enabledFieldNames, headingFieldName, emitHeadingField);
        addEnabled(enabledFieldNames, codeFieldName, emitCodeField);
        addEnabled(enabledFieldNames, tableFieldName, emitTableField);
        addEnabled(enabledFieldNames, linkTextFieldName, emitLinkTextField);
        addEnabled(enabledFieldNames, imageAltFieldName, emitImageAltField);
        if (enabledFieldNames.size() > resourceLimits.maxFieldValueCount()) {
            throw new IllegalArgumentException("Markdown target field count exceeds maxFieldValueCount.");
        }
    }

    /**
     * Creates the default Markdown baseline extraction configuration.
     *
     * <p>The default emits {@code all_text}, {@code heading}, {@code code}, {@code table},
     * {@code link_text}, and {@code image_alt}. Malformed Markdown syntax is handled with bounded
     * degraded extraction and diagnostics, while resource-limit violations fail closed.</p>
     *
     * @return default Markdown extraction configuration
     */
    public static MarkdownMarkupExtractionConfig defaults() {
        return new MarkdownMarkupExtractionConfig(
                DEFAULT_ALL_TEXT_FIELD,
                DEFAULT_HEADING_FIELD,
                DEFAULT_CODE_FIELD,
                DEFAULT_TABLE_FIELD,
                DEFAULT_LINK_TEXT_FIELD,
                DEFAULT_IMAGE_ALT_FIELD,
                true,
                true,
                true,
                true,
                true,
                true,
                MarkupResourceLimits.defaults(),
                MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                DEFAULT_MAX_LINE_CHARS,
                DEFAULT_MAX_TABLE_COLUMNS,
                DEFAULT_MAX_FENCE_INFO_CHARS,
                DEFAULT_MAX_LINK_LABEL_CHARS,
                DEFAULT_MAX_LINK_TARGET_CHARS,
                DEFAULT_MAX_HTML_TAG_CHARS);
    }

    /**
     * Creates the matching markup extraction profile for this Markdown configuration.
     *
     * @return immutable markup extraction profile
     */
    public MarkupExtractionProfile toMarkupExtractionProfile() {
        return new MarkupExtractionProfile(
                EXTRACTOR_KIND,
                EXTRACTOR_VERSION,
                this.resourceLimits,
                this.malformedInputPolicy,
                false,
                true,
                Map.of(
                        "markdown.config.fingerprint", identityFingerprint(),
                        "markdown.constructs", "project-docs-baseline",
                        "markdown.malformedPolicy", this.malformedInputPolicy.name()));
    }

    /**
     * Computes deterministic identity evidence for this Markdown extraction configuration.
     *
     * @return lowercase {@code sha256:<hex>} configuration fingerprint
     */
    public String identityFingerprint() {
        final MessageDigest digest = newSha256();
        update(digest, EXTRACTOR_KIND);
        update(digest, EXTRACTOR_VERSION);
        update(digest, this.allTextFieldName);
        update(digest, this.headingFieldName);
        update(digest, this.codeFieldName);
        update(digest, this.tableFieldName);
        update(digest, this.linkTextFieldName);
        update(digest, this.imageAltFieldName);
        update(digest, Boolean.toString(this.emitAllText));
        update(digest, Boolean.toString(this.emitHeadingField));
        update(digest, Boolean.toString(this.emitCodeField));
        update(digest, Boolean.toString(this.emitTableField));
        update(digest, Boolean.toString(this.emitLinkTextField));
        update(digest, Boolean.toString(this.emitImageAltField));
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
        update(digest, Integer.toString(this.maxLineChars));
        update(digest, Integer.toString(this.maxTableColumns));
        update(digest, Integer.toString(this.maxFenceInfoChars));
        update(digest, Integer.toString(this.maxLinkLabelChars));
        update(digest, Integer.toString(this.maxLinkTargetChars));
        update(digest, Integer.toString(this.maxHtmlTagChars));
        return "sha256:" + toHex(digest.digest());
    }

    private static void addEnabled(
            final HashSet<String> fieldNames,
            final String fieldName,
            final boolean enabled) {
        if (enabled) {
            fieldNames.add(fieldName);
        }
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
