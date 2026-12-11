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

package org.egothor.kernel.ingest;

import org.egothor.kernel.api.analysis.AnalyzerId;

/**
 * Declares whether an ingest projection scope retains canonical normalized term bytes.
 *
 * <p>The mode is a build-time control-plane decision. It is consulted while normalized term bytes
 * are still available from the analyzer or variant producer, before resident build aggregation
 * reduces lexical evidence to hash-only structural term keys. Exact lookup remains independent of
 * this mode and continues to use numeric field-term keys.</p>
 *
 * <p><strong>Thread safety:</strong> enum constants are immutable and thread-safe.</p>
 *
 * @see FieldProjectionPlan#canonicalTermEvidenceMode(int, AnalyzerId)
 */
public enum CanonicalTermEvidenceMode {

    /**
     * Does not retain canonical normalized term bytes for the field and analyzer scope.
     *
     * <p>This is the default mode. It is appropriate for exact-only fields and for prefix-capable
     * fields whose committed lexicon mode does not require lazy rebuild from barrel-owned term
     * evidence.</p>
     */
    NONE,

    /**
     * Retains canonical normalized term bytes needed by a future lazy prefix lexicon rebuild.
     *
     * <p>This mode records one canonical evidence entry per distinct
     * {@code (fieldId, fullAnalyzerId, canonicalNormalizedTermBytes)} in a resident barrel. The
     * retained bytes are barrel-owned evidence used by resident prefix lexicon construction and by
     * persistent reopen validation; this mode does not make exact lookup lexicon-dependent.</p>
     */
    PREFIX_LAZY_REBUILDABLE
}
