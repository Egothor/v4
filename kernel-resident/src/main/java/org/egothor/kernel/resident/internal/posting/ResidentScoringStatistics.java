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
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.FieldStatisticsProfileId;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionDocumentFieldStatisticsProfile;
import org.egothor.kernel.query.execution.ExecutionFieldLengthView;
import org.egothor.kernel.query.execution.ExecutionScoringBarrelStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringFieldStatistics;
import org.egothor.kernel.query.execution.ExecutionScoringStatisticScope;

/**
 * Immutable resident implementation of barrel-local scoring statistics.
 *
 * <p>The descriptor separates the four G9b1 statistic scopes. BARREL-scope metadata describes the
 * physical statistics root and bounds. Field-scope rows store aggregate
 * accumulators such as field document count and length sum. Term-scope document frequency remains
 * resident posting-table metadata and is reached through the owning
 * {@link ResidentEncodedPostingIndex}. Document-field scope is represented by a profile descriptor:
 * {@code CONSTANT_LENGTH} has {@code recordSizeBytes == 0} and writes no dense cells, while
 * {@code MEASURED_INT32_FIELD_LENGTH} reuses the checksum-covered resident field-length evidence as
 * the first concrete fixed-cell document-field statistics profile.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. Descriptor lookups
 * allocate execution-facing records for scorer preparation only; document-field length reads happen
 * through a reusable caller-owned view.</p>
 */
public final class ResidentScoringStatistics {

    private static final byte PROFILE_MEASURED_INT32_FIELD_LENGTH = 1;
    private static final byte PROFILE_CONSTANT_LENGTH = 2;
    private static final byte STATUS_PRESENT = 1;
    private static final byte STATUS_UNAVAILABLE = 2;
    private static final int FORMAT_VERSION = 1;
    private static final String LAYOUT_ID = "resident-g9b1-scoring-statistics-v1";

    private final ResidentEncodedPostingIndex postingIndex;
    private final int maxDoc;
    private final int[] fieldIds;
    private final byte[] profiles;
    private final byte[] statuses;
    private final int[] recordSizeBytes;
    private final long[] fieldDocumentCounts;
    private final long[] fieldLengthSums;
    private final int[] constantLengths;
    private final boolean available;
    private final long barrelId;
    private final long barrelGeneration;

