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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.egothor.server.configuration.EgothorAccessControlMode;
import org.egothor.server.configuration.EgothorServerConfiguration;
import org.egothor.server.configuration.EgothorServerRuntimeMode;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for deterministic internal service lifecycle wiring.
 */
final class InternalServiceRegistryTest {

    /**
     * Verifies services start and stop in deterministic order.
     */
    @Test
    void servicesStartAndStop() {
        final TestService service = new TestService("service");
        final InternalServiceRegistry registry = new InternalServiceRegistry(List.of(service));

        registry.startAll(context());
        registry.stopAll();

        assertEquals(1, service.starts);
        assertEquals(1, service.stops);
        assertEquals(InternalServiceState.STOPPED, service.state());
    }

    /**
     * Verifies duplicate service names are rejected.
     */
    @Test
    void duplicateNamesRejected() {
        assertThrows(IllegalArgumentException.class, () -> new InternalServiceRegistry(List.of(
                new TestService("duplicate"),
                new TestService("duplicate"))));
    }

    private static ServerRuntimeContext context() {
        return new ServerRuntimeContext(
                new EgothorServerConfiguration(
                        Path.of("/srv/egothor"),
                        EgothorServerRuntimeMode.DEVELOPMENT,
                        8080,
                        "",
                        EgothorAccessControlMode.REQUIRED),
                Logger.getLogger("test.internalService"));
    }

    private static final class TestService implements InternalServerService {

        private final String name;
        private InternalServiceState state;
        private int starts;
        private int stops;

        TestService(final String name) {
            this.name = name;
            this.state = InternalServiceState.CREATED;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void start(final ServerRuntimeContext context) {
            starts++;
            state = InternalServiceState.RUNNING;
        }

        @Override
        public void stop() {
            stops++;
            state = InternalServiceState.STOPPED;
        }

        @Override
        public InternalServiceState state() {
            return state;
        }
    }
}
