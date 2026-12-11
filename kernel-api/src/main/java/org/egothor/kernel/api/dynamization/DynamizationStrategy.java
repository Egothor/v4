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

package org.egothor.kernel.api.dynamization;

/**
 * Produces immutable barrel reorganization plans from strategy-neutral runtime metadata.
 *
 * <p>A strategy is a control-plane component. It may inspect barrel health, storage profiles,
 * workload estimates, and policy configuration, but it must not directly mutate barrel files,
 * manifests, readers, live-document state, or cleanup queues. Returned operations are plan
 * descriptors that the kernel validates and commits through the normal manifest protocol.
 *
 * <p><strong>Thread safety:</strong> implementation-specific. Stateless implementations should be
 * immutable and thread-safe. Stateful implementations must document ownership and synchronization.
 */
public interface DynamizationStrategy {

    /**
     * Produces a deterministic reorganization plan for the supplied runtime metadata snapshot.
     *
     * <p>For the same context and the same strategy configuration, an implementation should return
     * the same ordered plan. Determinism keeps rebuild tests, explain output, and persistent
     * diagnostics reproducible.
     *
     * @param context strategy input snapshot containing active barrel health and topology data
     * @return immutable reorganization plan; may contain zero operations when no action is required
     * @throws NullPointerException if {@code context} is {@code null}
     */
    ReorganizationPlan plan(ReorganizationContext context);
}
