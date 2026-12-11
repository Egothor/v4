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
 * Internal T11 document mutation layer for the server product boundary.
 *
 * <p>This package implements document put, bounded bulk put, delete by document key, and direct
 * delete by public kernel query for already-open indexes. It deliberately contains no HTTP
 * listener, REST/OpenAPI DTOs, raw source-document store, original file store, extraction pipeline,
 * result materialization source store, ServiceLoader discovery, external database integration, or
 * kernel-internal access.</p>
 *
 * <p>Put operations expose public kernel add-or-update semantics. Keyed documents may replace
 * previous live documents when the public kernel reports matching document-key evidence; keyless
 * documents are add-only and remain valid when the index-local document-key policy is optional.
 * T11 never synthesizes document keys. When a keyless document does not carry caller metadata,
 * T11 supplies empty binary kernel metadata only to satisfy the public kernel
 * {@code DocumentInput} contract; it does not create a source-document repository.</p>
 *
 * <p>Delete-by-query in this package is the direct public-kernel mutation operation. Higher-level
 * governance, declassification, dry-run, destructive-confirmation, and workflow semantics remain
 * outside T11 and belong to later milestones if selected.</p>
 *
 * <p>Audit events are redacted by construction: raw document text, raw field values, raw metadata,
 * raw document keys, analyzer tokens, term hashes, kernel physical identifiers, filesystem paths,
 * and raw query text are not included in T11 audit payloads.</p>
 */
package org.egothor.server.internal.document;
