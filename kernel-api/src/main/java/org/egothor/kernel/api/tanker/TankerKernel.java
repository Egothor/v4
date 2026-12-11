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

package org.egothor.kernel.api.tanker;

import java.util.List;
import org.egothor.kernel.api.configuration.KernelConfiguration;
import org.egothor.kernel.api.exception.ManifestCommitException;
import org.egothor.kernel.api.exception.UnsupportedQueryException;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.manifest.ManifestCommitPlan;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.manifest.ManifestSnapshot;
import org.egothor.kernel.api.manifest.ReaderSnapshot;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;

/**
 * Top-level control-plane contract of the kernel.
 *
 * <p>Implementations orchestrate manifest lifecycle, immutable barrel fan-out, result merge,
 * delete-by-query, document mutations, dynamization, and cleanup scheduling. The tanker must not
 * own posting payloads or a mandatory global document routing table. Physical document location
 * remains barrel-local.
 *
 * <p><strong>Thread safety:</strong> implementations are expected to document their operational
 * thread-safety contract. Production implementations should support concurrent readers through
 * manifest snapshots and should serialize or otherwise safely coordinate commits.
 */
public interface TankerKernel extends AutoCloseable {

    /**
     * Opens kernel resources and validates the active manifest state.
     *
     * <p>Opening must validate that referenced active barrel metadata is compatible with the
     * available readers, codecs, storage backends, and plugin format versions. Implementations
     * should fail safely rather than partially opening an unsupported persistent format.
     */
    void open();

    /**
     * Opens kernel resources with an explicit immutable configuration profile aggregate.
     *
     * @param configuration kernel configuration profiles to validate and apply
     * @throws NullPointerException if {@code configuration} is {@code null}
     */
    void open(KernelConfiguration configuration);

    /**
     * Returns the currently active manifest snapshot without transferring reader ownership.
     *
     * @return active manifest snapshot
     */
    ManifestSnapshot activeManifest();

    /**
     * Acquires a reader snapshot that pins the active manifest generation.
     *
     * <p>The caller owns the returned snapshot and must close it when query execution or diagnostic
     * work using the snapshot is complete.
     *
     * @return reader snapshot owned by the caller
     */
    ReaderSnapshot acquireReaderSnapshot();

    /**
     * Publishes a new manifest generation using an atomic swap protocol.
     *
     * <p>Commit must be a logical manifest publication operation. Cleanup of obsolete barrel files
     * is best-effort maintenance and must not be treated as part of logical commit success.
     *
     * @return committed non-negative manifest generation identifier
     */
    long commit();

    /**
     * Publishes the supplied manifest commit plan.
     *
     * @param commitPlan validated manifest commit plan
     * @return committed manifest generation
     * @throws NullPointerException if {@code commitPlan} is {@code null}
     */
    ManifestGeneration commit(ManifestCommitPlan commitPlan);

    /**
     * Applies a batch of document mutations to unpublished barrel state.
     *
     * <p>Delete and update operations must use query-style fan-out and live-document state. They
     * must not rewrite immutable posting payloads in place.
     *
     * @param mutations ordered mutation batch
     * @return mutation summary
     * @throws NullPointerException if {@code mutations} or any element is {@code null}
     */
    IndexingResult applyMutations(List<DocumentMutation> mutations);

    /**
     * Executes a search request against all barrels in the currently active manifest snapshot.
     *
     * <p>Search is fan-out over active barrels followed by tanker-level ranking and result-window
     * selection. Every query path, including specialized or generated execution paths, must enforce
     * live-document state before producing a hit. A {@link SearchRequest#window()} selects a
     * one-based ranked window from the kernel ranking order; the kernel does not attach user
     * interface page, authorization, audit, redaction, or product-profile semantics to that
     * window.</p>
     *
     * @param request search request containing query expression and ranked result-window bound
     * @return ranked result window and hit-count statistics
     * @throws NullPointerException if {@code request} is {@code null}
     */
    SearchResult search(SearchRequest request);

    /**
     * Executes a query string against all barrels in the currently active manifest snapshot using
     * default search options.
     *
     * <p>This method is equivalent to
     * {@code search(query, topK, SearchOptions.defaults().withWindow(SearchWindow.first(topK)))}.
     * The default query-string policy uses strict parsing and has no configured default field, so
     * unscoped terms fail closed unless the caller supplies explicit query-string options through
     * {@link #search(String, int, SearchOptions)}.</p>
     *
     * @param query query string to parse and execute
     * @param topK maximum number of hits to retain; must be positive and must not exceed
     *        {@link SearchWindow#MAX_MAX_HITS}
     * @return immutable top-K result
     * @throws NullPointerException if {@code query} is {@code null}
     * @throws IllegalArgumentException if {@code topK} is zero, negative, or greater than
     *         {@link SearchWindow#MAX_MAX_HITS}
     * @throws UnsupportedQueryException if the query string cannot be parsed, cannot be bound to a
     *         configured field, requires unsupported query-language semantics, or otherwise fails
     *         closed with safe diagnostics
     */
    default SearchResult search(final String query, final int topK) {
        return search(query, topK, SearchOptions.defaults().withWindow(SearchWindow.first(topK)));
    }

