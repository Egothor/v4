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

package org.egothor.kernel.resident.internal.persistence;

import java.util.Objects;
import java.util.function.IntPredicate;
import org.egothor.kernel.api.live.LiveDocsView;

/** Opens single-consumer live document predicates over immutable snapshot-owned storage. */
public final class ResidentAscendingLiveDocs implements IntPredicate {
    private final int maxDoc;
    private final int[] deleted;
    private final IntPredicate base;
    private int index;

    ResidentAscendingLiveDocs(final int maxDoc, final int[] deleted, final IntPredicate base) {
        this.maxDoc = maxDoc;
        this.deleted = Objects.requireNonNull(deleted, "deleted");
        this.base = base;
    }

    /**
     * Opens a forward traversal, retaining the supplied view and its immutable deletion evidence.
     * Callers must supply nondecreasing valid local IDs and keep the owning snapshot open.
     *
     * @param view pinned live document view
     * @return a predicate private to this traversal
     * @throws NullPointerException if the view is null
     */
    public static IntPredicate open(final LiveDocsView view) {
        Objects.requireNonNull(view, "view");
        if (view instanceof ResidentSparsePendingDeleteLiveDocs overlay) {
            return overlay.ascendingLiveDocs();
        }
        if (view instanceof ResidentPersistentLiveDocs persistent) {
            return persistent.ascendingLiveDocs();
        }
        return view::isLive;
    }

    @Override
    public boolean test(final int doc) {
        Objects.checkIndex(doc, this.maxDoc);
        if (this.index < this.deleted.length && this.deleted[this.index] < doc) {
            this.index++;
            if (this.index < this.deleted.length && this.deleted[this.index] < doc) {
                this.index = findNext(doc, this.index);
            }
        }
        return (this.index == this.deleted.length || this.deleted[this.index] != doc)
                && (this.base == null || this.base.test(doc));
    }

    private int findNext(final int doc, final int origin) {
        final int remaining = this.deleted.length - origin;
        int distance = 1;
        int low = origin + 1;
        while (distance < remaining && this.deleted[origin + distance] < doc) {
            low = origin + distance + 1;
            distance = (int) Math.min(remaining, 2L * distance);
        }
        int high = origin + distance;
        while (low < high) {
            final int mid = low + ((high - low) >>> 1);
            if (this.deleted[mid] < doc) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }
}
