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

/**
 * Defines the EGOTHOR backend server application shell.
 *
 * <p>The module provides the T3 bootstrap, configuration, lifecycle surface, internal catalog
 * store, secret-provider substrate, internal identity/authentication substrate, internal T7 index
 * authorization evaluator, internal T8 local audit hash-chain subsystem, and internal T9 global
 * pipeline template registry substrate, internal T10 index lifecycle substrate, internal T11
 * document mutation service, internal T12 search service, internal T13 delete-by-query governance
 * service, first internal T16 JDK HTTP transport substrate, T17 deployment-hardening support
 * for trusted reverse-proxy certificate evidence and bounded operational log rotation, K10a
 * server-internal document-server token signing-key lifecycle support, and K10b document-server
 * token issuance route support with safe audit, K10c public verification-material export for
 * file-based document-server handoff, and K10d domain-scoped document-server permission
 * policy administration over the existing identity authority repository. It
 * intentionally contains no frontend, support bundle, export/import archive, cleanup
 * dry-run, generic storage visibility service, repair, WORM/SIEM/external-attestation integration,
 * direct TLS/mTLS termination, certificate lifecycle management, production KMS/HSM runtime
 * integration, protected term hash derivation, encryption, or leakage-obfuscation
 * implementation.</p>
 */
@SuppressWarnings("requires-automatic")
module org.egothor.server {
    requires jakarta.mail;
    requires java.logging;
    requires java.net.http;
    requires jdk.httpserver;
    requires org.egothor.kernel.api;
    requires org.egothor.kernel.analysis.document;
    requires org.egothor.kernel.ingest;
    requires org.egothor.kernel.resident;
    requires org.egothor.documentstore;
    requires zeroecho.lib;

    exports org.egothor.server.bootstrap;
    exports org.egothor.server.configuration;
    exports org.egothor.server.lifecycle;
}
