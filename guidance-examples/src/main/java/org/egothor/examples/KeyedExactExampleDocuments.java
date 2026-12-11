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
 * Deterministic fixture set used by {@code GE-INDEX-KEYED-EXACT-001}.
 *
 * <p>Each fixture intentionally carries a document key and short body text to show how keyed
 * documents are indexed and then materialized through public search-hit output.</p>
 */
final class KeyedExactExampleDocuments {

    /** Fixture-set identifier surfaced by the command output. */
    private static final String GE2_KEYED_SET_ID = "ge2-keyed-documents-v1";
    /**
     * Body fixtures are stable and intentionally small.
     *
     * <p>Only the first fixture includes the exact-term probe {@code quick}, so expected output
     * remains deterministic without accidental second matches.</p>
     */
    private static final List<KeyedFixture> FIXTURES = List.of(
            new KeyedFixture(
                    "fixture-doc-001",
                    "example-doc-001",
                    "The quick brown fox jumps over the lazy dog."),
            new KeyedFixture(
                    "fixture-doc-002",
                    "example-doc-002",
                    "Deterministic keyed indexing example for reusable guidance flows."),
            new KeyedFixture(
                    "fixture-doc-003",
                    "example-doc-003",
                    "The exact term lookup uses deterministic term hashes and reopen verification.")
    );

    private KeyedExactExampleDocuments() {
    }

    /**
     * Build deterministic add mutations for all keyed fixtures.
     *
     * @return list of keyed add mutations used by the command flow.
     */
    static List<DocumentMutation> mutations() {
        final List<DocumentMutation> mutations = new ArrayList<>(FIXTURES.size());
        for (final KeyedFixture fixture : FIXTURES) {
            mutations.add(new AddDocument(documentFromFixture(fixture)));
        }
        return mutations;
    }

    /**
     * Convert one fixture into a stable {@link DocumentInput} instance.
     *
     * <p>The same {@link org.egothor.kernel.api.doc.DocumentMetadata} marker is used across fixtures
     * to provide a predictable source label in rendered output.</p>
     *
     * @param fixture one fixture tuple.
     * @return deterministic document input.
     */
    private static DocumentInput documentFromFixture(final KeyedFixture fixture) {
        return DocumentInput.withDocumentKeyAndMetadata(
                fixture.externalId(),
                List.of(new DocumentField(PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        fixture.body().getBytes(StandardCharsets.UTF_8))),
                documentKey(fixture.documentKey()),
                DocumentMetadata.utf8("source=guidance-examples"));
    }

    /**
     * Build a reproducible keyed document identifier from static fixture text.
     *
     * @param value stable key text.
     * @return deterministic document key.
     */
    private static DocumentKey documentKey(final String value) {
        final byte[] normalized = value.getBytes(StandardCharsets.UTF_8);
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(PersistentExampleSupport.KEY_POLICY_ID, normalized);
        final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        final TermHash keyHash = hashFunction.hash(
                PersistentExampleSupport.KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
        return DocumentKey.of(PersistentExampleSupport.KEY_POLICY_ID, normalized, keyHash);
    }

    static String fixtureSetId() {
        return GE2_KEYED_SET_ID;
    }

    /**
     * Stable fixture tuple for deterministic keyed sample data.
     *
     * @param externalId external identifier exposed through search/materialization APIs.
     * @param documentKey stable public key value.
     * @param body indexed body text.
     */
    private record KeyedFixture(String externalId, String documentKey, String body) {
    }
}
