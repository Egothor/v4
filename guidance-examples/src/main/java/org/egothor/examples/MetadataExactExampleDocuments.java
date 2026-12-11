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
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;

/**
 * Deterministic metadata-only fixture set used by
 * {@code GE-INDEX-METADATA-EXACT-001}.
 *
 * <p>The fixtures demonstrate metadata-first indexing: document bodies are searchable, while identity is
 * intentionally supplied as a public external id only. This keeps the output focused on result
 * materialization payload, not key-based addressing.</p>
 */
final class MetadataExactExampleDocuments {

    /** Fixture-set identifier surfaced in command output. */
    private static final String GE2_METADATA_SET_ID = "ge2-metadata-documents-v1";

    /**
     * Stable metadata-only fixture documents.
     *
     * <p>Metadata text explains the intent of each fixture so search output can be interpreted as a
     * deterministic training example.</p>
     */
    private static final List<MetadataFixture> FIXTURES = List.of(
            new MetadataFixture(
                    "fixture-doc-001",
                    "Metadata first record for result materialization and deterministic replay.",
                    "fixture=metadata-only-v1, scenario=exact-search"),
            new MetadataFixture(
                    "fixture-doc-002",
                    "Metadata second record shows that keyed identity is optional for searchable docs.",
                    "fixture=metadata-only-v1, scenario=search-materialize"),
            new MetadataFixture(
                    "fixture-doc-003",
                    "Metadata-only documents keep indexed content and metadata payload separate.",
                    "fixture=metadata-only-v1, scenario=exact-query")
    );

    private MetadataExactExampleDocuments() {
    }

    /**
     * Build deterministic metadata-only add mutations.
     *
     * @return list of metadata-only document mutations.
     */
    static List<DocumentMutation> mutations() {
        final List<DocumentMutation> mutations = new ArrayList<>(FIXTURES.size());
        for (final MetadataFixture fixture : FIXTURES) {
            mutations.add(new AddDocument(documentFromFixture(fixture)));
        }
        return mutations;
    }

    /**
     * Convert one fixture into metadata-only input.
     *
     * @param fixture metadata fixture tuple.
     * @return deterministic metadata-only document input.
     */
    private static DocumentInput documentFromFixture(final MetadataFixture fixture) {
        return DocumentInput.withDocumentMetadata(
                fixture.externalId(),
                List.of(new DocumentField(PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        fixture.body().getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(fixture.metadata()));
    }

    /**
     * Exposed for command output and test diagnostics.
     *
     * @return identifier for this fixture group.
     */
    static String fixtureSetId() {
        return GE2_METADATA_SET_ID;
    }

    /**
     * Stable metadata-only fixture tuple.
     *
     * @param externalId external identifier to keep traceability.
     * @param body searchable body content.
     * @param metadata fixture metadata payload.
     */
    private record MetadataFixture(String externalId, String body, String metadata) {
    }
}
