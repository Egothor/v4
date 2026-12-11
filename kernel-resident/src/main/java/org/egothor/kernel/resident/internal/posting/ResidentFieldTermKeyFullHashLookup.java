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

import java.io.IOException;

/**
 * Immutable barrel-local full-hash lookup view for primitive {@code FieldTermKey} components.
 *
 * <p>This interface is resident-internal and lives in a non-exported package. Implementations are
 * derived from validated persistent or runtime metadata and are not correctness sources. Views
 * accepted through publication/deep validation may be complete enough for a miss to be terminal.
 * Views accepted through shallow persistent reopen are locators only; consumers must keep sorted
 * term metadata authoritative for term presence, posting counts, and posting spans. The sorted term
 * table and binary-search fallback remain available when a full-hash view is absent, rejected, not
 * selected, or only shallowly activated.</p>
 */
public interface ResidentFieldTermKeyFullHashLookup extends AutoCloseable {

    /**
     * Sentinel returned when no bucket contains the requested key.
     */
    int MISSING_BUCKET = -1;

    /**
     * Looks up the bucket containing a primitive field-term key.
     *
     * @param fieldId non-negative field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return bucket index, or {@link #MISSING_BUCKET} when absent
     */
    int lookupBucket(int fieldId, long termHashHigh, long termHashLow);

    /**
     * Returns the number of occupied records represented by this lookup.
     *
     * @return positive occupied record count
     */
    int termCount();

    /**
     * Returns the bucket table size.
     *
     * @return positive bucket count
     */
    int bucketCount();

    /**
     * Returns the field identifier stored in an occupied bucket.
     *
     * @param bucket bucket index returned by {@link #lookupBucket(int, long, long)}
     * @return field identifier stored in the bucket
     */
    int fieldIdAtBucket(int bucket);

    /**
     * Returns the high term-hash word stored in an occupied bucket.
     *
     * @param bucket bucket index returned by {@link #lookupBucket(int, long, long)}
     * @return high term-hash word
     */
    long termHashHighAtBucket(int bucket);

    /**
     * Returns the low term-hash word stored in an occupied bucket.
     *
     * @param bucket bucket index returned by {@link #lookupBucket(int, long, long)}
     * @return low term-hash word
     */
    long termHashLowAtBucket(int bucket);

    /**
     * Returns the posting count stored in an occupied bucket.
     *
     * @param bucket bucket index returned by {@link #lookupBucket(int, long, long)}
     * @return positive posting count
     */
    int postingCountAtBucket(int bucket);

    /**
     * Returns the first posting slice or logical page index stored in an occupied bucket.
     *
     * @param bucket bucket index returned by {@link #lookupBucket(int, long, long)}
     * @return non-negative first slice or page index
     */
    int firstSliceIndexAtBucket(int bucket);

    /**
     * Returns the slice or logical page count stored in an occupied bucket.
     *
     * @param bucket bucket index returned by {@link #lookupBucket(int, long, long)}
     * @return positive slice or page count
     */
    int sliceCountAtBucket(int bucket);

    /**
     * Returns the validated compatibility term index stored in an occupied bucket.
     *
     * <p>The returned value is not authoritative persistent term identity. It is compatibility
     * evidence used by current resident cursor paths that still address decoded posting evidence by
     * sorted term row.</p>
     *
     * @param bucket bucket index returned by {@link #lookupBucket(int, long, long)}
     * @return non-negative sorted term-table index
     */
    int termIndexAtBucket(int bucket);

    /**
     * Returns the immutable runtime byte footprint represented by this lookup view.
     *
     * <p>For file-backed lookup views, this is the retained descriptor/runtime footprint and not the
     * logical {@code .gdbftk} file length or file-system cache residency. For heap-backed lookup
     * views, this may be the retained immutable heap image.</p>
     *
     * @return non-negative byte footprint
     */
    int runtimeBytes();

    /**
     * Returns the persistent byte footprint represented by this lookup view.
     *
     * <p>Heap-only views return zero. File-backed sidecar views return the validated logical
     * {@code .gdbftk} file length owned by the descriptor.</p>
     *
     * @return non-negative persistent byte footprint
     */
    default long persistentBytes() {
        return 0L;
    }

    /**
     * Closes resources owned by this lookup view.
     *
     * <p>Heap-only views own no closeable resources. File-backed views close their owner channel
     * through the manifest-state lifecycle that retained them.</p>
     *
     * @throws IOException if an owned file-backed resource cannot be closed
     */
    @Override
    default void close() throws IOException {
        // Heap-only full-hash lookup views own no closeable resources.
    }
}
