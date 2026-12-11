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
import org.egothor.kernel.resident.ResidentPersistentCleanupResult;

/**
 * Demonstrates explicit delete-mode cleanup as storage maintenance.
 *
 * <p>This command implements {@code GE-CLEANUP-EXECUTE-001}. It creates deterministic cleanup
 * candidates through public lifecycle mutations, runs delete-mode cleanup through the public
 * resident cleanup API, and verifies that logical exact-search state remains stable after cleanup.</p>
 */
final class CleanupExecuteCommand implements GuidanceCommand {

    /** Example identifier surfaced in deterministic status and assertions. */
    private static final String EXAMPLE_ID_CLEANUP_EXECUTE = "GE-CLEANUP-EXECUTE-001";

    @Override
    public String name() {
        return GuidanceText.COMMAND_CLEANUP_EXECUTE;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_CLEANUP_EXECUTE;
    }

    /**
     * Executes delete-mode cleanup over an example-owned persistent root.
     *
     * <p>The command intentionally uses a caller-provided scratch index root and deterministic
     * fixtures. It does not parse persistent files, infer active state from directory listings, or
     * expose cleanup as repair, rollback, or production cleanup tooling.</p>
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
                GuidanceText.USAGE_CLEANUP_EXECUTE,
                err);
        if (indexPath == null) {
            return GuidanceCommandResult.failure("cleanup-execute: missing index path");
        }
        try {
            CleanupExampleSupport.ensureExampleOwnedScratchDirectory(indexPath);
            final CleanupExampleSupport.LifecycleExecution execution =
                    CleanupExampleSupport.performLifecycleMutations(indexPath);
            CleanupExampleSupport.renderLifecycleSummary(out, name(), EXAMPLE_ID_CLEANUP_EXECUTE, execution);

            CleanupExampleSupport.renderSearchSummary(out, name(), indexPath, "pre-cleanup");
            final ResidentPersistentCleanupResult cleanupResult = CleanupExampleSupport.performCleanup(indexPath);
            CleanupResultRenderer.renderCleanupSummary(out, name(), cleanupResult);
            CleanupExampleSupport.renderSearchSummary(out, name(), indexPath, "post-cleanup");

            return GuidanceCommandResult.success("cleanup-execute");
        } catch (final IOException exception) {
            err.println("cleanup-execute failed: " + exception.getClass().getSimpleName());
            return GuidanceCommandResult.failure("cleanup-execute: io-failure");
        } catch (final IllegalArgumentException illegalArgumentException) {
            err.println("cleanup-execute failed: invalid arguments.");
            return GuidanceCommandResult.failure("cleanup-execute: invalid-arguments");
        }
    }
}
