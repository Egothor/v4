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

package org.egothor.documentstore.internal.kappa;

/**
 * Internal page families used by the scalable Kappa catalog.
 */
enum KappaCatalogPageKind {
    SEGMENTS(1, KappaCatalogFormat.SEGMENT_ENTRY_LENGTH),
    CURRENT_ITEMS(2, KappaCatalogFormat.ITEM_ENTRY_LENGTH),
    ITEM_VERSIONS(3, KappaCatalogFormat.ITEM_VERSION_ENTRY_LENGTH),
    FILE_VERSIONS(4, KappaCatalogFormat.FILE_VERSION_ENTRY_LENGTH),
    SOURCE_KEYS(5, KappaCatalogFormat.SOURCE_KEY_ENTRY_LENGTH),
    STORED_LABELS(6, KappaCatalogFormat.STORED_SECURITY_LABEL_ENTRY_LENGTH);

    private final int code;
    private final int entryLength;

    KappaCatalogPageKind(final int code, final int entryLength) {
        this.code = code;
        this.entryLength = entryLength;
    }

    int code() {
        return code;
    }

    int entryLength() {
        return entryLength;
    }

    static KappaCatalogPageKind fromCode(final int code) {
        for (final KappaCatalogPageKind kind : values()) {
            if (kind.code == code) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Kappa catalog page kind is unsupported.");
    }
}
