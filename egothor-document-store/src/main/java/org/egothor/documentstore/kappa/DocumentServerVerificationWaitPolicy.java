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

package org.egothor.documentstore.kappa;

import java.time.Duration;
import java.util.Objects;

/**
 * Bounded retry policy for document-server public verification-material readiness.
 *
 * <p>The policy is deterministic: callers explicitly drive probes and use the returned retry delay
 * as advisory scheduling metadata. The document-store facade does not sleep, create background
 * threads, or perform unbounded waiting.</p>
 *
 * @param enabled whether missing verification material may remain in a waiting state
 * @param maximumAttempts maximum number of material-read attempts before fail-closed state
 * @param initialDelay advisory delay after the first missing-material attempt
 * @param maximumDelay upper bound for exponential advisory retry delay
 */
public record DocumentServerVerificationWaitPolicy(
        boolean enabled,
        int maximumAttempts,
        Duration initialDelay,
        Duration maximumDelay) {

    /**
     * Creates a bounded wait policy.
     *
     * @throws IllegalArgumentException if any bound is outside the supported readiness contract
     */
    public DocumentServerVerificationWaitPolicy {
        if (maximumAttempts < 1 || maximumAttempts > 128) {
            throw new IllegalArgumentException("Verification material wait attempts are outside the bound.");
        }
        initialDelay = Objects.requireNonNull(initialDelay, "initialDelay");
        maximumDelay = Objects.requireNonNull(maximumDelay, "maximumDelay");
        if (initialDelay.isNegative()
                || initialDelay.isZero()
                || maximumDelay.isNegative()
                || maximumDelay.isZero()
                || initialDelay.compareTo(maximumDelay) > 0
                || maximumDelay.compareTo(Duration.ofMinutes(5L)) > 0) {
            throw new IllegalArgumentException("Verification material wait delay is outside the bound.");
        }
    }

    /**
     * Returns the fail-closed policy for profiles that do not wait for material to appear.
     *
     * @return disabled wait policy
     */
    public static DocumentServerVerificationWaitPolicy disabled() {
        return new DocumentServerVerificationWaitPolicy(false, 1, Duration.ofMillis(1L), Duration.ofMillis(1L));
    }
}
