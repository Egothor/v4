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

package org.egothor.kernel.resident.internal.persistence;

import java.util.Objects;

/**
 * Internal result of binding a persistent local lexicon source for prefix planning.
 *
 * @param status local lexicon binding status
 * @param source available source, or {@code null} when unavailable
 * @param message safe diagnostic text
 */
public record ResidentPersistentLocalLexiconPlanResult(
        Status status,
        ResidentPersistentLocalLexiconSource source,
        String message) {

    /**
     * Creates a validated binding result.
     */
    public ResidentPersistentLocalLexiconPlanResult {
        status = Objects.requireNonNull(status, "status");
        if (status.available()) {
            source = Objects.requireNonNull(source, "source");
        } else if (source != null) {
            throw new IllegalArgumentException("source must be null when local lexicon status is unavailable.");
        }
        if (message == null) {
            message = status.name();
        }
    }

    static ResidentPersistentLocalLexiconPlanResult available(
            final ResidentPersistentLocalLexiconSource source,
            final ResidentPersistentLazyLocalLexiconResult.Status materializerStatus) {
        final Status status = switch (materializerStatus) {
            case EXISTING_REUSED -> Status.LAZY_EXISTING_REUSED;
            case BUILT_AND_PUBLISHED -> Status.LAZY_BUILT_AND_PUBLISHED;
            case CONCURRENT_WINNER_REUSED -> Status.LAZY_CONCURRENT_WINNER_REUSED;
            default -> throw new IllegalArgumentException(
                    "Materializer status is not available: " + materializerStatus);
        };
        return new ResidentPersistentLocalLexiconPlanResult(status, source, status.name());
    }

    static ResidentPersistentLocalLexiconPlanResult cached(final ResidentPersistentLocalLexiconSource source) {
        return new ResidentPersistentLocalLexiconPlanResult(
                Status.LAZY_CACHED_REUSED,
                source,
                Status.LAZY_CACHED_REUSED.name());
    }

    static ResidentPersistentLocalLexiconPlanResult unavailable(
            final ResidentPersistentLazyLocalLexiconResult.Status status,
            final String message) {
        final Status mapped = switch (status) {
            case UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE -> Status.UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE;
            case UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE -> Status.UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE;
            case UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED -> Status.UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED;
            case FAILED_IO_OR_PUBLICATION -> Status.FAILED_IO_OR_PUBLICATION;
            case FAILED_MALFORMED_SOURCE_EVIDENCE -> Status.FAILED_MALFORMED_SOURCE_EVIDENCE;
            default -> throw new IllegalArgumentException("Unavailable status expected: " + status);
        };
        return new ResidentPersistentLocalLexiconPlanResult(mapped, null, message);
    }

    /**
     * Returns whether a local lexicon source is available for planning.
     *
     * @return {@code true} when {@link #source()} is non-null
     */
    public boolean available() {
        return this.status.available();
    }

    /**
     * Persistent local lexicon binding status values.
     */
    public enum Status {
        /** A valid existing lazy local lexicon was reused by the materializer. */
        LAZY_EXISTING_REUSED(true),
        /** A missing or invalid lazy local lexicon was built and published. */
        LAZY_BUILT_AND_PUBLISHED(true),
        /** A concurrent lazy local lexicon builder published the winning file. */
        LAZY_CONCURRENT_WINNER_REUSED(true),
        /** A source cached on this per-barrel binding was reused. */
        LAZY_CACHED_REUSED(true),
        /** No authoritative canonical term evidence exists for lazy rebuild. */
        UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE(false),
        /** A corrupt lazy sidecar cannot be rebuilt from authoritative evidence. */
        UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE(false),
        /** The owner path contains a mandatory manifest-referenced local lexicon. */
        UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED(false),
        /** Lazy local lexicon materialization failed due to I/O or publication failure. */
        FAILED_IO_OR_PUBLICATION(false),
        /** Lazy local lexicon materialization failed because source evidence is malformed. */
        FAILED_MALFORMED_SOURCE_EVIDENCE(false);

        private final boolean available;

        Status(final boolean available) {
            this.available = available;
        }

        boolean available() {
            return this.available;
        }
    }
}
