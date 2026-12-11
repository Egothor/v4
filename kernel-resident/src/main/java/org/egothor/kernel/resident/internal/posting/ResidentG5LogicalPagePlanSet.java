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

import java.util.Arrays;

/**
 * Immutable set of planned G5 logical pages for one owner.
 */
final class ResidentG5LogicalPagePlanSet {

    private static final ResidentG5LogicalPagePlan[] EMPTY_PAGES = new ResidentG5LogicalPagePlan[0];

    private final ResidentG5PageOwner owner;
    private final ResidentG5LogicalPagePlan[] pages;

    ResidentG5LogicalPagePlanSet(final ResidentG5PageOwner owner, final ResidentG5LogicalPagePlan[] pages) {
        if (owner == null) {
            throw new NullPointerException("owner");
        }
        if (pages == null) {
            throw new NullPointerException("pages");
        }
        this.owner = owner;
        this.pages = pages.length == 0 ? EMPTY_PAGES : Arrays.copyOf(pages, pages.length);
        for (ResidentG5LogicalPagePlan page : this.pages) {
            if (page == null) {
                throw new NullPointerException("page");
            }
            if (!owner.equals(page.owner())) {
                throw new ResidentG5PlanningException("All G5 logical pages in a plan set must have the same owner.");
            }
        }
    }

    ResidentG5PageOwner owner() {
        return this.owner;
    }

    int pageCount() {
        return this.pages.length;
    }

    ResidentG5LogicalPagePlan page(final int index) {
        if (index < 0 || index >= this.pages.length) {
            throw new IndexOutOfBoundsException("G5 logical page index is outside the plan set.");
        }
        return this.pages[index];
    }

    ResidentG5LogicalPagePlan[] pagesCopy() {
        return Arrays.copyOf(this.pages, this.pages.length);
    }
}
