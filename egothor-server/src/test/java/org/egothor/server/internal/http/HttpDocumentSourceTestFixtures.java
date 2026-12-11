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

package org.egothor.server.internal.http;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class HttpDocumentSourceTestFixtures {

    private static final String DOC_GZIP_BASE64 = """
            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
            """;

    private HttpDocumentSourceTestFixtures() {
    }

    static byte[] pdf(final String text) {
        final String escapedText = text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
        final String stream = "BT\n/F1 12 Tf\n72 720 Td\n(" + escapedText + ") Tj\nET\n";
        final List<String> objects = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
                        + "/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
                "<< /Length " + stream.getBytes(StandardCharsets.US_ASCII).length + " >>\nstream\n"
                        + stream
                        + "endstream");
        final StringBuilder pdf = new StringBuilder(1024);
        final ArrayList<Integer> offsets = new ArrayList<>(objects.size());
        pdf.append("%PDF-1.4\n");
        for (int index = 0; index < objects.size(); index++) {
            offsets.add(pdf.length());
            pdf.append(index + 1).append(" 0 obj\n").append(objects.get(index)).append("\nendobj\n");
        }
        final int xrefStart = pdf.length();
        pdf.append("xref\n0 ").append(objects.size() + 1).append("\n0000000000 65535 f \n");
        for (final int offset : offsets) {
            appendPaddedPdfOffset(pdf, offset);
            pdf.append(" 00000 n \n");
        }
        pdf.append("trailer\n<< /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(xrefStart).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    static byte[] doc() throws IOException {
        final byte[] compressed = Base64.getMimeDecoder().decode(DOC_GZIP_BASE64);
        try (GZIPInputStream input = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            return input.readAllBytes();
        }
    }

    static byte[] docx(final String text) throws IOException {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zip.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("_rels/.rels"));
            zip.write(("<Relationships "
                    + "xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"/>")
                    .getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                    + "<w:body><w:p><w:r><w:t>"
                    + text
                    + "</w:t></w:r></w:p></w:body></w:document>")
                    .getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return output.toByteArray();
    }

    private static void appendPaddedPdfOffset(final StringBuilder builder, final int offset) {
        final String value = Integer.toString(offset);
        for (int index = value.length(); index < 10; index++) {
            builder.append('0');
        }
        builder.append(value);
    }
}
