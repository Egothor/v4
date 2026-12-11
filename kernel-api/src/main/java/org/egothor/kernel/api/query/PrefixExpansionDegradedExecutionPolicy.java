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

package org.egothor.kernel.api.query;

/**
 * Controls whether prefix expansion may omit barrels whose query-time local lexicon source is
 * unavailable.
 *
 * <p>Degraded execution is never implicit. It applies only to direct {@link PrefixQuery} and
 * supported trailing-prefix {@link WildcardQuery} execution after a valid manifest snapshot has
 * been opened. Mandatory manifest-referenced lexicon open or reopen failures remain fail-closed
 * persistent validation failures and are not converted into query-time degradation.</p>
 *
 * <p>When degradation is allowed, result recall is incomplete by definition because one or more
 * active barrels did not participate in expansion. Accepted terms from participating barrels must
 * still execute through exact posting lookup with mandatory {@code liveDocs} filtering. Enum
 * constants are immutable, thread-safe, allocate no per-query state, and perform no I/O.</p>
 */
public enum PrefixExpansionDegradedExecutionPolicy {

    /**
     * Fails the query when any required prefix capability or local lexicon source is unavailable.
     *
     * <p>This is the default policy. It preserves complete-recall semantics for expansion strategies
     * except for intentional pruning requested by bounded strategies.</p>
     */
    FAIL_CLOSED,

    /**
     * Allows query-time omission of barrels whose local lexicon source is unavailable or corrupt
     * after the manifest snapshot has already opened successfully.
     *
     * <p>Results produced under this policy have incomplete recall. Implementations must report the
     * omitted barrel count and safe omission reason in prefix expansion diagnostics even when
     * ordinary successful-query diagnostics are disabled. This policy does not permit ignoring
     * unsupported fields, disabled prefix capability, unsupported wildcard shapes, strict collision
     * ambiguity, or manifest validation failures.</p>
     */
    ALLOW_OMIT_UNAVAILABLE_BARRELS
}
