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

import java.util.Objects;

/**
 * Closed K11g indexing preparation result.
 *
 * @param status operation status
 * @param reason bounded operation reason
 * @param authorizationReason bounded authorization reason
 * @param entry prepared trusted index entry when {@code status} is {@code SUCCEEDED}
 */
record KappaDocumentServerBackedIndexingResult(
        KappaDocumentOperationStatus status,
        KappaDocumentOperationReason reason,
        KappaDocumentServerAuthorizationReason authorizationReason,
        KappaDocumentServerBackedIndexEntry entry) {

    KappaDocumentServerBackedIndexingResult {
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        authorizationReason = Objects.requireNonNull(authorizationReason, "authorizationReason");
        if (status == KappaDocumentOperationStatus.SUCCEEDED) {
            entry = Objects.requireNonNull(entry, "entry");
        } else if (entry != null) {
            throw new IllegalArgumentException("Failed document-server-backed indexing results must not carry entries.");
        }
    }

    static KappaDocumentServerBackedIndexingResult succeeded(final KappaDocumentServerBackedIndexEntry entry) {
        return new KappaDocumentServerBackedIndexingResult(
                KappaDocumentOperationStatus.SUCCEEDED,
                KappaDocumentOperationReason.NONE,
                KappaDocumentServerAuthorizationReason.ALLOWED,
                entry);
    }

    static KappaDocumentServerBackedIndexingResult fromSourceOperation(
            final KappaSourceKeyDocumentOperationResult result) {
        return new KappaDocumentServerBackedIndexingResult(
                result.status(),
                result.reason(),
                result.authorizationReason(),
                null);
    }
}
