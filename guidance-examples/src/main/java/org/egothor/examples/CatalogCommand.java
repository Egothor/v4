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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/**
 * Catalog command implementation.
 *
 * <p>The command exposes the existing Guidance Examples catalog resource exactly as checked into the
 * module. It does not perform dynamic discovery, execute example flows, or infer implementation
 * status from the runtime class path.</p>
 */
final class CatalogCommand implements GuidanceCommand {

    private static final String CATALOG_RESOURCE = "org/egothor/examples/example-catalog.md";

    @Override
    public String name() {
        return GuidanceText.COMMAND_CATALOG;
    }

    @Override
    public String description() {
        return GuidanceText.DESCRIPTION_CATALOG;
    }

    /**
     * Execute prints the checked-in catalog resource as deterministic UTF-8 text.
     *
     * @param args command tokens; ignored because this command has no options.
     * @param out output stream for catalog text.
     * @param err output stream for diagnostics.
     * @return command status.
     */
    @Override
    public GuidanceCommandResult execute(final String[] args, final PrintWriter out, final PrintWriter err) {
        final InputStream resourceStream = CatalogCommand.class.getResourceAsStream('/' + CATALOG_RESOURCE);
        if (resourceStream == null) {
            err.println("Catalog resource is not available.");
            return GuidanceCommandResult.failure("catalog-resource-missing");
        }

        try (
                InputStream catalogStream = resourceStream;
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                        catalogStream,
                        StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            while (line != null) {
                out.println(line);
                line = reader.readLine();
            }
        } catch (final IOException ioException) {
            err.println("Catalog resource could not be read.");
            return GuidanceCommandResult.failure("catalog-resource-read-error");
        }
        return GuidanceCommandResult.success("catalog");
    }
}
