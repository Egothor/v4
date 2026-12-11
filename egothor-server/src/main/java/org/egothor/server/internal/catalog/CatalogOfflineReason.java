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

package org.egothor.server.internal.catalog;

/**
 * Product-layer offline reason recorded for an offline cataloged index.
 */
public enum CatalogOfflineReason {

    /**
     * No owner has been assigned; the index is retained but unusable.
     */
    OWNER_UNASSIGNED,

    /**
     * Required key material is unavailable to the future server runtime.
     */
    KEY_UNAVAILABLE,

    /**
     * Selected key material is detectably incorrect.
     */
    KEY_INCORRECT,

    /**
     * Catalog, derivation, analyzer, or profile metadata is incompatible.
     */
    CONFIGURATION_MISMATCH,

    /**
     * The catalog selects a derivation capability that the runtime does not support.
     */
    UNSUPPORTED_DERIVATION,

    /**
     * A configured feature requires a public kernel capability that is unavailable.
     */
    KERNEL_API_GAP,

    /**
     * Whole-index deletion has started and the index must not be presented as available.
     */
    DELETE_IN_PROGRESS,

    /**
     * Fsck is running and the index must not serve search or mutation traffic.
     */
    FSCK_IN_PROGRESS,

    /**
     * Fsck failed or could not complete, leaving the index blocked until operator action.
     */
    FSCK_FAILED,

    /**
     * Whole-index deletion failed after the index was taken offline.
     */
    DELETE_FAILED
}
