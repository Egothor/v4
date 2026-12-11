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

/**
 * Defines the EGOTHOR document-store server service substrate.
 *
 * <p>The module contains the closed Kappa K2 internal document-store storage foundation for
 * validated opaque identifiers, SHA-256 fingerprints, storage-root derivation, payload references,
 * scoped security records, legacy dedupe-scope evidence records, Kappa-owned
 * catalog/current-generation publication metadata,
 * scalable catalog roots and pages for item/file/current-version binding, sealed source segment
 * payload artifacts, and an internal K3 authorized operation layer for store/current/historical
 * read/version-list operations. It also contains the internal K5 safe metadata, provenance, and
 * projection descriptor model for bounded item/file metadata, source/acquisition provenance, safe
 * projection diagnostics, and projection compatibility evidence, plus the internal K6 bounded
 * token-based snippet and description selector over already-safe projection fields. K7 adds
 * target-agnostic source indexing marker and externally reported status evidence only. K8 adds
 * package-internal document-store security-domain compatibility, reclassification,
 * declassification, fail-closed revalidation, and Compartmented Retention Hold planning evidence
 * without storage-level retention mutation. K9 adds package-internal version-history mutation
 * planning, Kappa-owned model commit sequences, bounded text deltas, explicit result durability,
 * retention/purge model behavior, Compartmented Retention Hold model state, and
 * lower-filesystem-dedupe-friendly payload alignment; it does not add direct Kappa-owned logical
 * content dedupe. K10 adds a package-internal short-lived JWT/JWS document-server authorization
 * token model with Ed25519 JWS signing and fail-closed local validation for independent
 * document-server authority snapshots, plus a K10c package-internal public-verification-material
 * readiness and token-verification substrate for the independent document-server runtime. K11a
 * adds a package-internal source-key model, exact UTF-8 source-key canonicalization bounded to
 * 8,192 canonical UTF-8 bytes, SHA-256 domain-separated source-key lookup hashing,
 * collision-safe persistent source-key catalog pages with compact hash-slot locators and
 * variable-length source-key records, and source-key based internal store/read/version-list helpers
 * that map user-facing source keys to internal {@code StoredItemId} values without relaxing item-id
 * validation. K11b adds package-internal durable stored-object security-label persistence for
 * item, item-version, and file-version catalog surfaces without exporting Kappa storage internals
 * or adding authorization decisions. K11c adds an exported shared document security policy
 * semantics boundary for Bell-LaPadula and Biba checks so Kappa, document-server code, and the
 * regulated backend can depend on the same supported confidentiality, compartment, integrity, and
 * selected write-rule semantics without importing server internals. K11d adds a package-internal
 * document-server operation authorization foundation that maps closed operation kinds to K10
 * permissions and K11c read, write, or governance semantics over K11b durable stored labels without
 * exporting route handlers or Kappa authorization internals. The
 * exported K10c runtime facade package exposes only public verification-material readiness
 * contracts for the physical document-server daemon, and the exported K11c security package
 * exposes only pure immutable policy input and decision types. K11j adds package-internal safe
 * result-card metadata status/value records and maps them through the K11i runtime facade without
 * making display metadata authorization, routing, lookup, scoring, or storage-locator truth.
 * K11k adds a narrow exported index-from-source facade that releases current source payloads only
 * through K10c token validation and the K11g/K11e/K11d strict-audit path, constructs trusted
 * {@code ds:} document keys, and delegates target-index authorization and mutation to a
 * caller-owned writer without persisting target-index membership in Kappa. K11z2 adds a narrow
 * exported manual maintenance cleanup facade that reports first, requires explicit super-admin
 * evidence and delete confirmation, and deletes only metadata-derived stale Kappa-owned artifacts
 * through package-internal catalog cleanup logic. Neither package exposes Kappa storage internals.
 * Signing-key custody and HTTP issuance are server-side backend/ZeroEcho integration work outside
 * this module. Other than the narrow K10c runtime facade, it exports no Kappa implementation
 * packages. HTTP/OpenAPI routes, source-key document-server routes, frontend behavior,
 * kernel integration, public item/file/version APIs,
 * extraction execution, projection storage execution, search, query execution, ranking, background
 * indexing, target-index membership, target-index client ownership, server service dependencies,
 * database integration, object-store integration, and external compression or diff dependencies are
 * outside this module.</p>
 */
module org.egothor.documentstore {
    requires transitive org.egothor.kernel.api;

    exports org.egothor.documentstore.kappa;
    exports org.egothor.documentstore.security;
}
