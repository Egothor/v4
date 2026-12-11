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
 * Deterministic fixture set for {@code GE-DOCUMENT-KEY-LIFECYCLE-001}.
 *
 * <p>Each fixture is intentionally small and deterministic. The values are arranged so delete,
 * update, and retained paths can each be verified by exact-term probes.</p>
 */
final class DocumentKeyLifecycleExampleDocuments {

    /** Fixture-set identifier surfaced by command output and diagnostics. */
    static final String GE5_FIXTURE_SET_ID = "ge5-document-key-lifecycle-v1";

    /** External id for the document that is expected to be deleted by key. */
    private static final String DELETE_TARGET_EXTERNAL_ID = "lifecycle-doc-delete";
    /** External id for the document that is expected to be updated by key. */
    private static final String UPDATE_TARGET_EXTERNAL_ID = "lifecycle-doc-update";
    /** External id for the control document that remains unchanged. */
    private static final String RETAINED_EXTERNAL_ID = "lifecycle-doc-retained";
    /** External id for the document replaced by add-or-update. */
    private static final String ADD_OR_UPDATE_EXISTING_EXTERNAL_ID = "lifecycle-doc-add-or-update-existing";

    /** Deterministic key label used by delete and update fixture docs. */
    private static final String DELETE_TARGET_KEY_VALUE = "example-doc-lifecycle-delete";
    /** Deterministic key label used by the document that is updated. */
    private static final String UPDATE_TARGET_KEY_VALUE = "example-doc-lifecycle-update";
    /** Deterministic key label used by the document kept live as baseline. */
    private static final String RETAINED_KEY_VALUE = "example-doc-lifecycle-retained";
    /** Deterministic key label used by add-or-update replacement. */
    private static final String ADD_OR_UPDATE_EXISTING_KEY_VALUE = "example-doc-lifecycle-add-or-update-existing";
    /** Deterministic key label used by add-or-update missing-key addition. */
    private static final String ADD_OR_UPDATE_NEW_KEY_VALUE = "example-doc-lifecycle-add-or-update-new";

    /** External id for the replacement payload produced by update-by-key. */
    private static final String UPDATE_REPLACEMENT_EXTERNAL_ID = "lifecycle-doc-update-replacement";
    /** External id for the replacement payload produced by add-or-update. */
    private static final String ADD_OR_UPDATE_REPLACEMENT_EXTERNAL_ID =
            "lifecycle-doc-add-or-update-replacement";
    /** External id for the new payload produced by add-or-update. */
    private static final String ADD_OR_UPDATE_NEW_EXTERNAL_ID = "lifecycle-doc-add-or-update-new";

    /** Probe term proving deletion by key should remove one document from exact search. */
    private static final String DELETED_TERM = "deletetoken";
    /** Probe term proving updated content is visible after update-by-key. */
    private static final String UPDATE_TERM = "updatedtoken";
    /** Probe term proving untouched content remains searchable after lifecycle operations. */
    private static final String RETAINED_TERM = "retainedtoken";
    /** Probe term proving the old add-or-update target content is no longer live. */
    private static final String ADD_OR_UPDATE_ORIGINAL_TERM = "addupdateoriginal";
    /** Probe term proving add-or-update replaced an existing keyed document. */
    private static final String ADD_OR_UPDATE_REPLACED_TERM = "addupdatereplaced";
    /** Probe term proving add-or-update added a missing keyed document. */
    private static final String ADD_OR_UPDATE_ADDED_TERM = "addupdateadded";

    /** Fixture bundle with explicit logical roles used in the command output assertions. */
    private static final List<LifecycleFixture> FIXTURES = List.of(
            new LifecycleFixture(
                    DELETE_TARGET_EXTERNAL_ID,
                    DELETE_TARGET_KEY_VALUE,
                    "This document carries " + DELETED_TERM + " and is deleted by lifecycle flow."),
            new LifecycleFixture(
                    UPDATE_TARGET_EXTERNAL_ID,
                    UPDATE_TARGET_KEY_VALUE,
                    "This document is updated and its content changes before exact search."),
            new LifecycleFixture(
                    RETAINED_EXTERNAL_ID,
                    RETAINED_KEY_VALUE,
                    "This document keeps " + RETAINED_TERM + " and remains searchable."),
            new LifecycleFixture(
                    ADD_OR_UPDATE_EXISTING_EXTERNAL_ID,
                    ADD_OR_UPDATE_EXISTING_KEY_VALUE,
                    "This document carries " + ADD_OR_UPDATE_ORIGINAL_TERM
                            + " before add-or-update replacement."));

    /**
     * Replacement body keeps {@link #UPDATE_TERM} as the expected post-update probe.
     */
    private static final String REPLACEMENT_BODY =
            "This document is now updated and searchable by " + UPDATE_TERM + " after replacement.";
    /** Replacement body visible only after add-or-update replaces an existing key. */
    private static final String ADD_OR_UPDATE_REPLACEMENT_BODY =
            "This document is now replaced by add-or-update and searchable by "
                    + ADD_OR_UPDATE_REPLACED_TERM
                    + " after replacement.";
    /** New body visible only after add-or-update adds a previously missing key. */
    private static final String ADD_OR_UPDATE_NEW_BODY =
            "This document is added by add-or-update for a missing key and searchable by "
                    + ADD_OR_UPDATE_ADDED_TERM
                    + " after insertion.";

