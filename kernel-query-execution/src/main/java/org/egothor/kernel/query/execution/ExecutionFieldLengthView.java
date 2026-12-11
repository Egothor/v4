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

package org.egothor.kernel.query.execution;

import java.util.Objects;

/**
 * Reusable scorer-preparation view for document-field length evidence.
 *
 * <p>The view is mutable so scorer setup can bind it once to a field and reuse it during later
 * scalar or vector scoring. Binding is explicit and must occur outside posting traversal. The view
 * does not allocate during {@link #lengthOrUnavailable(int)}.</p>
 *
 * <p>A zero-byte constant-length binding is not a field-presence oracle. The configured length is
 * meaningful only for a document already proven to be in the field's scoring population, for
 * example because the scorer reached the document through that field's posting evidence or another
 * compatible field-presence source.</p>
 *
 * <p><strong>Thread safety:</strong> instances are not thread-safe. A query/scorer preparation path
 * should allocate or own one view per execution thread or scorer instance.</p>
 */
public final class ExecutionFieldLengthView implements ExecutionScoringView {

    private static final ExecutionFieldLengths UNBOUND_LENGTHS = localDocId ->
            ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE;

    private ExecutionDocumentFieldStatisticsProfile profile;
    private int recordSizeBytes;
    private int constantLength;
    private ExecutionFieldLengths measuredLengths;
    private int maxDoc;
    private boolean bound;

    /**
     * Creates an unbound reusable view.
     */
    public ExecutionFieldLengthView() {
        this.profile = ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH;
        this.recordSizeBytes = 0;
        this.constantLength = 0;
        this.measuredLengths = UNBOUND_LENGTHS;
        this.maxDoc = 0;
        this.bound = false;
    }

    /**
     * Binds the view to a zero-byte constant-length profile.
     *
     * <p>The bound view returns the configured length for any in-range local document id. Callers
     * must use it only after resolving field presence outside the hot length lookup.</p>
     *
     * @param maxDoc maximum local document count represented by the barrel
     * @param constantLength configured positive field length
     * @throws IllegalArgumentException if {@code maxDoc} is negative or {@code constantLength} is not
     *         positive
     */
    public void bindConstantLength(final int maxDoc, final int constantLength) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (constantLength <= 0) {
            throw new IllegalArgumentException("constantLength must be positive: " + constantLength);
        }
        this.profile = ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH;
        this.recordSizeBytes = 0;
        this.constantLength = constantLength;
        this.measuredLengths = UNBOUND_LENGTHS;
        this.maxDoc = maxDoc;
        this.bound = true;
    }

    /**
     * Binds the view to measured {@code int32} field-length cells.
     *
     * <p>The supplied reader is the concrete cell reader for the built-in measured length profile.
     * It is deliberately reachable only through scoped statistics view binding and must not be used
     * as a separate query-execution field-length path.</p>
     *
     * @param maxDoc maximum local document count represented by the barrel
     * @param measuredLengths field-length reader
     * @throws NullPointerException if {@code measuredLengths} is {@code null}
     * @throws IllegalArgumentException if {@code maxDoc} is negative
     */
    public void bindMeasuredInt32(final int maxDoc, final ExecutionFieldLengths measuredLengths) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.profile = ExecutionDocumentFieldStatisticsProfile.MEASURED_INT32_FIELD_LENGTH;
        this.recordSizeBytes = Integer.BYTES;
        this.constantLength = 0;
        this.measuredLengths = Objects.requireNonNull(measuredLengths, "measuredLengths");
        this.maxDoc = maxDoc;
        this.bound = true;
    }

    @Override
    public ExecutionScoringViewId viewId() {
        return ExecutionScoringViewId.FIELD_LENGTH;
    }

    /**
     * Clears this view to the unbound state.
     */
    @Override
    public void clear() {
        this.profile = ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH;
        this.recordSizeBytes = 0;
        this.constantLength = 0;
        this.measuredLengths = UNBOUND_LENGTHS;
        this.maxDoc = 0;
        this.bound = false;
    }

    /**
     * Returns whether the view has been bound to a supported profile.
     *
     * @return {@code true} when bound
     */
    public boolean bound() {
        return this.bound;
    }

    /**
     * Returns the bound document-field profile.
     *
     * @return bound profile
     * @throws IllegalStateException if the view is not bound
     */
    public ExecutionDocumentFieldStatisticsProfile profile() {
        requireBound();
        return this.profile;
    }

    /**
     * Returns the fixed document-field cell width.
     *
     * @return fixed cell width in bytes, or zero for configured constant profiles
     * @throws IllegalStateException if the view is not bound
     */
    public int recordSizeBytes() {
        requireBound();
        return this.recordSizeBytes;
    }

    /**
     * Returns the configured constant length, or {@code 0} for measured profiles.
     *
     * @return constant length or zero
     * @throws IllegalStateException if the view is not bound
     */
    public int constantLength() {
        requireBound();
        return this.constantLength;
    }

    /**
     * Returns a field length for one local document.
     *
     * <p>For {@link ExecutionDocumentFieldStatisticsProfile#CONSTANT_LENGTH}, this method returns
     * the configured constant for any in-range local document id and does not test whether the field
     * is present in that document.</p>
     *
     * @param localDocId local document identifier
     * @return non-negative length, or {@link ExecutionFieldLengths#FIELD_LENGTH_UNAVAILABLE} when required
     *         measured evidence is unavailable
     * @throws IllegalStateException if the view is not bound
     * @throws IndexOutOfBoundsException if {@code localDocId} is outside the barrel range
     */
    public int lengthOrUnavailable(final int localDocId) {
        requireBound();
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IndexOutOfBoundsException("localDocId is outside the barrel document range: " + localDocId);
        }
        if (this.profile == ExecutionDocumentFieldStatisticsProfile.CONSTANT_LENGTH) {
            return this.constantLength;
        }
        return this.measuredLengths.lengthOrUnavailable(localDocId);
    }

    private void requireBound() {
        if (!this.bound) {
            throw new IllegalStateException("Execution field length view is not bound.");
        }
    }
}
