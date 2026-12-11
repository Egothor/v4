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
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Package-private CLI dispatcher for guidance examples.
 *
 * <p>This class owns command-name routing only. The concrete example implementations are split
 * into dedicated command classes so each flow remains readable as integration documentation and is
 * unit-testable without kernel internals.</p>
 * <p>The command registry and the known-command list are intentionally deterministic so tests can
 * assert stable behavior without depending on discovery order or dynamic classpath scanning.</p>
 */
final class GuidanceExamplesCli {

    /**
     * Stable command registry used by all help and dispatch paths.
     *
     * <p>This map is the only dispatch boundary:
     * each key is a user-facing command token and each value is a dedicated command
     * implementation class with all integration details kept local to that example.</p>
     */
    private static final Map<String, GuidanceCommand> COMMANDS = Map.ofEntries(
            Map.entry(GuidanceText.COMMAND_HELP, new HelpCommand()),
            Map.entry(GuidanceText.COMMAND_VERSION, new VersionCommand()),
            Map.entry(GuidanceText.COMMAND_CATALOG, new CatalogCommand()),
            Map.entry(GuidanceText.COMMAND_INDEX_KEYED_EXACT, new IndexKeyedExactCommand()),
            Map.entry(GuidanceText.COMMAND_INDEX_METADATA_EXACT, new IndexMetadataExactCommand()),
            Map.entry(GuidanceText.COMMAND_DOCUMENT_KEY_LIFECYCLE, new DocumentKeyLifecycleCommand()),
            Map.entry(GuidanceText.COMMAND_CLEANUP_DRY_RUN, new CleanupDryRunCommand()),
            Map.entry(GuidanceText.COMMAND_CLEANUP_EXECUTE, new CleanupExecuteCommand()),
            Map.entry(GuidanceText.COMMAND_STORAGE_REPORT, new StorageReportCommand()),
            Map.entry(GuidanceText.COMMAND_DIAGNOSTICS, new DiagnosticsCommand()),
            Map.entry(GuidanceText.COMMAND_INDEX_DOCS_CORPUS, new IndexDocumentationCorpusCommand()),
            Map.entry(GuidanceText.COMMAND_DOCUMENT_SERVER_DOCS_DEMO, new DocumentServerDocumentationDemoCommand()),
            Map.entry(GuidanceText.COMMAND_INDEX_USER_DATA, new IndexUserDataCommand()),
            Map.entry(GuidanceText.COMMAND_SEARCH_QUERY, new SearchExampleCommand(SearchExampleCommand.SearchExampleSpec.QUERY)),
            Map.entry(GuidanceText.COMMAND_SEARCH_PREFIX, new SearchExampleCommand(SearchExampleCommand.SearchExampleSpec.PREFIX)),
            Map.entry(GuidanceText.COMMAND_SEARCH_PHRASE, new SearchExampleCommand(SearchExampleCommand.SearchExampleSpec.PHRASE)),
            Map.entry(GuidanceText.COMMAND_SEARCH_PROXIMITY, new SearchExampleCommand(SearchExampleCommand.SearchExampleSpec.PROXIMITY)),
            Map.entry(GuidanceText.COMMAND_SEARCH_SCORING, new SearchExampleCommand(SearchExampleCommand.SearchExampleSpec.SCORING)),
            Map.entry(
                    GuidanceText.COMMAND_SEARCH_FAILURE_DIAGNOSTICS,
                    new SearchExampleCommand(SearchExampleCommand.SearchExampleSpec.FAILURE_DIAGNOSTICS)),
            Map.entry(GuidanceText.COMMAND_FAILURE_DIAGNOSTICS, new FailureDiagnosticsCommand()),
            Map.entry(GuidanceText.COMMAND_BUG_REPORT_TEMPLATE, new BugReportTemplateCommand()));

    /**
     * List of user-facing commands exposed by help output and tests.
     *
     * <p>It is explicit rather than derived so the help surface is stable for
     * reproducible CLI transcripts.</p>
     */
    private static final List<String> KNOWN_COMMANDS = List.of(
            GuidanceText.COMMAND_HELP,
            GuidanceText.COMMAND_VERSION,
            GuidanceText.COMMAND_CATALOG,
            GuidanceText.COMMAND_INDEX_KEYED_EXACT,
            GuidanceText.COMMAND_INDEX_METADATA_EXACT,
            GuidanceText.COMMAND_DOCUMENT_KEY_LIFECYCLE,
            GuidanceText.COMMAND_CLEANUP_DRY_RUN,
            GuidanceText.COMMAND_CLEANUP_EXECUTE,
            GuidanceText.COMMAND_STORAGE_REPORT,
            GuidanceText.COMMAND_DIAGNOSTICS,
            GuidanceText.COMMAND_INDEX_DOCS_CORPUS,
            GuidanceText.COMMAND_DOCUMENT_SERVER_DOCS_DEMO,
            GuidanceText.COMMAND_INDEX_USER_DATA,
            GuidanceText.COMMAND_SEARCH_QUERY,
            GuidanceText.COMMAND_SEARCH_PREFIX,
            GuidanceText.COMMAND_SEARCH_PHRASE,
            GuidanceText.COMMAND_SEARCH_PROXIMITY,
            GuidanceText.COMMAND_SEARCH_SCORING,
            GuidanceText.COMMAND_SEARCH_FAILURE_DIAGNOSTICS,
            GuidanceText.COMMAND_FAILURE_DIAGNOSTICS,
            GuidanceText.COMMAND_BUG_REPORT_TEMPLATE);

    GuidanceExamplesCli() {
    }

    /**
     * Parses a minimal argument vector and routes to the matching command.
     *
     * <p>Null arguments or I/O handles are rejected loudly by this boundary so integrations
     * fail-fast for programmer mistakes.</p>
     *
     * <p>Unknown commands are reported with stable help guidance and a non-zero exit status to keep
     * scripted callers deterministic.</p>
     *
     * @param args parsed command tokens from the launcher.
     * @param out command output.
     * @param err command diagnostics.
     * @return command status code as defined by {@link GuidanceText}.
     */
    int run(final String[] args, final PrintWriter out, final PrintWriter err) {
        if (args == null) {
            throw new NullPointerException("args");
        }
        if (out == null) {
            throw new NullPointerException("out");
        }
        if (err == null) {
            throw new NullPointerException("err");
        }

        final String commandText = args.length == 0 ? GuidanceText.COMMAND_HELP : args[0];
        // Keep command names case-insensitive for CLI ergonomics while preserving stable internal names.
        final String normalized = commandText.toLowerCase(Locale.ROOT);
        final GuidanceCommand command = COMMANDS.get(normalized);
        if (command == null) {
            err.println("Unknown command: " + commandText);
            err.println("Run 'help' for supported commands.");
            return GuidanceText.EXIT_ERROR;
        }
        return command.execute(args, out, err).exitCode();
    }

    /**
     * Return the user-facing command list in help-order.
     *
     * <p>This method intentionally remains package-private so tests can verify the visible command
     * surface without parsing formatted help output.</p>
     *
     * @return command tokens in a stable order used by help output.
     */
    List<String> knownCommands() {
        return KNOWN_COMMANDS;
    }
}
