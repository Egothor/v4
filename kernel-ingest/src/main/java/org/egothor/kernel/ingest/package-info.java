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
 * Provides field-aware, low-allocation ingestion facilities for the Egothor search kernel.
 *
 * <p>The package converts {@link org.egothor.kernel.api.indexing.DocumentInput} instances into
 * compact numeric lexical evidence and groups multiple prepared documents into an unpublished
 * resident barrel. The package is intentionally limited to input processing and resident in-memory
 * barrel construction; it does not define query execution, on-disk posting layout, manifest commit,
 * delete processing, or dynamization policy.</p>
 *
 * <h2>Source fields and target fields</h2>
 * <p>Input documents expose named source fields. A {@link org.egothor.kernel.ingest.FieldProjection}
 * maps a named source field to a numeric target field. Multiple projections may target the same
 * synthetic index field, for example an {@code _all} field assembled from title, body, and tags.</p>
 *
 * <h2>Allocation discipline</h2>
 * <p>The ingestion data plane uses primitive arrays, reusable workspaces, and append-only stores for
 * per-token and per-occurrence data. Public immutable result types own defensive copies of their
 * primitive arrays; mutable workspace arrays must not escape the worker that owns them.</p>
 */
package org.egothor.kernel.ingest;
