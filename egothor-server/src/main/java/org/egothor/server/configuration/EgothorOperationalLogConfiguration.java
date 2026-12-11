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

package org.egothor.server.configuration;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Immutable operational logging configuration for JUL-compatible runtime logs.
 *
 * <p>The configuration describes server/runtime logs only. It does not configure the T8 audit
 * JSONL segment store, audit chain-state file, audit retention policy, WORM storage, SIEM export,
 * external attestation, or compliance evidence.</p>
 *
 * <p>Instances are immutable and thread-safe. Runtime lifecycle code owns any JUL handler created
 * from this configuration and is responsible for closing it.</p>
 *
 * @param enabled whether EGOTHOR installs a bounded operational log handler
 * @param filePattern JUL {@code FileHandler} file pattern
 * @param maxFileBytes positive maximum bytes per operational log file when enabled
 * @param rotatedFileCount positive rotated file count when enabled
 * @param append whether JUL appends to existing operational log files
 */
public record EgothorOperationalLogConfiguration(
        boolean enabled,
        Path filePattern,
        int maxFileBytes,
        int rotatedFileCount,
        boolean append) {

    private static final int MIN_ROTATED_FILE_COUNT = 2;
    private static final int MAX_ROTATED_FILE_COUNT = 1_024;
    private static final int MIN_FILE_BYTES = 4_096;
    private static final int MAX_FILE_BYTES = 1_073_741_824;

    /**
     * Creates an immutable operational logging configuration.
     *
     * @param enabled whether operational log rotation is enabled
     * @param filePattern JUL file pattern; required when enabled
     * @param maxFileBytes maximum bytes per rotated log file
     * @param rotatedFileCount number of rotated files retained by JUL
     * @param append append behavior
     * @throws IllegalArgumentException if the configuration is unbounded or invalid
     */
    public EgothorOperationalLogConfiguration {
        if (enabled) {
            Objects.requireNonNull(filePattern, "filePattern");
            validateFilePattern(filePattern);
            filePattern = filePattern.normalize();
            if (maxFileBytes < MIN_FILE_BYTES || maxFileBytes > MAX_FILE_BYTES) {
                throw new IllegalArgumentException(
                        "operationalLogs.maxFileBytes must be in the range 4096..1073741824.");
            }
            if (rotatedFileCount < MIN_ROTATED_FILE_COUNT || rotatedFileCount > MAX_ROTATED_FILE_COUNT) {
                throw new IllegalArgumentException(
                        "operationalLogs.rotatedFileCount must be in the range 2..1024.");
            }
        } else {
            filePattern = filePattern == null ? Path.of("") : filePattern.normalize();
            maxFileBytes = 0;
            rotatedFileCount = 0;
            append = false;
        }
    }

    /**
     * Returns disabled operational log rotation.
     *
     * @return disabled configuration
     */
    public static EgothorOperationalLogConfiguration disabled() {
        return new EgothorOperationalLogConfiguration(false, Path.of(""), 0, 0, false);
    }

    /**
     * Returns the production default bounded JUL log rotation configuration.
     *
     * @param serverRoot configured server root
     * @return production default configuration
     */
    public static EgothorOperationalLogConfiguration productionDefault(final Path serverRoot) {
        Objects.requireNonNull(serverRoot, "serverRoot");
        return new EgothorOperationalLogConfiguration(
                true,
                serverRoot.resolve("logs").resolve("egothor-runtime-%g.log"),
                16_777_216,
                8,
                true);
    }

    /**
     * Returns a safe summary that omits filesystem paths.
     *
     * @return safe operational logging summary
     */
    public String safeSummary() {
        if (!enabled) {
            return "operationalLogs=disabled";
        }
        return "operationalLogs=bounded"
                + ", maxFileBytes=" + maxFileBytes
                + ", rotatedFileCount=" + rotatedFileCount
                + ", append=" + append;
    }

    private static void validateFilePattern(final Path filePattern) {
        final String pattern = filePattern.toString();
        if (pattern.isBlank()) {
            throw new IllegalArgumentException("operationalLogs.filePattern must not be blank when enabled.");
        }
        if (!pattern.contains("%g")) {
            throw new IllegalArgumentException("operationalLogs.filePattern must include the %g rotation token.");
        }
        validateVisiblePathText(pattern);
        validateFileHandlerTokens(pattern);
        validatePathElements(filePattern);
        final Path fileName = filePattern.getFileName();
        if (fileName == null || fileName.toString().isBlank() || ".".equals(fileName.toString())) {
            throw new IllegalArgumentException("operationalLogs.filePattern must name a log file.");
        }
        if (!fileName.toString().contains("%g")) {
            throw new IllegalArgumentException("operationalLogs.filePattern must place %g in the log file name.");
        }
    }

    private static void validateVisiblePathText(final String pattern) {
        for (int index = 0; index < pattern.length(); index++) {
            final char character = pattern.charAt(index);
            if (character < 0x20 || character == 0x7f) {
                throw new IllegalArgumentException("operationalLogs.filePattern contains a control character.");
            }
        }
    }

    private static void validateFileHandlerTokens(final String pattern) {
        int index = 0;
        while (index < pattern.length()) {
            if (pattern.charAt(index) == '%') {
                if (index == pattern.length() - 1) {
                    throw new IllegalArgumentException("operationalLogs.filePattern contains an incomplete token.");
                }
                final char token = pattern.charAt(index + 1);
                if (token != '%' && token != 'g') {
                    throw new IllegalArgumentException("operationalLogs.filePattern contains an unsupported token.");
                }
                index++;
            }
            index++;
        }
    }

    private static void validatePathElements(final Path filePattern) {
        for (final Path element : filePattern) {
            final String name = element.toString();
            if ("..".equals(name)) {
                throw new IllegalArgumentException("operationalLogs.filePattern must not contain path traversal.");
            }
        }
    }
}
