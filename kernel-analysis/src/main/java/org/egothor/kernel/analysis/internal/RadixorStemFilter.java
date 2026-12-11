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

package org.egothor.kernel.analysis.internal;

import java.util.Objects;
import org.egothor.stemmer.FrequencyTrie;
import org.egothor.stemmer.WordTraversalDirection;

/**
 * Compiled Radixor stemming stage for Gamma G2d analyzer pipelines.
 *
 * <p>The stage owns immutable Radixor trie state loaded during analyzer plan compilation. Per-token
 * lookup and patch application use caller-owned {@link AnalyzerTokenWorkspace} buffers and Radixor
 * visitor APIs so the token loop does not allocate result arrays, value-count wrappers, strings, or
 * descriptor-derived objects.</p>
 */
public final class RadixorStemFilter implements CompiledTokenFilter {

    private final FrequencyTrie<String> trie;
    private final WordTraversalDirection traversalDirection;
    private final int maxTokenUtf8Bytes;
    private final int maxStemAlternatives;
    private final RadixorRetrievalMode retrievalMode;

    /**
     * Creates a compiled Radixor stem filter.
     *
     * @param trie immutable Radixor trie containing patch commands
     * @param traversalDirection traversal direction used by patch application
     * @param maxTokenUtf8Bytes maximum canonical term length in UTF-8 bytes
     * @param maxStemAlternatives maximum Radixor stem candidates collected for one token
     */
    public RadixorStemFilter(
            final FrequencyTrie<String> trie,
            final WordTraversalDirection traversalDirection,
            final int maxTokenUtf8Bytes,
            final int maxStemAlternatives) {
        this.trie = Objects.requireNonNull(trie, "trie");
        this.traversalDirection = Objects.requireNonNull(traversalDirection, "traversalDirection");
        if (maxTokenUtf8Bytes <= 0) {
            throw new IllegalArgumentException("maxTokenUtf8Bytes must be positive: " + maxTokenUtf8Bytes);
        }
        if (maxStemAlternatives <= 0) {
            throw new IllegalArgumentException("maxStemAlternatives must be positive: " + maxStemAlternatives);
        }
        this.maxTokenUtf8Bytes = maxTokenUtf8Bytes;
        this.maxStemAlternatives = maxStemAlternatives;
        this.retrievalMode = maxStemAlternatives == 1
                ? RadixorRetrievalMode.FIRST_NORMALIZED
                : RadixorRetrievalMode.ALL_NORMALIZED;
    }

    @Override
    public boolean apply(final AnalyzerTokenWorkspace workspace) {
        Objects.requireNonNull(workspace, "workspace");
        final int inputLength = workspace.copyNormalizedTermToRadixorInput(this.maxTokenUtf8Bytes);
        workspace.collectRadixorPatches(
                this.trie,
                inputLength,
                this.traversalDirection,
                this.maxTokenUtf8Bytes,
                this.maxStemAlternatives);
        if (this.retrievalMode == RadixorRetrievalMode.ALL_NORMALIZED) {
            workspace.sortRadixorAlternatives();
        }
        return true;
    }

    RadixorRetrievalMode retrievalMode() {
        return this.retrievalMode;
    }

    /**
     * Returns the maximum number of Radixor candidates collected per token by this compiled stage.
     *
     * @return configured maximum stem alternatives
     */
    public int maxStemAlternatives() {
        return this.maxStemAlternatives;
    }

    enum RadixorRetrievalMode {
        FIRST_NORMALIZED,
        ALL_NORMALIZED
    }
}
