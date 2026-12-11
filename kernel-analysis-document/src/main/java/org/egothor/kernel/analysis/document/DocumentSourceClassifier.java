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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.List;

/**
 * Byte-level document source classifier for supported baseline formats.
 *
 * <p>The classifier uses fixed signatures and bounded ZIP central-content inspection. It does not
 * trust filenames, local paths, MIME strings, embedded metadata, or external resources. It does not
 * fetch network resources and does not execute active content.</p>
 */
public final class DocumentSourceClassifier {

    private static final byte[] OLE2_MAGIC = {
            (byte) 0xd0, (byte) 0xcf, 0x11, (byte) 0xe0, (byte) 0xa1, (byte) 0xb1, 0x1a, (byte) 0xe1
    };
    private static final String[] ZIP_CLASSIFICATION_ENTRIES = {
            "[Content_Types].xml",
            "word/document.xml",
            "mimetype",
            "content.xml"
    };

    private DocumentSourceClassifier() {
    }

    /**
     * Detects the source format under the supplied resource limits.
     *
     * @param byteSource immutable source bytes
     * @param limits resource limits
     * @return detected format, or {@link DocumentSourceFormat#UNKNOWN} when the source cannot be
     *         classified safely under the supplied limits
     * @throws NullPointerException if an argument is {@code null}
     */
    public static DocumentSourceFormat detectFormat(
            final DocumentByteSource byteSource,
            final ExtractionResourceLimits limits) {
        try {
            final byte[] bytes = Objects.requireNonNull(byteSource, "byteSource").copyBytes(
                    Objects.requireNonNull(limits, "limits"));
            return detectFormat(bytes, limits);
        } catch (ExtractionRejectedException exception) {
            return DocumentSourceFormat.UNKNOWN;
        }
    }

    static DocumentSourceFormat detectFormat(
            final byte[] bytes,
            final ExtractionResourceLimits limits) {
        if (hasPdfMagic(bytes)) {
            return DocumentSourceFormat.PDF;
        }
        if (hasOle2Magic(bytes)) {
            return DocumentSourceFormat.DOC;
        }
        if (hasZipMagic(bytes)) {
            return detectZipFormat(bytes, limits);
        }
        return DocumentSourceFormat.UNKNOWN;
    }

    static boolean hasOle2Magic(final byte[] bytes) {
        if (bytes.length < OLE2_MAGIC.length) {
            return false;
        }
        for (int index = 0; index < OLE2_MAGIC.length; index++) {
            if (bytes[index] != OLE2_MAGIC[index]) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasPdfMagic(final byte[] bytes) {
        return bytes.length >= 5
                && bytes[0] == '%'
                && bytes[1] == 'P'
                && bytes[2] == 'D'
                && bytes[3] == 'F'
                && bytes[4] == '-';
    }

    private static boolean hasZipMagic(final byte[] bytes) {
        return bytes.length >= 4
                && bytes[0] == 'P'
                && bytes[1] == 'K'
                && (bytes[2] == 3 || bytes[2] == 5 || bytes[2] == 7)
                && (bytes[3] == 4 || bytes[3] == 6 || bytes[3] == 8);
    }

    private static DocumentSourceFormat detectZipFormat(
            final byte[] bytes,
            final ExtractionResourceLimits limits) {
        boolean hasDocxContentType = false;
        boolean hasWordDocument = false;
        byte[] odtMimeType = null;
        boolean hasOdtContent = false;
        try {
            final List<ZipEntryBytes> entries = ZipSupport.readSelectedEntries(
                    bytes,
                    limits,
                    ExtractionDeadline.from(limits),
                    ZIP_CLASSIFICATION_ENTRIES,
                    false,
                    new String[0],
                    new String[0]);
            for (ZipEntryBytes entry : entries) {
                if ("[Content_Types].xml".equals(entry.name())) {
                    hasDocxContentType = true;
                } else if ("word/document.xml".equals(entry.name())) {
                    hasWordDocument = true;
                } else if ("mimetype".equals(entry.name())) {
                    odtMimeType = entry.bytes();
                } else if ("content.xml".equals(entry.name())) {
                    hasOdtContent = true;
                }
            }
        } catch (IOException exception) {
            return DocumentSourceFormat.UNKNOWN;
        }
        if (isOdtMimeType(odtMimeType) && hasOdtContent) {
            return DocumentSourceFormat.ODT;
        }
        if (hasDocxContentType && hasWordDocument) {
            return DocumentSourceFormat.DOCX;
        }
        return DocumentSourceFormat.UNKNOWN;
    }

    private static boolean isOdtMimeType(final byte[] bytes) {
        if (bytes == null) {
            return false;
        }
        final String mimetype = new String(bytes, StandardCharsets.UTF_8).trim();
        return "application/vnd.oasis.opendocument.text".equals(mimetype);
    }

    static String safeEntryName(final String name) {
        if (name == null || name.isBlank()) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_MALFORMED_INPUT,
                    ExtractionDiagnosticCode.MALFORMED_INPUT);
        }
        final String normalized = name.replace('\\', '/');
        if (normalized.startsWith("/")
                || normalized.contains("../")
                || normalized.startsWith("../")
                || normalized.indexOf('\u0000') >= 0) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_SECURITY_RISK,
                    ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
        }
        return normalized;
    }
}