    /**
     * Executes a public query string against all barrels in the currently active manifest snapshot.
     *
     * <p>Implementations parse the string according to {@link SearchOptions#queryStringOptions()}.
     * Implementations execute the Gamma exact, trailing-prefix, phrase, and ordered-proximity
     * Boolean subset: exact terms, valid prefix atoms such as {@code abc*}, quoted phrases,
     * bounded two-term ordered proximity such as {@code [a 0 b]}, implicit and explicit
     * {@code AND}, {@code OR}, {@code +}, {@code -}, {@code !}, field scopes, grouped field scopes,
     * and semantic parentheses. A proximity distance of {@code 0} means adjacent ordered matching.
     * Phrase and proximity clauses require compatible positional field evidence and an execution
     * context that can open explicit position-access ports; implementations must fail closed with
     * safe diagnostics when those requirements are not met. Unsupported general wildcard, range,
     * regex, fuzzy, automaton, prefix or wildcard inside phrase/proximity, unordered proximity,
     * span, slop, pure-negative, complement-root, and optimizer-owned shapes must fail closed
     * rather than silently degrading semantics.</p>
     *
     * <p>Unscoped terms require exactly one configured default query field in the supplied options.
     * Exact lookup remains analyzer normalization plus deterministic term identity with the target
     * field's index analyzer identity and numeric posting dictionary lookup. Prefix lookup uses the
     * implementation's documented prefix expansion policy, including diagnostics, degraded
     * execution, disclosure controls, and scoring mode. Multi-token phrase and proximity binding
     * uses whole-clause query analysis and verifies positions only for posting candidates after
     * live-document filtering. Single-token phrases execute as exact literal term requests.
     * Phrase/proximity scoring is the current component-term baseline; final scoring remains owned
     * by a later scoring milestone. Exact query-string lookup must not require a global or
     * barrel-local lexicon, and exact/prefix-only paths must not open position streams.</p>
     *
     * @implSpec The default implementation is a compatibility adapter for implementations that
     * still provide only the legacy first-window top-K query-string overload. It asks the legacy
     * overload for {@code options.window().rankingHitLimit()} ranked hits using an unambiguous
     * first-window {@link SearchWindow}, then returns only the caller's requested window. A
     * non-overriding implementation may therefore construct public {@link SearchHit} objects for
     * the retained prefix before this adapter slices the result. Implementations that can execute
     * ranked windows natively should override this method; callers should not treat this default
     * adapter as the most efficient deep-window implementation.
     *
     * @param query query string to parse and execute
     * @param options immutable search options, including query-string parse, default-field policy,
     *        and ranked result window
     * @return immutable ranked-window result
     * @throws NullPointerException if {@code query} or {@code options} is {@code null}
     * @throws IllegalArgumentException if the requested window requires retaining more than
     *         {@link SearchWindow#MAX_MAX_HITS} ranked hits and the implementation has not
     *         overridden this method with native window support
     * @throws UnsupportedQueryException if the query string cannot be parsed, cannot be bound to a
     *         configured field, requires unsupported query-language semantics, violates
     *         positive-anchor policy, cannot satisfy prefix expansion policy, or otherwise fails
     *         closed with safe diagnostics
     */
    default SearchResult search(final String query, final SearchOptions options) {
        java.util.Objects.requireNonNull(options, "options");
        final SearchWindow window = options.window();
        final int retainedHitLimit = window.rankingHitLimit();
        if (retainedHitLimit > SearchWindow.MAX_MAX_HITS) {
            throw new IllegalArgumentException(
                    "Default query-string window adapter requires window end rank to be no greater than "
                            + SearchWindow.MAX_MAX_HITS
                            + ": "
                            + retainedHitLimit);
        }
        final SearchOptions retainedPrefixOptions = options.withWindow(SearchWindow.first(retainedHitLimit));
        final SearchResult prefixResult = search(query, retainedHitLimit, retainedPrefixOptions);
        final List<SearchHit> prefixHits = prefixResult.hits();
        final int startIndex = Math.min(window.zeroBasedStartIndex(), prefixHits.size());
        final int endIndex = Math.min(prefixHits.size(), startIndex + window.maxHits());
        return new SearchResult(
                prefixHits.subList(startIndex, endIndex),
                prefixResult.totalHits(),
                prefixResult.totalHitRelation(),
                prefixResult.diagnostics());
    }

