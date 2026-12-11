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
 * Immutable command-line parse result for the server launcher.
 *
 * <p>This type is internal to the {@code org.egothor.server} module. It contains only explicit
 * launcher options and performs no filesystem access, configuration loading, or secret resolution.</p>
 *
 * @param configPath optional Java properties file path
 * @param serverRoot optional server root override
 * @param port optional port override
 * @param bindHost optional HTTP listener bind-host override
 * @param keySource optional non-secret key-source reference override
 * @param runtimeMode optional runtime-mode override
 * @param accessControlMode optional access-control override
 * @param daemonRequested whether daemon mode was requested
 * @param consoleRequested whether development console mode was requested
 * @param initRequested whether clean-install bootstrap initialization was requested
 * @param bootstrapTokenStdin whether bootstrap should read a caller-owned token suffix from stdin
 * @param createLocalAdminRequested whether local browser administrator provisioning was requested
 * @param localAdminUsername local browser administrator username
 * @param localAdminPasswordStdin whether local administrator provisioning should read a password
 *     from stdin
 * @param createLocalUserRequested whether an existing ordinary subject receives a local credential
 * @param localUserSubjectId subject that owns the new local credential
 * @param localUserUsername local browser username for the subject
 * @param localUserPasswordStdin whether the local user password is read from stdin
 * @param helpRequested whether help was requested
 */
public record ServerCommandLineOptions(
        Optional<Path> configPath,
        Optional<Path> serverRoot,
        Optional<Integer> port,
        Optional<String> bindHost,
        Optional<String> keySource,
        Optional<EgothorServerRuntimeMode> runtimeMode,
        Optional<EgothorAccessControlMode> accessControlMode,
        boolean daemonRequested,
        boolean consoleRequested,
        boolean initRequested,
        boolean bootstrapTokenStdin,
        boolean createLocalAdminRequested,
        Optional<String> localAdminUsername,
        boolean localAdminPasswordStdin,
        boolean createLocalUserRequested,
        Optional<String> localUserSubjectId,
        Optional<String> localUserUsername,
        boolean localUserPasswordStdin,
        boolean helpRequested) {

    /**
     * Creates an immutable command-line options value.
     *
     * @param configPath optional config path; must not be {@code null}
     * @param serverRoot optional server root; must not be {@code null}
     * @param port optional port; must not be {@code null}
     * @param bindHost optional bind host; must not be {@code null}
     * @param keySource optional key-source reference; must not be {@code null}
     * @param runtimeMode optional runtime mode; must not be {@code null}
     * @param accessControlMode optional access-control mode; must not be {@code null}
     * @param daemonRequested daemon flag
     * @param consoleRequested console flag
     * @param initRequested init flag
     * @param bootstrapTokenStdin bootstrap-token stdin flag
     * @param createLocalAdminRequested create-local-admin flag
     * @param localAdminUsername optional local admin username
     * @param localAdminPasswordStdin local admin password stdin flag
     * @param createLocalUserRequested create-local-user flag
     * @param localUserSubjectId optional existing subject id
     * @param localUserUsername optional local user username
     * @param localUserPasswordStdin local user password stdin flag
     * @param helpRequested help flag
     */
    public ServerCommandLineOptions {
        Objects.requireNonNull(configPath, "configPath");
        Objects.requireNonNull(serverRoot, "serverRoot");
        Objects.requireNonNull(port, "port");
        Objects.requireNonNull(bindHost, "bindHost");
        Objects.requireNonNull(keySource, "keySource");
        Objects.requireNonNull(runtimeMode, "runtimeMode");
        Objects.requireNonNull(accessControlMode, "accessControlMode");
        Objects.requireNonNull(localAdminUsername, "localAdminUsername");
        Objects.requireNonNull(localUserSubjectId, "localUserSubjectId");
        Objects.requireNonNull(localUserUsername, "localUserUsername");
    }

    /**
     * Returns an empty options value.
     *
     * @return empty options
     */
    public static ServerCommandLineOptions empty() {
        return new ServerCommandLineOptions(
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                false,
                false,
                false,
                false,
                false,
                Optional.empty(),
                false,
                false,
                Optional.empty(),
                Optional.empty(),
                false,
                false);
    }
}
