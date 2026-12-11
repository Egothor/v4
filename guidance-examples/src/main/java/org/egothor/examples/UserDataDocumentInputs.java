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
 * Converts example-owned structured user-data records into public indexing inputs.
 */
final class UserDataDocumentInputs {

    private static final String USER_DATA_KEY_POLICY_ID = "guidance-user-data-key-v1";

    private UserDataDocumentInputs() {
    }

    static List<DocumentMutation> mutations(final List<GuidanceUserDataRecord> records) {
        final List<DocumentMutation> mutations = new ArrayList<>(records.size());
        for (final GuidanceUserDataRecord record : records) {
            mutations.add(new AddDocument(documentInput(record)));
        }
        return List.copyOf(mutations);
    }

    private static DocumentInput documentInput(final GuidanceUserDataRecord record) {
        final List<DocumentField> fields = List.of(new DocumentField(
                PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                record.body().getBytes(StandardCharsets.UTF_8)));
        if (record.hasDocumentKey() && record.hasMetadata()) {
            return DocumentInput.withDocumentKeyAndMetadata(
                    record.externalId(),
                    fields,
                    documentKey(record.documentKey()),
                    DocumentMetadata.utf8(record.metadata()));
        }
        if (record.hasDocumentKey()) {
            return DocumentInput.withDocumentKey(record.externalId(), fields, documentKey(record.documentKey()));
        }
        return DocumentInput.withDocumentMetadata(
                record.externalId(),
                fields,
                DocumentMetadata.utf8(record.metadata()));
    }

    private static DocumentKey documentKey(final String normalizedKey) {
        final byte[] normalized = normalizedKey.getBytes(StandardCharsets.UTF_8);
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(USER_DATA_KEY_POLICY_ID, normalized);
        final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        final TermHash keyHash = hashFunction.hash(
                PersistentExampleSupport.KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
        return DocumentKey.of(USER_DATA_KEY_POLICY_ID, normalized, keyHash);
    }
}
