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

package org.egothor.server.internal.lifecycle;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import org.egothor.server.configuration.EgothorOperationalLogConfiguration;

/**
 * Internal JUL handler installer for bounded operational runtime logs.
 */
public final class OperationalLogInstaller {

    private OperationalLogInstaller() {
        throw new AssertionError("No instances of OperationalLogInstaller are allowed.");
    }

    /**
     * Installs a bounded JUL file handler on the supplied logger.
     *
     * @param configuration operational log configuration
     * @param logger logger that receives the handler
     * @return installed handler, or {@code null} when operational logging is disabled
     * @throws UncheckedIOException if the handler cannot be initialized
     */
    public static Handler install(
            final EgothorOperationalLogConfiguration configuration,
            final Logger logger) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(logger, "logger");
        if (!configuration.enabled()) {
            return null;
        }
        final Path parent = configuration.filePattern().getParent();
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            final FileHandler handler = new FileHandler(
                    configuration.filePattern().toString(),
                    configuration.maxFileBytes(),
                    configuration.rotatedFileCount(),
                    configuration.append());
            final Formatter formatter = new SimpleFormatter();
            handler.setFormatter(formatter);
            logger.addHandler(handler);
            return handler;
        } catch (final IOException exception) {
            throw new UncheckedIOException("Failed to initialize bounded operational log rotation.", exception);
        }
    }
}
