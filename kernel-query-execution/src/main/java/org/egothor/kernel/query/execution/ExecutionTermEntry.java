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

/**
 * Bound barrel-local term entry used during query and scorer preparation.
 *
 * <p>A term entry is produced by a numeric {@code FieldTermKey} lookup in one immutable execution
 * barrel. The entry is snapshot-local and barrel-local: it is not a persistent term identity, it is
 * not a global ordinal, and it must not be retained outside the owning query execution. Storage
 * implementations may keep an internal row pointer inside the entry, but that pointer is opaque to
 * callers and must not become a stable public API.</p>
 *
 * <p>The entry lets preparation code reuse one lookup result for both posting cursor creation and
 * term-scope statistics such as physical document frequency. Cursor traversal through a cursor
 * opened from this entry must not repeat the {@code FieldTermKey} lookup and must not allocate per
 * posting or per hit.</p>
 *
 * <p><strong>Thread safety:</strong> implementations are immutable or effectively immutable. Cursors
 * returned by {@link #openCursor()} are mutable, single-consumer objects and inherit the
 * thread-safety contract of {@link ExecutionPostingCursor}.</p>
 */
public interface ExecutionTermEntry {

    /**
     * Term document-frequency sentinel used when authoritative TERM-scope evidence is unavailable.
     */
    long TERM_DOCUMENT_FREQUENCY_UNKNOWN = -1L;

    /**
     * Returns an absent term entry for a known miss.
     *
     * @param fieldId non-negative field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return absent term entry
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    static ExecutionTermEntry absent(final int fieldId, final long termHashHigh, final long termHashLow) {
        return new AbsentExecutionTermEntry(fieldId, termHashHigh, termHashLow);
    }

    /**
     * Returns the field identifier in the structural lookup key.
     *
     * @return non-negative field identifier
     */
    int fieldId();

    /**
     * Returns the high 64 bits of the deterministic term hash.
     *
     * @return high term hash bits
     */
    long termHashHigh();

    /**
     * Returns the low 64 bits of the deterministic term hash.
     *
     * @return low term hash bits
     */
    long termHashLow();

    /**
     * Returns whether the term has a non-empty posting entry in this barrel.
     *
     * @return {@code true} when the term is present
     */
    boolean present();

    /**
     * Returns the physical document frequency for this term in the owning barrel.
     *
     * <p>The value is exact for current resident barrels. A missing term returns {@code 0}. Storage
     * that cannot provide authoritative TERM-scope document frequency must return
     * {@link #TERM_DOCUMENT_FREQUENCY_UNKNOWN} and fail closed before scorer preparation requires
     * the value.</p>
     *
     * @return non-negative physical document frequency, {@code 0} for a miss, or
     *         {@link #TERM_DOCUMENT_FREQUENCY_UNKNOWN}
     */
    long termDocumentFrequency();

    /**
     * Opens a posting cursor from this bound term entry.
     *
     * <p>For present resident entries, opening the cursor reuses the already-bound term entry and
     * must not repeat the numeric {@code FieldTermKey} lookup. For absent entries, the returned
     * cursor is exhausted.</p>
     *
     * @return mutable posting cursor positioned before the first posting, or exhausted for a miss
     */
    ExecutionPostingCursor openCursor();
}

final class AbsentExecutionTermEntry implements ExecutionTermEntry {

    private final int fieldId;
    private final long termHashHigh;
    private final long termHashLow;

    AbsentExecutionTermEntry(final int fieldId, final long termHashHigh, final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        this.fieldId = fieldId;
        this.termHashHigh = termHashHigh;
        this.termHashLow = termHashLow;
    }

    @Override
    public int fieldId() {
        return this.fieldId;
    }

    @Override
    public long termHashHigh() {
        return this.termHashHigh;
    }

    @Override
    public long termHashLow() {
        return this.termHashLow;
    }

    @Override
    public boolean present() {
        return false;
    }

    @Override
    public long termDocumentFrequency() {
        return 0L;
    }

    @Override
    public ExecutionPostingCursor openCursor() {
        return EmptyExecutionPostingCursor.INSTANCE;
    }
}

enum EmptyExecutionPostingCursor implements ExecutionPostingCursor {
    INSTANCE;

    @Override
    public int next() {
        return NO_MORE_DOCS;
    }

    @Override
    public int advanceTo(final int targetLocalDocId) {
        if (targetLocalDocId < 0) {
            throw new IllegalArgumentException("targetLocalDocId must be non-negative: " + targetLocalDocId);
        }
        return NO_MORE_DOCS;
    }

    @Override
    public int localDocId() {
        return NO_MORE_DOCS;
    }

    @Override
    public int frequency() {
        return 0;
    }

    @Override
    public boolean exhausted() {
        return true;
    }
}