    private DocumentKeyLifecycleExampleDocuments() {
    }

    /**
     * Build seeded fixture mutations for the first open phase.
     *
     * @return add mutations for all fixtures.
     */
    static List<DocumentMutation> seededMutations() {
        final List<DocumentMutation> mutations = new ArrayList<>(FIXTURES.size());
        for (final LifecycleFixture fixture : FIXTURES) {
            mutations.add(new AddDocument(documentFromFixture(fixture)));
        }
        return mutations;
    }

    /** Key for the delete step. */
    static DocumentKey deleteTargetKey() {
        return documentKeyFor(DELETE_TARGET_KEY_VALUE);
    }

    /** Key for the update step. */
    static DocumentKey updateTargetKey() {
        return documentKeyFor(UPDATE_TARGET_KEY_VALUE);
    }

    /**
     * Replacement input used by the update-by-key call.
     *
     * <p>Only content and external id are replaced; the method still targets the same logical key so
     * update semantics are represented through delete-plus-add behavior.
     * </p>
     *
     * @return deterministic replacement fixture.
     */
    static DocumentInput replacementDocument() {
        return DocumentInput.withDocumentKeyAndMetadata(
                UPDATE_REPLACEMENT_EXTERNAL_ID,
                List.of(new DocumentField(
                        PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        REPLACEMENT_BODY.getBytes(StandardCharsets.UTF_8))),
                updateTargetKey(),
                DocumentMetadata.utf8("scenario=document-key-lifecycle, operation=update"));
    }

    /**
     * Documents supplied to the add-or-update call.
     *
     * <p>The first input carries a key that already exists in the index and should replace old live
     * content. The second input carries a key that has no live match and should therefore be added
     * as new immutable evidence under the public add-or-update contract.</p>
     *
     * @return deterministic add-or-update inputs.
     */
    static List<DocumentInput> addOrUpdateDocuments() {
        return List.of(
                DocumentInput.withDocumentKeyAndMetadata(
                        ADD_OR_UPDATE_REPLACEMENT_EXTERNAL_ID,
                        List.of(new DocumentField(
                                PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                                ADD_OR_UPDATE_REPLACEMENT_BODY.getBytes(StandardCharsets.UTF_8))),
                        documentKeyFor(ADD_OR_UPDATE_EXISTING_KEY_VALUE),
                        DocumentMetadata.utf8(
                                "scenario=document-key-lifecycle, operation=add-or-update-replace")),
                DocumentInput.withDocumentKeyAndMetadata(
                        ADD_OR_UPDATE_NEW_EXTERNAL_ID,
                        List.of(new DocumentField(
                                PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                                ADD_OR_UPDATE_NEW_BODY.getBytes(StandardCharsets.UTF_8))),
                        documentKeyFor(ADD_OR_UPDATE_NEW_KEY_VALUE),
                        DocumentMetadata.utf8("scenario=document-key-lifecycle, operation=add-or-update-add")));
    }

    static String deletedTerm() {
        return DELETED_TERM;
    }

    static String updatedTerm() {
        return UPDATE_TERM;
    }

    static String retainedTerm() {
        return RETAINED_TERM;
    }

    static String addOrUpdateOriginalTerm() {
        return ADD_OR_UPDATE_ORIGINAL_TERM;
    }

    static String addOrUpdateReplacedTerm() {
        return ADD_OR_UPDATE_REPLACED_TERM;
    }

    static String addOrUpdateAddedTerm() {
        return ADD_OR_UPDATE_ADDED_TERM;
    }

    /** Exposed for command diagnostics and tests. */
    static String fixtureSetId() {
        return GE5_FIXTURE_SET_ID;
    }

    /**
     * Convert one fixture tuple into an indexed searchable payload.
     *
     * @param fixture static fixture tuple.
     * @return document input with key and metadata.
     */
    private static DocumentInput documentFromFixture(final LifecycleFixture fixture) {
        return DocumentInput.withDocumentKeyAndMetadata(
                fixture.externalId(),
                List.of(new DocumentField(
                        PersistentExampleSupport.INDEX_BODY_FIELD_NAME,
                        fixture.body().getBytes(StandardCharsets.UTF_8))),
                documentKeyFor(fixture.documentKey()),
                DocumentMetadata.utf8("scenario=document-key-lifecycle, source=" + fixture.documentKey()));
    }

    /**
     * Build deterministic {@link DocumentKey} from stable fixture text.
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
     * Internal tuple for deterministic fixture rows.
     *
     * @param externalId external ID.
     * @param documentKey key material.
     * @param body indexed body text.
     */
    private record LifecycleFixture(String externalId, String documentKey, String body) {
    }
}
