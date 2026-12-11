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
 * Bounds and source-local evidence requirements for indexing markers.
 *
 * @param requireSourceContentFingerprint whether source content fingerprints are required
 * @param requireStoredPayloadFingerprint whether stored payload fingerprints are required
 * @param requireProjectionFingerprints whether projection markers require projection fingerprints
 * @param maxDiagnostics maximum diagnostics retained with one marker
 */
record SourceIndexingPolicy(
        boolean requireSourceContentFingerprint,
        boolean requireStoredPayloadFingerprint,
        boolean requireProjectionFingerprints,
        int maxDiagnostics) {

    private static final int DEFAULT_MAX_DIAGNOSTICS = 16;

    SourceIndexingPolicy {
        if (maxDiagnostics < 0 || maxDiagnostics > DEFAULT_MAX_DIAGNOSTICS) {
            throw new IllegalArgumentException("maxDiagnostics exceeds the configured source indexing marker bound.");
        }
    }

    static SourceIndexingPolicy defaults() {
        return new SourceIndexingPolicy(true, true, true, DEFAULT_MAX_DIAGNOSTICS);
    }

    void validateDiagnosticCount(final int diagnosticCount) {
        if (diagnosticCount < 0 || diagnosticCount > maxDiagnostics) {
            throw new IllegalArgumentException("diagnosticCount exceeds the configured source indexing marker bound.");
        }
    }
}