    /**
     * Executes a public query string against all barrels in the currently active manifest snapshot
     * as a first-window top-N compatibility adapter.
     *
     * <p>This method is equivalent to
     * {@code search(query, options.withWindow(SearchWindow.first(topK)))}.</p>
     *
     * @param query query string to parse and execute
     * @param topK maximum number of first-window hits to retain; must be positive and must not
     *        exceed {@link SearchWindow#MAX_MAX_HITS}
     * @param options immutable search options, including query-string parse and default-field policy
     * @return immutable first-window result
     * @throws NullPointerException if {@code query} or {@code options} is {@code null}
     * @throws IllegalArgumentException if {@code topK} is zero, negative, or greater than
     *         {@link SearchWindow#MAX_MAX_HITS}
     * @throws UnsupportedQueryException if query execution fails closed
     */
    SearchResult search(String query, int topK, SearchOptions options);

    /**
     * Deletes documents by evaluating the supplied query as a barrel fan-out operation.
     *
     * <p>Delete must mark live/deleted state and update barrel health metadata. It must not rewrite
     * posting payloads in place. Physical removal is deferred to rebuild, merge, split, or other
     * dynamization operations.
     *
     * @param query query expression used to select documents for delete marking
     * @return number of documents marked as deleted across active barrels
     * @throws NullPointerException if {@code query} is {@code null}
     */
    long deleteByQuery(Query query);

    /**
     * Deletes live documents addressed by a logical document key.
     *
     * <p>The operation resolves {@code key} against one manifest snapshot, validates the resolved
     * candidates immediately before publication, and clears matching live-document bits only. It
     * must not rewrite posting payloads, mutate barrel files in place, expose barrel-local physical
     * locations, treat {@code .gdbdk} lookup data as authoritative, or depend on a tanker-level
     * global document-routing map. A missing key is a valid no-op and returns {@code 0}.</p>
     *
     * <p>Documents without a {@link DocumentKey} remain valid ordinary indexed documents, but they
     * cannot be addressed by this method. Duplicate-key handling follows the implementation's
     * active document identity policy: unique-key profiles reject multiple live matches, while
     * duplicate-allowing profiles delete all live matches for the supplied key.</p>
     *
     * <p>This method is an atomic single-key lifecycle operation. It is not a public key-mutation
     * batch API and does not define all-or-nothing publication for multiple keys. Callers that need
     * to delete more than one key must issue separate calls and treat each call as an independent
     * manifest publication attempt.</p>
     *
     * <p>Implementations may perform storage I/O, liveDocs publication, manifest validation, and
     * cleanup scheduling before the method returns. Temporary resolver state and reader snapshots
     * remain owned by the implementation; the caller retains ownership of {@code key}. Work is at
     * least proportional to the number of active barrels that the configured resolver must inspect
     * or validate.</p>
     *
     * @param key logical document key to delete
     * @return number of live documents marked deleted
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws IllegalArgumentException if {@code key} is incompatible with the active document-key
     *         policy
     * @throws ManifestCommitException if publication fails, the resolved candidates are stale or
     *         unsafe for publication, document-key resolution is disabled or unavailable, or the
     *         active identity policy rejects the key state
     * @throws IllegalStateException if this kernel is closed
     */
    long deleteByDocumentKey(DocumentKey key);

    /**
     * Replaces one live document addressed by a logical document key.
     *
     * <p>The operation is delete plus add in one manifest publication generation. The old matching
     * live-document bit is cleared and {@code replacement} is compiled into a new immutable barrel;
     * no posting payload is mutated in place, and no existing {@code .gdbdk} accelerator is
     * authoritative or mutated in place. When {@code replacement} does not carry a document key,
     * the implementation indexes it with {@code key}. If it carries the same key, the replacement
     * is accepted. If it carries a different key, the call is rejected.</p>
     *
     * <p>A missing key is rejected under the B3 require-existing contract. Duplicate live matches
     * are rejected for update, including profiles that allow duplicate-key delete, because B3 does
     * not define update-all semantics. Documents without a key remain searchable through ordinary
     * query paths and may still be deleted by query-style APIs.</p>
     *
     * <p>This method is not an upsert. It never inserts {@code replacement} when {@code key} is
     * absent, and it does not expose an update-missing policy. It is also not a public key-mutation
     * batch API; each invocation targets exactly one key. Under a lazy document-key lookup policy,
     * a key update does not publish a separate accelerator-only generation. If the configured
     * resolver cannot resolve the key from the base snapshot or an explicitly allowed fallback,
     * the update fails without publishing a document lifecycle change.</p>
     *
     * <p>Physical barrel/local-document candidates used during resolution are not public stable
     * document identities and must not be cached or reused by callers. Old reader snapshots remain
     * stable and continue to observe the manifest generation that they pinned before this method
     * publishes a replacement generation.</p>
     *
     * <p>Implementations may perform storage I/O, replacement analysis, immutable barrel
     * publication, liveDocs publication, manifest validation, and cleanup scheduling before the
     * method returns. The caller retains ownership of {@code replacement}; implementations must
     * not retain mutable workspace-owned state from the supplied document after the publication
     * boundary. Work includes resolver cost over active barrels and the normal indexing cost of
     * the replacement document.</p>
     *
     * @param key logical document key to replace
     * @param replacement replacement document input
     * @return mutation summary; a successful replacement reports one added document and one
     *         deleted document
     * @throws NullPointerException if {@code key} or {@code replacement} is {@code null}
     * @throws IllegalArgumentException if {@code key} is incompatible with the active document-key
     *         policy or {@code replacement} carries a different document key
     * @throws ManifestCommitException if publication fails, the key is missing, duplicate live
     *         matches are found, document-key resolution is disabled or unavailable, or the
     *         resolved candidates are stale or unsafe for publication
     * @throws IllegalStateException if this kernel is closed
     */
    IndexingResult updateByDocumentKey(DocumentKey key, DocumentInput replacement);

