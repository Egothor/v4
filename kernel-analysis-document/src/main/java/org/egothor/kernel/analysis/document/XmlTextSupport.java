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

package org.egothor.kernel.analysis.document;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

final class XmlTextSupport {

    private XmlTextSupport() {
    }

    static ExtractedTextAccumulator extractDocxDocumentText(
            final byte[] xml,
            final ExtractionResourceLimits limits,
            final ExtractionDeadline deadline) {
        final ExtractedTextAccumulator accumulator = new ExtractedTextAccumulator(limits);
        try {
            final XMLStreamReader reader = newSecureFactory().createXMLStreamReader(
                    new ByteArrayInputStream(xml),
                    StandardCharsets.UTF_8.name());
            int depth = 0;
            while (reader.hasNext()) {
                deadline.check();
                final int event = reader.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    depth++;
                    enforceDepth(depth, limits);
                    final String localName = reader.getLocalName();
                    if ("p".equals(localName) || "br".equals(localName) || "tab".equals(localName)) {
                        accumulator.appendBoundary();
                    }
                    rejectExternalAttributes(reader);
                } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                    accumulator.appendText(reader.getText());
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    accumulator.appendBoundary();
                    depth--;
                } else if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE) {
                    throw new ExtractionRejectedException(
                            ExtractionStatus.REJECTED_SECURITY_RISK,
                            ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
                }
            }
            return accumulator;
        } catch (XMLStreamException exception) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_MALFORMED_INPUT,
                    ExtractionDiagnosticCode.MALFORMED_INPUT,
                    exception);
        }
    }

    static ExtractedTextAccumulator extractOdtContentText(
            final byte[] xml,
            final ExtractionResourceLimits limits,
            final ExtractionDeadline deadline) {
        final ExtractedTextAccumulator accumulator = new ExtractedTextAccumulator(limits);
        try {
            final XMLStreamReader reader = newSecureFactory().createXMLStreamReader(
                    new ByteArrayInputStream(xml),
                    StandardCharsets.UTF_8.name());
            int depth = 0;
            while (reader.hasNext()) {
                deadline.check();
                final int event = reader.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    depth++;
                    enforceDepth(depth, limits);
                    rejectExternalAttributes(reader);
                    final String localName = reader.getLocalName();
                    if ("p".equals(localName) || "h".equals(localName) || "line-break".equals(localName)) {
                        accumulator.appendBoundary();
                    }
                } else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
                    accumulator.appendText(reader.getText());
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    accumulator.appendBoundary();
                    depth--;
                } else if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE) {
                    throw new ExtractionRejectedException(
                            ExtractionStatus.REJECTED_SECURITY_RISK,
                            ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
                }
            }
            return accumulator;
        } catch (XMLStreamException exception) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_MALFORMED_INPUT,
                    ExtractionDiagnosticCode.MALFORMED_INPUT,
                    exception);
        }
    }

    static void rejectExternalRelationships(final List<ZipEntryBytes> entries) {
        for (ZipEntryBytes entry : entries) {
            if (entry.name().endsWith(".rels")) {
                rejectExternalRelationshipXml(entry.bytes());
            }
        }
    }

    private static void rejectExternalRelationshipXml(final byte[] xml) {
        try {
            final XMLStreamReader reader = newSecureFactory().createXMLStreamReader(
                    new ByteArrayInputStream(xml),
                    StandardCharsets.UTF_8.name());
            while (reader.hasNext()) {
                final int event = reader.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    for (int index = 0; index < reader.getAttributeCount(); index++) {
                        final String localName = reader.getAttributeLocalName(index);
                        final String value = reader.getAttributeValue(index);
                        if ("TargetMode".equals(localName) && "External".equalsIgnoreCase(value)) {
                            throw new ExtractionRejectedException(
                                    ExtractionStatus.REJECTED_SECURITY_RISK,
                                    ExtractionDiagnosticCode.EXTERNAL_RESOURCE_REJECTED);
                        }
                    }
                } else if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE) {
                    throw new ExtractionRejectedException(
                            ExtractionStatus.REJECTED_SECURITY_RISK,
                            ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
                }
            }
        } catch (XMLStreamException exception) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_MALFORMED_INPUT,
                    ExtractionDiagnosticCode.MALFORMED_INPUT,
                    exception);
        }
    }

    private static XMLInputFactory newSecureFactory() {
        final XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, Boolean.FALSE);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory;
    }

    private static void rejectExternalAttributes(final XMLStreamReader reader) {
        for (int index = 0; index < reader.getAttributeCount(); index++) {
            final String localName = reader.getAttributeLocalName(index);
            final String value = reader.getAttributeValue(index);
            if (("href".equals(localName) || "src".equals(localName) || "data".equals(localName))
                    && isExternalReference(value)) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_SECURITY_RISK,
                        ExtractionDiagnosticCode.EXTERNAL_RESOURCE_REJECTED);
            }
        }
    }

    private static boolean isExternalReference(final String value) {
        if (value == null) {
            return false;
        }
        final String lower = value.toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith("http:")
                || lower.startsWith("https:")
                || lower.startsWith("file:")
                || lower.startsWith("ftp:");
    }

    private static void enforceDepth(final int depth, final ExtractionResourceLimits limits) {
        if (depth > limits.maxNestingDepth()) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_RESOURCE_LIMIT,
                    ExtractionDiagnosticCode.RESOURCE_LIMIT_EXCEEDED);
        }
    }
}
