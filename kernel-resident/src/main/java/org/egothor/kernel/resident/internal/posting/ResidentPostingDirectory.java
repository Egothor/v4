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

package org.egothor.kernel.resident.internal.posting;

import java.util.Objects;
import org.egothor.kernel.api.posting.PostingDirectory;
import org.egothor.kernel.api.posting.PostingListDescriptor;
import org.egothor.kernel.api.term.FieldTermKey;

/**
 * Thin adapter that exposes an encoded posting index through the posting directory API.
 *
 * <p>All lookups are delegated to the owning index and perform ordered-key mapping to either an empty
 * directory descriptor or a term-specific descriptor with page/frame metadata.</p>
 */
final class ResidentPostingDirectory implements PostingDirectory {

    private final ResidentEncodedPostingIndex postingIndex;

    /**
     * Creates an adapter over a validated posting index.
     *
     * <p>The adapter is read-only and delegates lookup semantics to the owning encoded index without
     * copying any internal arrays.</p>
     *
     * @param postingIndex validated posting index backing this directory
     */
    ResidentPostingDirectory(final ResidentEncodedPostingIndex postingIndex) {
        this.postingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
    }

    @Override
    public boolean contains(final FieldTermKey key) {
        Objects.requireNonNull(key, "key");
        return this.postingIndex.contains(key);
    }

    @Override
    public PostingListDescriptor descriptor(final FieldTermKey key) {
        Objects.requireNonNull(key, "key");
        return this.postingIndex.descriptor(key);
    }
}
