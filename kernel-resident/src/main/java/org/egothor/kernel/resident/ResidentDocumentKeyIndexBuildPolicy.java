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

package org.egothor.kernel.resident;

/**
 * Selects when the resident persistent kernel materializes derived per-barrel document-key
 * accelerator files.
 *
 * <p>The policy controls {@code .gdbdk} materialization only. The authoritative document identity
 * metadata remains stored in the owning {@code .gdbb} barrel file as barrel-local document identity
 * evidence, and the accelerator must never be treated as a tanker-level routing table or as a
 * stable public physical document identity. Missing keys in indexed documents are valid and produce
 * no accelerator entry.</p>
 *
 * <p>The selected policy is evaluated by resident persistent open and publication paths. It has no
 * effect on ordinary exact search and does not create public key-based mutation APIs by itself.
 * Lazy materialization, when selected and required, can perform file I/O and publish a new manifest
 * generation before returning resolver candidates. Eager materialization can make publication fail
 * before the manifest is swapped if the derived accelerator cannot be built or validated.</p>
 *
 * <p><strong>Thread safety:</strong> enum constants are immutable and thread-safe.</p>
 */
public enum ResidentDocumentKeyIndexBuildPolicy {

    /**
     * Build and validate the {@code .gdbdk} accelerator during barrel publication when keyed documents
     * are present.
     *
     * <p>This policy moves document-key lookup cost to the write path and gives the first resolver
     * operation predictable latency. Publication may fail before the new manifest becomes visible
     * if the accelerator cannot be built and validated. The policy can increase publication I/O,
     * temporary disk usage, and validation work for workloads that attach document keys.</p>
     */
    EAGER_ON_BARREL_PUBLICATION,

    /**
     * Build and validate the {@code .gdbdk} accelerator when the document-key resolver first needs it.
     *
     * <p>This policy avoids write amplification for append-heavy workloads that never use key
     * resolution, but the first resolver operation may pay the cost of building, validating, and
     * manifest-publishing one or more accelerator files. If another manifest generation has become
     * current before lazy publication completes, the resident implementation rejects the stale base
     * rather than merging sidecar publication implicitly.</p>
     */
    LAZY_ON_FIRST_USE
}
