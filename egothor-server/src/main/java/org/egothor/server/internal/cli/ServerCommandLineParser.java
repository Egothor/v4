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

package org.egothor.server.internal.cli;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerRuntimeMode;

/**
 * Explicit parser for the server command line.
 *
 * <p>The parser recognizes only the documented launcher arguments. It performs no environment-variable
 * lookup, filesystem access, network access, key resolution, or dynamic command discovery.</p>
 */
public final class ServerCommandLineParser {

    /**
     * Creates an explicit command-line parser.
     */
    public ServerCommandLineParser() {
        // Stateless parser.
    }

    /**
     * Parses launcher arguments.
     *
     * @param args command-line arguments; must not be {@code null}
     * @return immutable parse result
     * @throws IllegalArgumentException if an argument is unknown, missing a required value, or has an
     *         invalid scalar value
     */
    public ServerCommandLineOptions parse(final String[] args) {
        Objects.requireNonNull(args, "args");

        Optional<Path> configPath = Optional.empty();
        Optional<Path> serverRoot = Optional.empty();
        Optional<Integer> port = Optional.empty();
        Optional<String> bindHost = Optional.empty();
        Optional<String> keySource = Optional.empty();
        Optional<EgothorServerRuntimeMode> runtimeMode = Optional.empty();
        Optional<EgothorAccessControlMode> accessControlMode = Optional.empty();
        boolean daemonRequested = false;
        boolean consoleRequested = false;
        boolean initRequested = false;
        boolean bootstrapTokenStdin = false;
        boolean createLocalAdminRequested = false;
        Optional<String> localAdminUsername = Optional.empty();
        boolean localAdminPasswordStdin = false;
        boolean createLocalUserRequested = false;
        Optional<String> localUserSubjectId = Optional.empty();
        Optional<String> localUserUsername = Optional.empty();
        boolean localUserPasswordStdin = false;
        boolean helpRequested = false;

        int index = 0;
        while (index < args.length) {
            final String argument = Objects.requireNonNull(args[index], "args[" + index + "]");
            switch (argument) {
                case "--config" -> {
                    configPath = Optional.of(Path.of(requiredValue(args, index, argument)));
                    index += 2;
                }
                case "--server-root" -> {
                    serverRoot = Optional.of(Path.of(requiredValue(args, index, argument)));
                    index += 2;
                }
                case "--port" -> {
                    port = Optional.of(parsePort(requiredValue(args, index, argument)));
                    index += 2;
                }
                case "--bind-host" -> {
                    bindHost = Optional.of(requiredValue(args, index, argument));
                    index += 2;
                }
                case "--key-source" -> {
                    keySource = Optional.of(requiredValue(args, index, argument));
                    index += 2;
                }
                case "--runtime-mode" -> {
                    runtimeMode = Optional.of(EgothorServerRuntimeMode.parse(requiredValue(args, index, argument)));
                    index += 2;
                }
                case "--access-mode" -> {
                    accessControlMode = Optional.of(EgothorAccessControlMode.parse(requiredValue(args, index, argument)));
                    index += 2;
                }
                case "--daemon" -> {
                    daemonRequested = true;
                    index++;
                }
                case "--console" -> {
                    consoleRequested = true;
                    index++;
                }
                case "--init" -> {
                    initRequested = true;
                    index++;
                }
                case "--bootstrap-token-stdin" -> {
                    bootstrapTokenStdin = true;
                    index++;
                }
                case "--create-local-admin" -> {
                    createLocalAdminRequested = true;
                    index++;
                }
                case "--local-admin-username" -> {
                    localAdminUsername = Optional.of(requiredValue(args, index, argument));
                    index += 2;
                }
                case "--local-admin-password-stdin" -> {
                    localAdminPasswordStdin = true;
                    index++;
                }
                case "--create-local-user" -> {
                    createLocalUserRequested = true;
                    index++;
                }
                case "--local-user-subject-id" -> {
                    localUserSubjectId = Optional.of(requiredValue(args, index, argument));
                    index += 2;
                }
                case "--local-user-username" -> {
                    localUserUsername = Optional.of(requiredValue(args, index, argument));
                    index += 2;
                }
                case "--local-user-password-stdin" -> {
                    localUserPasswordStdin = true;
                    index++;
                }
                case "--help" -> {
                    helpRequested = true;
                    index++;
                }
                default -> throw new IllegalArgumentException("Unknown argument '" + argument + "'.");
            }
        }

        return new ServerCommandLineOptions(
                configPath,
                serverRoot,
                port,
                bindHost,
                keySource,
                runtimeMode,
                accessControlMode,
                daemonRequested,
                consoleRequested,
                initRequested,
                bootstrapTokenStdin,
                createLocalAdminRequested,
                localAdminUsername,
                localAdminPasswordStdin,
                createLocalUserRequested,
                localUserSubjectId,
                localUserUsername,
                localUserPasswordStdin,
                helpRequested);
    }

    private static String requiredValue(final String[] args, final int optionIndex, final String optionName) {
        final int valueIndex = optionIndex + 1;
        if (valueIndex >= args.length || args[valueIndex].startsWith("--")) {
            throw new IllegalArgumentException(optionName + " requires a value.");
        }
        final String value = Objects.requireNonNull(args[valueIndex], optionName + " value");
        if (value.isBlank()) {
            throw new IllegalArgumentException(optionName + " requires a non-blank value.");
        }
        return value;
    }

    private static int parsePort(final String value) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException exception) {
            throw new IllegalArgumentException("server.port must be a decimal integer, but was '" + value + "'.",
                    exception);
        }
    }
}
