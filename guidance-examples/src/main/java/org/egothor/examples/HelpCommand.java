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

import java.io.PrintWriter;
import java.util.Locale;

/**
 * Help command implementation.
 *
 * <p>Output is deterministic and intentionally limited to user-facing command names, so it can be
 * reused by reproducible bug-report copy/paste transcripts.</p>
 * <p>The listed commands and descriptions are intentionally curated from
 * {@link GuidanceText} constants so they remain aligned with executable behavior.</p>
 */
final class HelpCommand implements GuidanceCommand {

    @Override
    public String name() {
        return GuidanceText.COMMAND_HELP;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_HELP;
    }

    /**
     * Execute prints supported commands with stable descriptions.
     *
     * <p>Use a fixed formatting block so output can be copied into expected-text checks and
     * developer reports without depending on locale-sensitive formatting behavior.</p>
     *
     * @param args command tokens; ignored by help because no required options.
     * @param out output stream for command listing.
     * @param err error stream (unused here by design).
     * @return successful execution summary.
     */
    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        out.println(GuidanceText.APP_NAME);
        out.println("Usage:");
        out.println("  guidance-examples help");
        out.println("  guidance-examples version");
        out.println("  guidance-examples catalog");
        out.println("  guidance-examples index-keyed-exact --index <path>");
        out.println("  guidance-examples index-metadata-exact --index <path>");
        out.println("  guidance-examples document-key-lifecycle --index <path>");
        out.println("  guidance-examples cleanup-dry-run --index <path>");
        out.println("  guidance-examples cleanup-execute --index <path>");
        out.println("  guidance-examples storage-report --index <path>");
        out.println("  guidance-examples diagnostics --index <path>");
        out.println("  guidance-examples index-docs-corpus --index <path> [--docs <path>] [--dynamization <value>]");
        out.println("  guidance-examples document-server-docs-demo --demo-root <path> [--docs <path>]");
        out.println("  guidance-examples index-user-data --index <path> [--input <path>]");
        out.println("  guidance-examples search-query --index <path>");
        out.println("  guidance-examples search-prefix --index <path>");
        out.println("  guidance-examples search-phrase --index <path>");
        out.println("  guidance-examples search-proximity --index <path>");
        out.println("  guidance-examples search-scoring --index <path>");
        out.println("  guidance-examples search-failure-diagnostics --index <path>");
        out.println("  guidance-examples failure-diagnostics --index <path>");
        out.println("  guidance-examples bug-report-template");
        out.println();
        out.println("Available commands:");
        out.printf(Locale.ROOT, "  %-20s %s%n", GuidanceText.COMMAND_HELP, GuidanceText.DESCRIPTION_HELP);
        out.printf(Locale.ROOT, "  %-20s %s%n", GuidanceText.COMMAND_VERSION, GuidanceText.DESCRIPTION_VERSION);
        out.printf(Locale.ROOT, "  %-20s %s%n", GuidanceText.COMMAND_CATALOG, GuidanceText.DESCRIPTION_CATALOG);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_INDEX_KEYED_EXACT,
                GuidanceText.DESCRIPTION_INDEX_KEYED_EXACT);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_INDEX_METADATA_EXACT,
                GuidanceText.DESCRIPTION_INDEX_METADATA_EXACT);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_DOCUMENT_KEY_LIFECYCLE,
                GuidanceText.DESCRIPTION_DOCUMENT_KEY_LIFECYCLE);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_CLEANUP_DRY_RUN,
                GuidanceText.DESCRIPTION_CLEANUP_DRY_RUN);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_CLEANUP_EXECUTE,
                GuidanceText.DESCRIPTION_CLEANUP_EXECUTE);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_STORAGE_REPORT,
                GuidanceText.DESCRIPTION_STORAGE_REPORT);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_DIAGNOSTICS,
                GuidanceText.DESCRIPTION_DIAGNOSTICS);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_INDEX_DOCS_CORPUS,
                GuidanceText.DESCRIPTION_INDEX_DOCS_CORPUS);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_DOCUMENT_SERVER_DOCS_DEMO,
                GuidanceText.DESCRIPTION_DOCUMENT_SERVER_DOCS_DEMO);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_INDEX_USER_DATA,
                GuidanceText.DESCRIPTION_INDEX_USER_DATA);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_SEARCH_QUERY,
                GuidanceText.DESCRIPTION_SEARCH_QUERY);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_SEARCH_PREFIX,
                GuidanceText.DESCRIPTION_SEARCH_PREFIX);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_SEARCH_PHRASE,
                GuidanceText.DESCRIPTION_SEARCH_PHRASE);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_SEARCH_PROXIMITY,
                GuidanceText.DESCRIPTION_SEARCH_PROXIMITY);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_SEARCH_SCORING,
                GuidanceText.DESCRIPTION_SEARCH_SCORING);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_SEARCH_FAILURE_DIAGNOSTICS,
                GuidanceText.DESCRIPTION_SEARCH_FAILURE_DIAGNOSTICS);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_FAILURE_DIAGNOSTICS,
                GuidanceText.DESCRIPTION_FAILURE_DIAGNOSTICS);
        out.printf(
                Locale.ROOT,
                "  %-20s %s%n",
                GuidanceText.COMMAND_BUG_REPORT_TEMPLATE,
                GuidanceText.DESCRIPTION_BUG_REPORT_TEMPLATE);
        return GuidanceCommandResult.success("help");
    }
}
