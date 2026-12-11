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
 * Internal T13 destructive-operation governance contracts.
 *
 * <p>This package contains the server-internal delete-by-query governance workflow. The workflow
 * requires the dedicated T7 {@code INDEX_DELETE_BY_QUERY} operation before it delegates to the
 * existing T11 direct public-kernel delete-by-query service. It is intentionally aggregate-only:
 * results expose status, redacted failure reason, authoritative aggregate deleted count when
 * returned by T11, and bounded audit warnings. It never materializes per-document hits, document
 * keys, metadata, snippets, source text, local document ids, barrel ids, raw query text, or kernel
 * internal diagnostics.</p>
 *
 * <p>Calling delete-by-query is the explicit destructive intent. T13 deliberately does not
 * implement dry-run execution, confirmation tokens, confirmation request fields,
 * maximum-deleted-count emulation, stop-after-N partial deletion, source-document storage, a search
 * cache, HTTP/OpenAPI transport, a workflow engine, declassification document copy, or automatic
 * content redaction. Regulated declassification is documented as a future contract only: request,
 * review, approval, publish/copy, audit, and redaction-pipeline hook semantics remain outside this
 * package until separately implemented.</p>
 */
package org.egothor.server.internal.governance;
