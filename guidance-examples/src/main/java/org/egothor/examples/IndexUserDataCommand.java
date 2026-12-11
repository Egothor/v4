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
 * Indexes the example-owned structured user-data fixture and runs an exact search.
 *
 * <p>The command demonstrates only the integration boundary from local structured input to public
 * {@code DocumentInput} values. It is not a production ingestion tool and does not define a kernel
 * file format.</p>
 */
final class IndexUserDataCommand implements GuidanceCommand {

    private static final String EXAMPLE_ID = "GE-USER-DATA-INPUT-001";
    private static final String SEARCH_TERM = "structured";

    @Override
    public String name() {
        return GuidanceText.COMMAND_INDEX_USER_DATA;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_INDEX_USER_DATA;
    }

    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        final ParsedArguments parsedArguments = parseArguments(args, err);
        if (parsedArguments == null) {
            return GuidanceCommandResult.failure("index-user-data: invalid arguments");
        }

        try {
            PersistentExampleSupport.ensureIndexDirectory(parsedArguments.indexPath());
            final List<GuidanceUserDataRecord> records = parsedArguments.inputPath() == null
                    ? GuidanceUserDataInputLoader.loadDefaultFixture()
                    : GuidanceUserDataInputLoader.load(parsedArguments.inputPath());
            final List<DocumentMutation> mutations = UserDataDocumentInputs.mutations(records);
            final PersistentExampleSupport.IndexingPhase indexingPhase =
                    PersistentExampleSupport.indexAndClose(parsedArguments.indexPath(), mutations);
            final PersistentExampleSupport.SearchPhase searchPhase =
                    PersistentExampleSupport.reopenAndSearch(parsedArguments.indexPath(), SEARCH_TERM);
            final boolean defaultFixture = parsedArguments.inputPath() == null;
            SearchHitRenderer.renderExampleOutput(
                    out,
                    name(),
                    EXAMPLE_ID,
                    indexingPhase,
                    searchPhase,
                    defaultFixture,
                    defaultFixture,
                    detailLines(parsedArguments, records.size()));
            return GuidanceCommandResult.success("index-user-data");
        } catch (final IOException ioException) {
            err.println("index-user-data failed: " + ioException.getClass().getSimpleName());
            return GuidanceCommandResult.failure("index-user-data: io-failure");
        } catch (final IllegalArgumentException | IllegalStateException runtimeException) {
            err.println("index-user-data failed: invalid structured input or index state.");
            return GuidanceCommandResult.failure("index-user-data: invalid-input");
        }
    }

    private static ParsedArguments parseArguments(final String[] args, final PrintWriter err) {
        if (args.length != 3 && args.length != 5) {
            err.println(GuidanceText.USAGE_INDEX_USER_DATA);
            return null;
        }

        Path indexPath = null;
        Path inputPath = null;
        int index = 1;
        while (index < args.length) {
            final String option = args[index];
            if (index + 1 >= args.length) {
                err.println(GuidanceText.USAGE_INDEX_USER_DATA);
                return null;
            }
            final String value = args[index + 1];
            if (GuidanceText.OPTION_INDEX_PATH.equals(option)) {
                if (indexPath != null || value == null || value.isBlank()) {
                    err.println(GuidanceText.USAGE_INDEX_USER_DATA);
                    return null;
                }
                indexPath = parsePath(value, err);
                if (indexPath == null) {
                    return null;
                }
            } else if (GuidanceText.OPTION_INPUT_PATH.equals(option)) {
                if (inputPath != null || value == null || value.isBlank()) {
                    err.println(GuidanceText.USAGE_INDEX_USER_DATA);
                    return null;
                }
                inputPath = parsePath(value, err);
                if (inputPath == null) {
                    return null;
                }
            } else {
                err.println(GuidanceText.USAGE_INDEX_USER_DATA);
                return null;
            }
            index += 2;
        }

        if (indexPath == null) {
            err.println(GuidanceText.USAGE_INDEX_USER_DATA);
            return null;
        }
        return new ParsedArguments(indexPath, inputPath);
    }

    private static Path parsePath(final String value, final PrintWriter err) {
        try {
            return Path.of(value);
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println(GuidanceText.USAGE_INDEX_USER_DATA);
            return null;
        }
    }

    private static List<String> detailLines(final ParsedArguments parsedArguments, final int recordCount) {
        final List<String> details = new java.util.ArrayList<>(5);
        details.add("input-format=" + GuidanceUserDataInputLoader.INPUT_FORMAT_ID);
        details.add("input-source=" + parsedArguments.inputSourceLabel());
        if (parsedArguments.inputPath() == null) {
            details.add("fixture-set=" + GuidanceUserDataInputLoader.DEFAULT_FIXTURE_ID);
            details.add("hit-detail-mode=default-fixture-materialization");
        } else {
            details.add("hit-detail-mode=supplied-input-redacted");
        }
        details.add("input-records=" + recordCount);
        details.add("output-status=demonstration-only-not-production-ingestion-or-evidence");
        return List.copyOf(details);
    }

    private record ParsedArguments(Path indexPath, Path inputPath) {

        String inputSourceLabel() {
            return this.inputPath == null ? "default-resource" : "supplied-file";
        }
    }
}
