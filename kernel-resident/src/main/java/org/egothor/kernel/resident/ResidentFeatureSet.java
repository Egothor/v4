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
 * Product-agnostic view of resident public kernel capabilities.
 *
 * <p>The feature set reports technical capabilities exposed through public resident APIs so a
 * control plane can fail closed before selecting unsupported configuration. It does not expose
 * internal class names, persistent layout classes, product profiles, authorization metadata, audit
 * policy, owner information, or server-specific descriptors.</p>
 *
 * <p>The values describe the resident implementation's public API surface, not every internal
 * optimization or rebuild mechanism. A {@code false} value means callers must not rely on that
 * capability through public API in this release even if an internal implementation detail exists.
 * A {@code true} value remains subject to the operation-specific public method contracts.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param emptyPersistentOpenSupported whether
 *        {@link ResidentTankerKernel#openPersistent(java.nio.file.Path,
 *        ResidentPersistentOpenOptions)} can initialize an empty storage root
 * @param deleteByDocumentKeySupported whether resident public APIs expose deletion by
 *        {@link org.egothor.kernel.api.identity.DocumentKey}
 * @param deleteByQuerySupported whether resident public APIs expose query-style delete fan-out
 * @param prefixQuerySupported whether resident public APIs expose prefix query execution
 * @param canonicalTermEvidenceModeSupported whether public ingest projection APIs expose canonical
 *        term evidence modes
 * @param publicPersistentLexiconApiAvailable whether public resident APIs expose direct persistent
 *        lexicon inspection or mutation
 * @param publicDynamizationControlApiAvailable whether public resident APIs expose low-level
 *        runtime dynamization parameter control
 * @param persistentFsckSupported whether public resident APIs expose read-only aggregate fsck for
 *        persistent storage roots
 * @param persistentDestroySupported whether public resident APIs expose whole persistent-root
 *        destruction for product lifecycle owners that have already closed runtime handles
 */
public record ResidentFeatureSet(
        boolean emptyPersistentOpenSupported,
        boolean deleteByDocumentKeySupported,
        boolean deleteByQuerySupported,
        boolean prefixQuerySupported,
        boolean canonicalTermEvidenceModeSupported,
        boolean publicPersistentLexiconApiAvailable,
        boolean publicDynamizationControlApiAvailable,
        boolean persistentFsckSupported,
        boolean persistentDestroySupported) {

    private static final ResidentFeatureSet CURRENT = new ResidentFeatureSet(
            true,
            true,
            true,
            true,
            true,
            false,
            false,
            true,
            true);

    /**
     * Returns the resident public feature set for this release.
     *
     * <p>The returned instance is stable, product-agnostic, and does not allocate or inspect
     * storage. It may be used by higher-level control planes before attempting persistent open or
     * index lifecycle preparation.</p>
     *
     * @return current resident public feature set
     */
    public static ResidentFeatureSet current() {
        return CURRENT;
    }
}
