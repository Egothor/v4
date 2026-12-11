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

package org.egothor.server.internal.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable T4 product catalog model.
 *
 * @param serverId stable server identifier
 * @param sequence monotonic catalog sequence
 * @param indexes cataloged index records
 * @param keyReferences non-secret key-reference records
 * @param pipelines cataloged pipeline records
 * @param metaIndexes named read-only physical-index groups
 */
record ServerCatalog(
        String serverId,
        long sequence,
        List<CatalogIndexRecord> indexes,
        List<CatalogKeyReferenceRecord> keyReferences,
        List<CatalogPipelineRecord> pipelines,
        List<CatalogMetaIndexRecord> metaIndexes) {

    static final String FORMAT = "egothor-server-catalog";
    static final int VERSION = 6;

    ServerCatalog {
        serverId = CatalogValidation.validateServerId(serverId);
        sequence = CatalogValidation.validateNonNegativeLong(sequence, "sequence");
        indexes = sortedIndexes(indexes);
        keyReferences = sortedKeyReferences(keyReferences);
        pipelines = sortedPipelines(pipelines);
        metaIndexes = sortedMetaIndexes(metaIndexes);
        rejectDuplicateIndexes(indexes);
        rejectDuplicateKeyReferences(keyReferences);
        rejectDuplicatePipelines(pipelines);
        rejectDuplicateMetaIndexes(metaIndexes);
        validateIndexKeyReferences(indexes, keyReferences);
        validateMetaIndexes(indexes, metaIndexes);
    }

    ServerCatalog(
            final String serverId,
            final long sequence,
            final List<CatalogIndexRecord> indexes,
            final List<CatalogKeyReferenceRecord> keyReferences,
            final List<CatalogPipelineRecord> pipelines) {
        this(serverId, sequence, indexes, keyReferences, pipelines, List.of());
    }

    static ServerCatalog createEmpty() {
        return new ServerCatalog(CatalogValidation.newServerId(), 0L, List.of(), List.of(), List.of(), List.of());
    }

    ServerCatalog withNextSequence() {
        return new ServerCatalog(serverId, Math.addExact(sequence, 1L), indexes, keyReferences, pipelines, metaIndexes);
    }

    ServerCatalog withIndex(final CatalogIndexRecord indexRecord) {
        Objects.requireNonNull(indexRecord, "indexRecord");
        final ArrayList<CatalogIndexRecord> nextIndexes = new ArrayList<>(indexes.size() + 1);
        boolean replaced = false;
        for (final CatalogIndexRecord existing : indexes) {
            if (existing.indexId().equals(indexRecord.indexId())) {
                nextIndexes.add(indexRecord.withIncarnationId(existing.incarnationId()));
                replaced = true;
            } else {
                nextIndexes.add(existing);
            }
        }
        if (!replaced) {
            nextIndexes.add(indexRecord.withIncarnationId("inc-" + UUID.randomUUID()));
        }
        return new ServerCatalog(serverId, sequence, nextIndexes, keyReferences, pipelines, metaIndexes);
    }

    ServerCatalog withKeyReference(final CatalogKeyReferenceRecord keyReferenceRecord) {
        Objects.requireNonNull(keyReferenceRecord, "keyReferenceRecord");
        final ArrayList<CatalogKeyReferenceRecord> nextKeyReferences =
                new ArrayList<>(keyReferences.size() + 1);
        boolean replaced = false;
        for (final CatalogKeyReferenceRecord existing : keyReferences) {
            if (existing.keyReferenceId().equals(keyReferenceRecord.keyReferenceId())) {
                nextKeyReferences.add(keyReferenceRecord);
                replaced = true;
            } else {
                nextKeyReferences.add(existing);
            }
        }
        if (!replaced) {
            nextKeyReferences.add(keyReferenceRecord);
        }
        return new ServerCatalog(serverId, sequence, indexes, nextKeyReferences, pipelines, metaIndexes);
    }

    ServerCatalog withoutKeyReference(final String keyReferenceId) {
        final String validated = CatalogValidation.validateMachineId(keyReferenceId, "keyReferenceId");
        final ArrayList<CatalogKeyReferenceRecord> nextKeyReferences = new ArrayList<>(keyReferences.size());
        boolean removed = false;
        for (final CatalogKeyReferenceRecord existing : keyReferences) {
            if (existing.keyReferenceId().equals(validated)) {
                removed = true;
            } else {
                nextKeyReferences.add(existing);
            }
        }
        if (!removed) {
            throw new ServerCatalogFormatException("Catalog key reference is missing.");
        }
        return new ServerCatalog(serverId, sequence, indexes, nextKeyReferences, pipelines, metaIndexes);
    }

    ServerCatalog withoutIndex(final String indexId) {
        final String validated = CatalogValidation.validateMachineId(indexId, "indexId");
        final ArrayList<CatalogIndexRecord> nextIndexes = new ArrayList<>(indexes.size());
        boolean removed = false;
        for (final CatalogIndexRecord existing : indexes) {
            if (existing.indexId().equals(validated)) {
                removed = true;
            } else {
                nextIndexes.add(existing);
            }
        }
        if (!removed) {
            throw new ServerCatalogFormatException("Catalog index summary is missing.");
        }
        return new ServerCatalog(serverId, sequence, nextIndexes, keyReferences, pipelines, metaIndexes);
    }

    ServerCatalog withPipeline(final CatalogPipelineRecord pipelineRecord) {
        Objects.requireNonNull(pipelineRecord, "pipelineRecord");
        final ArrayList<CatalogPipelineRecord> nextPipelines = new ArrayList<>(pipelines.size() + 1);
        boolean replaced = false;
        for (final CatalogPipelineRecord existing : pipelines) {
            if (existing.pipelineId().equals(pipelineRecord.pipelineId())) {
                nextPipelines.add(pipelineRecord);
                replaced = true;
            } else {
                nextPipelines.add(existing);
            }
        }
        if (!replaced) {
            nextPipelines.add(pipelineRecord);
        }
        return new ServerCatalog(serverId, sequence, indexes, keyReferences, nextPipelines, metaIndexes);
    }

    ServerCatalog withMetaIndex(final CatalogMetaIndexRecord record) {
        Objects.requireNonNull(record, "record");
        final ArrayList<CatalogMetaIndexRecord> next = new ArrayList<>(metaIndexes.size() + 1);
        boolean replaced = false;
        for (final CatalogMetaIndexRecord existing : metaIndexes) {
            if (existing.metaIndexId().equals(record.metaIndexId())) {
                next.add(record);
                replaced = true;
            } else {
                next.add(existing);
            }
        }
        if (!replaced) {
            next.add(record);
        }
        return new ServerCatalog(serverId, sequence, indexes, keyReferences, pipelines, next);
    }

    ServerCatalog withoutMetaIndex(final String metaIndexId) {
        final String validated = CatalogValidation.validateMachineId(metaIndexId, "metaIndexId");
        final ArrayList<CatalogMetaIndexRecord> next = new ArrayList<>(metaIndexes.size());
        boolean removed = false;
        for (final CatalogMetaIndexRecord existing : metaIndexes) {
            if (existing.metaIndexId().equals(validated)) {
                removed = true;
            } else {
                next.add(existing);
            }
        }
        if (!removed) {
            throw new ServerCatalogFormatException("Metaindex definition is missing.");
        }
        return new ServerCatalog(serverId, sequence, indexes, keyReferences, pipelines, next);
    }

    private static List<CatalogMetaIndexRecord> sortedMetaIndexes(final List<CatalogMetaIndexRecord> values) {
        Objects.requireNonNull(values, "metaIndexes");
        final ArrayList<CatalogMetaIndexRecord> copy = new ArrayList<>(values);
        copy.sort(Comparator.comparing(CatalogMetaIndexRecord::metaIndexId));
        return List.copyOf(copy);
    }

    private static void rejectDuplicateMetaIndexes(final List<CatalogMetaIndexRecord> values) {
        for (int position = 1; position < values.size(); position++) {
            if (values.get(position - 1).metaIndexId().equals(values.get(position).metaIndexId())) {
                throw new ServerCatalogFormatException("Catalog contains duplicate metaIndexId values.");
            }
        }
    }

    private static void validateMetaIndexes(
            final List<CatalogIndexRecord> indexes,
            final List<CatalogMetaIndexRecord> groups) {
        if (groups.size() > 256) {
            throw new ServerCatalogFormatException("Catalog metaindex limit exceeded.");
        }
        int totalMembers = 0;
        for (final CatalogMetaIndexRecord group : groups) {
            totalMembers = Math.addExact(totalMembers, group.members().size());
            if (totalMembers > 4_096) {
                throw new ServerCatalogFormatException("Catalog total membership limit exceeded.");
            }
            for (final CatalogIndexRecord index : indexes) {
                if (group.metaIndexId().equals(index.indexId())) {
                    throw new ServerCatalogFormatException("Physical and metaindex IDs must be disjoint.");
                }
            }
            for (final CatalogMetaIndexMember member : group.members()) {
                boolean found = false;
                for (final CatalogIndexRecord index : indexes) {
                    if (index.indexId().equals(member.indexId())) {
                        if (!index.incarnationId().equals(member.physicalIncarnationId())) {
                            throw new ServerCatalogFormatException("Metaindex physical incarnation mismatch.");
                        }
                        if (index.offlineReason() == CatalogOfflineReason.DELETE_IN_PROGRESS
                                || index.offlineReason() == CatalogOfflineReason.DELETE_FAILED) {
                            throw new ServerCatalogFormatException("Deleting physical index cannot be a member.");
                        }
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    throw new ServerCatalogFormatException("Metaindex member references a missing physical index.");
                }
            }
        }
    }

    private static List<CatalogIndexRecord> sortedIndexes(final List<CatalogIndexRecord> values) {
        Objects.requireNonNull(values, "indexes");
        final ArrayList<CatalogIndexRecord> copy = new ArrayList<>(values);
        copy.sort(Comparator.comparing(CatalogIndexRecord::indexId));
        return List.copyOf(copy);
    }

    private static List<CatalogPipelineRecord> sortedPipelines(final List<CatalogPipelineRecord> values) {
        Objects.requireNonNull(values, "pipelines");
        final ArrayList<CatalogPipelineRecord> copy = new ArrayList<>(values);
        copy.sort(Comparator.comparing(CatalogPipelineRecord::pipelineId));
        return List.copyOf(copy);
    }

    private static List<CatalogKeyReferenceRecord> sortedKeyReferences(final List<CatalogKeyReferenceRecord> values) {
        Objects.requireNonNull(values, "keyReferences");
        final ArrayList<CatalogKeyReferenceRecord> copy = new ArrayList<>(values);
        copy.sort(Comparator.comparing(CatalogKeyReferenceRecord::keyReferenceId));
        return List.copyOf(copy);
    }

    private static void rejectDuplicateIndexes(final List<CatalogIndexRecord> values) {
        for (int index = 1; index < values.size(); index++) {
            if (values.get(index - 1).indexId().equals(values.get(index).indexId())) {
                throw new ServerCatalogFormatException("Catalog contains duplicate indexId values.");
            }
        }
    }

    private static void rejectDuplicatePipelines(final List<CatalogPipelineRecord> values) {
        for (int index = 1; index < values.size(); index++) {
            if (values.get(index - 1).pipelineId().equals(values.get(index).pipelineId())) {
                throw new ServerCatalogFormatException("Catalog contains duplicate pipelineId values.");
            }
        }
    }

    private static void rejectDuplicateKeyReferences(final List<CatalogKeyReferenceRecord> values) {
        for (int index = 1; index < values.size(); index++) {
            if (values.get(index - 1).keyReferenceId().equals(values.get(index).keyReferenceId())) {
                throw new ServerCatalogFormatException("Catalog contains duplicate keyReferenceId values.");
            }
        }
    }

    private static void validateIndexKeyReferences(
            final List<CatalogIndexRecord> indexes,
            final List<CatalogKeyReferenceRecord> keyReferences) {
        for (final CatalogIndexRecord indexRecord : indexes) {
            final CatalogTermHashDerivationRef derivation = indexRecord.termHashDerivation();
            if (derivation.keyDependent() && !containsKeyReference(keyReferences, derivation.keyReferenceId())) {
                throw new ServerCatalogFormatException(
                        "Key-dependent term hash derivation references a missing keyReferenceId.");
            }
        }
    }

    private static boolean containsKeyReference(
            final List<CatalogKeyReferenceRecord> keyReferences,
            final String keyReferenceId) {
        for (final CatalogKeyReferenceRecord keyReference : keyReferences) {
            if (keyReference.keyReferenceId().equals(keyReferenceId)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return "ServerCatalog[serverId=" + serverId
                + ",sequence=" + sequence
                + ",indexCount=" + indexes.size()
                + ",keyReferenceCount=" + keyReferences.size()
                + ",pipelineCount=" + pipelines.size() + "]";
    }
}
