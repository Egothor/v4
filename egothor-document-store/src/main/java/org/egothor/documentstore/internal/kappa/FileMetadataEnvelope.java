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

package org.egothor.documentstore.internal.kappa;

import java.util.List;
import java.util.Objects;

/**
 * File-scoped metadata and provenance envelope for one stored file version.
 *
 * @param fileEntryId file-entry id
 * @param fileVersionId file-version id
 * @param metadata file-scoped metadata entries
 * @param provenance file-scoped source provenance
 * @param projections optional projection descriptors for this file version
 */
record FileMetadataEnvelope(
        StoredFileEntryId fileEntryId,
        StoredFileVersionId fileVersionId,
        List<MetadataEntry> metadata,
        SourceProvenance provenance,
        List<ProjectionDescriptor> projections) {

    FileMetadataEnvelope {
        fileEntryId = Objects.requireNonNull(fileEntryId, "fileEntryId");
        fileVersionId = Objects.requireNonNull(fileVersionId, "fileVersionId");
        metadata = List.copyOf(Objects.requireNonNull(metadata, "metadata"));
        provenance = Objects.requireNonNull(provenance, "provenance");
        projections = List.copyOf(Objects.requireNonNull(projections, "projections"));
        if (provenance.scope() != ProvenanceScope.FILE_VERSION
                || !fileEntryId.equals(provenance.fileEntryId())
                || !fileVersionId.equals(provenance.fileVersionId())) {
            throw new IllegalArgumentException("File metadata provenance must match the file identifiers.");
        }
        if (projections.size() > ProjectionDescriptor.MAX_PROJECTIONS_PER_FILE) {
            throw new IllegalArgumentException("File metadata envelope exceeds the projection count bound.");
        }
        for (final MetadataEntry entry : metadata) {
            Objects.requireNonNull(entry, "metadata entry");
            if (entry.scope() != MetadataScope.FILE_VERSION) {
                throw new IllegalArgumentException("File metadata envelope accepts only file-scoped metadata.");
            }
        }
        for (final ProjectionDescriptor projection : projections) {
            Objects.requireNonNull(projection, "projections entry");
            if (!fileEntryId.equals(projection.fileEntryId()) || !fileVersionId.equals(projection.fileVersionId())) {
                throw new IllegalArgumentException("Projection descriptor must match the file metadata identifiers.");
            }
        }
    }

    boolean requiresRawPayloadRead() {
        return false;
    }
}
