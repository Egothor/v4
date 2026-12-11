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

package org.egothor.server.internal.document;

import java.util.Arrays;
import java.util.Objects;

/**
 * One caller-supplied document field value.
 *
 * @param fieldName schema field name
 * @param fieldType expected schema field type
 * @param value field value bytes
 */
public record DocumentMutationField(String fieldName, DocumentMutationFieldType fieldType, byte[] value) {

    /**
     * Creates a validated immutable document mutation field.
     *
     * <p>The value byte array is copied on input and output. Bounds against the active
     * {@link DocumentMutationLimits} are enforced by {@link DocumentMutationService} before public
     * kernel mutation, and raw field values are never emitted in mutation audit or diagnostics.</p>
     *
     * @throws NullPointerException if {@code fieldName}, {@code fieldType}, or {@code value} is
     *         {@code null}
     * @throws IllegalArgumentException if {@code fieldName} is blank or too long for the internal
     *         request-shape limit
     */
    public DocumentMutationField {
        fieldName = DocumentMutationDocumentKey.requireText(fieldName, "fieldName", 96);
        fieldType = Objects.requireNonNull(fieldType, "fieldType");
        Objects.requireNonNull(value, "value");
        value = Arrays.copyOf(value, value.length);
    }

    /**
     * Returns a defensive copy of the field value bytes.
     *
     * @return field value bytes
     */
    @Override
    public byte[] value() {
        return Arrays.copyOf(value, value.length);
    }
}
