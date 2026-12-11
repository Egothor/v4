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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import org.egothor.kernel.analysis.markup.ExtractedMarkupDocument;
import org.egothor.kernel.analysis.markup.ExtractedMarkupValue;
import org.egothor.kernel.analysis.markup.HtmlMarkupExtractionConfig;
import org.egothor.kernel.analysis.markup.HtmlMarkupExtractor;
import org.egothor.kernel.analysis.markup.MarkupExtractionInput;
import org.egothor.kernel.analysis.markup.XmlMarkupExtractionConfig;
import org.egothor.kernel.analysis.markup.XmlMarkupExtractor;
import org.egothor.kernel.analysis.markup.XmlMarkupFieldMapping;

/**
 * Exports one fixed synthetic HTML or XML body through the public extraction API.
 */
public final class ExtractedMarkupToIndexInput {

    private static final String EXPECTED_BODY = "structured extraction sample";

    private ExtractedMarkupToIndexInput() {
    }

    /**
     * Converts a synthetic HTML or XML body to a new example-owned TSV file.
     *
     * @param arguments HTML or XML, followed by a new TSV output path
     */
    public static void main(final String[] arguments) {
        if (arguments.length != 2) {
            throw new IllegalArgumentException("Usage: HTML|XML NEW_TSV_PATH.");
        }
        final ExtractedMarkupDocument result = switch (arguments[0]) {
            case "HTML" -> new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults()).extract(
                    new MarkupExtractionInput("synthetic-html", "<html><body><p>"
                            + EXPECTED_BODY + "</p></body></html>"));
            case "XML" -> new XmlMarkupExtractor(XmlMarkupExtractionConfig.defaults(List.of(
                    XmlMarkupFieldMapping.of("root.article.body", "body")))).extract(
                    new MarkupExtractionInput("synthetic-xml", "<root><article><body>"
                            + EXPECTED_BODY + "</body></article></root>"));
            default -> throw new IllegalArgumentException("Supported format is HTML or XML.");
        };
        if (!result.diagnostics().isEmpty()) {
            throw new IllegalStateException("Synthetic markup extraction reported diagnostics.");
        }
        ExtractedMarkupValue body = null;
        for (ExtractedMarkupValue value : result.values()) {
            if ("body".equals(value.fieldName())) {
                if (body != null) {
                    throw new IllegalStateException("Synthetic markup produced multiple body values.");
                }
                body = value;
            }
        }
        if (body == null || !EXPECTED_BODY.equals(body.text())) {
            throw new IllegalStateException("Synthetic markup body differs from the published fixture.");
        }
        final String record = "markup-001\tmarkup-doc-001\tsource=synthetic-markup\t"
                + body.text() + "\n";
        try {
            Files.writeString(Path.of(arguments[1]), record, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (IOException | InvalidPathException | SecurityException exception) {
            System.err.println("Unable to create the example input file.");
            System.exit(2);
            return;
        }
        System.out.println("format=" + arguments[0]);
        System.out.println("field=body chars=" + body.text().length());
        System.out.println("guidance-records=1");
    }
}
