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
 * Provides provisional query execution substrate for Gamma exact, prefix, phrase, and proximity search.
 *
 * <p>The module owns query execution contracts that are intentionally independent from resident
 * storage internals. G7c uses these ports for pre-bound exact execution, and G7d through G7f use
 * the same boundary for parser binding, Boolean navigation, prefix normalization/expansion ports,
 * baseline scoring, and deterministic top-N proof. Gamma G8 adds explicit candidate-driven
 * positional access ports and whole-clause phrase/proximity normalization contracts for later
 * phrase/proximity verification while leaving exact and prefix cursor traversal position-free.
 * G8c binds phrase/proximity atoms and exact reductions, G8d0 retains deferred verifier inputs
 * plus query-local budget and match-state scaffolding, and G8d adds scalar candidate-driven
 * positional verification. G8e0 adds internal Boolean-tree, query-wide budget, fail-closed status,
 * and negative-filter scaffolding. G8e1 adds the explicit positional query-string context,
 * public Boolean phrase/proximity execution gate, G7 component-term phrase/proximity scoring,
 * bound-query verifier workspace sizing, and close-all positional resource handling. Gamma G9
 * adds scalar BM25 and TF-IDF scoring integration for exact, Boolean, prefix, phrase, and
 * proximity execution, score-aware top-N collection over primitive physical hits, and virtual
 * estimated-document-frequency scoring for phrase/proximity clauses until exact positional
 * statistics exist. Storage modules may implement these ports, but this module must not require
 * resident, ingest, analysis, or storage-specific implementation modules.</p>
 */
module org.egothor.kernel.query.execution {
    requires transitive org.egothor.kernel.api;
    requires org.egothor.kernel.query.parser;

    exports org.egothor.kernel.query.execution;
}
