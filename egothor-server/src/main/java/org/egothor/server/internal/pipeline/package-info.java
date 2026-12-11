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
 * Internal T9 global pipeline registry substrate.
 *
 * <p>The package provides a canonical UTF-8 JSON registry at
 * {@code <serverRoot>/pipelines/pipeline-registry.json}, deterministic descriptor fingerprints,
 * built-in and custom code-free pipeline descriptors, an explicit component registry, global
 * pipeline-operation authorization, detached snapshot descriptor materialization for future T10
 * index configuration, and redacted audit event production. It uses only the public
 * {@code org.egothor.kernel.api.analysis} analyzer descriptor contracts to derive and validate
 * analyzer identity.</p>
 *
 * <p>Global templates are not live dependencies of existing indexes. A future index creation or
 * configuration operation must clone a selected template into an index-local snapshot and must be
 * authorized for that index through T7. This package does not attach pipelines to indexes, mutate
 * index-local pipeline bindings, ingest documents, execute search, expose HTTP or OpenAPI
 * endpoints, use ServiceLoader, perform runtime plugin discovery, run scripts, execute arbitrary
 * Java classes, access kernel internals, fetch network resources, or implement T10 and later
 * behavior.</p>
 */
package org.egothor.server.internal.pipeline;
