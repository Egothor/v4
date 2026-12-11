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
 * Deterministic fixture set for {@code GE-CLEANUP-DRY-RUN-001}.
 *
 * <p>Fixtures are designed so dry-run maintenance can be observed after deterministic lifecycle
 * mutations without relying on host-specific indexing state.</p>
 */
final class CleanupDryRunExampleDocuments {

    /** Fixture-set identifier surfaced by command diagnostics. */
    private static final String GE6_CLEANUP_SET_ID = "cleanup-dry-run-v1";

    /** External id for the document removed by delete-by-key. */
    private static final String DELETE_TARGET_EXTERNAL_ID = "cleanup-doc-delete";
    /** External id for the document that is updated by key before cleanup. */
    private static final String UPDATE_TARGET_EXTERNAL_ID = "cleanup-doc-update";
    /** External id for the control document that remains unchanged. */
    private static final String RETAINED_EXTERNAL_ID = "cleanup-doc-retained";

    /** Deterministic key value for cleanup delete step. */
    private static final String DELETE_TARGET_KEY_VALUE = "cleanup-doc-key-delete";
    /** Deterministic key value for cleanup update step. */
    private static final String UPDATE_TARGET_KEY_VALUE = "cleanup-doc-key-update";
    /** Deterministic key value for retained control doc. */
    private static final String RETAINED_KEY_VALUE = "cleanup-doc-key-retained";

    /** Replacement external id used by update-by-key operation output probe. */
    private static final String UPDATE_REPLACEMENT_EXTERNAL_ID = "cleanup-doc-update-replacement";

    /** Probe term for the deleted document. */
    private static final String DELETED_TERM = "cleanup-delete-token";
    /** Probe term for the pre-replacement document content. */
    private static final String UPDATE_TERM = "cleanup-update-token";
    /** Probe term for unchanged retained document. */
    private static final String RETAINED_TERM = "cleanup-retained-token";

    /** Probe term expected only after replacement update. */
    private static final String UPDATE_REPLACEMENT_TERM = "cleanup-replaced-token";

    /**
     * Fixture bundle mirrors lifecycle command behavior:
     * one delete target, one update target, one retained control doc.
     */
    private static final List<CleanupFixture> FIXTURES = List.of(
            new CleanupFixture(
                    DELETE_TARGET_EXTERNAL_ID,
                    DELETE_TARGET_KEY_VALUE,
                    "This document is indexed under a delete target and should become non-live.",
                    "scenario=cleanup-dry-run, role=delete-target",
                    DELETED_TERM),
            new CleanupFixture(
                    UPDATE_TARGET_EXTERNAL_ID,
                    UPDATE_TARGET_KEY_VALUE,
                    "This document is replaced during deterministic update-by-key flow.",
                    "scenario=cleanup-dry-run, role=update-target",
                    UPDATE_TERM),
            new CleanupFixture(
                    RETAINED_EXTERNAL_ID,
                    RETAINED_KEY_VALUE,
                    "This document remains untouched and should stay searchable.",
                    "scenario=cleanup-dry-run, role=retained",
                    RETAINED_TERM));

    /** Replacement content is intentionally tied to the replacement probe term above. */
    private static final String REPLACEMENT_BODY = "This document is replaced and searchable by "
            + UPDATE_REPLACEMENT_TERM;

    private CleanupDryRunExampleDocuments() {
    }

    /**
     * Build seeded mutations for lifecycle operations.
     *
     * @return deterministic fixture mutations.
     */
    static List<DocumentMutation> seededMutations() {
        final List<DocumentMutation> mutations = new ArrayList<>(FIXTURES.size());
        for (final CleanupFixture fixture : FIXTURES) {
            mutations.add(new AddDocument(documentFromFixture(fixture)));
        }
        return mutations;
    }

    /** Target key for deterministic delete step. */
    static DocumentKey deleteTargetKey() {
        return documentKeyFor(DELETE_TARGET_KEY_VALUE);
    }

    /** Target key for deterministic update step. */
    static DocumentKey updateTargetKey() {
        return documentKeyFor(UPDATE_TARGET_KEY_VALUE);
    }

    /**
     * Replacement document payload for update-by-key flow.
     *
     * @return deterministic replacement input.
     */
    static DocumentInput replacementDocument() {
        return DocumentInput.withDocumentKeyAndMetadata(
                UPDATE_REPLACEMENT_EXTERNAL_ID,
                List.of(new DocumentField(
                        PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        REPLACEMENT_BODY.getBytes(StandardCharsets.UTF_8))),
                updateTargetKey(),
                DocumentMetadata.utf8("scenario=cleanup-dry-run, role=update-replacement"));
    }

    /**
     * Probe term for deleted document assertions.
     *
     * @return term expected to be absent after delete-by-key.
     */
    static String deletedTerm() {
        return DELETED_TERM;
    }

    /**
     * Probe term for pre-update content assertions.
     *
     * @return term expected only when legacy content is still present.
     */
    static String updatedTerm() {
        return UPDATE_TERM;
    }

    /**
     * Probe term for unchanged retained document.
     *
     * @return term always expected to remain present.
     */
    static String retainedTerm() {
        return RETAINED_TERM;
    }

    /**
     * Probe term for replacement document assertions.
     *
     * @return term expected after update-by-key replacement.
     */
    static String replacedTerm() {
        return UPDATE_REPLACEMENT_TERM;
    }

    /** Exposed for command output and tests. */
    static String fixtureSetId() {
        return GE6_CLEANUP_SET_ID;
    }

    /**
     * Build one deterministic metadata-bearing fixture payload.
     *
     * @param fixture fixture tuple.
     * @return deterministic document input.
     */
    private static DocumentInput documentFromFixture(final CleanupFixture fixture) {
        final String body = fixture.body() + " " + fixture.searchTerm();
        final String metadata = fixture.metadata() + ", term=" + fixture.searchTerm();
        return DocumentInput.withDocumentKeyAndMetadata(
                fixture.externalId(),
                List.of(new DocumentField(
                        PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        body.getBytes(StandardCharsets.UTF_8))),
                documentKeyFor(fixture.documentKey()),
                DocumentMetadata.utf8(metadata));
    }

    /**
     * Build stable fixture keys with fixed policy and term-hash anchor.
     *
     * @param value key source text.
     * @return deterministic document key.
     */
    private static DocumentKey documentKeyFor(final String value) {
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

    /**
     * Internal tuple for deterministic cleanup fixture rows.
     *
     * @param externalId external ID.
     * @param documentKey key material.
     * @param body fixture body.
     * @param metadata fixture metadata.
     * @param searchTerm probe term used in command assertions.
     */
    private record CleanupFixture(String externalId, String documentKey, String body, String metadata, String searchTerm) {
    }
}
