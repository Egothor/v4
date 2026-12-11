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

package org.egothor.kernel.api.schema;

/**
 * Identifies the barrel-local statistics profile assigned to a schema field.
 *
 * <p>The identifier is control-plane metadata. It participates in persistent compatibility checks
 * and tells storage builders which field, term, and document-field statistics must be emitted for
 * a field. It does not execute scoring and does not select a scoring model.</p>
 */
public enum FieldStatisticsProfileId {
    /**
     * Fixed-width measured field-length profile.
     *
     * <p>The profile contributes a {@link FieldStatisticsScope#DOCUMENT_FIELD} cell with
     * {@code recordSizeBytes == 4}. The first resident implementation stores the cell as a signed
     * non-negative {@code int} length equivalent to the Gamma G7 field-length evidence. Positive
     * values are scoring-present for the BM25 length view, zero is scoring-absent for that view, and
     * unavailable evidence remains distinct from a zero cell.</p>
     */
    MEASURED_INT32_FIELD_LENGTH,

    /**
     * Configured constant-length profile.
     *
     * <p>The profile contributes no per-local-document cell and therefore uses
     * {@code recordSizeBytes == 0}. A decoder supplies the configured positive length to supported
     * scoring views. The zero byte width does not imply that every document contains the field;
     * field-level document counts are still computed from field-scope producer evidence.</p>
     */
    CONSTANT_LENGTH,

    /**
     * Reserved opaque fixed-record profile used to prove that the statistics substrate is not tied
     * to field-length semantics.
     */
    OPAQUE_FIXED_RECORD
}
