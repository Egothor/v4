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

package org.egothor.server.internal.http;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import org.egothor.server.internal.lifecycle.InternalServerService;
import org.egothor.server.internal.lifecycle.InternalServiceState;
import org.egothor.server.internal.lifecycle.ServerRuntimeContext;

@SuppressWarnings("PMD.DoNotUseThreads")
final class HttpTransportService implements InternalServerService {

    private final InetSocketAddress bindAddress;
    private final HttpTransportRouter router;
    private final ThreadFactory threadFactory;
    private HttpServer server;
    private ExecutorService executor;
    private InternalServiceState state;

    HttpTransportService(
            final InetSocketAddress bindAddress,
            final HttpTransportRouter router,
            final ThreadFactory threadFactory) {
        this.bindAddress = Objects.requireNonNull(bindAddress, "bindAddress");
        this.router = Objects.requireNonNull(router, "router");
        this.threadFactory = Objects.requireNonNull(threadFactory, "threadFactory");
        this.state = InternalServiceState.CREATED;
    }

    @Override
    public String name() {
        return "http-transport";
    }

    @Override
    public void start(final ServerRuntimeContext context) {
        Objects.requireNonNull(context, "context");
        if (state == InternalServiceState.RUNNING) {
            return;
        }
        try {
            server = HttpServer.create(bindAddress, 16);
            server.createContext("/", router);
            executor = Executors.newThreadPerTaskExecutor(threadFactory);
            server.setExecutor(executor);
            server.start();
            state = InternalServiceState.RUNNING;
        } catch (final IOException exception) {
            state = InternalServiceState.FAILED;
            throw new UncheckedIOException(exception);
        }
    }

    @Override
    public void stop() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.close();
        }
        state = InternalServiceState.STOPPED;
    }

    @Override
    public InternalServiceState state() {
        return state;
    }

    int port() {
        if (server == null) {
            return -1;
        }
        return server.getAddress().getPort();
    }
}
