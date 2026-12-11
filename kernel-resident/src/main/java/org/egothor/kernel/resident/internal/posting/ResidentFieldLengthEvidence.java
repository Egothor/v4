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
import java.util.Objects;
import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.ingest.ResidentBarrel;
import org.egothor.kernel.query.execution.ExecutionFieldLengths;

/**
 * Immutable barrel-local fixed-width {@code DOCUMENT_FIELD} statistics evidence.
 *
 * <p>The historical class name is retained as a temporary resident-internal adapter, but the stored
 * data is no longer a length-specific mechanism. Evidence consists of sorted field identifiers,
 * semantic profile ids, fixed record widths, field-major byte offsets, and one opaque byte payload.
 * Copy/remap works by {@code recordSizeBytes}; measured {@code int32} field length is only the first
 * decoder over four-byte records.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 */
public final class ResidentFieldLengthEvidence {

    /** Return value used when no authoritative length view can be bound for a requested field. */
    public static final int UNAVAILABLE = -1;

    /** Resident-internal profile code for measured {@code int32} field length. */
    public static final int PROFILE_MEASURED_INT32_FIELD_LENGTH = 1;

    private final int maxDoc;
    private final int[] fieldIds;
    private final int[] profileIds;
    private final int[] recordSizeBytes;
    private final int[] fieldOffsets;
    private final byte[] records;
    private final int[] positiveDocumentCounts;
    private final long[] positiveLengthSums;
    private final boolean available;

