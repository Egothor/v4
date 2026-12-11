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

import java.io.IOException;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.ResidentG5PositionMixedStorageMode;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReader;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionRecordReaderFactory;
import org.egothor.kernel.resident.internal.posting.ResidentExternalPositionReferenceConsumer;

/**
 * Persistent implementation of the resident external position-record reader factory.
 */
final class ResidentPersistentPositionRecordReaderFactory implements ResidentExternalPositionRecordReaderFactory {

    private final ResidentPersistentPositionsArtifact.Descriptor descriptor;
    private final ResidentPersistentResourceBounds bounds;

    ResidentPersistentPositionRecordReaderFactory(
            final ResidentPersistentPositionsArtifact.Descriptor descriptor,
            final ResidentPersistentResourceBounds bounds) {
        this.descriptor = Objects.requireNonNull(descriptor, "descriptor");
        this.bounds = Objects.requireNonNull(bounds, "bounds");
    }

    @Override
    public ResidentExternalPositionRecordReader openReader() {
        try {
            return this.descriptor.openRandomAccessReader(this.bounds);
        } catch (final IOException exception) {
            throw new CorruptBarrelException("Persistent positions artifact reader could not be opened.", exception);
        }
    }

    @Override
    public ResidentExternalPositionRecordReader openChecksumVerifiedReader() {
        try {
            return this.descriptor.openChecksumVerifiedRandomAccessReader(this.bounds);
        } catch (final IOException exception) {
            throw new CorruptBarrelException(
                    "Checksum-verified persistent positions artifact reader could not be opened.", exception);
        }
    }

    @Override
    public void validateDecodeBufferValues(final int positionCount) {
        this.bounds.validatePositionsPerRecord(positionCount);
        this.bounds.validatePositionDecodeBufferValues(positionCount);
    }

    @Override
    public void validatePrimaryReferences(final ResidentEncodedPostingIndex postingIndex) {
        validatePrimaryReferences(postingIndex, ResidentG5PositionMixedStorageMode.POSITION_MIXED_MIRRORED);
    }

    @Override
    public void validatePrimaryReferences(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentG5PositionMixedStorageMode mixedStorageMode) {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(mixedStorageMode, "mixedStorageMode");
        try (ResidentPersistentPositionsArtifact.ResidentPersistentPositionRecordCursor cursor =
                this.descriptor.openChecksumVerifiedRecordCursor(this.bounds)) {
            final PrimaryReferenceValidator validator = new PrimaryReferenceValidator(cursor);
            if (mixedStorageMode == ResidentG5PositionMixedStorageMode.POSITION_MIXED_OPTIMIZED) {
                postingIndex.forEachExternalPositionReference(validator);
            } else {
                postingIndex.forEachPersistentPositionMarker(validator);
            }
            validator.validateComplete(this.descriptor.recordCount());
        } catch (final IOException exception) {
            throw new CorruptBarrelException(
                    "Persistent positions artifact could not be validated for replacement.", exception);
        }
    }

    private static final class PrimaryReferenceValidator implements ResidentExternalPositionReferenceConsumer {

        private final ResidentPersistentPositionsArtifact.ResidentPersistentPositionRecordCursor cursor;
        private long matchedRecordCount;

        private PrimaryReferenceValidator(
                final ResidentPersistentPositionsArtifact.ResidentPersistentPositionRecordCursor cursor) {
            this.cursor = cursor;
        }

        @Override
        public void accept(final int positionRecordOffset, final int occurrenceCount) {
            try {
                if (!this.cursor.next()) {
                    throw new CorruptBarrelException(
                            "Persistent primary position references outnumber position records.");
                }
                if (positionRecordOffset >= 0 && this.cursor.currentRecordStartOffset() != (long) positionRecordOffset) {
                    throw new CorruptBarrelException(
                            "Persistent primary position reference does not point to a position-record start.");
                }
                if (this.cursor.currentPositionCount() != occurrenceCount) {
                    throw new CorruptBarrelException(
                            "Persistent primary occurrence count does not match the position-record count.");
                }
                this.matchedRecordCount++;
            } catch (final IOException exception) {
                throw new CorruptBarrelException(
                        "Persistent positions artifact record validation failed.", exception);
            }
        }

        private void validateComplete(final long expectedRecordCount) throws IOException {
            if (this.matchedRecordCount != expectedRecordCount) {
                throw new CorruptBarrelException(
                        "Persistent positions artifact contains records not referenced by the primary posting lanes.");
            }
            if (this.cursor.next()) {
                throw new CorruptBarrelException(
                        "Persistent positions artifact contains trailing unreferenced position records.");
            }
        }
    }
}
