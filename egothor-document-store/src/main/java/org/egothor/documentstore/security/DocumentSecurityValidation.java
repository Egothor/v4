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

package org.egothor.documentstore.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Validation helpers for the shared document security policy boundary.
 */
final class DocumentSecurityValidation {

    static final int MAX_REFERENCE_LENGTH = 128;
    static final int MAX_REFERENCE_COUNT = 256;

    private DocumentSecurityValidation() {
        throw new AssertionError("No instances of DocumentSecurityValidation are allowed.");
    }

    static String validateReference(final String value, final String fieldName) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
        if (text.length() > MAX_REFERENCE_LENGTH) {
            throw new IllegalArgumentException(fieldName + " exceeds the maximum supported length.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new IllegalArgumentException(fieldName + " must not contain control characters.");
            }
        }
        return text;
    }

    static int validateNonNegativeRank(final int rank, final String fieldName) {
        if (rank < 0) {
            throw new IllegalArgumentException(fieldName + " must be non-negative.");
        }
        return rank;
    }

    static List<String> validateSortedReferences(final List<String> values, final String fieldName) {
        Objects.requireNonNull(values, fieldName);
        if (values.size() > MAX_REFERENCE_COUNT) {
            throw new IllegalArgumentException(fieldName + " exceeds the maximum supported count.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateReference(value, fieldName));
        }
        Collections.sort(copy);
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).equals(copy.get(index))) {
                throw new IllegalArgumentException(fieldName + " contains a duplicate reference.");
            }
        }
        return List.copyOf(copy);
    }
}
