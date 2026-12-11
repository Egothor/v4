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

package org.egothor.kernel.resident.internal.persistence;

import java.util.List;
import java.util.Objects;

/**
 * Immutable reopen result containing the active CURRENT pointer and validated manifest barrels.
 * <p>
 * The result is used by caller-level snapshot construction to pin a manifest generation and expose
 * reopened, immutable barrel handles.
 * </p>
 *
 * @param current parsed CURRENT pointer used as the reopen anchor
 * @param manifestFile validated manifest file wrapper
 * @param barrels reopened immutable barrel descriptors
 */
record ResidentPersistentReopenResult(
        ResidentPersistentCurrentPointer current,
        ResidentPersistentManifestFile manifestFile,
        List<ResidentPersistentReopenedBarrel> barrels) {

    /**
     * Creates a reopen result bound to a validated {@link ResidentPersistentCurrentPointer},
     * immutable manifest wrapper, and a copied list of reopened barrel descriptors.
     *
     * @param current current pointer and generation pin for the reopen target
     * @param manifestFile validated manifest file and physical envelope metadata
     * @param barrels descriptor list for barrels opened from the manifest
     */
    ResidentPersistentReopenResult {
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(manifestFile, "manifestFile");
        barrels = List.copyOf(Objects.requireNonNull(barrels, "barrels"));
    }
}
