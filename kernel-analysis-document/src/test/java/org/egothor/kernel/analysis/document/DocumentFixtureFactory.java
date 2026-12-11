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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;

final class DocumentFixtureFactory {

    /*
     * Generated from a one-line UTF-8 text source by:
     * libreoffice --headless --convert-to doc source.txt
     * The source text is: "Legacy DOC baseline fixture text."
     */
    private static final String DOC_GZIP_BASE64 = """
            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
            """;

    private DocumentFixtureFactory() {
    }

    static byte[] doc() {
        final byte[] compressed = Base64.getMimeDecoder().decode(DOC_GZIP_BASE64);
        try (GZIPInputStream input = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            return input.readAllBytes();
        } catch (IOException exception) {
            throw new AssertionError("Unable to inflate DOC fixture.", exception);
        }
    }

    static byte[] pdf(final String text) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            final PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12.0f);
                content.newLineAtOffset(72.0f, 720.0f);
                content.showText(text);
                content.endText();
            }
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new AssertionError("Unable to create PDF fixture.", exception);
        }
    }

    static byte[] activePdf(final String text) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            final PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            document.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('blocked')"));
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new AssertionError("Unable to create active PDF fixture.", exception);
        }
    }

    static byte[] encryptedPdf(final String text) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            final PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12.0f);
                content.newLineAtOffset(72.0f, 720.0f);
                content.showText(text);
                content.endText();
            }
            final AccessPermission permissions = new AccessPermission();
            final StandardProtectionPolicy policy = new StandardProtectionPolicy("owner", "user", permissions);
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new AssertionError("Unable to create encrypted PDF fixture.", exception);
        }
    }

    static byte[] docx(final String text) {
        final String documentXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body><w:p><w:r><w:t>""" + text + """
                </w:t></w:r></w:p></w:body></w:document>
                """;
        return zip(List.of(
                new Entry("[Content_Types].xml", "<Types/>"),
                new Entry("_rels/.rels", """
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>
                        """),
                new Entry("word/document.xml", documentXml)));
    }

    static byte[] docxWithUnusedCompressedText(
            final String text,
            final int unusedCharacters) {
        return zip(List.of(
                new Entry("[Content_Types].xml", "<Types/>"),
                new Entry("_rels/.rels", """
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>
                        """),
                new Entry("word/document.xml", """
                        <w:document xmlns:w="urn:w"><w:body><w:p><w:r><w:t>""" + text + """
                        </w:t></w:r></w:p></w:body></w:document>
                        """),
                new Entry("docProps/core.xml", repeated('A', unusedCharacters))));
    }

    static byte[] activeDocx() {
        return zip(List.of(
                new Entry("[Content_Types].xml", "<Types/>"),
                new Entry("word/document.xml", "<w:document xmlns:w=\"urn:w\"><w:body/></w:document>"),
                new Entry("word/vbaProject.bin", "active")));
    }

    static byte[] externalDocx() {
        return zip(List.of(
                new Entry("[Content_Types].xml", "<Types/>"),
                new Entry("word/document.xml", "<w:document xmlns:w=\"urn:w\"><w:body/></w:document>"),
                new Entry("word/_rels/document.xml.rels", """
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship TargetMode="External" Target="https://example.invalid/x"/>
                        </Relationships>
                        """)));
    }

    static byte[] malformedDocx() {
        return zip(List.of(
                new Entry("[Content_Types].xml", "<Types/>"),
                new Entry("word/document.xml", "<w:document>")));
    }

    static byte[] odt(final String text) {
        final String contentXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <office:document-content
                    xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                    xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                  <office:body><office:text><text:p>""" + text + """
                </text:p></office:text></office:body></office:document-content>
                """;
        return zip(List.of(
                new Entry("mimetype", "application/vnd.oasis.opendocument.text"),
                new Entry("content.xml", contentXml),
                new Entry("META-INF/manifest.xml", "<manifest/>")));
    }

    static byte[] odtWithUnusedCompressedText(
            final String text,
            final int unusedCharacters) {
        final String contentXml = """
                <office:document-content xmlns:office="urn:o" xmlns:text="urn:t">
                  <office:body><office:text><text:p>""" + text + """
                </text:p></office:text></office:body>
                </office:document-content>
                """;
        return zip(List.of(
                new Entry("mimetype", "application/vnd.oasis.opendocument.text"),
                new Entry("content.xml", contentXml),
                new Entry("Thumbnails/thumbnail.png", repeated('A', unusedCharacters))));
    }

    static byte[] activeOdt() {
        return zip(List.of(
                new Entry("mimetype", "application/vnd.oasis.opendocument.text"),
                new Entry("content.xml", "<office:document-content xmlns:office=\"urn:o\"/>"),
                new Entry("Scripts/basic/script.xlb", "active")));
    }

    static byte[] externalOdt() {
        return zip(List.of(
                new Entry("mimetype", "application/vnd.oasis.opendocument.text"),
                new Entry("content.xml", """
                        <office:document-content xmlns:office="urn:o" xmlns:text="urn:t" xmlns:xlink="http://www.w3.org/1999/xlink">
                          <office:body><office:text><text:p xlink:href="file:///secret">blocked</text:p></office:text></office:body>
                        </office:document-content>
                        """)));
    }

    static byte[] malformedOdt() {
        return zip(List.of(
                new Entry("mimetype", "application/vnd.oasis.opendocument.text"),
                new Entry("content.xml", "<office:document-content>")));
    }

    private static byte[] zip(final List<Entry> entries) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (Entry entry : entries) {
                writeEntry(zip, entry);
            }
            zip.finish();
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new AssertionError("Unable to create ZIP fixture.", exception);
        }
    }

    private static void writeEntry(
            final ZipOutputStream zip,
            final Entry entry) throws IOException {
        zip.putNextEntry(new ZipEntry(entry.name()));
        zip.write(entry.content().getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private record Entry(String name, String content) {
    }

    private static String repeated(
            final char value,
            final int count) {
        final char[] characters = new char[count];
        java.util.Arrays.fill(characters, value);
        return new String(characters);
    }
}
