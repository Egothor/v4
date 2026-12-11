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

package org.egothor.tools.localindexer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Covers document-level rejection diagnostics through the CLI's actual HTTP transport. */
final class LocalIndexerCliIT {

    @TempDir
    private Path temporaryDirectory;

    @Test
    void reportsTheDocumentReasonFromAnHttp207Response() throws IOException {
        final Path source = Files.createDirectory(temporaryDirectory.resolve("input"));
        final Path state = temporaryDirectory.resolve("upload.state");
        Files.writeString(source.resolve("bad.pdf"), "not a PDF", StandardCharsets.UTF_8);
        final byte[] response = """
                {"acceptedCount":0,"rejectedCount":1,"closedReasonCode":"END_OF_STREAM","resultRecords":[
                {"clientRecordId":"doc-d7d5a3b83271849d009d692e467a81179d5cb05fc589dcd1d646fbc95c9fad7c",
                "status":"REJECTED","reason":"EXTRACTION_REJECTED_MALFORMED_INPUT","sourceStatus":"RECEIVED",
                "extractionStatus":"REJECTED_MALFORMED_INPUT"}]}
                """.getBytes(StandardCharsets.UTF_8);
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/indexes/idx/document-sources:stream", exchange -> {
            try (exchange) {
                exchange.getRequestBody().transferTo(OutputStream.nullOutputStream());
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(207, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        final ByteArrayOutputStream errors = new ByteArrayOutputStream();
        try (HttpClient client = HttpClient.newHttpClient()) {
            final int exit = LocalIndexerCli.run(
                    new String[] {
                            "index",
                            "--server", "http://127.0.0.1:" + server.getAddress().getPort(),
                            "--index", "idx",
                            "--map", source + "=https://docs.example.test/",
                            "--state", state.toString(),
                            "--stdin-token"
                    },
                    new ByteArrayInputStream("synthetic-token\n".getBytes(StandardCharsets.UTF_8)),
                    new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8),
                    new PrintStream(errors, true, StandardCharsets.UTF_8),
                    client);
            assertEquals(0, exit);
            assertTrue(errors.toString(StandardCharsets.UTF_8).contains("reason=EXTRACTION_REJECTED_MALFORMED_INPUT"));
            assertTrue(Files.readString(state, StandardCharsets.UTF_8).contains("\tREJECTED\n"));
        } finally {
            server.stop(0);
        }
    }
}
