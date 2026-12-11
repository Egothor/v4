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

package org.egothor.kernel.resident.internal.posting;

import org.egothor.kernel.api.term.FieldTermKey;

/**
 * Internal G5 logical-page owner descriptor.
 */
record ResidentG5PageOwner(Kind kind, int fieldId, long termHashHigh, long termHashLow, int systemValueId) {

    private static final int NO_SYSTEM_VALUE_ID = -1;

    ResidentG5PageOwner {
        if (kind == null) {
            throw new NullPointerException("kind");
        }
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (kind == Kind.FIELD_TERM && systemValueId != NO_SYSTEM_VALUE_ID) {
            throw new IllegalArgumentException("Ordinary field-term owners must not carry a system value id.");
        }
        if (kind == Kind.SYSTEM_VALUE && systemValueId < 0) {
            throw new IllegalArgumentException("System value owners require a non-negative system value id.");
        }
        if (kind == Kind.SYSTEM_VALUE && (fieldId != 0 || termHashHigh != 0L || termHashLow != 0L)) {
            throw new IllegalArgumentException("System value owners must use neutral field and term identity.");
        }
    }

    static ResidentG5PageOwner fieldTerm(final FieldTermKey key) {
        if (key == null) {
            throw new NullPointerException("key");
        }
        return fieldTerm(key.fieldId(), key.termHashHigh(), key.termHashLow());
    }

    static ResidentG5PageOwner fieldTerm(final int fieldId, final long termHashHigh, final long termHashLow) {
        return new ResidentG5PageOwner(
                Kind.FIELD_TERM,
                fieldId,
                termHashHigh,
                termHashLow,
                NO_SYSTEM_VALUE_ID);
    }

    static ResidentG5PageOwner systemValue(final int systemValueId) {
        return new ResidentG5PageOwner(Kind.SYSTEM_VALUE, 0, 0L, 0L, systemValueId);
    }

    boolean ordinaryFieldTerm() {
        return this.kind == Kind.FIELD_TERM;
    }

    boolean userQueryVisible() {
        return this.kind == Kind.FIELD_TERM;
    }

    enum Kind {
        FIELD_TERM,
        SYSTEM_VALUE
    }
}
