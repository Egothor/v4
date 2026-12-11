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

package org.egothor.documentstore.internal.kappa;

/**
 * Closed K9 mutation reason.
 */
enum VersionHistoryMutationReason {
    CURRENT_DIRECT_FULL_PAYLOAD,
    HISTORICAL_TEXT_DELTA_SELECTED,
    HISTORICAL_FULL_PAYLOAD_SELECTED,
    CHECKPOINT_SELECTED,
    NON_TEXT_DELTA_FALLBACK,
    DELTA_CHAIN_BOUND_REACHED,
    EQUAL_OR_STRICTER_RECLASSIFICATION,
    RETAINED_EVIDENCE_INCOMPATIBLE,
    DOWNGRADE_REQUIRES_GOVERNED_DISPOSITION,
    WEAKER_VISIBLE_LINEAGE_SPLIT,
    COMPARTMENTED_RETENTION_HOLD_PRESERVES_ORIGINAL_BOUNDARY,
    PHYSICAL_PURGE_FORBIDDEN,
    PHYSICAL_PURGE_REMOVED_REACHABLE_HISTORY,
    LOGICAL_TOMBSTONE_FORBIDDEN,
    LOGICAL_TOMBSTONE_RETAINS_EVIDENCE,
    CRYPTOGRAPHIC_ERASURE_REQUIRES_ZEROECHO_ENCRYPTED_PAYLOADS,
    PERSISTENT_CATALOG_REWRITE_DEFERRED,
    DIRECT_LOGICAL_DEDUPE_NOT_IMPLEMENTED
}
