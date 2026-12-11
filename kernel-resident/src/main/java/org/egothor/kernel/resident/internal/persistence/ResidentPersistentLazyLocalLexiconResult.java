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

import java.nio.file.Path;
import java.util.Objects;

/**
 * Internal outcome of a lazy owner-bound local lexicon materialization attempt.
 *
 * @param status precise materialization outcome
 * @param path canonical local lexicon path involved in the attempt
 * @param descriptor validated descriptor when a lazy sidecar is available
 * @param discardedPath moved-aside invalid sidecar path, or {@code null} when no sidecar was
 *        discarded
 * @param message safe developer-facing diagnostic text
 * @param cause optional underlying failure cause
 */
record ResidentPersistentLazyLocalLexiconResult(
        Status status,
        Path path,
        ResidentPersistentLocalLexicon.Descriptor descriptor,
        Path discardedPath,
        String message,
        Throwable cause) {

    ResidentPersistentLazyLocalLexiconResult {
        status = Objects.requireNonNull(status, "status");
        path = Objects.requireNonNull(path, "path");
        if (status.available()) {
            descriptor = Objects.requireNonNull(descriptor, "descriptor");
        }
        if (message == null) {
            message = status.description();
        }
    }

    static ResidentPersistentLazyLocalLexiconResult existing(
            final ResidentPersistentLocalLexicon.Descriptor descriptor) {
        return new ResidentPersistentLazyLocalLexiconResult(
                Status.EXISTING_REUSED,
                descriptor.file(),
                descriptor,
                null,
                null,
                null);
    }

    static ResidentPersistentLazyLocalLexiconResult built(
            final ResidentPersistentLocalLexicon.Descriptor descriptor,
            final Path discardedPath) {
        return new ResidentPersistentLazyLocalLexiconResult(
                Status.BUILT_AND_PUBLISHED,
                descriptor.file(),
                descriptor,
                discardedPath,
                null,
                null);
    }

    static ResidentPersistentLazyLocalLexiconResult concurrentWinner(
            final ResidentPersistentLocalLexicon.Descriptor descriptor,
            final Path discardedPath) {
        return new ResidentPersistentLazyLocalLexiconResult(
                Status.CONCURRENT_WINNER_REUSED,
                descriptor.file(),
                descriptor,
                discardedPath,
                null,
                null);
    }

    static ResidentPersistentLazyLocalLexiconResult unavailable(
            final Status status,
            final Path path,
            final String message,
            final Throwable cause) {
        if (status.available()) {
            throw new IllegalArgumentException("Available status requires a descriptor.");
        }
        return new ResidentPersistentLazyLocalLexiconResult(status, path, null, null, message, cause);
    }

    boolean available() {
        return this.status.available();
    }

    /**
     * Closed set of internal lazy local lexicon materialization outcomes.
     */
    enum Status {
        EXISTING_REUSED(true, "valid existing lazy local lexicon sidecar reused"),
        BUILT_AND_PUBLISHED(true, "lazy local lexicon sidecar built and published"),
        CONCURRENT_WINNER_REUSED(true, "concurrent lazy local lexicon publisher won and was reused"),
        UNAVAILABLE_NO_AUTHORITATIVE_EVIDENCE(false, "owner barrel has no authoritative canonical term evidence"),
        UNAVAILABLE_CORRUPT_REBUILD_NOT_POSSIBLE(
                false,
                "existing lazy local lexicon sidecar is invalid and rebuild is not possible"),
        UNAVAILABLE_MANDATORY_MANIFEST_REFERENCED(
                false,
                "manifest-referenced mandatory local lexicon is outside lazy materialization scope"),
        FAILED_IO_OR_PUBLICATION(false, "lazy local lexicon materialization failed due to I/O or publication error"),
        FAILED_MALFORMED_SOURCE_EVIDENCE(
                false,
                "lazy local lexicon materialization failed because authoritative source evidence is malformed");

        private final boolean available;
        private final String description;

        Status(final boolean available, final String description) {
            this.available = available;
            this.description = description;
        }

        boolean available() {
            return this.available;
        }

        String description() {
            return this.description;
        }
    }
}
