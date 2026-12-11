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
 * Internal Kappa document-store substrate model.
 *
 * <p>This package contains the closed Kappa K2 storage foundation for the backend product layer:
 * opaque document-store identifiers, SHA-256 fingerprints, storage-root path derivation, payload
 * reference descriptors, dedupe/security scope records, Kappa-owned catalog/current generation
 * metadata with scalable catalog roots and pages, owner-generation-qualified sealed source segment
 * payload artifacts, page-selected item/file/current-version binding, internal logical
 * store/current/historical-read operations by explicit catalog reference, durable accounting,
 * cleanup classification for active and retained selected artifacts, explicit
 * unsupported-capability handling, explicit best-effort directory-force classification, and an
 * internal K3 authorized operation layer with strict fail-closed audit and redacted closed-status
 * results. It also contains the K5 package-internal metadata, provenance, and projection descriptor
 * model, using concise domain names because the package already supplies the Kappa namespace. K5
 * distinguishes item-level metadata from file-level metadata, keeps metadata and provenance as
 * display/provenance payload only, models optional derived projections with closed statuses and
 * safe diagnostics, and binds projection compatibility to source, file-version, extractor, policy,
 * resource-limit, and Kappa profile fingerprints. K6 adds the package-internal bounded
 * token-based snippet and description selector over already-safe projection fields. K6 consumes
 * explicit caller-selected tokens and does not execute queries, rank documents, inspect kernel
 * state, read raw payloads, run extractors, or bypass later authorization/audit boundaries. K7 adds
 * target-agnostic package-internal source indexing markers and externally reported advisory status
 * evidence for stored item versions, file versions, and projections. K7 does not store target-index
 * references, target-index membership, document-to-index bindings, backlog queues, or handoff
 * descriptors. K8 adds package-internal document-store security-domain labels, compatibility
 * checks, ordinary stricter reclassification planning, governed declassification/downgrade
 * planning, stale-evidence revalidation planning, and Compartmented Retention Hold planning
 * evidence. K8 uses Kappa-owned source, projection, snippet/cache, and source-indexing marker
 * evidence only. Regulated K8 compatibility requires required evidence to be present or explicitly
 * classified as not applicable by the selected policy and validation context; missing required
 * source, payload, projection, snippet/cache, or source-indexing marker evidence fails closed. It
 * has no index or backend awareness and does not publish storage-level purge, cryptographic-erasure,
 * lineage-split, or retention-hold mutations. K9 adds the package-internal version-history and
 * mutation model: full-history/current-only policy, Kappa-owned model commit sequences, direct
 * current/latest full-payload records, bounded UTF-8 text reverse deltas, checkpoints,
 * HOT/COLD/ARCHIVAL tier hints, explicit model-only/fail-closed/persistent-catalog-mutation result
 * durability, stricter reclassification mutation, governed downgrade lineage split preparation,
 * Compartmented Retention Hold model state preparation, logical tombstone, model-only reachable
 * history removal under purge policy, and cryptographic-erasure unavailable status for non-ZeroEcho
 * payloads. K9 also adds source-segment payload alignment for lower-filesystem block dedupe.
 * Direct Kappa-owned logical content dedupe, shared content refcounts, reverse-reference garbage
 * collection, and dedupe reachability maps are not implemented. Filesystem dedupe is optional
 * lower-layer behavior only and is not required for Kappa correctness. Durable catalog
 * rewrite/publication for purge, retained-history rewrite, lineage split, Compartmented Retention
 * Hold publication, retention cleanup deletion, and ZeroEcho-backed cryptographic erasure remains
 * future persistent-format work. K10 adds the package-internal document-server authorization token
 * boundary: a standards-compatible JWT access token serialized as JWS Compact Serialization,
 * Ed25519 {@code EdDSA} algorithm allow-listing, {@code kid}-selected public verification keys,
 * bounded {@code iat}/{@code nbf}/{@code exp} time-window validation, issuer and audience
 * validation, policy-fingerprint, authority-generation, key-realm, domain-scope, permission,
 * clearance, compartment, and integrity checks, and safe token-id/fingerprint audit summaries. The
 * token is an authority snapshot from the existing backend authority substrate, not a new account,
 * role, permission, PDP, PIP, or administration database. Signing-key generation, import, and
 * custody are server-side ZeroEcho responsibilities outside this package. Route-backed issuance is
 * backend integration work outside this package. K10c adds package-internal public verification
 * material descriptor loading, bounded startup-readiness state, fail-closed token verification, and
 * operation-to-permission mapping consumed through a narrow exported facade by the physical
 * document-server runtime. The server-side file export writer remains outside this package. K11a
 * adds the package-internal source-key catalog foundation: caller-key source-key kind, exact UTF-8
 * canonical source-key bytes bounded to 8,192 canonical UTF-8 bytes, explicit canonicalization
 * version, length-delimited SHA-256 lookup hashing bound to the document-store domain, persistent
 * scalable catalog source-key pages with compact hash-slot locators and variable-length source-key
 * records, and collision-safe assignment of internal {@code StoredItemId} values. Source-key lookup
 * compares byte-equal canonical evidence before returning an item id, and forced hash collisions
 * retain distinct entries rather than requiring callers to manage collision suffixes. K11b adds
 * package-internal durable stored-object security-label persistence for item, item-version, and
 * file-version catalog surfaces, using Kappa-owned effective label evidence supplied by accepted
 * operation context rather than caller metadata. K11c adds the exported shared document-security
 * policy boundary outside this internal package, and K11d adds package-internal operation
 * authorization foundation types that map closed document-server operation kinds to K10
 * permissions and shared K11c read, write, or governance semantics over K11b stored labels.
 * Unsupported directory force is a known filesystem-profile condition, not a portable durability
 * success claim. It deliberately contains no HTTP routes, OpenAPI DTOs,
 * frontend behavior, kernel-internal access, public item/file/version APIs, extraction execution,
 * projection storage execution, search, ranking, route-exposed snippets/descriptions,
 * route-exposed index-from-source operations, mmap dependency, scheduler, background job, hidden
 * drain loop, target-index reference, target-index sink/client/callback, implicit cleanup, database
 * integration, object-store integration, server service dependency, or authorization evaluator
 * changes.</p>
 *
 * <p>All identifiers in this package are Kappa product-layer references. They are not kernel
 * document keys, not filesystem paths, not source URLs, and not physical locators for
 * {@code barrelId/localDocId} state.</p>
 */
package org.egothor.documentstore.internal.kappa;
