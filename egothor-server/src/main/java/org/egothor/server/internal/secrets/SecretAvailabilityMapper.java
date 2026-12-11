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

package org.egothor.server.internal.secrets;

import org.egothor.server.internal.catalog.CatalogOfflineReason;

/**
 * Maps key availability statuses to catalog offline reasons for later runtime state handling.
 */
public final class SecretAvailabilityMapper {

    private SecretAvailabilityMapper() {
        throw new AssertionError("No instances of SecretAvailabilityMapper are allowed.");
    }

    /**
     * Maps an availability status to a product catalog offline reason.
     *
     * @param status availability status
     * @return offline reason
     */
    public static CatalogOfflineReason toOfflineReason(final KeyAvailabilityStatus status) {
        return switch (status) {
            case AVAILABLE -> null;
            case UNAVAILABLE -> CatalogOfflineReason.KEY_UNAVAILABLE;
            case INCORRECT -> CatalogOfflineReason.KEY_INCORRECT;
            case INVALID_REFERENCE, VERIFICATION_UNSUPPORTED -> CatalogOfflineReason.CONFIGURATION_MISMATCH;
            case UNSUPPORTED_PROVIDER -> CatalogOfflineReason.UNSUPPORTED_DERIVATION;
        };
    }
}
