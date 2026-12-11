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

/**
 * Shared, stable human-facing text and command constants for guidance examples.
 *
 * <p>All values are intentionally simple and deterministic so CLI output is suitable for bug-report
 * transcripts and does not expose environment-specific details.</p>
 */
final class GuidanceText {

    /** Program title printed by help output. */
    static final String APP_NAME = "Guidance Examples CLI";
    /** Public examples module version, used for diagnostic output only. */
    static final String VERSION = "0.1.0";

    /** Primary command tokens supported by this slice. */
    static final String COMMAND_HELP = "help";
    static final String COMMAND_VERSION = "version";
    static final String COMMAND_CATALOG = "catalog";
    static final String COMMAND_INDEX_KEYED_EXACT = "index-keyed-exact";
    static final String COMMAND_INDEX_METADATA_EXACT = "index-metadata-exact";
    static final String COMMAND_DOCUMENT_KEY_LIFECYCLE = "document-key-lifecycle";
    static final String COMMAND_CLEANUP_DRY_RUN = "cleanup-dry-run";
    static final String COMMAND_CLEANUP_EXECUTE = "cleanup-execute";
    static final String COMMAND_STORAGE_REPORT = "storage-report";
    static final String COMMAND_DIAGNOSTICS = "diagnostics";
    static final String COMMAND_INDEX_DOCS_CORPUS = "index-docs-corpus";
    static final String COMMAND_DOCUMENT_SERVER_DOCS_DEMO = "document-server-docs-demo";
    static final String COMMAND_INDEX_USER_DATA = "index-user-data";
    static final String COMMAND_SEARCH_QUERY = "search-query";
    static final String COMMAND_SEARCH_PREFIX = "search-prefix";
    static final String COMMAND_SEARCH_PHRASE = "search-phrase";
    static final String COMMAND_SEARCH_PROXIMITY = "search-proximity";
    static final String COMMAND_SEARCH_SCORING = "search-scoring";
    static final String COMMAND_SEARCH_FAILURE_DIAGNOSTICS = "search-failure-diagnostics";
    static final String COMMAND_FAILURE_DIAGNOSTICS = "failure-diagnostics";
    static final String COMMAND_BUG_REPORT_TEMPLATE = "bug-report-template";

    /** Standard CLI option used by all example commands with persistent output. */
    static final String OPTION_INDEX_PATH = "--index";
    /** Optional CLI option used by documentation-corpus commands. */
    static final String OPTION_DOCS_PATH = "--docs";
    /** Required CLI option used by document-server-backed runnable demo commands. */
    static final String OPTION_DEMO_ROOT = "--demo-root";
    /** Optional CLI option used by documentation-corpus command to control add-only assembly. */
    static final String OPTION_INGEST_MODE = "--ingest-mode";
    /** Optional CLI option used by structured user-data commands. */
    static final String OPTION_INPUT_PATH = "--input";
    /** Optional CLI option used to select documentation-corpus dynamization strategy. */
    static final String OPTION_DYNAMIZATION = "--dynamization";

