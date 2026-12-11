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
 * Analyzer pipeline descriptors, deterministic analyzer identity, compatibility policy, and
 * weighted positional token stream contracts.
 *
 * <p>The package defines Gamma G1 public contracts only. It does not implement tokenizer behavior,
 * token filters, Radixor integration, ingest integration, query execution, scoring, or positional
 * persistence. Descriptor objects are intended for control-plane validation and compatibility.
 * Runtime analyzer execution should use resolved execution state, reusable primitive cursors,
 * workspaces, and owned byte arenas.</p>
 *
 * <p>Analyzer compatibility is the authorization gate between query-time canonicalization and an
 * indexed field's term-space. Query syntax resolves a target field; it does not select an
 * arbitrary analyzer. The resolved field supplies the indexed analyzer and canonicalization
 * contract for lowercase conversion, diacritic removal, stopword handling, stemming, positional
 * behavior, and other descriptor-governed normalization decisions. Query-time canonicalization may
 * produce bytes for lookup only after it is accepted as compatible with that target field
 * term-space. For example, a field indexed with lowercase conversion and diacritic removal may
 * index {@code "Český Dům"} as canonical terms {@code "cesky"} and {@code "dum"}. A query term
 * {@code "ČESKÝ"} may search that field only when query-time canonicalization is authorized to
 * produce the same canonical byte sequence {@code "cesky"} for the field's indexed term-space.</p>
 *
 * <p>The current production policy is {@link AnalyzerCompatibilityPolicy#EXACT_DESCRIPTOR_IDENTITY}:
 * compatibility requires exact target analyzer identity through equivalent canonical descriptor
 * fingerprints backed by the full deterministic {@link AnalyzerId}. Equal human-readable analyzer
 * names are diagnostic only and never establish compatibility. The target indexed field
 * {@code AnalyzerId}, not a diagnostic name or unrelated query descriptor identity, is the identity
 * used in the persistent term-hash preimage:</p>
 *
 * <pre>{@code
 * termHash = hash128(targetIndexedFieldAnalyzerId || queryCanonicalBytes)
 * }</pre>
 *
 * <p>A future model may add explicit query-profile or request-level analyzer overrides that are
 * compatible with an indexed analyzer while using a different descriptor identity. Such a model
 * requires a separate configuration surface and compatibility relation. It is not implied by query
 * syntax and is not provided by the exact-identity policy in this package.</p>
 *
 * <p>Unless a type documents otherwise, descriptor values in this package are immutable and
 * thread-safe, while cursor and sink implementations are workspace-owned and define their own
 * operational thread-safety. Public contracts avoid mandatory per-token allocation by exposing
 * primitive values and caller-owned byte buffers for hot analyzer paths. Package types do not own
 * files, memory mappings, threads, external analyzer models, or service-provider registries.</p>
 */
package org.egothor.kernel.api.analysis;
