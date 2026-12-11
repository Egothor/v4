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

package org.egothor.kernel.api.identity;

/**
 * Defines the logical uniqueness contract for document keys in an active manifest snapshot.
 *
 * <p>The policy is evaluated against live candidates. Deleted candidates may be reported for
 * diagnostics and stale-plan rejection, but they do not satisfy a live-key lookup. Instances of
 * this enum are immutable and thread-safe.</p>
 *
 * <p>The policy is a logical identity rule. It does not require or imply a physical global routing
 * map, and it does not make barrel-local locations stable outside the manifest snapshot in which
 * they were observed.</p>
 */
public enum DocumentKeyUniquenessPolicy {

    /**
     * Requires at most one live document for a key in the active manifest snapshot.
     *
     * <p>A missing key resolves to a miss. More than one live candidate is a duplicate-key failure
     * for delete and update planning. Update requires exactly one live candidate before the add side
     * of the update can be planned.</p>
     */
    UNIQUE_REQUIRED,

    /**
     * Allows more than one live document to share the same document key.
     *
     * <p>Delete planning may select all live duplicates when the caller requested delete-all
     * semantics. Update planning must reject duplicates unless the mutation contract explicitly
     * defines how multiple existing documents are replaced. B1 defines this rejection contract but
     * does not publish key-based update mutations.</p>
     */
    ALLOW_DUPLICATES
}
