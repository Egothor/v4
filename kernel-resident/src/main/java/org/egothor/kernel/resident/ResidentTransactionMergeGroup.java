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

package org.egothor.kernel.resident;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

record ResidentTransactionMergeGroup(
        long groupId,
        List<ResidentTransactionSourceView> sourceViews) {

    ResidentTransactionMergeGroup {
        if (groupId < 0L) {
            throw new IllegalArgumentException("Transaction merge group id must be non-negative.");
        }
        sourceViews = sortedSourceViews(sourceViews);
        if (sourceViews.isEmpty()) {
            throw new IllegalArgumentException("Transaction merge group must contain at least one source view.");
        }
        validateSourceUse(sourceViews);
    }

    int terminalTargetCount() {
        return 1;
    }

    boolean targetTerminal() {
        return true;
    }

    private static List<ResidentTransactionSourceView> sortedSourceViews(
            final List<ResidentTransactionSourceView> sourceViews) {
        Objects.requireNonNull(sourceViews, "sourceViews");
        final ArrayList<ResidentTransactionSourceView> copy = new ArrayList<>(sourceViews.size());
        for (final ResidentTransactionSourceView sourceView : sourceViews) {
            copy.add(Objects.requireNonNull(sourceView, "sourceView"));
        }
        copy.sort(Comparator.comparing(ResidentTransactionSourceView::sourceId));
        return List.copyOf(copy);
    }

    private static void validateSourceUse(final List<ResidentTransactionSourceView> sourceViews) {
        final HashSet<ResidentTransactionSourceId> seen = new HashSet<>(sourceViews.size() * 2);
        for (final ResidentTransactionSourceView sourceView : sourceViews) {
            if (!seen.add(sourceView.sourceId())) {
                throw new IllegalArgumentException("Source view appears more than once in a merge group.");
            }
            if (sourceView instanceof ResidentGhostBarrelView ghostView && !ghostView.mergeableOrAdoptable()) {
                throw new IllegalArgumentException("Ghost source must be compatibility-validated before merge.");
            }
        }
    }
}
