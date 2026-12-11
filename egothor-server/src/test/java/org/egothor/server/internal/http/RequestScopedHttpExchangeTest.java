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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

final class RequestScopedHttpExchangeTest {

    @Test
    void routeAndAuthenticationAttributesNeverCrossOverlappingRequests() throws Exception {
        final HttpTransportRouter router = new HttpTransportRouter(
                HttpTransportLimits.defaults(), new ActiveRequestRegistry(Clock.systemUTC()));
        final CountDownLatch bothEntered = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        router.routePattern("GET", "/v1/identity/{subjectId}",
                HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH, (exchange, identity) -> {
                    final String subject = (String) exchange.getAttribute("subjectId");
                    exchange.setAttribute("verifiedBrowserSubject", subject);
                    bothEntered.countDown();
                    try {
                        if (!release.await(5L, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Concurrent request did not reach the barrier.");
                        }
                    } catch (final InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Concurrent request was interrupted.", exception);
                    }
                    return HttpTransportResponse.json(200,
                            "{\"route\":\"" + exchange.getAttribute("subjectId")
                                    + "\",\"verified\":\""
                                    + exchange.getAttribute("verifiedBrowserSubject") + "\"}");
                });
        router.route("GET", "/v1/clear", HttpConcurrencyLimiter.HttpEndpointFamily.SEARCH,
                (exchange, identity) -> HttpTransportResponse.json(200,
                        exchange.getAttribute("subjectId") == null
                                && exchange.getAttribute("verifiedBrowserSubject") == null
                                ? "{\"clean\":true}" : "{\"clean\":false}"));
        final HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        try (ExecutorService executor = Executors.newFixedThreadPool(2);
                HttpClient client = HttpClient.newHttpClient()) {
            server.createContext("/", router);
            server.setExecutor(executor);
            server.start();
            final String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            try {
                final CompletableFuture<HttpResponse<String>> first = client.sendAsync(
                        request(origin + "/v1/identity/alpha"), HttpResponse.BodyHandlers.ofString());
                final CompletableFuture<HttpResponse<String>> second = client.sendAsync(
                        request(origin + "/v1/identity/beta"), HttpResponse.BodyHandlers.ofString());
                assertTrue(bothEntered.await(5L, TimeUnit.SECONDS));
                release.countDown();
                assertEquals("{\"route\":\"alpha\",\"verified\":\"alpha\"}",
                        first.get(5L, TimeUnit.SECONDS).body());
                assertEquals("{\"route\":\"beta\",\"verified\":\"beta\"}",
                        second.get(5L, TimeUnit.SECONDS).body());
                assertEquals("{\"clean\":true}", client.send(
                        request(origin + "/v1/clear"), HttpResponse.BodyHandlers.ofString()).body());
            } finally {
                release.countDown();
                server.stop(0);
            }
        }
    }

    private static HttpRequest request(final String uri) {
        return HttpRequest.newBuilder(URI.create(uri))
                .header("Accept", "application/json")
                .GET().build();
    }
}
