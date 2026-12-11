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

package org.egothor.kernel.api.tanker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.configuration.KernelConfiguration;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentKeyAddOrUpdateResult;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.indexing.DocumentMutation;
import org.egothor.kernel.api.indexing.IndexingResult;
import org.egothor.kernel.api.manifest.ManifestCommitPlan;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.manifest.ManifestSnapshot;
import org.egothor.kernel.api.manifest.ReaderSnapshot;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.query.SearchHit;
import org.egothor.kernel.api.query.SearchOptions;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.query.SearchResult;
import org.egothor.kernel.api.query.SearchWindow;
import org.junit.jupiter.api.Test;

final class TankerKernelWindowAdapterTest {

    @Test
    void defaultQueryStringWindowAdapterPassesFirstWindowToLegacyOverload() {
        final ObservingKernel kernel = new ObservingKernel();

        final SearchResult result = kernel.search(
                "body:alpha",
                SearchOptions.defaults().withWindow(SearchWindow.of(11, 10)));

        assertEquals(20, kernel.observedTopK);
        assertEquals(SearchWindow.first(20), kernel.observedWindow);
        assertEquals(10, result.hits().size());
        assertEquals("doc-10", result.hits().get(0).metadata().utf8Text());
        assertEquals("doc-19", result.hits().get(9).metadata().utf8Text());
    }

    @Test
    void defaultQueryStringWindowAdapterPreservesFirstWindowTopNBehavior() {
        final ObservingKernel kernel = new ObservingKernel();

        final SearchResult result = kernel.search(
                "body:alpha",
                SearchOptions.defaults().withWindow(SearchWindow.first(10)));

        assertEquals(10, kernel.observedTopK);
        assertEquals(SearchWindow.first(10), kernel.observedWindow);
        assertEquals(10, result.hits().size());
        assertEquals("doc-0", result.hits().get(0).metadata().utf8Text());
        assertEquals("doc-9", result.hits().get(9).metadata().utf8Text());
    }

    @Test
    void defaultQueryStringTopNAdapterPassesFirstWindowOptions() {
        final ObservingKernel kernel = new ObservingKernel();

        final SearchResult result = kernel.search("body:alpha", 12);

        assertEquals(12, kernel.observedTopK);
        assertEquals(SearchWindow.first(12), kernel.observedWindow);
        assertEquals(12, result.hits().size());
    }

    @Test
    void defaultQueryStringWindowAdapterRejectsDeepWindowsBeyondLegacyTopKCap() {
        final ObservingKernel kernel = new ObservingKernel();

        assertThrows(IllegalArgumentException.class, () -> kernel.search(
                "body:alpha",
                SearchOptions.defaults().withWindow(SearchWindow.of(900_001, 10))));
        assertThrows(IllegalArgumentException.class, () -> kernel.search(
                "body:alpha",
                SearchWindow.MAX_MAX_HITS + 1));
    }

    private static final class ObservingKernel implements TankerKernel {

        private int observedTopK;
        private SearchWindow observedWindow;

        @Override
        public void open() {
            throw unsupported();
        }

        @Override
        public void open(final KernelConfiguration configuration) {
            throw unsupported();
        }

        @Override
        public ManifestSnapshot activeManifest() {
            throw unsupported();
        }

        @Override
        public ReaderSnapshot acquireReaderSnapshot() {
            throw unsupported();
        }

        @Override
        public long commit() {
            throw unsupported();
        }

        @Override
        public ManifestGeneration commit(final ManifestCommitPlan commitPlan) {
            throw unsupported();
        }

        @Override
        public IndexingResult applyMutations(final List<DocumentMutation> mutations) {
            throw unsupported();
        }

        @Override
        public SearchResult search(final SearchRequest request) {
            throw unsupported();
        }

        @Override
        public SearchResult search(
                final String query,
                final int topK,
                final SearchOptions options) {
            java.util.Objects.requireNonNull(query, "query");
            this.observedTopK = topK;
            this.observedWindow = options.window();
            final ArrayList<SearchHit> hits = new ArrayList<>(topK);
            for (int index = 0; index < topK; index++) {
                hits.add(new SearchHit(
                        index,
                        index,
                        -1L,
                        topK - index,
                        null,
                        DocumentMetadata.utf8("doc-" + index)));
            }
            return new SearchResult(hits, topK);
        }

        @Override
        public long deleteByQuery(final Query query) {
            throw unsupported();
        }

        @Override
        public long deleteByDocumentKey(final DocumentKey key) {
            throw unsupported();
        }

        @Override
        public IndexingResult updateByDocumentKey(
                final DocumentKey key,
                final DocumentInput replacement) {
            throw unsupported();
        }

        @Override
        public DocumentKeyAddOrUpdateResult addOrUpdateDocumentsByDocumentKey(
                final Iterable<DocumentInput> documents) {
            throw unsupported();
        }

        @Override
        public void close() {
        }

        private static UnsupportedOperationException unsupported() {
            return new UnsupportedOperationException("not used by this test");
        }
    }
}
