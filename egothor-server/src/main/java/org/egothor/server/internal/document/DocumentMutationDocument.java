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

package org.egothor.server.internal.document;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.doc.DocumentMetadata;

/**
 * Internal T11 document mutation payload.
 *
 * <p>The document contains caller-supplied fields, an optional caller-supplied document key, and
 * optional opaque kernel metadata. It is not a raw source-document store and does not retain
 * original files or extracted source material outside the public kernel DTOs.</p>
 *
 * @param externalId safe caller correlation id for kernel document input
 * @param documentKey optional user-supplied document key
 * @param fields bounded field values
 * @param metadata optional opaque kernel document metadata
 */
public record DocumentMutationDocument(
        String externalId,
        DocumentMutationDocumentKey documentKey,
        List<DocumentMutationField> fields,
        DocumentMetadata metadata) {

    /**
     * Creates a validated immutable document mutation payload.
     *
     * <p>The field list is defensively copied and must contain at least one non-null field. The
     * optional document key and metadata are passed only to public kernel mutation DTOs; T11 does
     * not persist raw source documents or include raw key, field, or metadata values in diagnostics
     * or audit payloads.</p>
     *
     * @throws NullPointerException if {@code externalId}, {@code fields}, or any field is
     *         {@code null}
     * @throws IllegalArgumentException if {@code externalId} is blank, too long, or {@code fields}
     *         is empty
     */
    public DocumentMutationDocument {
        externalId = DocumentMutationDocumentKey.requireText(externalId, "externalId", 128);
        fields = List.copyOf(Objects.requireNonNull(fields, "fields"));
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("fields must not be empty.");
        }
        for (int index = 0; index < fields.size(); index++) {
            Objects.requireNonNull(fields.get(index), "fields[" + index + "]");
        }
    }

    /**
     * Returns whether the document carries a document key.
     *
     * @return {@code true} when a key is present
     */
    public boolean hasDocumentKey() {
        return documentKey != null;
    }
}
