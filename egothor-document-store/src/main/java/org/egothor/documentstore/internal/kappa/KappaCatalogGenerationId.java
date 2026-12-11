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

import java.util.Objects;

/**
 * Monotonic Kappa domain catalog generation identifier.
 */
record KappaCatalogGenerationId(long sequence) {

    private static final String FILE_PREFIX = "domain-generation-";
    private static final String FILE_SUFFIX = ".kdcg";
    private static final int SEQUENCE_DIGITS = 20;
    private static final int FILE_NAME_LENGTH = FILE_PREFIX.length() + SEQUENCE_DIGITS + FILE_SUFFIX.length();

    KappaCatalogGenerationId {
        if (sequence <= 0L) {
            throw new IllegalArgumentException("Catalog generation sequence must be positive.");
        }
    }

    KappaCatalogGenerationId next() {
        if (sequence == Long.MAX_VALUE) {
            throw new IllegalStateException("Catalog generation sequence is exhausted.");
        }
        return new KappaCatalogGenerationId(sequence + 1L);
    }

    String fileName() {
        final char[] chars = new char[FILE_NAME_LENGTH];
        FILE_PREFIX.getChars(0, FILE_PREFIX.length(), chars, 0);
        long remaining = sequence;
        for (int index = SEQUENCE_DIGITS - 1; index >= 0; index--) {
            chars[FILE_PREFIX.length() + index] = (char) ('0' + (remaining % 10L));
            remaining /= 10L;
        }
        FILE_SUFFIX.getChars(0, FILE_SUFFIX.length(), chars, FILE_PREFIX.length() + SEQUENCE_DIGITS);
        return new String(chars);
    }

    static KappaCatalogGenerationId parseFileName(final String fileName) {
        Objects.requireNonNull(fileName, "fileName");
        if (fileName.length() != FILE_NAME_LENGTH
                || !fileName.startsWith(FILE_PREFIX)
                || !fileName.endsWith(FILE_SUFFIX)) {
            throw new IllegalArgumentException("Catalog generation file name is not a supported Kappa name.");
        }
        long parsed = 0L;
        for (int index = 0; index < SEQUENCE_DIGITS; index++) {
            final char character = fileName.charAt(FILE_PREFIX.length() + index);
            if (character < '0' || character > '9') {
                throw new IllegalArgumentException("Catalog generation file name contains a non-digit sequence.");
            }
            final int digit = character - '0';
            if (parsed > (Long.MAX_VALUE - digit) / 10L) {
                throw new IllegalArgumentException("Catalog generation sequence exceeds the supported range.");
            }
            parsed = (parsed * 10L) + digit;
        }
        return new KappaCatalogGenerationId(parsed);
    }
}
