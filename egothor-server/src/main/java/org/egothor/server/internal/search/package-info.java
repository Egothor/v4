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
 * Internal T12 search/query service over public kernel APIs.
 *
 * <p>This package contains server-internal request, policy, audit, and result-shaping types for
 * searching already-open T10 indexes. It is not an HTTP, REST, OpenAPI, or transport layer. Query
 * strings are passed to the public kernel query-string API and are not parsed by the server.
 * Public kernel {@code Query} DTOs are treated as caller-normalized query objects; T12 validates
 * only bounded public shapes and does not inspect kernel internals.</p>
 *
 * <p>Ranked pagination uses {@link org.egothor.kernel.api.query.SearchWindow}: ranks are one-based,
 * so {@code SearchWindow.of(1, 10)} means ranks 1-10, {@code SearchWindow.of(11, 10)} means ranks
 * 11-20, and larger first windows can support future prefetch within configured bounds. The service
 * passes the requested window to the kernel and preserves kernel rank order; it does not request a
 * larger top-N result and slice it in server code.</p>
 *
 * <p>Search is authorized through T7 before index-specific lifecycle, field, capability, or schema
 * failures are returned. Search audit payloads use only redacted query markers, safe window
 * metadata, bounded result counts, request ids, and correlation ids. Hit counts marked as
 * {@code REPORTED} are kernel-reported values and are not claimed exact unless the kernel exposes
 * that relation separately. Scores, when disclosed, are shaped as bounded plain decimal strings.
 * Bounded public metadata may be returned with {@code INDEX_READ_METADATA}; T12 treats that metadata
 * as opaque index-controlled content and does not semantically inspect or classify the payload. The
 * package does not add a source-document store, intentionally return source-document payloads,
 * implement a search cache, or implement T13 governance/declassification workflows.</p>
 */
package org.egothor.server.internal.search;
