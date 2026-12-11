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

import java.util.Objects;

/**
 * Mapping from one XML element path pattern to one target extracted field.
 *
 * <p>Mappings are evaluated in deterministic configuration order. Overlapping mappings are
 * allowed. If several mappings match the same XML text event and target the same field, the text
 * event is emitted only once to that field.</p>
 *
 * @param pathPattern root-anchored element path pattern
 * @param targetFieldName target extracted field name
 */
public record XmlMarkupFieldMapping(
        XmlPathPattern pathPattern,
        String targetFieldName) {

    /**
     * Creates an XML field mapping.
     *
     * @param pathPattern root-anchored element path pattern
     * @param targetFieldName target extracted field name
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code targetFieldName} is blank or unsafe
     */
    public XmlMarkupFieldMapping {
        pathPattern = Objects.requireNonNull(pathPattern, "pathPattern");
        targetFieldName = MarkupText.requireStableText(targetFieldName, "targetFieldName");
    }

    /**
     * Creates an XML field mapping from pattern text.
     *
     * @param pathPattern XML path pattern text
     * @param targetFieldName target extracted field name
     * @return immutable mapping
     */
    public static XmlMarkupFieldMapping of(
            final String pathPattern,
            final String targetFieldName) {
        return new XmlMarkupFieldMapping(XmlPathPattern.parse(pathPattern), targetFieldName);
    }
}
