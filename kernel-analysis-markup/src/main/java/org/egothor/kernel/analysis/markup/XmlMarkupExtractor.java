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

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.xml.stream.Location;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLResolver;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Hardened JDK StAX XML baseline extractor.
 *
 * <p>The extractor streams one XML document and maps text and CDATA events to document-level
 * target fields according to root-anchored {@link XmlPathPattern} mappings. It implements
 * deterministic subtree field aggregation: every configured target field appears at most once in
 * the output document, and all matching text events for that target are appended into that single
 * value. Matching mappings may overlap; one text event is emitted to multiple fields when several
 * target fields match. If multiple mappings target the same field and match the same text event,
 * the event is emitted only once for that field.</p>
 *
 * <p>The extractor uses only JDK StAX. It does not use DOM, XPath, schema validation, XInclude,
 * attribute extraction, namespace URI-aware matching, external parser libraries, runtime classpath
 * scanning, reflection, or process-global caches. DTDs and external entities are disabled and a
 * rejecting resolver blocks external resource access. Malformed XML fails closed; degraded recovery
 * is not implemented in E2e.</p>
 *
 * <p>Instances are immutable and thread-safe. Each extraction call creates a local parser and local
 * bounded workspaces. Results retain only immutable field values and bounded diagnostics; parser
 * objects, parser locations, and mutable buffers never escape.</p>
 */
public final class XmlMarkupExtractor implements DocumentMarkupExtractor {

    private final XmlMarkupExtractionConfig config;
    private final String expectedConfigFingerprint;
    private final CompiledMapping[] mappings;
    private final String[] targetFieldNames;

    /**
     * Creates a hardened XML extractor.
     *
     * @param config immutable XML extraction configuration
     * @throws NullPointerException if {@code config} is {@code null}
     * @throws IllegalArgumentException if the StAX implementation cannot be hardened with required
     *         security properties
     */
    public XmlMarkupExtractor(final XmlMarkupExtractionConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.expectedConfigFingerprint = config.identityFingerprint();
        this.targetFieldNames = distinctTargetFields(config.mappings());
        this.mappings = compileMappings(config.mappings(), this.targetFieldNames);
        verifyHardenedFactory();
    }

    /**
     * Returns this extractor's immutable XML configuration.
     *
     * @return XML extraction configuration
     */
    public XmlMarkupExtractionConfig config() {
        return this.config;
    }

    /**
     * Extracts XML using this extractor's matching profile.
     *
     * @param input immutable XML source input
     * @return extracted XML document
     * @throws NullPointerException if {@code input} is {@code null}
     * @throws XmlMarkupExtractionException if extraction fails under the strict XML policy
     */
    public ExtractedMarkupDocument extract(final MarkupExtractionInput input) {
        return extract(input, this.config.toMarkupExtractionProfile());
    }

