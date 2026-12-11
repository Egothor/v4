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

/**
 * Resident persistent storage file family used by internal B9 storage accounting.
 */
enum ResidentPersistentFileFamily {

    /** Authoritative persistent barrel file with the {@code .gdbb} suffix. */
    BARREL_GDBB,
    /** Generation-owned persistent live-docs file with the {@code .gdbld} suffix. */
    LIVEDOCS_GDBLD,
    /** Manifest-referenced document-key index file with the {@code .gdbdk} suffix. */
    DOCUMENT_KEY_INDEX_GDBDK,
    /** Owner-bound document-key candidate filter sidecar with the {@code .gdbkf} suffix. */
    DOCUMENT_KEY_FILTER_GDBKF,
    /** Manifest-referenced or owner-bound local lexicon file with the {@code .gdblx} suffix. */
    LOCAL_LEXICON_GDBLX,
    /** Owner-bound full-hash field-term lookup sidecar with the {@code .gdbftk} suffix. */
    FIELD_TERM_LOOKUP_GDBFTK,
    /** Manifest-referenced positional evidence file with the {@code .gdbpos} suffix. */
    POSITIONS_GDBPOS,
    /** Manifest-referenced hierarchical skip-directory file with a {@code .gdbskN} suffix. */
    SKIP_DIRECTORY_GDBSK,
    /** Persistent manifest file. */
    MANIFEST,
    /** The {@code CURRENT} generation pointer file. */
    CURRENT_POINTER,
    /** Temporary publication artifact recognized by resident persistent storage naming rules. */
    TEMPORARY_PUBLICATION,
    /** Staging directory or artifact recognized by resident persistent storage naming rules. */
    STAGING_DIRECTORY_OR_ARTIFACT,
    /** Persistent writer lock control file. */
    WRITE_LOCK,
    /** Ordinary unknown file that does not look like a resident kernel artifact. */
    UNKNOWN,
    /** Unknown file that resembles a resident kernel artifact and must be preserved. */
    SUSPICIOUS_UNKNOWN
}
