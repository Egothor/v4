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
 * Logical section identifiers in persistent file layouts.
 */
enum ResidentPersistentRegionKind {

    /** Serialized header section. */
    HEADER(1),
    /** Central region table with ordered byte ranges. */
    REGION_TABLE(2),
    /** Term metadata table, keyed by document-frequency arrays. */
    TERM_TABLE(3),
    /** Logical postings page directory. */
    PAGE_DIRECTORY(4),
    /** Slice directory mapping for per-key posting slices. */
    SLICE_DIRECTORY(5),
    /** Frame directory describing codec/framing boundaries. */
    FRAME_DIRECTORY(6),
    /** Payload region containing encoded posting bytes. */
    PAYLOAD(7),
    /** Authoritative barrel-local document identity metadata. */
    DOCUMENT_IDENTITY(11),
    /** Authoritative barrel-local document result metadata. */
    DOCUMENT_METADATA(13),
    /** Authoritative barrel-local scoring statistics root and document-field fixed records. */
    SCORING_STATISTICS(15),
    /** Authoritative canonical normalized term evidence for future lazy local-lexicon rebuild. */
    CANONICAL_TERM_EVIDENCE(12),
    /** Live-docs bitmap region within barrel manifest references. */
    LIVE_DOCS_WORDS(8),
    /** Manifest metadata entries region for manifest publication and reopen. */
    MANIFEST_ENTRIES(9),
    /** Footer/checksum region. */
    FOOTER(10);

    private final int code;

    /**
     * @param code persisted region-kind code in barrel/manifest headers
     */
    ResidentPersistentRegionKind(final int code) {
        this.code = code;
    }

    int code() {
        return this.code;
    }

    static ResidentPersistentRegionKind fromCode(final int code) {
        for (final ResidentPersistentRegionKind kind : values()) {
            if (kind.code == code) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Unknown persistent region kind code: " + code);
    }
}