    private ResidentScoringStatistics(
            final ResidentEncodedPostingIndex postingIndex,
            final int maxDoc,
            final int[] fieldIds,
            final byte[] profiles,
            final byte[] statuses,
            final int[] recordSizeBytes,
            final long[] fieldDocumentCounts,
            final long[] fieldLengthSums,
            final int[] constantLengths,
            final long barrelId,
            final long barrelGeneration,
            final boolean available,
            final boolean copyArrays) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.postingIndex = postingIndex;
        this.maxDoc = maxDoc;
        this.fieldIds = copyArrays ? Arrays.copyOf(fieldIds, fieldIds.length) : fieldIds;
        this.profiles = copyArrays ? Arrays.copyOf(profiles, profiles.length) : profiles;
        this.statuses = copyArrays ? Arrays.copyOf(statuses, statuses.length) : statuses;
        this.recordSizeBytes = copyArrays ? Arrays.copyOf(recordSizeBytes, recordSizeBytes.length) : recordSizeBytes;
        this.fieldDocumentCounts = copyArrays
                ? Arrays.copyOf(fieldDocumentCounts, fieldDocumentCounts.length)
                : fieldDocumentCounts;
        this.fieldLengthSums = copyArrays
                ? Arrays.copyOf(fieldLengthSums, fieldLengthSums.length)
                : fieldLengthSums;
        this.constantLengths = copyArrays ? Arrays.copyOf(constantLengths, constantLengths.length) : constantLengths;
        this.barrelId = barrelId;
        this.barrelGeneration = barrelGeneration;
        this.available = available;
        validate();
    }

    /**
     * Returns an unavailable descriptor for barrels without schema-backed scoring statistics.
     *
     * @param maxDoc maximum local document count
     * @return unavailable scoring statistics descriptor
     */
    public static ResidentScoringStatistics unavailable(final int maxDoc) {
        return new ResidentScoringStatistics(
                null,
                maxDoc,
                new int[0],
                new byte[0],
                new byte[0],
                new int[0],
                new long[0],
                new long[0],
                new int[0],
                -1L,
                -1L,
                false,
                false);
    }

    /**
     * Builds immutable scoring statistics from schema profiles and a resident posting index.
     *
     * @param maxDoc maximum local document count
     * @param postingIndex resident posting index containing term and measured document-field evidence
     * @param schemaSnapshot schema declaring field statistics profiles
     * @return immutable resident scoring statistics descriptor
     * @throws NullPointerException if {@code postingIndex} or {@code schemaSnapshot} is {@code null}
     * @throws IllegalArgumentException if maxDoc, schema ids, profile values, or aggregate arithmetic
     *         are invalid
     */
    public static ResidentScoringStatistics fromSchema(
            final int maxDoc,
            final ResidentEncodedPostingIndex postingIndex,
            final SchemaSnapshot schemaSnapshot) {
        final ResidentEncodedPostingIndex requiredPostingIndex = Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        if (requiredPostingIndex.maxDoc() != maxDoc) {
            throw new IllegalArgumentException("postingIndex maxDoc must match scoring statistics maxDoc.");
        }
        final List<FieldDefinition> fields = schemaSnapshot.fields();
        if (fields.isEmpty()) {
            return unavailable(maxDoc);
        }
        final int[] fieldIds = new int[fields.size()];
        final byte[] profiles = new byte[fields.size()];
        final byte[] statuses = new byte[fields.size()];
        final int[] recordSizeBytes = new int[fields.size()];
        final long[] fieldDocumentCounts = new long[fields.size()];
        final long[] fieldLengthSums = new long[fields.size()];
        final int[] constantLengths = new int[fields.size()];
        for (int index = 0; index < fields.size(); index++) {
            final FieldDefinition field = fields.get(index);
            final int fieldId = field.fieldId().value();
            fieldIds[index] = fieldId;
            populateField(
                    requiredPostingIndex,
                    field.statisticsProfile(),
                    fieldId,
                    profiles,
                    statuses,
                    recordSizeBytes,
                    fieldDocumentCounts,
                    fieldLengthSums,
                    constantLengths,
                    index);
        }
        sortRows(fieldIds, profiles, statuses, recordSizeBytes, fieldDocumentCounts, fieldLengthSums, constantLengths);
        return new ResidentScoringStatistics(
                requiredPostingIndex,
                maxDoc,
                fieldIds,
                profiles,
                statuses,
                recordSizeBytes,
                fieldDocumentCounts,
                fieldLengthSums,
                constantLengths,
                -1L,
                -1L,
                true,
                false);
    }

    /**
     * Returns a copy of this descriptor with resident barrel identity attached.
     *
     * @param barrelId non-negative barrel id
     * @param barrelGeneration non-negative barrel generation
     * @return identity-bound descriptor
     */
    public ResidentScoringStatistics withBarrelIdentity(final long barrelId, final long barrelGeneration) {
        if (barrelId < 0L || barrelGeneration < 0L) {
            throw new IllegalArgumentException("barrel identity values must be non-negative.");
        }
        return new ResidentScoringStatistics(
                this.postingIndex,
                this.maxDoc,
                this.fieldIds,
                this.profiles,
                this.statuses,
                this.recordSizeBytes,
                this.fieldDocumentCounts,
                this.fieldLengthSums,
                this.constantLengths,
                barrelId,
                barrelGeneration,
                this.available,
                true);
    }

    /**
     * Returns BARREL-scope statistics root metadata.
     *
     * @return BARREL-scope descriptor
     */
    public ExecutionScoringBarrelStatistics barrelStatistics() {
        if (!this.available) {
            return ExecutionScoringBarrelStatistics.unavailable();
        }
        long documentFieldBytes = 0L;
        for (final int recordSize : this.recordSizeBytes) {
            if (recordSize > 0) {
                documentFieldBytes = Math.addExact(documentFieldBytes, Math.multiplyExact((long) recordSize, (long) this.maxDoc));
            }
        }
        int mask = 0;
        mask |= 1 << ExecutionScoringStatisticScope.BARREL.ordinal();
        mask |= 1 << ExecutionScoringStatisticScope.FIELD.ordinal();
        mask |= 1 << ExecutionScoringStatisticScope.TERM.ordinal();
        mask |= 1 << ExecutionScoringStatisticScope.DOCUMENT_FIELD.ordinal();
        return new ExecutionScoringBarrelStatistics(
                org.egothor.kernel.query.execution.ExecutionScoringFieldStatisticsStatus.PRESENT,
                this.barrelId,
                this.barrelGeneration,
                this.maxDoc,
                FORMAT_VERSION,
                LAYOUT_ID,
                mask,
                this.fieldIds.length,
                this.postingIndex == null ? 0 : this.postingIndex.termCount(),
                this.fieldIds.length,
                documentFieldBytes,
                LAYOUT_ID);
    }

    /**
     * Returns field-scope statistics for one schema field.
     *
     * @param fieldId non-negative field identifier
     * @return field-scope execution descriptor
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public ExecutionScoringFieldStatistics fieldStatistics(final int fieldId) {
        final int index = checkedFieldIndex(fieldId);
        if (index < 0) {
            return index == -1
                    ? ExecutionScoringFieldStatistics.unavailable()
                    : ExecutionScoringFieldStatistics.absent();
        }
        if (this.statuses[index] == STATUS_UNAVAILABLE) {
            return ExecutionScoringFieldStatistics.unavailable();
        }
        if (this.profiles[index] == PROFILE_CONSTANT_LENGTH) {
            return ExecutionScoringFieldStatistics.constant(
                    this.fieldDocumentCounts[index],
                    this.constantLengths[index]);
        }
        return ExecutionScoringFieldStatistics.measured(
                this.fieldDocumentCounts[index],
                this.fieldLengthSums[index]);
    }

    /**
     * Returns document-field profile metadata for one schema field.
     *
     * @param fieldId non-negative field identifier
     * @return document-field execution descriptor
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public ExecutionDocumentFieldStatistics documentFieldStatistics(final int fieldId) {
        final int index = checkedFieldIndex(fieldId);
        if (index < 0) {
            return index == -1
                    ? ExecutionDocumentFieldStatistics.unavailable()
                    : ExecutionDocumentFieldStatistics.absent();
        }
        if (this.statuses[index] == STATUS_UNAVAILABLE) {
            return ExecutionDocumentFieldStatistics.unavailable();
        }
        if (this.profiles[index] == PROFILE_CONSTANT_LENGTH) {
            return ExecutionDocumentFieldStatistics.constantLength(this.constantLengths[index]);
        }
        return ExecutionDocumentFieldStatistics.measuredInt32FieldLength();
    }

    /**
     * Binds a caller-owned length view to a supported document-field profile.
     *
     * @param fieldId non-negative field identifier
     * @param target reusable target view
     * @return {@code true} when the view was bound; {@code false} for absent or unavailable evidence
     * @throws NullPointerException if {@code target} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public boolean bindFieldLengthView(final int fieldId, final ExecutionFieldLengthView target) {
        Objects.requireNonNull(target, "target");
        final int index = checkedFieldIndex(fieldId);
        if (index < 0 || this.statuses[index] == STATUS_UNAVAILABLE) {
            target.clear();
            return false;
        }
        if (this.profiles[index] == PROFILE_CONSTANT_LENGTH) {
            target.bindConstantLength(this.maxDoc, this.constantLengths[index]);
            return true;
        }
        target.bindMeasuredInt32(this.maxDoc, this.postingIndex.fieldLengths(fieldId));
        return true;
    }

    /**
     * Returns the exact physical term document frequency for a field-term key.
     *
     * @param fieldId non-negative field identifier
     * @param termHashHigh high 64 bits of the deterministic term hash
     * @param termHashLow low 64 bits of the deterministic term hash
     * @return non-negative physical document frequency, or {@code 0} for an absent term
     */
    public long termDocumentFrequency(final int fieldId, final long termHashHigh, final long termHashLow) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (!this.available) {
            return -1L;
        }
        final int postingCount = this.postingIndex.postingCountForFieldTermKey(fieldId, termHashHigh, termHashLow);
        if (postingCount < 0) {
            return 0L;
        }
        return postingCount;
    }

    /**
     * Returns the maximum local document count represented by this descriptor.
     *
     * @return non-negative maximum local document count
     */
    public int maxDoc() {
        return this.maxDoc;
    }

    private int checkedFieldIndex(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (!this.available) {
            return -1;
        }
        final int index = Arrays.binarySearch(this.fieldIds, fieldId);
        if (index < 0) {
            return -2;
        }
        return index;
    }

    private static void populateField(
            final ResidentEncodedPostingIndex postingIndex,
            final FieldStatisticsProfile profile,
            final int fieldId,
            final byte[] profiles,
            final byte[] statuses,
            final int[] recordSizeBytes,
            final long[] fieldDocumentCounts,
            final long[] fieldLengthSums,
            final int[] constantLengths,
            final int index) {
        if (profile.profileId() == FieldStatisticsProfileId.CONSTANT_LENGTH) {
            profiles[index] = PROFILE_CONSTANT_LENGTH;
            statuses[index] = STATUS_PRESENT;
            recordSizeBytes[index] = 0;
            final int constantLength = profile.configuredInt(FieldStatisticsProfile.PARAMETER_CONSTANT_LENGTH);
            constantLengths[index] = constantLength;
            fieldDocumentCounts[index] = postingIndex.documentCountWithPostingsInField(fieldId);
            fieldLengthSums[index] = Math.multiplyExact(fieldDocumentCounts[index], (long) constantLength);
            return;
        }
        profiles[index] = PROFILE_MEASURED_INT32_FIELD_LENGTH;
        recordSizeBytes[index] = Integer.BYTES;
        final ResidentFieldLengthEvidence evidence = postingIndex.fieldLengthEvidence();
        if (!evidence.hasFieldVector(fieldId)) {
            statuses[index] = STATUS_UNAVAILABLE;
            return;
        }
        final long documentCount = evidence.positiveFieldDocumentCountOrUnavailable(fieldId);
        final long lengthSum = evidence.positiveFieldLengthSumOrUnavailable(fieldId);
        if (documentCount < 0L || lengthSum < 0L) {
            statuses[index] = STATUS_UNAVAILABLE;
            return;
        }
        statuses[index] = STATUS_PRESENT;
        fieldDocumentCounts[index] = documentCount;
        fieldLengthSums[index] = lengthSum;
    }

    private void validate() {
        if (this.profiles.length != this.fieldIds.length
                || this.statuses.length != this.fieldIds.length
                || this.recordSizeBytes.length != this.fieldIds.length
                || this.fieldDocumentCounts.length != this.fieldIds.length
                || this.fieldLengthSums.length != this.fieldIds.length
                || this.constantLengths.length != this.fieldIds.length) {
            throw new IllegalArgumentException("Scoring statistics arrays must have matching lengths.");
        }
        if (this.available && this.postingIndex == null) {
            throw new IllegalArgumentException("Available scoring statistics require a posting index.");
        }
        int previousFieldId = -1;
        for (int index = 0; index < this.fieldIds.length; index++) {
            final int fieldId = this.fieldIds[index];
            if (fieldId < 0 || fieldId <= previousFieldId) {
                throw new IllegalArgumentException("Scoring field ids must be strictly increasing.");
            }
            previousFieldId = fieldId;
            validateRow(index);
        }
    }

    private void validateRow(final int index) {
        final byte status = this.statuses[index];
        final byte profile = this.profiles[index];
        if (profile != PROFILE_MEASURED_INT32_FIELD_LENGTH && profile != PROFILE_CONSTANT_LENGTH) {
            throw new IllegalArgumentException("Scoring statistics profile is unsupported.");
        }
        if (status != STATUS_PRESENT && status != STATUS_UNAVAILABLE) {
            throw new IllegalArgumentException("Scoring statistics status is unsupported.");
        }
        if (status == STATUS_UNAVAILABLE) {
            if (this.fieldDocumentCounts[index] != 0L
                    || this.fieldLengthSums[index] != 0L
                    || this.constantLengths[index] != 0) {
                throw new IllegalArgumentException("Unavailable scoring statistics must not carry aggregate values.");
            }
            return;
        }
        if (this.fieldDocumentCounts[index] < 0L || this.fieldLengthSums[index] < 0L) {
            throw new IllegalArgumentException("Scoring statistics accumulators must be non-negative.");
        }
        if (profile == PROFILE_CONSTANT_LENGTH) {
            if (this.recordSizeBytes[index] != 0) {
                throw new IllegalArgumentException("Constant-length profile must use recordSizeBytes 0.");
            }
            if (this.constantLengths[index] <= 0) {
                throw new IllegalArgumentException("Constant-length profile must carry a positive constant length.");
            }
            if (this.fieldLengthSums[index] != Math.multiplyExact(
                    this.fieldDocumentCounts[index],
                    (long) this.constantLengths[index])) {
                throw new IllegalArgumentException("Constant-length field aggregates are inconsistent.");
            }
        } else {
            if (this.recordSizeBytes[index] != Integer.BYTES) {
                throw new IllegalArgumentException("Measured int32 profile must use recordSizeBytes 4.");
            }
            if (this.constantLengths[index] != 0) {
                throw new IllegalArgumentException("Measured int32 profile must not carry constant length.");
            }
        }
    }

    private static void sortRows(
            final int[] fieldIds,
            final byte[] profiles,
            final byte[] statuses,
            final int[] recordSizeBytes,
            final long[] fieldDocumentCounts,
            final long[] fieldLengthSums,
            final int[] constantLengths) {
        for (int index = 1; index < fieldIds.length; index++) {
            final int fieldId = fieldIds[index];
            final byte profile = profiles[index];
            final byte status = statuses[index];
            final int recordSize = recordSizeBytes[index];
            final long fieldDocumentCount = fieldDocumentCounts[index];
            final long fieldLengthSum = fieldLengthSums[index];
            final int constantLength = constantLengths[index];
            int insert = index - 1;
            while (insert >= 0 && fieldIds[insert] > fieldId) {
                fieldIds[insert + 1] = fieldIds[insert];
                profiles[insert + 1] = profiles[insert];
                statuses[insert + 1] = statuses[insert];
                recordSizeBytes[insert + 1] = recordSizeBytes[insert];
                fieldDocumentCounts[insert + 1] = fieldDocumentCounts[insert];
                fieldLengthSums[insert + 1] = fieldLengthSums[insert];
                constantLengths[insert + 1] = constantLengths[insert];
                insert--;
            }
            fieldIds[insert + 1] = fieldId;
            profiles[insert + 1] = profile;
            statuses[insert + 1] = status;
            recordSizeBytes[insert + 1] = recordSize;
            fieldDocumentCounts[insert + 1] = fieldDocumentCount;
            fieldLengthSums[insert + 1] = fieldLengthSum;
            constantLengths[insert + 1] = constantLength;
        }
    }
}
