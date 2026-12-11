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

package org.egothor.kernel.resident;

/**
 * Internal B8d1 prefix expansion planning status.
 *
 * <p>The status is a control-flow outcome only. It reports why prefix planning succeeded or
 * stopped before posting execution; it does not change query semantics or retain execution state.</p>
 */
enum ResidentPrefixExpansionStatus {
    /** Prefix planning completed successfully. */
    SUCCESS,
    /** The requested field could not be resolved from the active schema snapshot. */
    FIELD_NOT_FOUND,
    /** The active schema contains more than one field with the requested identifier. */
    DUPLICATE_FIELD_ID,
    /** The requested analyzer could not be resolved from the active schema snapshot. */
    ANALYZER_NOT_FOUND,
    /** The active schema contains more than one analyzer with the requested identifier. */
    DUPLICATE_ANALYZER_ID,
    /** The requested field does not expose prefix search capability. */
    PREFIX_CAPABILITY_DISABLED,
    /** A required local lexicon source is missing. */
    LEXICON_SOURCE_MISSING,
    /** A required local lexicon source is corrupt or malformed. */
    LEXICON_SOURCE_CORRUPT,
    /** The local lexicon source exists but is not usable for this planning path. */
    LEXICON_SOURCE_UNSUPPORTED,
    /** The local lexicon source could not be opened or materialized safely. */
    LEXICON_SOURCE_UNAVAILABLE,
    /** The local lexicon source failed due to I/O. */
    LEXICON_IO_FAILURE,
    /** The conservative hard planning guard would have been exceeded. */
    HARD_LIMIT_EXCEEDED
}
