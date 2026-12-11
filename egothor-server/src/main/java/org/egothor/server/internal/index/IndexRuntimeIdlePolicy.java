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

package org.egothor.server.internal.index;

import java.time.Duration;
import java.util.Objects;

/**
 * Runtime-handle idle timeout policy.
 */
final class IndexRuntimeIdlePolicy {

    static final Duration DEFAULT_GLOBAL_HARD_TIMEOUT = Duration.ofMinutes(5L);
    static final long UNSET_PER_INDEX_TIMEOUT_MILLIS = 0L;

    private IndexRuntimeIdlePolicy() {
    }

    static long validatePerIndexHardTimeoutMillis(final long timeoutMillis) {
        final long validated = IndexValidation.validateNonNegativeLong(
                timeoutMillis,
                "idleOpenHandleHardTimeoutMillis");
        if (validated > DEFAULT_GLOBAL_HARD_TIMEOUT.toMillis()) {
            throw new IndexLifecycleException("Per-index idle open handle timeout cannot exceed the global hard limit.");
        }
        return validated;
    }

    static Duration effectiveTimeout(final Duration globalTimeout, final long perIndexTimeoutMillis) {
        final Duration validatedGlobal = Objects.requireNonNull(globalTimeout, "globalTimeout");
        if (validatedGlobal.isNegative() || validatedGlobal.isZero()) {
            throw new IndexLifecycleException("Global idle open handle timeout must be positive.");
        }
        final long validatedPerIndex = validatePerIndexHardTimeoutMillis(perIndexTimeoutMillis);
        if (validatedPerIndex == UNSET_PER_INDEX_TIMEOUT_MILLIS) {
            return validatedGlobal;
        }
        final Duration perIndexTimeout = Duration.ofMillis(validatedPerIndex);
        return perIndexTimeout.compareTo(validatedGlobal) < 0 ? perIndexTimeout : validatedGlobal;
    }
}
