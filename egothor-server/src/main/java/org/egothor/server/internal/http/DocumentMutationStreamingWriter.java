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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.egothor.server.internal.document.DocumentMutationDocument;
import org.egothor.server.internal.document.DocumentMutationDocumentKey;
import org.egothor.server.internal.document.DocumentMutationResult;
import org.egothor.server.internal.document.DocumentMutationService;
import org.egothor.server.internal.document.DocumentMutationContext;
import org.egothor.server.internal.document.PutDocumentRequest;

final class DocumentMutationStreamingWriter implements HttpStreamingDocumentWriter {

    private static final String DEFAULT_HTTP_DOCUMENT_KEY_POLICY_ID = "default-document-key";

    private final DocumentMutationService service;

    DocumentMutationStreamingWriter(final DocumentMutationService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public DocumentMutationResult write(
            final String indexId,
            final HttpStreamingDocument document,
            final DocumentMutationContext context) {
        final DocumentMutationDocumentKey key = document.documentKey() == null
                ? null
                : new DocumentMutationDocumentKey(
                        DEFAULT_HTTP_DOCUMENT_KEY_POLICY_ID,
                        document.documentKey().getBytes(StandardCharsets.UTF_8));
        final DocumentMutationDocument mutationDocument = new DocumentMutationDocument(
                document.externalId(),
                key,
                document.fields(),
                document.metadata());
        return service.putDocument(new PutDocumentRequest(indexId, mutationDocument), context);
    }
}