    private ResidentFieldLengthEvidence(
            final int maxDoc,
            final int[] fieldIds,
            final int[] profileIds,
            final int[] recordSizeBytes,
            final byte[] records,
            final boolean available,
            final boolean copyArrays) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.maxDoc = maxDoc;
        this.available = available;
        this.fieldIds = copyArrays
                ? Arrays.copyOf(Objects.requireNonNull(fieldIds, "fieldIds"), fieldIds.length)
                : Objects.requireNonNull(fieldIds, "fieldIds");
        this.profileIds = copyArrays
                ? Arrays.copyOf(Objects.requireNonNull(profileIds, "profileIds"), profileIds.length)
                : Objects.requireNonNull(profileIds, "profileIds");
        this.recordSizeBytes = copyArrays
                ? Arrays.copyOf(Objects.requireNonNull(recordSizeBytes, "recordSizeBytes"), recordSizeBytes.length)
                : Objects.requireNonNull(recordSizeBytes, "recordSizeBytes");
        this.records = copyArrays
                ? Arrays.copyOf(Objects.requireNonNull(records, "records"), records.length)
                : Objects.requireNonNull(records, "records");
        this.fieldOffsets = computeFieldOffsets(this.recordSizeBytes, this.maxDoc, this.records.length);
        validate();
        this.positiveDocumentCounts = positiveDocumentCounts();
        this.positiveLengthSums = positiveLengthSums();
    }

    /**
     * Creates unavailable fixed-record evidence for an older or non-scoring barrel.
     *
     * @param maxDoc maximum local document count
     * @return unavailable evidence descriptor
     */
    public static ResidentFieldLengthEvidence unavailable(final int maxDoc) {
        return new ResidentFieldLengthEvidence(
                maxDoc,
                new int[0],
                new int[0],
                new int[0],
                new byte[0],
                false,
                false);
    }

    /**
     * Creates available measured length evidence from owned dense {@code int} values.
     *
     * @param maxDoc maximum local document count
     * @param fieldIds sorted non-negative field identifiers
     * @param lengths field-major dense length values
     * @return available immutable evidence
     */
    public static ResidentFieldLengthEvidence fromOwnedDense(
            final int maxDoc,
            final int[] fieldIds,
            final int[] lengths) {
        Objects.requireNonNull(fieldIds, "fieldIds");
        Objects.requireNonNull(lengths, "lengths");
        final int[] profileIds = filled(fieldIds.length, PROFILE_MEASURED_INT32_FIELD_LENGTH);
        final int[] widths = filled(fieldIds.length, Integer.BYTES);
        final byte[] records = new byte[Math.multiplyExact(lengths.length, Integer.BYTES)];
        for (int index = 0; index < lengths.length; index++) {
            putInt(records, Math.multiplyExact(index, Integer.BYTES), lengths[index]);
        }
        return new ResidentFieldLengthEvidence(maxDoc, fieldIds, profileIds, widths, records, true, false);
    }

    /**
     * Creates available measured length evidence from copied dense {@code int} values.
     *
     * @param maxDoc maximum local document count
     * @param fieldIds sorted non-negative field identifiers
     * @param lengths field-major dense length values
     * @return available immutable evidence
     */
    public static ResidentFieldLengthEvidence fromDenseCopy(
            final int maxDoc,
            final int[] fieldIds,
            final int[] lengths) {
        return fromOwnedDense(maxDoc, Arrays.copyOf(fieldIds, fieldIds.length), Arrays.copyOf(lengths, lengths.length));
    }

    /**
     * Creates available fixed-record evidence from owned opaque records.
     *
     * @param maxDoc maximum local document count
     * @param fieldIds sorted non-negative field identifiers
     * @param profileIds profile id per field
     * @param recordSizeBytes fixed record width per field
     * @param records field-major opaque records
     * @return available immutable evidence
     */
    public static ResidentFieldLengthEvidence fromOwnedRecords(
            final int maxDoc,
            final int[] fieldIds,
            final int[] profileIds,
            final int[] recordSizeBytes,
            final byte[] records) {
        return new ResidentFieldLengthEvidence(maxDoc, fieldIds, profileIds, recordSizeBytes, records, true, false);
    }

    /**
     * Builds available measured length records for fields that have posting dictionary rows.
     *
     * @param barrel source ingest barrel
     * @return available immutable fixed-record evidence
     */
    public static ResidentFieldLengthEvidence fromBarrel(final ResidentBarrel barrel) {
        Objects.requireNonNull(barrel, "barrel");
        final int maxDoc = barrel.localDocumentCount();
        final int[] fields = sortedUniquePostingFields(barrel);
        return fromBarrelFields(barrel, maxDoc, fields);
    }

    /**
     * Builds available measured length records for explicitly supplied field identifiers.
     *
     * @param barrel source ingest barrel
     * @param fieldIds sorted or unsorted non-negative field identifiers
     * @return available immutable fixed-record evidence
     */
    public static ResidentFieldLengthEvidence fromBarrelFields(final ResidentBarrel barrel, final int[] fieldIds) {
        Objects.requireNonNull(barrel, "barrel");
        return fromBarrelFields(barrel, barrel.localDocumentCount(), sortedUniqueFieldIds(fieldIds));
    }

    private static ResidentFieldLengthEvidence fromBarrelFields(
            final ResidentBarrel barrel,
            final int maxDoc,
            final int[] fields) {
        final int[] dense = new int[Math.multiplyExact(fields.length, maxDoc)];
        for (int fieldIndex = 0; fieldIndex < fields.length; fieldIndex++) {
            final int fieldId = fields[fieldIndex];
            final int base = Math.multiplyExact(fieldIndex, maxDoc);
            for (int localDocId = 0; localDocId < maxDoc; localDocId++) {
                dense[base + localDocId] = barrel.fieldLength(localDocId, fieldId);
            }
        }
        return fromOwnedDense(maxDoc, fields, dense);
    }

    /**
     * Merges positive-width document-field records in deterministic source order using liveDocs
     * remapping.
     *
     * <p>The method copies opaque fixed-size records by byte width. It does not decode field length
     * or any other record semantics while remapping.</p>
     *
     * @param sources source evidence objects
     * @param liveDocs source live-doc views aligned with {@code sources}
     * @return merged fixed-record evidence
     */
    public static ResidentFieldLengthEvidence merge(
            final ResidentFieldLengthEvidence[] sources,
            final LiveDocsView[] liveDocs) {
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(liveDocs, "liveDocs");
        if (sources.length != liveDocs.length) {
            throw new IllegalArgumentException("sources and liveDocs must have matching lengths.");
        }
        int targetMaxDoc = 0;
        boolean unavailableLiveSource = false;
        for (int index = 0; index < sources.length; index++) {
            final ResidentFieldLengthEvidence source = Objects.requireNonNull(sources[index], "sources[" + index + "]");
            final LiveDocsView sourceLiveDocs = Objects.requireNonNull(liveDocs[index], "liveDocs[" + index + "]");
            if (source.maxDoc() != sourceLiveDocs.maxDoc()) {
                throw new IllegalArgumentException("source evidence maxDoc must match liveDocs maxDoc.");
            }
            targetMaxDoc = Math.addExact(targetMaxDoc, sourceLiveDocs.liveCount());
            if (sourceLiveDocs.liveCount() > 0 && !source.available()) {
                unavailableLiveSource = true;
            }
        }
        if (unavailableLiveSource) {
            return unavailable(targetMaxDoc);
        }
        if (targetMaxDoc == 0) {
            return fromOwnedRecords(0, new int[0], new int[0], new int[0], new byte[0]);
        }
        final FieldDirectory directory = mergedDirectory(sources);
        final int totalBytes = totalRecordBytes(directory.recordSizeBytes, targetMaxDoc);
        final byte[] targetRecords = new byte[totalBytes];
        final int[] targetOffsets = computeFieldOffsets(directory.recordSizeBytes, targetMaxDoc, targetRecords.length);
        int targetBase = 0;
        for (int sourceIndex = 0; sourceIndex < sources.length; sourceIndex++) {
            final ResidentFieldLengthEvidence source = sources[sourceIndex];
            final LiveDocsView sourceLiveDocs = liveDocs[sourceIndex];
            if (sourceLiveDocs.liveCount() == 0) {
                continue;
            }
            copyLiveSource(source, sourceLiveDocs, targetBase, directory.fieldIds, targetOffsets, targetRecords);
            targetBase = Math.addExact(targetBase, sourceLiveDocs.liveCount());
        }
        return fromOwnedRecords(
                targetMaxDoc,
                directory.fieldIds,
                directory.profileIds,
                directory.recordSizeBytes,
                targetRecords);
    }

    /**
     * Returns whether this evidence is authoritative for fields it contains.
     *
     * @return {@code true} when evidence was persisted or built for the barrel
     */
    public boolean available() {
        return this.available;
    }

    /**
     * Returns the maximum local document count represented by this evidence.
     *
     * @return non-negative maximum local document count
     */
    public int maxDoc() {
        return this.maxDoc;
    }

    /**
     * Returns the number of positive-width document-field profiles.
     *
     * @return non-negative field count
     */
    public int fieldCount() {
        return this.fieldIds.length;
    }

    /**
     * Returns total opaque document-field record bytes.
     *
     * @return non-negative record payload size
     */
    public int recordBytes() {
        return this.records.length;
    }

    /**
     * Returns the fixed record width for a field.
     *
     * @param fieldId non-negative field identifier
     * @return record width, or {@code 0} when the field has no positive-width records
     */
    public int recordSizeBytes(final int fieldId) {
        final int index = fieldIndex(fieldId);
        return index < 0 ? 0 : this.recordSizeBytes[index];
    }

    /**
     * Returns whether a field has positive-width fixed records.
     *
     * @param fieldId non-negative field identifier
     * @return {@code true} when the field has fixed records
     */
    public boolean hasFieldVector(final int fieldId) {
        return fieldIndex(fieldId) >= 0;
    }

    /**
     * Returns measured int32 field length for a local document and field, or {@link #UNAVAILABLE}.
     *
     * @param localDocId local document identifier
     * @param fieldId non-negative field identifier
     * @return non-negative field length, or {@link #UNAVAILABLE}
     */
    public int fieldLengthOrUnavailable(final int localDocId, final int fieldId) {
        checkLocalDocId(localDocId);
        final int index = fieldIndex(fieldId);
        if (index < 0 || this.profileIds[index] != PROFILE_MEASURED_INT32_FIELD_LENGTH
                || this.recordSizeBytes[index] != Integer.BYTES) {
            return UNAVAILABLE;
        }
        return getInt(this.records, recordOffset(index, localDocId));
    }

    /**
     * Binds measured int32 field-length evidence for one field.
     *
     * @param fieldId non-negative field identifier
     * @return read-only field-length reader
     */
    public ExecutionFieldLengths fieldLengths(final int fieldId) {
        final int index = fieldIndex(fieldId);
        if (index < 0 || this.profileIds[index] != PROFILE_MEASURED_INT32_FIELD_LENGTH
                || this.recordSizeBytes[index] != Integer.BYTES) {
            return new UnavailableFieldLengths(this.maxDoc);
        }
        return new DenseIntFieldLengths(this.maxDoc, this.records, this.fieldOffsets[index]);
    }

    /**
     * Returns positive measured field-length document count for a field.
     *
     * @param fieldId non-negative field identifier
     * @return non-negative count, or {@code -1} when unavailable
     */
    public long positiveFieldDocumentCountOrUnavailable(final int fieldId) {
        final int index = fieldIndex(fieldId);
        if (index < 0 || this.profileIds[index] != PROFILE_MEASURED_INT32_FIELD_LENGTH) {
            return -1L;
        }
        return this.positiveDocumentCounts[index];
    }

    /**
     * Returns positive measured field-length sum for a field.
     *
     * @param fieldId non-negative field identifier
     * @return non-negative sum, or {@code -1} when unavailable
     */
    public long positiveFieldLengthSumOrUnavailable(final int fieldId) {
        final int index = fieldIndex(fieldId);
        if (index < 0 || this.profileIds[index] != PROFILE_MEASURED_INT32_FIELD_LENGTH) {
            return -1L;
        }
        return this.positiveLengthSums[index];
    }

    /**
     * Returns a defensive copy of field identifiers.
     *
     * @return field identifiers
     */
    public int[] fieldIdsCopy() {
        return Arrays.copyOf(this.fieldIds, this.fieldIds.length);
    }

    /**
     * Returns a defensive copy of profile identifiers.
     *
     * @return profile identifiers
     */
    public int[] profileIdsCopy() {
        return Arrays.copyOf(this.profileIds, this.profileIds.length);
    }

    /**
     * Returns a defensive copy of record widths.
     *
     * @return record widths
     */
    public int[] recordSizeBytesCopy() {
        return Arrays.copyOf(this.recordSizeBytes, this.recordSizeBytes.length);
    }

    /**
     * Returns a defensive copy of opaque record bytes.
     *
     * @return opaque record bytes
     */
    public byte[] recordsCopy() {
        return Arrays.copyOf(this.records, this.records.length);
    }

    /**
     * Returns a measured-int32 compatibility copy of decoded field lengths.
     *
     * @return field-major decoded length values
     */
    public int[] lengthsCopy() {
        final int[] lengths = new int[Math.multiplyExact(this.fieldIds.length, this.maxDoc)];
        for (int fieldIndex = 0; fieldIndex < this.fieldIds.length; fieldIndex++) {
            if (this.profileIds[fieldIndex] == PROFILE_MEASURED_INT32_FIELD_LENGTH
                    && this.recordSizeBytes[fieldIndex] == Integer.BYTES) {
                final int sourceBase = this.fieldOffsets[fieldIndex];
                final int targetBase = Math.multiplyExact(fieldIndex, this.maxDoc);
                for (int localDocId = 0; localDocId < this.maxDoc; localDocId++) {
                    lengths[targetBase + localDocId] = getInt(
                            this.records,
                            sourceBase + Math.multiplyExact(localDocId, Integer.BYTES));
                }
            }
        }
        return lengths;
    }

    private int fieldIndex(final int fieldId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        if (!this.available) {
            return -1;
        }
        return Arrays.binarySearch(this.fieldIds, fieldId);
    }

    private int recordOffset(final int fieldIndex, final int localDocId) {
        return this.fieldOffsets[fieldIndex] + Math.multiplyExact(localDocId, this.recordSizeBytes[fieldIndex]);
    }

    private void checkLocalDocId(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IndexOutOfBoundsException("localDocId is outside the barrel document range: " + localDocId);
        }
    }

    private void validate() {
        if (this.profileIds.length != this.fieldIds.length || this.recordSizeBytes.length != this.fieldIds.length) {
            throw new IllegalArgumentException("Document-field statistics directory arrays must have matching lengths.");
        }
        if (!this.available && (this.fieldIds.length != 0 || this.records.length != 0)) {
            throw new IllegalArgumentException("Unavailable document-field statistics must not carry records.");
        }
        int previousFieldId = -1;
        for (int index = 0; index < this.fieldIds.length; index++) {
            final int fieldId = this.fieldIds[index];
            if (fieldId < 0 || fieldId <= previousFieldId) {
                throw new IllegalArgumentException("Document-field statistic field ids must be strictly increasing.");
            }
            if (this.profileIds[index] <= 0) {
                throw new IllegalArgumentException("Document-field statistic profile ids must be positive.");
            }
            if (this.recordSizeBytes[index] <= 0) {
                throw new IllegalArgumentException("Stored document-field records require positive recordSizeBytes.");
            }
            previousFieldId = fieldId;
        }
    }

    private int[] positiveDocumentCounts() {
        final int[] counts = new int[this.fieldIds.length];
        for (int fieldIndex = 0; fieldIndex < this.fieldIds.length; fieldIndex++) {
            if (this.profileIds[fieldIndex] != PROFILE_MEASURED_INT32_FIELD_LENGTH
                    || this.recordSizeBytes[fieldIndex] != Integer.BYTES) {
                continue;
            }
            int count = 0;
            for (int localDocId = 0; localDocId < this.maxDoc; localDocId++) {
                if (getInt(this.records, recordOffset(fieldIndex, localDocId)) > 0) {
                    count++;
                }
            }
            counts[fieldIndex] = count;
        }
        return counts;
    }

    private long[] positiveLengthSums() {
        final long[] sums = new long[this.fieldIds.length];
        for (int fieldIndex = 0; fieldIndex < this.fieldIds.length; fieldIndex++) {
            if (this.profileIds[fieldIndex] != PROFILE_MEASURED_INT32_FIELD_LENGTH
                    || this.recordSizeBytes[fieldIndex] != Integer.BYTES) {
                continue;
            }
            long sum = 0L;
            for (int localDocId = 0; localDocId < this.maxDoc; localDocId++) {
                final int length = getInt(this.records, recordOffset(fieldIndex, localDocId));
                if (length > 0) {
                    sum = Math.addExact(sum, (long) length);
                }
            }
            sums[fieldIndex] = sum;
        }
        return sums;
    }

    private static FieldDirectory mergedDirectory(final ResidentFieldLengthEvidence[] sources) {
        int total = 0;
        for (final ResidentFieldLengthEvidence source : sources) {
            total = Math.addExact(total, source.fieldIds.length);
        }
        final int[] fields = new int[total];
        final int[] profiles = new int[total];
        final int[] widths = new int[total];
        int output = 0;
        for (final ResidentFieldLengthEvidence source : sources) {
            for (int index = 0; index < source.fieldIds.length; index++) {
                fields[output] = source.fieldIds[index];
                profiles[output] = source.profileIds[index];
                widths[output] = source.recordSizeBytes[index];
                output++;
            }
        }
        sortTriples(fields, profiles, widths);
        int count = 0;
        for (int index = 0; index < fields.length; index++) {
            if (count == 0 || fields[index] != fields[count - 1]) {
                fields[count] = fields[index];
                profiles[count] = profiles[index];
                widths[count] = widths[index];
                count++;
            } else if (profiles[index] != profiles[count - 1] || widths[index] != widths[count - 1]) {
                throw new IllegalArgumentException("Merged document-field statistics have incompatible field profiles.");
            }
        }
        return new FieldDirectory(Arrays.copyOf(fields, count), Arrays.copyOf(profiles, count), Arrays.copyOf(widths, count));
    }

    private static void copyLiveSource(
            final ResidentFieldLengthEvidence source,
            final LiveDocsView liveDocs,
            final int targetBase,
            final int[] targetFields,
            final int[] targetOffsets,
            final byte[] targetRecords) {
        for (int targetFieldIndex = 0; targetFieldIndex < targetFields.length; targetFieldIndex++) {
            final int sourceFieldIndex = Arrays.binarySearch(source.fieldIds, targetFields[targetFieldIndex]);
            if (sourceFieldIndex < 0) {
                continue;
            }
            final int recordSize = source.recordSizeBytes[sourceFieldIndex];
            int targetOffset = targetBase;
            for (int sourceLocalDocId = 0; sourceLocalDocId < source.maxDoc; sourceLocalDocId++) {
                if (liveDocs.isLive(sourceLocalDocId)) {
                    System.arraycopy(
                            source.records,
                            source.recordOffset(sourceFieldIndex, sourceLocalDocId),
                            targetRecords,
                            targetOffsets[targetFieldIndex] + Math.multiplyExact(targetOffset, recordSize),
                            recordSize);
                    targetOffset++;
                }
            }
            if (targetOffset != targetBase + liveDocs.liveCount()) {
                throw new IllegalArgumentException("liveDocs liveCount does not match observed live documents.");
            }
        }
    }

    private static int[] computeFieldOffsets(final int[] recordSizeBytes, final int maxDoc, final int recordsLength) {
        final int[] offsets = new int[recordSizeBytes.length];
        int offset = 0;
        for (int index = 0; index < recordSizeBytes.length; index++) {
            offsets[index] = offset;
            offset = Math.addExact(offset, Math.multiplyExact(recordSizeBytes[index], maxDoc));
        }
        if (offset != recordsLength) {
            throw new IllegalArgumentException("Document-field record payload length does not match directory widths.");
        }
        return offsets;
    }

    private static int totalRecordBytes(final int[] recordSizeBytes, final int maxDoc) {
        int total = 0;
        for (final int recordSize : recordSizeBytes) {
            total = Math.addExact(total, Math.multiplyExact(recordSize, maxDoc));
        }
        return total;
    }

    private static int[] filled(final int length, final int value) {
        final int[] values = new int[length];
        Arrays.fill(values, value);
        return values;
    }

    private static void putInt(final byte[] target, final int offset, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException("Measured field length must be non-negative: " + value);
        }
        target[offset] = (byte) (value & 0xff);
        target[offset + 1] = (byte) ((value >>> 8) & 0xff);
        target[offset + 2] = (byte) ((value >>> 16) & 0xff);
        target[offset + 3] = (byte) ((value >>> 24) & 0xff);
    }

    private static int getInt(final byte[] source, final int offset) {
        return (source[offset] & 0xff)
                | ((source[offset + 1] & 0xff) << 8)
                | ((source[offset + 2] & 0xff) << 16)
                | ((source[offset + 3] & 0xff) << 24);
    }

    private static int[] sortedUniquePostingFields(final ResidentBarrel barrel) {
        final int termCount = barrel.uniqueTermCount();
        final int[] fields = new int[termCount];
        for (int termIndex = 0; termIndex < termCount; termIndex++) {
            fields[termIndex] = barrel.termFieldIdAt(termIndex);
        }
        Arrays.sort(fields);
        return uniqueNonNegative(fields);
    }

    private static int[] sortedUniqueFieldIds(final int[] fieldIds) {
        Objects.requireNonNull(fieldIds, "fieldIds");
        final int[] sorted = Arrays.copyOf(fieldIds, fieldIds.length);
        Arrays.sort(sorted);
        return uniqueNonNegative(sorted);
    }

    private static int[] uniqueNonNegative(final int[] sorted) {
        int count = 0;
        int previous = -1;
        for (final int fieldId : sorted) {
            if (fieldId < 0) {
                throw new IllegalArgumentException("fieldIds must be non-negative.");
            }
            if (count == 0 || fieldId != previous) {
                sorted[count] = fieldId;
                count++;
                previous = fieldId;
            }
        }
        return Arrays.copyOf(sorted, count);
    }

    private static void sortTriples(final int[] fields, final int[] profiles, final int[] widths) {
        for (int index = 1; index < fields.length; index++) {
            final int field = fields[index];
            final int profile = profiles[index];
            final int width = widths[index];
            int scan = index - 1;
            while (scan >= 0 && fields[scan] > field) {
                fields[scan + 1] = fields[scan];
                profiles[scan + 1] = profiles[scan];
                widths[scan + 1] = widths[scan];
                scan--;
            }
            fields[scan + 1] = field;
            profiles[scan + 1] = profile;
            widths[scan + 1] = width;
        }
    }

    private record FieldDirectory(int[] fieldIds, int[] profileIds, int[] recordSizeBytes) {
    }

    private static final class DenseIntFieldLengths implements ExecutionFieldLengths {

        private final int maxDoc;
        private final byte[] records;
        private final int baseOffset;

        private DenseIntFieldLengths(final int maxDoc, final byte[] records, final int baseOffset) {
            this.maxDoc = maxDoc;
            this.records = records;
            this.baseOffset = baseOffset;
        }

        @Override
        public int lengthOrUnavailable(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IndexOutOfBoundsException("localDocId is outside the barrel document range: " + localDocId);
            }
            return getInt(this.records, this.baseOffset + Math.multiplyExact(localDocId, Integer.BYTES));
        }
    }

    private static final class UnavailableFieldLengths implements ExecutionFieldLengths {

        private final int maxDoc;

        private UnavailableFieldLengths(final int maxDoc) {
            this.maxDoc = maxDoc;
        }

        @Override
        public int lengthOrUnavailable(final int localDocId) {
            if (localDocId < 0 || localDocId >= this.maxDoc) {
                throw new IndexOutOfBoundsException("localDocId is outside the barrel document range: " + localDocId);
            }
            return ExecutionFieldLengths.FIELD_LENGTH_UNAVAILABLE;
        }
    }
}