    /**
     * Publishes input documents as one barrel-oriented document-key add-or-update operation.
     *
     * <p>The operation publishes the supplied documents as a set of new or replacement documents
     * represented by update/add barrel evidence. It evaluates all input documents against one base
     * manifest snapshot. Documents carrying a {@link DocumentKey} replace old live documents with
     * the same key by contributing those old documents to the delete set; documents without a key
     * are add-only. Missing old documents for a keyed input are not an error: no old document is
     * deleted for that key and the keyed input is still added as new immutable evidence. Duplicate
     * input keys are rejected in B3 because the operation does not create two new live documents
     * for the same key in one add-or-update barrel publication.</p>
     *
     * <p>The implementation publishes the old liveDocs changes and the new input barrel evidence
     * in one manifest generation. It must not expose or depend on public physical
     * {@code barrelId/localDocId} candidates as stable document identities, mutate posting payloads
     * in place, treat {@code .gdbdk} as authoritative, or use a tanker-level global routing map.
     * Existing reader snapshots continue to observe their pinned manifest generation.</p>
     *
     * <p>This method is not a generic key-mutation batch API. It has one barrel-shaped lifecycle
     * meaning: add every supplied document, and for keyed inputs also clear old live documents
     * resolved from the base manifest. It does not define arbitrary ordered key operations,
     * key-operation coalescing, unpublished replacement lookup, update-missing policy objects, or
     * upsert policy objects.</p>
     *
     * <p>When the configured resolver cannot use a lazy document-key lookup accelerator without
     * publishing a separate accelerator-only generation, implementations must use an explicitly
     * configured fallback or fail without publishing a lifecycle change.</p>
     *
     * <p><strong>Thread safety and failure behavior:</strong> implementations must serialize this
     * publication with other manifest-changing operations or provide an equivalent safety
     * guarantee. If validation, duplicate-input detection, resolver fallback, barrel publication,
     * liveDocs publication, or manifest commit fails, the method fails by exception and must not
     * expose a partially published lifecycle change through the active manifest. Persistent
     * implementations may have storage-specific recovery rules after an ambiguous commit failure,
     * but old reader snapshots remain bound to their previously pinned generation.</p>
     *
     * <p>Implementations may perform storage I/O, document analysis, immutable barrel publication,
     * liveDocs publication, manifest validation, and cleanup scheduling before the method returns.
     * The caller retains ownership of the supplied {@code Iterable} and document inputs; an
     * implementation must not retain mutable workspace-owned input state after the publication
     * boundary. Work is at least proportional to the number of input documents, keyed inputs, and
     * active barrels that the configured resolver must inspect or validate.</p>
     *
     * @param documents input documents to publish; each element must be non-{@code null}
     * @return logical counts for the add-or-update publication
     * @throws NullPointerException if {@code documents} or any element is {@code null}
     * @throws IllegalArgumentException if duplicate input document keys are supplied or an input
     *         document exceeds resident barrel capacity
     * @throws ManifestCommitException if publication fails, resolution is unavailable, candidate
     *         validation rejects the delete set, or the active identity policy rejects old duplicate
     *         matches
     * @throws IllegalStateException if this kernel is closed
     */
    DocumentKeyAddOrUpdateResult addOrUpdateDocumentsByDocumentKey(Iterable<DocumentInput> documents);

    /**
     * Closes kernel resources.
     *
     * <p>Closing must release owned resources deterministically. It must not invalidate already
     * handed-out reader snapshots unless the implementation explicitly documents that ownership
     * model.
     */
    @Override
    void close();
}
