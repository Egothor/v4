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

package org.egothor.examples;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;

/**
 * Converts loaded guidance documentation source records into public indexing inputs.
 *
 * <p>This helper is intentionally narrow: it maps example-side Markdown source records to
 * {@link DocumentInput} objects without parsing Markdown, without reading generated HTML, and
 * without using kernel internals. The stable document key and metadata are both derived from
 * caller-visible documentation labels so rendered search hits remain safe for bug reports.</p>
 */
final class DocumentationCorpusDocumentInputs {

    private DocumentationCorpusDocumentInputs() {
    }

    /**
     * Builds add mutations for all loaded documentation source records.
     *
     * @param documents documents loaded from a source Markdown documentation root.
     * @return deterministic add mutations in loader order.
     */
    static List<DocumentMutation> mutations(final List<GuidanceDocumentationDocument> documents) {
        final List<DocumentMutation> mutations = new ArrayList<>(documents.size());
        for (final GuidanceDocumentationDocument document : documents) {
            mutations.add(new AddDocument(documentInput(document)));
        }
        return List.copyOf(mutations);
    }

    /**
     * Builds document inputs for each loaded documentation source record.
     *
     * @param documents documents loaded from the source Markdown documentation root.
     * @return deterministic ordered document inputs.
     */
    static List<DocumentInput> documents(final List<GuidanceDocumentationDocument> documents) {
        final List<DocumentInput> documentInputs = new ArrayList<>(documents.size());
        for (final GuidanceDocumentationDocument document : documents) {
            documentInputs.add(documentInput(document));
        }
        return List.copyOf(documentInputs);
    }

    private static DocumentInput documentInput(final GuidanceDocumentationDocument document) {
        final String relativePath = document.relativePath();
        return DocumentInput.withDocumentKeyAndMetadata(
                "docs:" + relativePath,
                List.of(new DocumentField(
                        PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        document.content().getBytes(StandardCharsets.UTF_8))),
                documentKey(relativePath),
                DocumentMetadata.utf8(metadataText(document)));
    }

    private static String metadataText(final GuidanceDocumentationDocument document) {
        final StringBuilder builder = new StringBuilder(96);
        builder.append("title=")
                .append(sanitizeMetadataValue(document.title()))
                .append(";section=")
                .append(sanitizeMetadataValue(document.section()))
                .append(";path=")
                .append(document.relativePath());
        return builder.toString();
    }

    private static String sanitizeMetadataValue(final String value) {
        final StringBuilder builder = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character == '\r' || character == '\n') {
                builder.append(' ');
            } else if (character == ';') {
                builder.append(',');
            } else {
                builder.append(character);
            }
        }
        return builder.toString().strip();
    }

    private static DocumentKey documentKey(final String relativePath) {
        final byte[] normalized = relativePath.getBytes(StandardCharsets.UTF_8);
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(
                PersistentExampleSupport.KEY_POLICY_ID,
                normalized);
        final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        final TermHash keyHash = hashFunction.hash(
                PersistentExampleSupport.KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
        return DocumentKey.of(PersistentExampleSupport.KEY_POLICY_ID, normalized, keyHash);
    }
}
