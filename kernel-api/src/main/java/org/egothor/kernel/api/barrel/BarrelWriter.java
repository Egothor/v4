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

package org.egothor.kernel.api.barrel;

import org.egothor.kernel.api.doc.DocumentRef;
import org.egothor.kernel.api.term.FieldTermKey;

/**
 * Mutable builder for one unpublished immutable barrel generation.
 *
 * <p>A writer is a control-plane/build-time component. It accepts analyzed posting evidence,
 * constructs barrel-local posting dictionaries and payloads, invokes a posting layout planner,
 * and validates output before publication. Implementations must not modify an already published
 * barrel in place.
 *
 * <p><strong>Thread safety:</strong> writers are not required to be thread-safe. A concrete
 * implementation may support concurrent ingestion only when it documents ordering,
 * synchronization, and failure semantics explicitly.
 */
public interface BarrelWriter extends AutoCloseable {

    /**
     * Adds one posting evidence record for the supplied field-term key.
     *
     * <p>The {@code localDocId} is a dense barrel-local physical document identifier. Posting
     * payloads produced by implementations must encode only local document evidence, never a
     * global id or a tanker-level routing address. The frequency must be positive because zero
     * frequency is equivalent to absence and must not be encoded as a normal posting.
     *
     * @param fieldTermKey structural field-term identity
     * @param localDocId non-negative dense local document identifier assigned for the target
     *        barrel
     * @param frequency positive term frequency for the document and field-term key
     * @return physical document reference inside the target barrel
     * @throws NullPointerException if {@code fieldTermKey} is {@code null}
     * @throws IllegalArgumentException if {@code localDocId} is negative or {@code frequency} is
     *         not positive
     */
    DocumentRef addPosting(FieldTermKey fieldTermKey, int localDocId, int frequency);

    /**
     * Finalizes, validates, and returns metadata for the unpublished barrel output.
     *
     * <p>The returned artifacts are not logically visible until the tanker commits a new manifest
     * generation. Implementations must fail this method before publication if checksums, posting
     * directories, frame directories, live-document metadata, or required files are inconsistent.
     *
     * @return immutable build result metadata
     */
    BarrelBuildResult build();

    /**
     * Releases temporary writer resources.
     *
     * <p>Closing a writer must not publish a barrel implicitly. Publication is a separate manifest
     * commit concern owned by the tanker orchestration layer.
     */
    @Override
    void close();
}
