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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.egothor.kernel.analysis.document.BaselineDocumentExtractors;
import org.egothor.kernel.analysis.document.DocumentByteSource;
import org.egothor.kernel.analysis.document.DocumentFormatExtractor;
import org.egothor.kernel.analysis.document.DocumentSourceDescriptor;
import org.egothor.kernel.analysis.document.DocumentSourceFormat;
import org.egothor.kernel.analysis.document.DocumentSourceKind;
import org.egothor.kernel.analysis.document.ExtractedFieldValue;
import org.egothor.kernel.analysis.document.ExtractionCancellation;
import org.egothor.kernel.analysis.document.ExtractionRequest;
import org.egothor.kernel.analysis.document.ExtractionResourceLimits;
import org.egothor.kernel.analysis.document.ExtractionResult;
import org.egothor.kernel.analysis.document.ExtractionStatus;

/**
 * Exports one synthetic binary-document extraction to the guidance example's bounded TSV input.
 * It refuses any source whose extracted text differs from the published fixture phrase.
 */
public final class ExtractedBinaryToIndexInput {

    private ExtractedBinaryToIndexInput() {
    }

    /**
     * Converts a synthetic PDF, DOC, DOCX, or ODT fixture to a new example-owned TSV file.
     *
     * @param arguments format, fixture path, and new TSV output path
     */
    public static void main(final String[] arguments) {
        if (arguments.length != 3) {
            throw new IllegalArgumentException("Usage: FORMAT FIXTURE NEW_TSV_PATH.");
        }
        final DocumentSourceFormat format = DocumentSourceFormat.valueOf(arguments[0]);
        final DocumentFormatExtractor extractor = switch (format) {
            case PDF -> BaselineDocumentExtractors.pdf();
            case DOC -> BaselineDocumentExtractors.doc();
            case DOCX -> BaselineDocumentExtractors.docx();
            case ODT -> BaselineDocumentExtractors.odt();
            case UNKNOWN -> throw new IllegalArgumentException("A supported format is required.");
        };
        final ExtractionResourceLimits limits = ExtractionResourceLimits.defaults();
        final byte[] bytes;
        try (InputStream input = Files.newInputStream(Path.of(arguments[1]))) {
            bytes = input.readNBytes(Math.toIntExact(limits.maxInputBytes()) + 1);
        } catch (IOException | InvalidPathException | SecurityException exception) {
            System.err.println("Unable to read the synthetic fixture.");
            System.exit(2);
            return;
        }
        if (bytes.length > limits.maxInputBytes()) {
            throw new IllegalArgumentException("Synthetic fixture exceeds the input-byte limit.");
        }
        final DocumentByteSource source = DocumentByteSource.copyOf(bytes);
        final DocumentSourceDescriptor descriptor = new DocumentSourceDescriptor(
                DocumentSourceKind.TEST_FIXTURE,
                format,
                "synthetic-binary-001",
                source.byteLength(),
                "baseline-default");
        final ExtractionResult result = extractor.extract(new ExtractionRequest(
                descriptor,
                source,
                limits,
                ExtractionCancellation.none()));
        if (result.status() != ExtractionStatus.EXTRACTED || result.values().size() != 1) {
            throw new IllegalStateException("Synthetic binary extraction did not complete.");
        }
        final ExtractedFieldValue value = result.values().get(0);
        if (!"body".equals(value.fieldName()) || !"structured extraction sample".equals(value.text())) {
            throw new IllegalStateException("Synthetic binary text differs from the published fixture.");
        }
        final String record = "extraction-001\textracted-doc-001\tsource=synthetic-binary\t"
                + value.text() + "\n";
        try {
            Files.writeString(Path.of(arguments[2]), record, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (IOException | InvalidPathException | SecurityException exception) {
            System.err.println("Unable to create the example input file.");
            System.exit(2);
            return;
        }
        System.out.println("format=" + format);
        System.out.println("extraction-status=" + result.status());
        System.out.println("field=" + value.fieldName() + " chars=" + value.text().length());
        System.out.println("guidance-records=1");
    }
}
