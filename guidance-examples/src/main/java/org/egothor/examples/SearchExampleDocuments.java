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
 * Deterministic fixture set used by runnable GE5 search examples.
 *
 * <p>The fixture documents are intentionally small and synthetic. They provide distinct matches for
 * query-string, prefix, phrase, proximity, scoring, and controlled failure examples without
 * becoming a general-purpose search corpus.</p>
 */
final class SearchExampleDocuments {

    /** Fixture-set identifier surfaced by command output and catalog rows. */
    static final String FIXTURE_SET_ID = "ge5-search-documents-v1";

    private static final String SEARCH_KEY_POLICY_ID = "guidance-search-key-v1";
    private static final List<SearchFixture> FIXTURES = List.of(
            new SearchFixture(
                    "search-doc-001",
                    "search:alpha-beta",
                    "alpha beta guidance scoring anchor",
                    "fixture=ge5-search-v1;doc=alpha-beta"),
            new SearchFixture(
                    "search-doc-002",
                    "search:alpha-gap-beta",
                    "alpha gamma beta guided scoring signal",
                    "fixture=ge5-search-v1;doc=alpha-gap-beta"),
            new SearchFixture(
                    "search-doc-003",
                    "search:prefix-only",
                    "guideword prefixmatch diagnostics sample",
                    "fixture=ge5-search-v1;doc=prefix-only"));

    private SearchExampleDocuments() {
    }

    /**
     * Build deterministic add mutations for the GE5 search fixture set.
     *
     * @return immutable mutation list for the search examples.
     */
    static List<DocumentMutation> mutations() {
        final List<DocumentMutation> mutations = new ArrayList<>(FIXTURES.size());
        for (final SearchFixture fixture : FIXTURES) {
            mutations.add(new AddDocument(documentFromFixture(fixture)));
        }
        return List.copyOf(mutations);
    }

    private static DocumentInput documentFromFixture(final SearchFixture fixture) {
        return DocumentInput.withDocumentKeyAndMetadata(
                fixture.externalId(),
                List.of(new DocumentField(
                        PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        fixture.body().getBytes(StandardCharsets.UTF_8))),
                documentKey(fixture.documentKey()),
                DocumentMetadata.utf8(fixture.metadata()));
    }

    private static DocumentKey documentKey(final String value) {
        final byte[] normalized = value.getBytes(StandardCharsets.UTF_8);
        final byte[] preimage = DocumentKey.copyHashPreimageBytes(SEARCH_KEY_POLICY_ID, normalized);
        final Fnv1aTermHashFunction hashFunction = new Fnv1aTermHashFunction();
        final TermHash keyHash = hashFunction.hash(
                PersistentExampleSupport.KEY_HASH_ANCHOR,
                preimage,
                0,
                preimage.length);
        return DocumentKey.of(SEARCH_KEY_POLICY_ID, normalized, keyHash);
    }

    private record SearchFixture(String externalId, String documentKey, String body, String metadata) {
    }
}
