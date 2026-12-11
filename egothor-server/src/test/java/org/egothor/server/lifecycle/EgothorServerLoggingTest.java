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

package org.egothor.server.lifecycle;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.nio.file.DirectoryStream;
import java.util.List;
import java.nio.file.Path;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorOperationalLogConfiguration;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for safe JUL logging behavior.
 */
final class EgothorServerLoggingTest {

    @TempDir
    private Path temporaryDirectory;

    /**
     * Verifies startup logging reports key-source kind but not the full key-source value.
     */
    @Test
    void keySourceFullValueIsNotLogged() {
        final CapturingHandler handler = new CapturingHandler();
        final Logger logger = Logger.getLogger("test.keySourceLogging");
        logger.setUseParentHandlers(false);
        logger.addHandler(handler);
        logger.setLevel(Level.ALL);
        try {
            final EgothorServerApplication application = new EgothorServerApplication(
                    new EgothorServerConfiguration(
                            Path.of("/srv/egothor"),
                            EgothorServerRuntimeMode.DEVELOPMENT,
                            8080,
                            "kms:prod/egothor/finance-confidential",
                            EgothorAccessControlMode.REQUIRED),
                    List.of(),
                    logger);

            application.start();
            application.stop();
        } finally {
            logger.removeHandler(handler);
        }

        final String captured = handler.captured();
        assertTrue(captured.contains("keySourceKind=kms"));
        assertFalse(captured.contains("prod/egothor/finance-confidential"));
    }

    @Test
    void boundedOperationalLogRotationCreatesConfiguredFileSet() throws Exception {
        final Logger logger = Logger.getLogger("test.operationalLogRotation");
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.ALL);
        final Path pattern = temporaryDirectory.resolve("logs").resolve("egothor-runtime-%g.log");
        final EgothorServerApplication application = new EgothorServerApplication(
                new EgothorServerConfiguration(
                        temporaryDirectory,
                        EgothorServerRuntimeMode.PRODUCTION,
                        8080,
                        "",
                        EgothorAccessControlMode.REQUIRED,
                        org.egothor.server.configuration.EgothorTrustedProxyConfiguration.disabled(),
                        new EgothorOperationalLogConfiguration(true, pattern, 4_096, 2, false)),
                List.of(),
                logger);
        try {
            application.start();
            for (int index = 0; index < 500; index++) {
                if (logger.isLoggable(Level.INFO)) {
                    logger.info("bounded operational log rotation fixture record " + index);
                }
            }
        } finally {
            application.stop();
        }

        int fileCount = 0;
        try (DirectoryStream<Path> stream = java.nio.file.Files.newDirectoryStream(temporaryDirectory.resolve("logs"))) {
            for (final Path ignored : stream) {
                fileCount++;
            }
        }
        assertTrue(fileCount > 0);
        assertTrue(fileCount <= 2);
    }

    private static final class CapturingHandler extends Handler {

        private final List<String> capturedFragments = new ArrayList<>();

        @Override
        public void publish(final LogRecord record) {
            if (record != null && record.getMessage() != null) {
                capturedFragments.add(record.getMessage());
                final Object[] parameters = record.getParameters();
                if (parameters != null) {
                    for (final Object parameter : parameters) {
                        capturedFragments.add(parameter.toString());
                    }
                }
            }
        }

        String captured() {
            return String.join("", capturedFragments);
        }

        @Override
        public void flush() {
            // No buffered output.
        }

        @Override
        public void close() {
            // No external resource ownership.
        }
    }
}
