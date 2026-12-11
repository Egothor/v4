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

package org.egothor.kernel.resident.internal.persistence;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Internal command-line entry point for read-only resident persistent diagnostics.
 *
 * <p>This class is intentionally located in a non-exported package. It is an operator/control-plane
 * tool for inspecting already published resident persistent artifacts and is not a supported public
 * diagnostics API.</p>
 */
final class ResidentPersistentOperatorDiagnosticsCli {

    private ResidentPersistentOperatorDiagnosticsCli() {
    }

    /**
     * Runs the internal diagnostics command-line entry point.
     *
     * @param args command-line arguments
     */
    public static void main(final String[] args) {
        final PrintWriter output = new PrintWriter(System.out, false, StandardCharsets.UTF_8);
        final PrintWriter errors = new PrintWriter(System.err, false, StandardCharsets.UTF_8);
        final int exitCode = execute(args, output, errors);
        output.flush();
        errors.flush();
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int execute(final String[] args, final Appendable output, final Appendable errors) {
        try {
            final ResidentPersistentOperatorDiagnostics.Command command =
                    ResidentPersistentOperatorDiagnostics.Command.parse(args);
            return ResidentPersistentOperatorDiagnostics.run(command, output);
        } catch (final ResidentPersistentOperatorDiagnostics.UsageException exception) {
            appendLine(errors, "error: " + exception.getMessage());
            appendLine(errors, ResidentPersistentOperatorDiagnostics.usage());
            return 2;
        } catch (final IOException | UncheckedIOException | IllegalArgumentException | ArithmeticException exception) {
            appendLine(errors, "error: " + exception.getMessage());
            return 1;
        }
    }

    private static void appendLine(final Appendable appendable, final String text) {
        try {
            appendable.append(text).append('\n');
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
