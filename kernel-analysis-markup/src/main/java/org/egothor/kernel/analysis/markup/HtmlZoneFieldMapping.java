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

package org.egothor.kernel.analysis.markup;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable mapping from one extracted HTML zone to document-level target fields.
 *
 * <p>Mappings are evaluated in deterministic configuration order. A text chunk emitted for a zone
 * is appended to each configured field at most once for that chunk. The record is immutable and
 * thread-safe, and it does not own parser state or analyzer identity.</p>
 *
 * @param zoneKind source zone kind
 * @param fieldNames target field names in deterministic order
 */
public record HtmlZoneFieldMapping(
        MarkupZoneKind zoneKind,
        List<String> fieldNames) {

    /**
     * Creates a zone-to-field mapping.
     *
     * @param zoneKind source zone kind
     * @param fieldNames target field names
     * @throws NullPointerException if an argument or field element is {@code null}
     * @throws IllegalArgumentException if no fields are supplied or a field name is unsafe
     */
    public HtmlZoneFieldMapping {
        zoneKind = Objects.requireNonNull(zoneKind, "zoneKind");
        final List<String> source = Objects.requireNonNull(fieldNames, "fieldNames");
        if (source.isEmpty()) {
            throw new IllegalArgumentException("fieldNames must not be empty.");
        }
        final ArrayList<String> copied = new ArrayList<>(source.size());
        for (String fieldName : source) {
            final String checkedName = MarkupText.requireStableText(fieldName, "fieldName");
            if (!copied.contains(checkedName)) {
                copied.add(checkedName);
            }
        }
        fieldNames = List.copyOf(copied);
    }

    /**
     * Returns default practical mappings for the HTML baseline extractor.
     *
     * @return immutable default mapping list
     */
    public static List<HtmlZoneFieldMapping> defaults() {
        return List.of(
                new HtmlZoneFieldMapping(MarkupZoneKind.TITLE, List.of("title", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.HEADING, List.of("headings", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.BODY, List.of("body", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.LIST_ITEM, List.of("body", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.TABLE_TEXT, List.of("table", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.LINK_TEXT, List.of("links", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.IMAGE_ALT_TEXT, List.of("image_alt", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.CODE_BLOCK, List.of("code", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.INLINE_CODE, List.of("code", "all_text")),
                new HtmlZoneFieldMapping(MarkupZoneKind.METADATA, List.of("metadata", "all_text")));
    }
}
