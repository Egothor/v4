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

package org.egothor.examples;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import org.egothor.kernel.api.indexing.DocumentMutation;

/**
 * Demonstrates deterministic keyed document indexing with persistent reopen and exact query replay.
 *
 * <p>This command maps directly to {@code GE-INDEX-KEYED-EXACT-001}. The example intentionally
 * uses a fixed fixture corpus, persistent commit/reopen, and a literal exact-term query so readers can
 * trace each API call without parser semantics or host input variability.</p>
 */
final class IndexKeyedExactCommand implements GuidanceCommand {

    /** Example identifier surfaced in CLI output for supportability and test anchors. */
    private static final String EXAMPLE_ID_INDEX_KEYED_EXACT = "GE-INDEX-KEYED-EXACT-001";
    /**
     * Exact search term for fixture verification.
     *
     * <p>Chosen because only one seeded document uses this term in exact-mode, making the expected hit
     * behavior deterministic across runs.</p>
     */
    private static final String SEARCH_TERM_KEYED_EXACT = "quick";

    @Override
    public String name() {
        return GuidanceText.COMMAND_INDEX_KEYED_EXACT;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_INDEX_KEYED_EXACT;
    }

    /**
     * Run the keyed exact example:
     * <ol>
     *   <li>validate {@code --index};</li>
     *   <li>index deterministic keyed fixtures and commit; close instance;</li>
     *   <li>reopen with a fresh instance and execute an exact term query;</li>
     *   <li>render stable output for deterministic reproduction.</li>
     * </ol>
     *
     * <p>Close/reopen in this sequence proves durable index state, not just in-memory visibility.</p>
     *
     * @param args command tokens.
     * @param out normal output.
     * @param err diagnostics.
     * @return command result for launcher boundary.
     */
    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        final Path indexPath = PersistentExampleSupport.parseIndexPath(
                args,
                GuidanceText.USAGE_INDEX_KEYED_EXACT,
                err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure("index-keyed-exact: missing index path");
        }
        try {
            PersistentExampleSupport.ensureIndexDirectory(indexPath);
            final List<DocumentMutation> mutations = KeyedExactExampleDocuments.mutations();
            final PersistentExampleSupport.IndexingPhase indexingPhase =
                    PersistentExampleSupport.indexAndClose(indexPath, mutations);
            final PersistentExampleSupport.SearchPhase searchPhase =
                    PersistentExampleSupport.reopenAndSearch(indexPath, SEARCH_TERM_KEYED_EXACT);
            SearchHitRenderer.renderExampleOutput(
                    out,
                    name(),
                    EXAMPLE_ID_INDEX_KEYED_EXACT,
                    indexingPhase,
                    searchPhase,
                    true);
            return GuidanceCommandResult.success("index-keyed-exact");
        } catch (final IOException exception) {
            err.println("index-keyed-exact failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure("index-keyed-exact: io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println("index-keyed-exact failed: invalid arguments.");
            return GuidanceCommandResult.failure("index-keyed-exact: invalid-arguments");
        }
    }
}
