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

package org.egothor.server.configuration;

/**
 * Immutable quota configuration for index ownership and startup auto-open behavior.
 *
 * <p>The quotas bound clean-install and restart behavior without relying on filesystem directory
 * scans as source of truth. They are deployment configuration, not capacity-planning evidence or a
 * production sizing recommendation.</p>
 *
 * @param maxAutoStartedIndexes global maximum number of indexes startup may auto-open
 * @param maxOwnedIndexesPerSubject maximum number of cataloged indexes owned by one subject
 * @param maxAutoStartedOwnedIndexesPerSubject maximum number of auto-started indexes owned by one
 *        subject
 */
public record EgothorIndexQuotaConfiguration(
        int maxAutoStartedIndexes,
        int maxOwnedIndexesPerSubject,
        int maxAutoStartedOwnedIndexesPerSubject) {

    /**
     * Creates validated index quota configuration.
     *
     * @throws IllegalArgumentException if a quota is outside the supported range
     */
    public EgothorIndexQuotaConfiguration {
        maxAutoStartedIndexes = validate(maxAutoStartedIndexes, "maxAutoStartedIndexes");
        maxOwnedIndexesPerSubject = validate(maxOwnedIndexesPerSubject, "maxOwnedIndexesPerSubject");
        maxAutoStartedOwnedIndexesPerSubject = validate(
                maxAutoStartedOwnedIndexesPerSubject,
                "maxAutoStartedOwnedIndexesPerSubject");
    }

    /**
     * Returns conservative default T19 quotas.
     *
     * @return default quota configuration
     */
    public static EgothorIndexQuotaConfiguration defaults() {
        return new EgothorIndexQuotaConfiguration(32, 128, 16);
    }

    /**
     * Returns a redacted operational summary.
     *
     * @return safe quota summary
     */
    public String safeSummary() {
        return "indexQuotas.maxAutoStartedIndexes=" + maxAutoStartedIndexes
                + ", indexQuotas.maxOwnedIndexesPerSubject=" + maxOwnedIndexesPerSubject
                + ", indexQuotas.maxAutoStartedOwnedIndexesPerSubject="
                + maxAutoStartedOwnedIndexesPerSubject;
    }

    private static int validate(final int value, final String fieldName) {
        if (value < 0 || value > 100_000) {
            throw new IllegalArgumentException(fieldName + " is outside supported quota bounds.");
        }
        return value;
    }
}
