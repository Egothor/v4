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

package org.egothor.kernel.api.schema;

/**
 * Declares an operation or storage capability enabled for a schema field.
 *
 * <p>Capabilities describe user-controlled field semantics that may affect indexing, query
 * planning, persistent compatibility, and resource cost. They are not document routing keys,
 * mutation-resolution handles, public physical document identifiers, or authorization for global
 * lookup maps. A capability is explicit; it is not inferred from an analyzer name, analyzer
 * descriptor, incidental persistent file, or implementation-specific accelerator.</p>
 */
public enum FieldCapability {
    /** Exact deterministic term lookup. */
    EXACT_TERM_SEARCH,
    /**
     * Tokenized full-text search over analyzed term streams.
     *
     * <p>This capability alone does not require positional occurrence evidence. Fields that must
     * preserve authoritative positions for future phrase or proximity execution must also declare
     * {@link #POSITIONAL_SEARCH} explicitly.</p>
     */
    FULL_TEXT_SEARCH,
    /** Prefix expansion through a local lexicon or equivalent structure. */
    PREFIX_SEARCH,
    /** Wildcard or automaton expansion through a local lexicon or equivalent structure. */
    WILDCARD_SEARCH,
    /** Term or numeric range search. */
    RANGE_SEARCH,
    /** Stored field retrieval after search. */
    STORED_FIELD,
    /** Dense doc-value access for scoring, sorting, filtering, or materialization. */
    DOC_VALUES,
    /** Field length, norm, or related ranking data. */
    SCORING_NORMS,
    /**
     * Positional full-text evidence for future phrase and proximity search.
     *
     * <p>A field with this capability declares that the build path must preserve authoritative
     * positional occurrence evidence sufficient for future phrase and proximity execution. The
     * capability is user/schema controlled, requires {@link #FULL_TEXT_SEARCH}, and is not inferred
     * from analyzer identity or from the incidental presence of positional files or regions. It does
     * not imply prefix or wildcard expansion, local lexicon retention, scoring norms, weighted
     * term-frequency persistence, document routing, mutation-resolution identity, public
     * {@code localDocId} exposure, or any global lookup structure.</p>
     *
     * <p>When the G5 persistent positional layout exists, missing or unsupported positional
     * evidence for such a field must fail closed. Until that layout exists, resident
     * persistent storage rejects positional-capable schemas rather than claiming durable positional
     * support. The initial G5 positional policy rejects analyzer emissions with
     * {@code positionLength > 1} for positional fields. Once positional persistence is available,
     * enabling this capability may increase index storage and build cost.</p>
     */
    POSITIONAL_SEARCH
}
