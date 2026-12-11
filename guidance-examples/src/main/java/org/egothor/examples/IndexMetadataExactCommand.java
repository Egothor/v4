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
 * Demonstrates metadata-only document indexing with durable reopen and exact search.
 *
 * <p>This flow binds to {@code GE-INDEX-METADATA-EXACT-001} and shows that result materialization is
 * available from public search hits even without caller-supplied {@link org.egothor.kernel.api.identity.DocumentKey}
 * values.</p>
 */
final class IndexMetadataExactCommand implements GuidanceCommand {

    /** Example identifier surfaced in status and test assertions. */
    private static final String EXAMPLE_ID_INDEX_METADATA_EXACT = "GE-INDEX-METADATA-EXACT-001";
    /**
     * Shared fixture search term that validates metadata materialization paths.
     *
     * <p>One or more seeded metadata-only docs contain this token, so exact search output is
     * guaranteed to be non-empty and repeatable.</p>
     */
    private static final String SEARCH_TERM_METADATA_EXACT = "metadata";

    @Override
    public String name() {
        return GuidanceText.COMMAND_INDEX_METADATA_EXACT;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_INDEX_METADATA_EXACT;
    }

    /**
     * Run the metadata-only example:
     * <ol>
     *   <li>validate {@code --index};</li>
     *   <li>index metadata-only fixtures and commit; close instance;</li>
     *   <li>reopen and execute an exact search; </li>
     *   <li>render result materialization including metadata payload details.</li>
     * </ol>
     *
     * <p>Result printing intentionally omits document-key materialization because fixtures do not
     * carry keys by design.</p>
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
                GuidanceText.USAGE_INDEX_METADATA_EXACT,
                err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure("index-metadata-exact: missing index path");
        }
        try {
            PersistentExampleSupport.ensureIndexDirectory(indexPath);
            final List<DocumentMutation> mutations = MetadataExactExampleDocuments.mutations();
            final PersistentExampleSupport.IndexingPhase indexingPhase =
                    PersistentExampleSupport.indexAndClose(indexPath, mutations);
            final PersistentExampleSupport.SearchPhase searchPhase =
                    PersistentExampleSupport.reopenAndSearch(indexPath, SEARCH_TERM_METADATA_EXACT);
            SearchHitRenderer.renderExampleOutput(
                    out,
                    name(),
                    EXAMPLE_ID_INDEX_METADATA_EXACT,
                    indexingPhase,
                    searchPhase,
                    false);
            return GuidanceCommandResult.success("index-metadata-exact");
        } catch (final IOException exception) {
            err.println("index-metadata-exact failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure("index-metadata-exact: io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println("index-metadata-exact failed: invalid arguments.");
            return GuidanceCommandResult.failure("index-metadata-exact: invalid-arguments");
        }
    }
}
