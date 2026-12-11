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

package org.egothor.kernel.api.analysis.compatibility;

/**
 * Machine-readable reason for an analyzer compatibility decision.
 *
 * <p>Reasons are stable developer-facing diagnostics for control-plane compatibility checks. They
 * do not expose analyzer internals, model contents, stoplist contents, or proprietary custom
 * analyzer behavior. Enum constants are immutable, thread-safe, and resource-free.</p>
 */
public enum AnalyzerCompatibilityReason {

    /**
     * Query and index descriptors have the same canonical analyzer identity.
     */
    EXACT_DESCRIPTOR_IDENTITY,

    /**
     * The known analyzer compatibility catalog explicitly approves the mapping.
     */
    CATALOG_APPROVED_MAPPING,

    /**
     * A descriptor uses a tokenizer, filter, option set, or policy outside the known catalog.
     */
    OPAQUE_OR_UNKNOWN_DESCRIPTOR,

    /**
     * The requested query capability is not approved for the mapping.
     */
    UNSUPPORTED_CAPABILITY,

    /**
     * Lowercase or diacritic canonicalization components do not match.
     */
    CANONICALIZATION_MISMATCH,

    /**
     * The target index stemmer does not retain original canonical terms.
     */
    STEMMER_REQUIRED,

    /**
     * Stemmer model, version, fingerprint, dependency, or policy constraints do not match.
     */
    STEMMER_MODEL_OR_POLICY_MISMATCH,

    /**
     * Stopword or positional semantics do not match for the requested capability.
     */
    POSITION_SEMANTICS_MISMATCH,

    /**
     * Prefix compatibility requires visible original canonical evidence that is not guaranteed.
     */
    PREFIX_VISIBILITY_UNAVAILABLE,

    /**
     * No authoritative catalog entry approves the mapping.
     */
    NOT_CATALOG_APPROVED
}