    /** Deterministic usage strings used for argument validation and diagnostics. */
    static final String USAGE_INDEX_KEYED_EXACT =
            "Usage: guidance-examples index-keyed-exact --index <path>";
    static final String USAGE_INDEX_METADATA_EXACT =
            "Usage: guidance-examples index-metadata-exact --index <path>";
    static final String USAGE_DOCUMENT_KEY_LIFECYCLE =
            "Usage: guidance-examples document-key-lifecycle --index <path>";
    static final String USAGE_CLEANUP_DRY_RUN =
            "Usage: guidance-examples cleanup-dry-run --index <path>";
    static final String USAGE_CLEANUP_EXECUTE =
            "Usage: guidance-examples cleanup-execute --index <path>";
    static final String USAGE_STORAGE_REPORT =
            "Usage: guidance-examples storage-report --index <path>";
    static final String USAGE_DIAGNOSTICS =
            "Usage: guidance-examples diagnostics --index <path>";
    static final String USAGE_INDEX_DOCS_CORPUS =
            "Usage: guidance-examples index-docs-corpus --index <path> [--docs <path>] [--dynamization <value>] [--ingest-mode <buffered|single>]";
    static final String USAGE_DOCUMENT_SERVER_DOCS_DEMO =
            "Usage: guidance-examples document-server-docs-demo --demo-root <path> [--docs <path>]";
    static final String USAGE_INDEX_USER_DATA =
            "Usage: guidance-examples index-user-data --index <path> [--input <path>]";
    static final String USAGE_SEARCH_QUERY =
            "Usage: guidance-examples search-query --index <path>";
    static final String USAGE_SEARCH_PREFIX =
            "Usage: guidance-examples search-prefix --index <path>";
    static final String USAGE_SEARCH_PHRASE =
            "Usage: guidance-examples search-phrase --index <path>";
    static final String USAGE_SEARCH_PROXIMITY =
            "Usage: guidance-examples search-proximity --index <path>";
    static final String USAGE_SEARCH_SCORING =
            "Usage: guidance-examples search-scoring --index <path>";
    static final String USAGE_SEARCH_FAILURE_DIAGNOSTICS =
            "Usage: guidance-examples search-failure-diagnostics --index <path>";
    static final String USAGE_FAILURE_DIAGNOSTICS =
            "Usage: guidance-examples failure-diagnostics --index <path>";
    static final String USAGE_BUG_REPORT_TEMPLATE =
            "Usage: guidance-examples bug-report-template";

    /** Exit code policy used by the launcher boundary. */
    static final int EXIT_SUCCESS = 0;
    static final int EXIT_ERROR = 1;

    /** One-line descriptions for command discovery in help and tests. */
    static final String DESCRIPTION_HELP = "Show command usage.";
    static final String DESCRIPTION_VERSION = "Show CLI version.";
    static final String DESCRIPTION_CATALOG =
            "Show the implemented and consolidated example catalog.";
    static final String DESCRIPTION_INDEX_KEYED_EXACT =
            "Create/open a persistent index and run exact search.";
    static final String DESCRIPTION_INDEX_METADATA_EXACT =
            "Index metadata-only documents and run exact search.";
    static final String DESCRIPTION_DOCUMENT_KEY_LIFECYCLE =
            "Delete, update, and add-or-update deterministic keyed documents by DocumentKey.";
    static final String DESCRIPTION_CLEANUP_DRY_RUN =
            "Run explicit dry-run cleanup after deterministic lifecycle mutation.";
    static final String DESCRIPTION_CLEANUP_EXECUTE =
            "Run explicit delete-mode cleanup after deterministic lifecycle mutation.";
    static final String DESCRIPTION_STORAGE_REPORT =
            "Render storage visibility from public cleanup diagnostics.";
    static final String DESCRIPTION_DIAGNOSTICS =
            "Render aggregate public operator diagnostics for a persistent example.";
    static final String DESCRIPTION_INDEX_DOCS_CORPUS =
            "Index source Markdown docs as UTF-8 text and run exact searches.";
    static final String DESCRIPTION_DOCUMENT_SERVER_DOCS_DEMO =
            "Run the document-server-backed documentation indexing demo.";
    static final String DESCRIPTION_INDEX_USER_DATA =
            "Index bounded structured user-data records and run exact search.";
    static final String DESCRIPTION_SEARCH_QUERY =
            "Run a fixed query-string search over deterministic fixtures.";
    static final String DESCRIPTION_SEARCH_PREFIX =
            "Run a fixed prefix search over deterministic fixtures.";
    static final String DESCRIPTION_SEARCH_PHRASE =
            "Run a fixed phrase search over deterministic fixtures.";
    static final String DESCRIPTION_SEARCH_PROXIMITY =
            "Run a fixed bounded proximity search over deterministic fixtures.";
    static final String DESCRIPTION_SEARCH_SCORING =
            "Run a fixed search with explicit public scoring options.";
    static final String DESCRIPTION_SEARCH_FAILURE_DIAGNOSTICS =
            "Show controlled public diagnostics for a failed query.";
    static final String DESCRIPTION_FAILURE_DIAGNOSTICS =
            "Show controlled failure diagnostics across public example surfaces.";
    static final String DESCRIPTION_BUG_REPORT_TEMPLATE =
            "Print a reproducible bug-report template for minimal issue reports.";

    private GuidanceText() {
    }
}
