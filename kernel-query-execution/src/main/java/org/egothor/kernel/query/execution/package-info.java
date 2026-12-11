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
 * Provisional Gamma query execution ports.
 *
 * <p>The types in this package define the low-level execution boundary between query algorithms
 * and storage-specific barrel readers. They are exported so storage modules can implement them
 * without creating a dependency from query execution back to those storage modules. The contracts
 * cover Gamma exact and prefix Boolean execution, whole-clause phrase/proximity normalization,
 * explicit candidate-driven positional access, scalar phrase/proximity verification, baseline
 * component-term scoring, and deterministic top-N result collection. Exact and prefix cursors
 * remain position-free; position access is opened explicitly only for bound phrase/proximity
 * clauses after posting membership and live-document filtering have identified candidates.</p>
 *
 * <p>The contracts are provisional until G7 through G10 stabilize and may move to a stable API
 * module later. Implementations must preserve the documented ownership boundaries: query execution
 * owns AST interpretation, Boolean policy, phrase/proximity verification coordination, scoring
 * coordination, and top-N control, while resident or other storage modules act only as adapters for
 * postings, prefix expansion, whole-clause analysis, materialization, and positional evidence.</p>
 *
 * <p>Query binding separates field resolution from analyzer compatibility. Query syntax selects a
 * target field, either explicitly or through the configured default-field policy. The resolved field
 * supplies the indexed analyzer identity and term-space contract. Normalizers receive that target
 * index analyzer descriptor so they can canonicalize query text consistently with indexing, such as
 * applying the same lowercase conversion, diacritic removal, stopword filtering, stemming, and
 * positional behavior expected by the field. A normalizer may produce canonical bytes only after
 * analyzer compatibility for the target field term-space has been accepted; missing or incompatible
 * binding fails closed before posting lookup.</p>
 *
 * <p>The current production compatibility model is exact target analyzer identity. The target
 * indexed field {@code AnalyzerId} is the only analyzer identity used when query-produced
 * canonical bytes become exact term identity:</p>
 *
 * <pre>{@code
 * termHash = hash128(targetIndexedFieldAnalyzerId || queryCanonicalBytes)
 * FieldTermKey = (fieldId, termHash)
 * }</pre>
 *
 * <p>Equal analyzer names are insufficient because names are diagnostic labels, not term-space
 * identities. A broader model where a query profile or request-level option selects a different
 * but compatible analyzer requires an explicit configuration surface and compatibility relation; it
 * is not created by query syntax in this package. Prefix query execution follows the same identity
 * boundary: local lexicons and canonical evidence enumerate accepted canonical terms, and accepted
 * concrete terms are then executed as numeric field-term keys. Prefix enumeration is not performed
 * over hashed representations.</p>
 */
package org.egothor.kernel.query.execution;
