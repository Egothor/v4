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

package org.egothor.kernel.api.query;

/**
 * Safe public failure reason for prefix expansion diagnostics.
 *
 * <p>Failure reasons are intentionally coarse enough for public diagnostics. They must not expose
 * stored fields, raw document text, credentials, absolute local paths, or implementation-private
 * persistent layout details. Enum constants are immutable, thread-safe, allocate no per-query
 * state, and perform no I/O.</p>
 */
public enum PrefixExpansionFailureReason {

    /**
     * No failure was observed.
     */
    NONE,

    /**
     * The requested field is not present or is ambiguous in the active schema.
     */
    UNSUPPORTED_FIELD,

    /**
     * The requested field does not expose prefix search capability.
     */
    PREFIX_CAPABILITY_DISABLED,

    /**
     * A required local lexicon source is missing.
     *
     * <p>The default behavior for this reason is fail-closed. Query-time omission is valid only
     * under an explicit degraded execution policy and only for eligible unavailable barrels.</p>
     */
    MISSING_REQUIRED_LEXICON,

    /**
     * A required local lexicon source is corrupt or malformed.
     *
     * <p>Manifest-referenced corruption is a validation failure and must not be hidden by degraded
     * execution.</p>
     */
    CORRUPT_REQUIRED_LEXICON,

    /**
     * A lazy local lexicon could not be materialized or reused.
     */
    LAZY_LEXICON_UNAVAILABLE,

    /**
     * The caller supplied an invalid expansion limit.
     */
    INVALID_EXPANSION_LIMIT,

    /**
     * The implementation hard expanded-term maximum was exceeded.
     *
     * <p>Expansion must fail closed before posting execution rather than silently truncating a
     * complete expansion request.</p>
     */
    EXPANSION_HARD_LIMIT_EXCEEDED,

    /**
     * Local lexicon evidence was inconsistent with the posting dictionary.
     */
    LEXICON_POSTING_DICTIONARY_INCONSISTENCY,

    /**
     * Distinct canonical terms collided under the configured term hash.
     *
     * <p>Strict and auditable collision policies must fail rather than silently merging the
     * colliding terms.</p>
     */
    STRICT_COLLISION_AMBIGUITY,

    /**
     * The request exceeded a bounded implementation resource limit.
     */
    RESOURCE_LIMIT_EXCEEDED,

    /**
     * The wildcard query shape is outside the supported trailing-prefix subset.
     */
    UNSUPPORTED_WILDCARD_SHAPE,

    /**
     * Local lexicon I/O failed during query execution.
     *
     * <p>Implementations should preserve the causal exception in the thrown failure when doing so is
     * safe and diagnostically useful.</p>
     */
    LEXICON_IO_FAILURE
}
