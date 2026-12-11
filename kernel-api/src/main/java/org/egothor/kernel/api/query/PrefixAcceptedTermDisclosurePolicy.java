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
 * Controls whether accepted expanded prefix terms may be returned in public diagnostics.
 *
 * <p>Accepted terms are analyzer-normalized vocabulary evidence. Exposing them may disclose indexed
 * terms even when no stored fields, raw document text, credentials, or document payloads are
 * exposed. The default policy hides accepted terms. Implementations may still deny disclosure when
 * the active configuration is hash-only, when canonical term bytes are unavailable, or when
 * disclosure would be unsafe for the active deployment.</p>
 *
 * <p>This policy affects diagnostics only. It must not change which postings are executed, must not
 * weaken {@code liveDocs} enforcement, and must not cause query implementations to retain mutable
 * caller-owned buffers. Enum constants are immutable, thread-safe, allocate no per-query state, and
 * perform no I/O.</p>
 */
public enum PrefixAcceptedTermDisclosurePolicy {

    /**
     * Hides accepted expanded terms while still permitting aggregate expansion counts.
     *
     * <p>This is the default policy and is appropriate when public diagnostics must not reveal
     * indexed vocabulary.</p>
     */
    HIDE_ACCEPTED_TERMS,

    /**
     * Requests accepted normalized term bytes when the implementation can expose them safely.
     *
     * <p>This is an opt-in disclosure request, not a guarantee. The corresponding diagnostics may
     * still report {@link PrefixAcceptedTermDisclosureStatus#UNAVAILABLE} or a hidden status when
     * exposure is not possible or not safe.</p>
     */
    EXPOSE_NORMALIZED_TERM_BYTES,

    /**
     * Requests aggregate diagnostics without normalized term bytes.
     *
     * <p>This policy is suitable for hash-only or vocabulary-sensitive deployments. The current
     * public diagnostics surface exposes counts, status, and failure information only under this
     * policy; it does not expose a per-term hash list. A future API may add explicit per-term hash
     * disclosure without changing the requirement that normalized term bytes remain hidden.</p>
     */
    HASH_ONLY
}
