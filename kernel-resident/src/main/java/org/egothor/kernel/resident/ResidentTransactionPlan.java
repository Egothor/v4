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

record ResidentTransactionPlan(
        long baseManifestGeneration,
        List<ResidentTransactionMergeGroup> mergeGroups,
        List<ResidentActiveBarrelView> retainedUnchangedActiveViews,
        List<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnlyActiveViews,
        List<ResidentTransactionSourceView> discardedZeroLiveActiveViews,
        List<ResidentGhostBarrelView> adoptedGhostViews,
        List<ResidentGhostBarrelView> discardedGhostViews,
        ResidentTransactionPlanDiagnostics diagnostics) {

    ResidentTransactionPlan {
        if (baseManifestGeneration < 0L) {
            throw new IllegalArgumentException("Base manifest generation must be non-negative.");
        }
        mergeGroups = sortedMergeGroups(mergeGroups);
        retainedUnchangedActiveViews = sortedActiveViews(retainedUnchangedActiveViews);
        retainedLiveDocsOnlyActiveViews = sortedPendingViews(retainedLiveDocsOnlyActiveViews);
        discardedZeroLiveActiveViews = sortedDiscardedZeroLiveActiveViews(discardedZeroLiveActiveViews);
        adoptedGhostViews = sortedGhostViews(adoptedGhostViews, true);
        discardedGhostViews = sortedGhostViews(discardedGhostViews, false);
        validateFinalDispositions(
                mergeGroups,
                retainedUnchangedActiveViews,
                retainedLiveDocsOnlyActiveViews,
                discardedZeroLiveActiveViews,
                adoptedGhostViews,
                discardedGhostViews);
        final ResidentTransactionPlanDiagnostics computedDiagnostics = diagnostics(
                mergeGroups,
                retainedUnchangedActiveViews,
                retainedLiveDocsOnlyActiveViews,
                discardedZeroLiveActiveViews,
                adoptedGhostViews,
                discardedGhostViews);
        if (diagnostics != null && !diagnostics.equals(computedDiagnostics)) {
            throw new IllegalArgumentException("Supplied transaction diagnostics do not match the plan.");
        }
        diagnostics = computedDiagnostics;
    }

    static ResidentTransactionPlan create(
            final long baseManifestGeneration,
            final List<ResidentTransactionMergeGroup> mergeGroups,
            final List<ResidentActiveBarrelView> retainedUnchangedActiveViews,
            final List<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnlyActiveViews,
            final List<ResidentGhostBarrelView> adoptedGhostViews,
            final List<ResidentGhostBarrelView> discardedGhostViews) {
        return new ResidentTransactionPlan(
                baseManifestGeneration,
                mergeGroups,
                retainedUnchangedActiveViews,
                retainedLiveDocsOnlyActiveViews,
                List.of(),
                adoptedGhostViews,
                discardedGhostViews,
                null);
    }

    static ResidentTransactionPlan create(
            final long baseManifestGeneration,
            final List<ResidentTransactionMergeGroup> mergeGroups,
            final List<ResidentActiveBarrelView> retainedUnchangedActiveViews,
            final List<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnlyActiveViews,
            final List<ResidentTransactionSourceView> discardedZeroLiveActiveViews,
            final List<ResidentGhostBarrelView> adoptedGhostViews,
            final List<ResidentGhostBarrelView> discardedGhostViews) {
        return new ResidentTransactionPlan(
                baseManifestGeneration,
                mergeGroups,
                retainedUnchangedActiveViews,
                retainedLiveDocsOnlyActiveViews,
                discardedZeroLiveActiveViews,
                adoptedGhostViews,
                discardedGhostViews,
                null);
    }

    private static List<ResidentTransactionMergeGroup> sortedMergeGroups(
            final List<ResidentTransactionMergeGroup> mergeGroups) {
        Objects.requireNonNull(mergeGroups, "mergeGroups");
        final ArrayList<ResidentTransactionMergeGroup> copy = new ArrayList<>(mergeGroups.size());
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            copy.add(Objects.requireNonNull(mergeGroup, "mergeGroup"));
        }
        copy.sort(Comparator.comparingLong(ResidentTransactionMergeGroup::groupId));
        long previousGroupId = -1L;
        for (final ResidentTransactionMergeGroup mergeGroup : copy) {
            if (mergeGroup.groupId() <= previousGroupId) {
                throw new IllegalArgumentException("Transaction merge group ids must be strictly increasing.");
            }
            previousGroupId = mergeGroup.groupId();
        }
        return List.copyOf(copy);
    }

    private static List<ResidentActiveBarrelView> sortedActiveViews(
            final List<ResidentActiveBarrelView> views) {
        Objects.requireNonNull(views, "retainedUnchangedActiveViews");
        final ArrayList<ResidentActiveBarrelView> copy = new ArrayList<>(views.size());
        for (final ResidentActiveBarrelView view : views) {
            copy.add(Objects.requireNonNull(view, "retainedUnchangedActiveView"));
        }
        copy.sort(Comparator.comparing(ResidentActiveBarrelView::sourceId));
        return List.copyOf(copy);
    }

    private static List<ResidentActiveBarrelWithPendingDeletesView> sortedPendingViews(
            final List<ResidentActiveBarrelWithPendingDeletesView> views) {
        Objects.requireNonNull(views, "retainedLiveDocsOnlyActiveViews");
        final ArrayList<ResidentActiveBarrelWithPendingDeletesView> copy = new ArrayList<>(views.size());
        for (final ResidentActiveBarrelWithPendingDeletesView view : views) {
            copy.add(Objects.requireNonNull(view, "retainedLiveDocsOnlyActiveView"));
        }
        copy.sort(Comparator.comparing(ResidentActiveBarrelWithPendingDeletesView::sourceId));
        return List.copyOf(copy);
    }

    private static List<ResidentTransactionSourceView> sortedDiscardedZeroLiveActiveViews(
            final List<ResidentTransactionSourceView> views) {
        Objects.requireNonNull(views, "discardedZeroLiveActiveViews");
        final ArrayList<ResidentTransactionSourceView> copy = new ArrayList<>(views.size());
        for (final ResidentTransactionSourceView view : views) {
            final ResidentTransactionSourceView requiredView =
                    Objects.requireNonNull(view, "discardedZeroLiveActiveView");
            if (requiredView instanceof ResidentGhostBarrelView) {
                throw new IllegalArgumentException("Discarded zero-live active views cannot contain ghost sources.");
            }
            if (requiredView.statistics().effectiveLiveDocumentCount() != 0) {
                throw new IllegalArgumentException("Discarded active source must have zero effective live documents.");
            }
            copy.add(requiredView);
        }
        copy.sort(Comparator.comparing(ResidentTransactionSourceView::sourceId));
        return List.copyOf(copy);
    }

    private static List<ResidentGhostBarrelView> sortedGhostViews(
            final List<ResidentGhostBarrelView> views,
            final boolean requireCompatible) {
        Objects.requireNonNull(views, requireCompatible ? "adoptedGhostViews" : "discardedGhostViews");
        final ArrayList<ResidentGhostBarrelView> copy = new ArrayList<>(views.size());
        for (final ResidentGhostBarrelView view : views) {
            final ResidentGhostBarrelView requiredView = Objects.requireNonNull(view, "ghostView");
            if (requireCompatible && !requiredView.mergeableOrAdoptable()) {
                throw new IllegalArgumentException("Adopted ghost source must be compatibility-validated.");
            }
            copy.add(requiredView);
        }
        copy.sort(Comparator.comparing(ResidentGhostBarrelView::sourceId));
        return List.copyOf(copy);
    }

    private static void validateFinalDispositions(
            final List<ResidentTransactionMergeGroup> mergeGroups,
            final List<ResidentActiveBarrelView> retainedUnchangedActiveViews,
            final List<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnlyActiveViews,
            final List<ResidentTransactionSourceView> discardedZeroLiveActiveViews,
            final List<ResidentGhostBarrelView> adoptedGhostViews,
            final List<ResidentGhostBarrelView> discardedGhostViews) {
        final HashSet<ResidentTransactionSourceId> seen = new HashSet<>();
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                addUnique(seen, sourceView.sourceId());
            }
        }
        for (final ResidentActiveBarrelView view : retainedUnchangedActiveViews) {
            addUnique(seen, view.sourceId());
        }
        for (final ResidentActiveBarrelWithPendingDeletesView view : retainedLiveDocsOnlyActiveViews) {
            addUnique(seen, view.sourceId());
        }
        for (final ResidentTransactionSourceView view : discardedZeroLiveActiveViews) {
            addUnique(seen, view.sourceId());
        }
        for (final ResidentGhostBarrelView view : adoptedGhostViews) {
            addUnique(seen, view.sourceId());
        }
        for (final ResidentGhostBarrelView view : discardedGhostViews) {
            addUnique(seen, view.sourceId());
        }
    }

    private static void addUnique(
            final HashSet<ResidentTransactionSourceId> seen,
            final ResidentTransactionSourceId sourceId) {
        if (!seen.add(sourceId)) {
            throw new IllegalArgumentException("Transaction source appears in multiple final dispositions.");
        }
    }

    private static ResidentTransactionPlanDiagnostics diagnostics(
            final List<ResidentTransactionMergeGroup> mergeGroups,
            final List<ResidentActiveBarrelView> retainedUnchangedActiveViews,
            final List<ResidentActiveBarrelWithPendingDeletesView> retainedLiveDocsOnlyActiveViews,
            final List<ResidentTransactionSourceView> discardedZeroLiveActiveViews,
            final List<ResidentGhostBarrelView> adoptedGhostViews,
            final List<ResidentGhostBarrelView> discardedGhostViews) {
        int sourceViewCount = retainedUnchangedActiveViews.size()
                + retainedLiveDocsOnlyActiveViews.size()
                + discardedZeroLiveActiveViews.size()
                + adoptedGhostViews.size()
                + discardedGhostViews.size();
        int ghostCandidateCount = adoptedGhostViews.size() + discardedGhostViews.size();
        int consumedActiveSourceCount = 0;
        long effectiveDeletedDocumentCount = Math.addExact(
                pendingDeleted(retainedLiveDocsOnlyActiveViews),
                pendingDeletedDiscarded(discardedZeroLiveActiveViews));
        long effectiveAddedDocumentCount = ghostDocuments(adoptedGhostViews);
        for (final ResidentTransactionMergeGroup mergeGroup : mergeGroups) {
            for (final ResidentTransactionSourceView sourceView : mergeGroup.sourceViews()) {
                sourceViewCount++;
                if (sourceView instanceof ResidentGhostBarrelView ghostView) {
                    ghostCandidateCount++;
                    effectiveAddedDocumentCount = Math.addExact(
                            effectiveAddedDocumentCount,
                            ghostView.statistics().ghostCandidateDocumentCount());
                } else {
                    consumedActiveSourceCount++;
                    effectiveDeletedDocumentCount = Math.addExact(
                            effectiveDeletedDocumentCount,
                            sourceView.statistics().pendingDeletedLiveDocumentCount());
                }
            }
        }
        return new ResidentTransactionPlanDiagnostics(
                sourceViewCount,
                mergeGroups.size(),
                ghostCandidateCount,
                adoptedGhostViews.size(),
                consumedActiveSourceCount,
                retainedUnchangedActiveViews.size(),
                retainedLiveDocsOnlyActiveViews.size(),
                discardedZeroLiveActiveViews.size(),
                effectiveDeletedDocumentCount,
                effectiveAddedDocumentCount);
    }

    private static long pendingDeleted(final List<ResidentActiveBarrelWithPendingDeletesView> views) {
        long deleted = 0L;
        for (final ResidentActiveBarrelWithPendingDeletesView view : views) {
            deleted = Math.addExact(deleted, view.statistics().pendingDeletedLiveDocumentCount());
        }
        return deleted;
    }

    private static long pendingDeletedDiscarded(final List<ResidentTransactionSourceView> views) {
        long deleted = 0L;
        for (final ResidentTransactionSourceView view : views) {
            deleted = Math.addExact(deleted, view.statistics().pendingDeletedLiveDocumentCount());
        }
        return deleted;
    }

    private static long ghostDocuments(final List<ResidentGhostBarrelView> views) {
        long documents = 0L;
        for (final ResidentGhostBarrelView view : views) {
            documents = Math.addExact(documents, view.statistics().ghostCandidateDocumentCount());
        }
        return documents;
    }
}
