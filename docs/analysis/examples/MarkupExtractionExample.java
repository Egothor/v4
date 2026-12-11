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

import java.util.List;
import org.egothor.kernel.analysis.markup.ExtractedMarkupDocument;
import org.egothor.kernel.analysis.markup.ExtractedMarkupValue;
import org.egothor.kernel.analysis.markup.HtmlMarkupExtractionConfig;
import org.egothor.kernel.analysis.markup.HtmlMarkupExtractionException;
import org.egothor.kernel.analysis.markup.HtmlMarkupExtractor;
import org.egothor.kernel.analysis.markup.MarkupExtractionInput;
import org.egothor.kernel.analysis.markup.XmlMarkupExtractionConfig;
import org.egothor.kernel.analysis.markup.XmlMarkupExtractionException;
import org.egothor.kernel.analysis.markup.XmlMarkupExtractor;
import org.egothor.kernel.analysis.markup.XmlMarkupFieldMapping;

/**
 * Demonstrates the distinct HTML zone and XML path-mapping contracts using synthetic text.
 */
public final class MarkupExtractionExample {

    private MarkupExtractionExample() {
    }

    /**
     * Prints selected fields from positive fixtures and safe outcomes from malformed fixtures.
     *
     * @param arguments unused
     */
    public static void main(final String[] arguments) {
        final String html = "<html><head><title>Example title</title></head>"
                + "<body><h1>Main heading</h1><h2>Sub heading</h2>"
                + "<p>First paragraph</p><script>hidden terms</script></body></html>";
        final HtmlMarkupExtractor htmlExtractor = new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.defaults());
        final ExtractedMarkupDocument htmlResult = htmlExtractor.extract(new MarkupExtractionInput("html-fixture", html));
        print("HTML", htmlResult);

        try {
            new HtmlMarkupExtractor(HtmlMarkupExtractionConfig.strictDefaults())
                    .extract(new MarkupExtractionInput("html-malformed", "<div><p>visible</div>"));
            throw new AssertionError("Strict HTML accepted malformed nesting.");
        } catch (HtmlMarkupExtractionException exception) {
            System.out.println("HTML strict malformed: rejected");
        }

        final XmlMarkupExtractor xmlExtractor = new XmlMarkupExtractor(XmlMarkupExtractionConfig.defaults(List.of(
                XmlMarkupFieldMapping.of("root.article.title", "title"),
                XmlMarkupFieldMapping.of("root.article.body", "body"))));
        final String xml = "<root><article><title>Hello</title>"
                + "<body><![CDATA[Body text]]></body><ignored>drop</ignored></article></root>";
        final ExtractedMarkupDocument xmlResult = xmlExtractor.extract(new MarkupExtractionInput("xml-fixture", xml));
        print("XML", xmlResult);

        try {
            xmlExtractor.extract(new MarkupExtractionInput("xml-malformed", "<root><a></root>"));
            throw new AssertionError("XML accepted malformed nesting.");
        } catch (XmlMarkupExtractionException exception) {
            System.out.println("XML malformed: " + exception.diagnostics().all().get(0).code());
        }
    }

    private static void print(final String label, final ExtractedMarkupDocument document) {
        // Full text is printed only because this example owns fixed synthetic fixtures.
        // For operational input, print field names, lengths, and safe diagnostic codes instead.
        System.out.println(label + " values=" + document.values().size()
                + " diagnostics=" + document.diagnostics().all().size());
        for (ExtractedMarkupValue value : document.values()) {
            System.out.println(label + " " + value.fieldName() + "=" + value.text());
        }
    }
}
