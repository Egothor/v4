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
 * Staged public analyzer compatibility catalog and query pipeline recommendation contracts.
 *
 * <p>This package is a control-plane API for GDBS/EGOTHOR-known analyzer descriptors. Applications
 * that need rich compatibility decisions should construct complete {@link
 * org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor} values or GDBS-known profile
 * descriptors, not raw {@link org.egothor.kernel.api.analysis.AnalyzerId} values. The analyzer id
 * is derived from canonical descriptor encoding and identifies the indexed field term-space; it
 * does not describe every safe query-side canonicalization pipeline by itself.</p>
 *
 * <p>Query syntax selects fields, not arbitrary analyzers. Analyzer compatibility authorizes
 * query-time canonicalization for the resolved indexed field term-space. Accepted query-produced
 * canonical bytes are still hashed with the target indexed field analyzer id:</p>
 *
 * <pre>{@code
 * termHash = hash128(targetIndexedFieldAnalyzerId || queryCanonicalBytes)
 * FieldTermKey = (targetFieldId, termHash)
 * }</pre>
 *
 * <p>The known analyzer compatibility catalog is authoritative for GDBS/EGOTHOR-known complete
 * analyzer profiles. Compatibility signatures are derived from the complete ordered analyzer
 * pipeline: tokenizer kind, tokenizer version, tokenizer options, Unicode and weight policies,
 * every accepted filter stage in order, filter versions, languages, fingerprints, options, model
 * identifiers, model fingerprints, and behavior-affecting policy values. The checker accepts exact
 * descriptor identity and catalog-approved compatible query-to-index mappings, and rejects mappings
 * outside the catalog unless a future explicit custom resolver is selected. Equal human-readable
 * analyzer names are diagnostic only and never establish compatibility. Opaque custom analyzers
 * intentionally receive exact-identity behavior only; this lets applications expose stable opaque
 * fingerprints without disclosing proprietary filter semantics.</p>
 *
 * <p>Compatibility is based on emitted term-set and positional semantics. For example, an indexed
 * pipeline that applies lowercase conversion, descriptor-visible diacritic removal, and a stemmer
 * that emits all alternatives while retaining the original canonical term may authorize a query
 * pipeline that applies only the same lowercase and diacritic canonicalization, because the
 * original canonical query term is present in the indexed emitted term set. If the index stemmer
 * emits only one selected stem and does not retain the original canonical term, the query pipeline
 * must use a compatible stemmer mode and model. Stemmer model fingerprints, dependency versions,
 * adapter versions, reduction modes, same-position alternative behavior, stopword gap behavior, and
 * requested query capability are catalog inputs.</p>
 *
 * <p>This package does not execute analyzers, load Radixor classes, inspect stoplist content, open
 * files, query schema state, or perform posting lookup. Recommendations are descriptor-level
 * catalog outputs; a runtime analyzer must still exist wherever an application chooses to execute a
 * recommended query pipeline.</p>
 */
package org.egothor.kernel.api.analysis.compatibility;