    /**
     * Extracts XML after validating that the supplied profile matches this extractor's
     * configuration.
     *
     * @param input immutable XML source input
     * @param profile immutable markup extraction profile
     * @return extracted XML document
     * @throws NullPointerException if an argument is {@code null}
     * @throws XmlMarkupExtractionException if extraction fails under the strict XML policy
     */
    @Override
    public ExtractedMarkupDocument extract(
            final MarkupExtractionInput input,
            final MarkupExtractionProfile profile) {
        final MarkupExtractionInput checkedInput = Objects.requireNonNull(input, "input");
        validateProfile(Objects.requireNonNull(profile, "profile"));
        if (checkedInput.sourceUtf8ByteLength() > this.config.resourceLimits().maxInputBytes()) {
            throw failure(
                    "XML source input exceeds maxInputBytes.",
                    MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                    "XML input exceeded the configured input byte limit.",
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }

        final ExtractionWorkspace workspace = new ExtractionWorkspace(
                this.targetFieldNames,
                this.config.resourceLimits(),
                this.config.maxMatchesPerTextChunk());
        final XMLInputFactory factory = createHardenedFactory();
        try {
            final XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(checkedInput.sourceText()));
            try {
                readXml(reader, workspace);
            } finally {
                reader.close();
            }
        } catch (XMLStreamException ignoredException) {
            throw failure(
                    "XML extraction failed under the strict malformed-input policy.",
                    MarkupDiagnosticCode.MALFORMED_INPUT,
                    "XML input is malformed or uses a disabled XML feature.",
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }
        return workspace.toDocument();
    }

    private void validateProfile(final MarkupExtractionProfile profile) {
        if (!XmlMarkupExtractionConfig.EXTRACTOR_KIND.equals(profile.extractorKind())
                || !XmlMarkupExtractionConfig.EXTRACTOR_VERSION.equals(profile.extractorVersion())) {
            throw failure(
                    "Markup extraction profile does not match the XML extractor.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    "XML extractor requires its own profile kind and version.",
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }
        if (profile.malformedInputPolicy() != MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED) {
            throw failure(
                    "XML extractor supports only strict malformed-input handling.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    "XML malformed-input recovery is unsupported in E2e.",
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }
        if (!this.config.resourceLimits().equals(profile.resourceLimits())) {
            throw failure(
                    "Markup extraction profile resource limits do not match the XML configuration.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    "XML profile resource limits differ from the extractor configuration.",
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }
        final String actualFingerprint = profile.options().get("xml.config.fingerprint");
        if (!this.expectedConfigFingerprint.equals(actualFingerprint)) {
            throw failure(
                    "Markup extraction profile fingerprint does not match the XML configuration.",
                    MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    "XML profile fingerprint differs from the extractor configuration.",
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }
    }

    private void readXml(
            final XMLStreamReader reader,
            final ExtractionWorkspace workspace) throws XMLStreamException {
        final String[] elementStack = new String[this.config.resourceLimits().maxNestingDepth()];
        int depth = 0;
        boolean structuralBoundarySinceText = true;
        while (reader.hasNext()) {
            final int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                if (depth >= elementStack.length) {
                    throw failure(
                            "XML nesting depth exceeds maxNestingDepth.",
                            MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                            "XML nesting exceeded the configured limit.",
                            safeOffset(reader),
                            safeOffset(reader));
                }
                elementStack[depth] = safeLocalName(reader);
                depth++;
                structuralBoundarySinceText = true;
            } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                final char[] textCharacters = reader.getTextCharacters();
                final int textStart = reader.getTextStart();
                final int textLength = reader.getTextLength();
                handleText(elementStack, depth, textCharacters, textStart, textLength, structuralBoundarySinceText, workspace);
                structuralBoundarySinceText = false;
            } else if (event == XMLStreamConstants.ENTITY_REFERENCE) {
                throw failure(
                        "XML entity references are disabled.",
                        MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                        "XML entity reference content is not supported by the hardened extractor.",
                        safeOffset(reader),
                        safeOffset(reader));
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (depth <= 0) {
                    throw failure(
                            "XML element stack became unbalanced.",
                            MarkupDiagnosticCode.MALFORMED_INPUT,
                            "XML element nesting is malformed.",
                            safeOffset(reader),
                            safeOffset(reader));
                }
                depth--;
                structuralBoundarySinceText = true;
            } else if (event == XMLStreamConstants.DTD) {
                throw failure(
                        "XML DTD content is disabled.",
                        MarkupDiagnosticCode.UNSUPPORTED_CONSTRUCT,
                        "XML DTD content is not supported by the hardened extractor.",
                        safeOffset(reader),
                        safeOffset(reader));
            }
        }
        if (depth != 0) {
            throw failure(
                    "XML input ended with unclosed elements.",
                    MarkupDiagnosticCode.MALFORMED_INPUT,
                    "XML element nesting is incomplete.",
                    safeOffset(reader),
                    safeOffset(reader));
        }
    }

    private void handleText(
            final String[] elementStack,
            final int depth,
            final char[] textCharacters,
            final int textStart,
            final int textLength,
            final boolean structuralBoundarySinceText,
            final ExtractionWorkspace workspace) {
        int matchCount = 0;
        workspace.startTextEvent();
        for (CompiledMapping mapping : this.mappings) {
            if (mapping.pattern.matches(elementStack, depth)) {
                matchCount++;
                if (matchCount > this.config.maxMatchesPerTextChunk()) {
                    throw failure(
                            "XML text event exceeded maxMatchesPerTextChunk.",
                            MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                            "XML text event matched too many configured mappings.",
                            ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                            ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
                }
                workspace.append(
                        mapping.targetFieldOrdinal,
                        textCharacters,
                        textStart,
                        textLength,
                        structuralBoundarySinceText);
            }
        }
    }

    private static String[] distinctTargetFields(final List<XmlMarkupFieldMapping> mappings) {
        final ArrayList<String> fields = new ArrayList<>(mappings.size());
        for (XmlMarkupFieldMapping mapping : mappings) {
            if (!fields.contains(mapping.targetFieldName())) {
                fields.add(mapping.targetFieldName());
            }
        }
        return fields.toArray(String[]::new);
    }

    private static CompiledMapping[] compileMappings(
            final List<XmlMarkupFieldMapping> mappings,
            final String[] targetFieldNames) {
        final CompiledMapping[] compiled = new CompiledMapping[mappings.size()];
        for (int index = 0; index < mappings.size(); index++) {
            final XmlMarkupFieldMapping mapping = mappings.get(index);
            compiled[index] = new CompiledMapping(
                    mapping.pathPattern(),
                    targetOrdinal(targetFieldNames, mapping.targetFieldName()));
        }
        return compiled;
    }

    private static int targetOrdinal(final String[] targetFieldNames, final String targetFieldName) {
        for (int index = 0; index < targetFieldNames.length; index++) {
            if (targetFieldNames[index].equals(targetFieldName)) {
                return index;
            }
        }
        throw new IllegalStateException("XML target field was not compiled.");
    }

    private static XMLInputFactory createHardenedFactory() {
        final XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        setRequiredProperty(factory, XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
        setRequiredProperty(factory, XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
        setRequiredProperty(factory, XMLInputFactory.IS_VALIDATING, Boolean.FALSE);
        setRequiredProperty(factory, XMLInputFactory.IS_COALESCING, Boolean.FALSE);
        setRequiredProperty(factory, XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, Boolean.FALSE);
        setRequiredProperty(factory, XMLInputFactory.IS_NAMESPACE_AWARE, Boolean.TRUE);
        factory.setXMLResolver(rejectingResolver());
        return factory;
    }

    private static void verifyHardenedFactory() {
        createHardenedFactory();
    }

    private static XMLResolver rejectingResolver() {
        return (publicID, systemID, baseURI, namespace) -> {
            throw new XMLStreamException("External XML resource resolution is disabled.");
        };
    }

    private static void setRequiredProperty(
            final XMLInputFactory factory,
            final String property,
            final Object value) {
        try {
            factory.setProperty(property, value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Required XML hardening property is unsupported: " + property, exception);
        }
        final Object actual = factory.getProperty(property);
        if (!value.equals(actual)) {
            throw new IllegalArgumentException("Required XML hardening property was not applied: " + property);
        }
    }

    private static String safeLocalName(final XMLStreamReader reader) {
        final String localName = reader.getLocalName();
        if (localName == null || localName.isBlank()) {
            throw failure(
                    "XML element name is unavailable.",
                    MarkupDiagnosticCode.MALFORMED_INPUT,
                    "XML element name is unavailable.",
                    safeOffset(reader),
                    safeOffset(reader));
        }
        return localName;
    }

    private static long safeOffset(final XMLStreamReader reader) {
        final Location location = reader.getLocation();
        if (location == null) {
            return ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET;
        }
        return Math.max(0L, location.getCharacterOffset());
    }

    private static XmlMarkupExtractionException failure(
            final String message,
            final MarkupDiagnosticCode code,
            final String diagnosticMessage,
            final long startOffset,
            final long endOffset) {
        final MarkupDiagnostic diagnostic = new MarkupDiagnostic(
                code,
                MarkupDiagnosticSeverity.ERROR,
                diagnosticMessage,
                startOffset,
                endOffset);
        return new XmlMarkupExtractionException(
                message,
                MarkupDiagnostics.bounded(List.of(diagnostic), MarkupResourceLimits.defaults()));
    }

    private record CompiledMapping(XmlPathPattern pattern, int targetFieldOrdinal) {
    }

    private static final class ExtractionWorkspace {

        private final String[] targetFieldNames;
        private final MarkupResourceLimits limits;
        private final FieldAccumulator[] fields;
        private final int[] emittedStampByField;
        private final int maxMatchesPerTextChunk;
        private int textEventStamp;
        private int totalExtractedChars;

        ExtractionWorkspace(
                final String[] targetFieldNames,
                final MarkupResourceLimits limits,
                final int maxMatchesPerTextChunk) {
            this.targetFieldNames = targetFieldNames.clone();
            this.limits = limits;
            this.fields = new FieldAccumulator[targetFieldNames.length];
            this.emittedStampByField = new int[targetFieldNames.length];
            this.maxMatchesPerTextChunk = maxMatchesPerTextChunk;
        }

        void startTextEvent() {
            this.textEventStamp++;
            if (this.textEventStamp == 0) {
                for (int index = 0; index < this.emittedStampByField.length; index++) {
                    this.emittedStampByField[index] = 0;
                }
                this.textEventStamp = 1;
            }
        }

        void append(
                final int fieldOrdinal,
                final char[] chars,
                final int start,
                final int length,
                final boolean structuralBoundarySinceText) {
            if (this.emittedStampByField[fieldOrdinal] == this.textEventStamp) {
                return;
            }
            this.emittedStampByField[fieldOrdinal] = this.textEventStamp;
            FieldAccumulator field = this.fields[fieldOrdinal];
            if (field == null) {
                field = new FieldAccumulator(this.targetFieldNames[fieldOrdinal], this.limits);
                this.fields[fieldOrdinal] = field;
            }
            final int addedChars = field.append(chars, start, length, structuralBoundarySinceText);
            this.totalExtractedChars += addedChars;
            if (this.totalExtractedChars > this.limits.maxExtractedChars()) {
                throw failure(
                        "XML extracted text exceeds maxExtractedChars.",
                        MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                        "XML extracted text exceeded the configured character limit.",
                        ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                        ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
            }
            if (addedChars > 0 && this.maxMatchesPerTextChunk <= 0) {
                throw new IllegalStateException("XML match limit is not configured.");
            }
        }

        ExtractedMarkupDocument toDocument() {
            final ArrayList<ExtractedMarkupValue> values = new ArrayList<>(this.fields.length);
            for (FieldAccumulator field : this.fields) {
                if (field != null && !field.isEmpty()) {
                    values.add(field.toValue());
                }
            }
            return ExtractedMarkupDocument.bounded(values, MarkupDiagnostics.empty(), this.limits);
        }
    }

    @SuppressWarnings("PMD.AvoidStringBufferField")
    private static final class FieldAccumulator {

        private final String fieldName;
        private final MarkupResourceLimits limits;
        private final StringBuilder builder;
        private boolean pendingBoundary;

        FieldAccumulator(
                final String fieldName,
                final MarkupResourceLimits limits) {
            this.fieldName = fieldName;
            this.limits = limits;
            this.builder = new StringBuilder(64);
        }

        int append(
                final char[] chars,
                final int start,
                final int length,
                final boolean structuralBoundarySinceText) {
            final int before = this.builder.length();
            if (structuralBoundarySinceText && before > 0) {
                this.pendingBoundary = true;
            }
            for (int index = start; index < start + length; index++) {
                final char ch = chars[index];
                if (Character.isWhitespace(ch)) {
                    if (this.builder.length() > 0) {
                        this.pendingBoundary = true;
                    }
                } else {
                    if (this.pendingBoundary && this.builder.length() > 0
                            && this.builder.charAt(this.builder.length() - 1) != ' ') {
                        appendOne(' ');
                    }
                    appendOne(ch);
                    this.pendingBoundary = false;
                }
            }
            return this.builder.length() - before;
        }

        boolean isEmpty() {
            return this.builder.length() == 0;
        }

        ExtractedMarkupValue toValue() {
            return new ExtractedMarkupValue(
                    this.fieldName,
                    this.builder.toString(),
                    MarkupZoneKind.BODY,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                    ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
        }

        private void appendOne(final char ch) {
            if (this.builder.length() + 1 > this.limits.maxFieldValueChars()) {
                throw failure(
                        "XML extracted field value exceeds maxFieldValueChars.",
                        MarkupDiagnosticCode.RESOURCE_LIMIT_EXCEEDED,
                        "XML extracted field value exceeded the configured character limit.",
                        ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                        ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
            }
            this.builder.append(ch);
        }
    }
}
